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
    val captureNote: String = "",
    // Server names the site itself stated during
    // capture (Yuki/Ciro/...), never invented.
    // Fills {server} in captured API templates.
    val serverNames: List<String> = emptyList(),
    // Recipe fields (1.22.59, SPA sift): data only,
    // token-strip rules apply — key names, stated
    // names and presence flags, never values of
    // cookies/tokens/session. portalMode is ""
    // (site catalog) or "ANILIST" (honest portal:
    // browse from AniList, resolve exact through
    // learned search; never ticks catalog/Working).
    val portalMode: String = "",
    // JSON key names actually seen per role
    // (title/id/slug/poster/episode/server).
    val fieldMap: Map<String, String> = emptyMap(),
    val serverPreference: String = "",
    val subDubPreference: String = "",
    // "MOBILE" / "DESKTOP" evidence profile only.
    val uaProfile: String = "",
    // Presence only: site needed its cookies.
    val cookieRequired: Boolean = false,
    // Template -> capture phase name, so a
    // catalog-road template is never fetched
    // as an episode/server road (reviewer P0).
    val apiTemplatePhases: Map<String, String> =
        emptyMap(),
    // Synthesis state (1.22.61): server label ->
    // media/subtitle hosts seen while it was the
    // selected server (hosts only); POST roads by
    // leg ("catalog host/path", body never read);
    // played-page seed (path only, shape-safe);
    // persisted anti-loop attempt state.
    val serverHosts: Map<String, String> = emptyMap(),
    val postRoads: List<String> = emptyList(),
    val seedPageUrl: String = "",
    val seedServer: String = "",
    val seedSubDub: String = "",
    val attemptShapes: String = "",
    val attemptLegsChanged: String = "",
    val nextRoad: String = "",
    val lastCaptureAt: Long = 0L,
    // Per-leg tiers (1.22.62): leg -> NATIVE /
    // ASSISTED / PORTAL / TERMINAL. Assisted stream
    // is never plain Working. postShapes are guarded
    // POST shape templates (field names/types and
    // placeholders only — never raw bodies/secrets).
    val legTiers: Map<String, String> = emptyMap(),
    val assistedStream: Boolean = false,
    val postShapes: List<String> = emptyList(),
    // Seed identity (1.22.65 P0): the played show
    // remembered after close/update/relearn.
    // Title/poster/episode + exact AniList id
    // (0 = no exact match, ambiguous = none) and
    // media/subtitle HOSTS + seen flags only —
    // never signed URLs, cookies or secrets.
    val seedTitle: String = "",
    val seedAniListId: Int = 0,
    val seedPoster: String = "",
    val seedEpisode: String = "",
    val seedMediaHosts: List<String> = emptyList(),
    val seedSubtitleHosts: List<String> = emptyList(),
    val seedStreamSeen: Boolean = false,
    val seedSubtitleSeen: Boolean = false
) {
    val streamProven: Boolean
        get() = legs["stream"] == LearnedLeg.PROVEN.name
    val catalogProven: Boolean
        get() = legs["catalog"] == LearnedLeg.PROVEN.name
    /** Honest short label everywhere (rows, verdict). */
    val statusLabel: String
        get() = learnedStatusLabel(
            legs, portalMode, assistedStream
        )
    /** Tier per leg, derived when an old profile
     *  has none stored. */
    val tiers: Map<String, LearnedTier>
        get() = if (legTiers.isNotEmpty()) {
            legTiers.mapValues { (_, v) ->
                runCatching {
                    LearnedTier.valueOf(v)
                }.getOrDefault(LearnedTier.TERMINAL)
            }
        } else {
            learnedLegTiers(
                legs, portalMode,
                learnedPostLegNames(postRoads),
                assistedStream, nextRoad
            )
        }
    /** Plain provenance: Learned site · domain. */
    val provenance: String
        get() = "Your site · $domain"
}


/** One honesty function for every surface.
 *  Plain Working only when catalog, details,
 *  episodes, servers and stream are PROVEN.
 *  Search missing is named, never hidden.
 *  Stream missing forbids Working everywhere. Pure. */
fun learnedStatusLabel(
    legs: Map<String, String>,
    portalMode: String = "",
    assistedStream: Boolean = false
): String {
    fun proven(name: String) =
        legs[name] == LearnedLeg.PROVEN.name
    if (!proven("stream")) {
        return if (assistedStream) {
            "Plays with help"
        } else {
            "Not ready to play yet"
        }
    }
    // Assisted is honest help, never plain Working.
    if (assistedStream) {
        return if (portalMode == "ANILIST") {
            "AniList portal · plays with help"
        } else {
            "Plays with help"
        }
    }
    val core = listOf(
        "catalog", "details", "episodes", "servers"
    ).all { proven(it) }
    if (!core) {
        // AniList portal is honest browse, never
        // the site catalog and never plain Working.
        return if (
            portalMode == "ANILIST" &&
            proven("search") && proven("episodes") &&
            proven("servers")
        ) {
            "AniList portal · plays"
        } else {
            "Can play · repair needed"
        }
    }
    return if (proven("search")) {
        "Working"
    } else {
        "Working · search may not work"
    }
}

/** Subtitle honesty words, separate from Working. */
fun learnedSubtitleLabel(legs: Map<String, String>): String =
    when (legs["subtitles"]) {
        LearnedLeg.PROVEN.name -> "Subtitles ready"
        "HARD_SUB" -> "Hard sub"
        else -> "Subtitles unknown"
    }

private val TITLE_BADGE_RX = listOf(
    Regex("""^\s*(rank|#)\s*\d+\s*[:.\-]?\s*""", RegexOption.IGNORE_CASE),
    Regex("""^\s*watch\s+(ep|episode)\s*\d+\s*[:.\-]?\s*""", RegexOption.IGNORE_CASE),
    Regex("""\s*[\[(]?\b(ep|episode)\s*\d+\b[\])]?\s*$""", RegexOption.IGNORE_CASE),
    Regex("""\s*[\[(]?\b(sub|dub|hard sub|soft sub)\b[\])]?\s*$""", RegexOption.IGNORE_CASE),
    Regex("""\s+\d+\s*eps?\s*$""", RegexOption.IGNORE_CASE),
    // Card words (1.22.63 easy polish): type/year/
    // status/ep-count/english-sub-dub tails.
    Regex("""\s*[-\u00b7|]\s*(tv|movie|ona|ova|special|completed|ongoing|hd)\s*$""", RegexOption.IGNORE_CASE),
    Regex("""\s*[-\u00b7|]\s*(19|20)\d\d\s*$"""),
    Regex("""\s+\d+\s*(episodes|eps|ep)\s*$""", RegexOption.IGNORE_CASE),
    Regex("""\s*[-\u00b7|]?\s*(english\s+)?(subbed|dubbed|sub\s*&\s*dub|sub/dub)\s*$""", RegexOption.IGNORE_CASE),
    Regex("""^\s*(tv|movie|ona|ova)\s*[-\u00b7|:]\s*""", RegexOption.IGNORE_CASE),
    Regex("""\s+(TV|ONA|OVA)\s*$""")
)

// Rating badge anywhere after the title proper:
// "Season 2 8.8 out of 10 average", "Beerus 8.5",
// "Overgeared 8.0 out of 10 avera..." (truncated
// card text). Season/part numbers are words, not
// decimals, so they survive.
private val RATING_PHRASE_RX = Regex(
    """\s+[·|\-]?\s*\d\.\d+\s*(out of 10|/10|★|stars?|average.*|rating.*)?\s*(\.\.\.|…)?\s*$""",
    RegexOption.IGNORE_CASE
)
private val RATING_MID_RX = Regex(
    """\s+\d\.\d+\s+(out of 10|average|rating)\b.*$""",
    RegexOption.IGNORE_CASE
)

// Titles that really start with a number: never
// strip their number as a rank.
private val NUMERIC_TITLE_GUARD = setOf(
    "seeds", "eighty-six", "eighty", "gintama",
    "deadly", "days", "seconds", "minutes",
    "hours", "years", "lives", "sins"
)

/** Clean a catalog card title: strip rank (bare
 *  leading too: "1 Black Clover Season 2 8.8"),
 *  Watch EP, trailing EP/sub/dub, rating phrases.
 *  A title that is only a badge ("Watch EP 1",
 *  "Rank 2", "EP 11", "Schedule") cleans to blank
 *  and is rejected. Numeric titles ("86",
 *  "7 Seeds") and season numbers survive. Pure. */
fun cleanLearnedTitle(raw: String): String {
    var title = raw.replace(Regex("""\s+"""), " ").trim()
    // A bare numeric title is a real title (86).
    if (title.matches(Regex("""\d{2,4}"""))) return title
    var changed = true
    var guard = 0
    while (changed && guard++ < 8) {
        changed = false
        for (rx in listOf(RATING_MID_RX, RATING_PHRASE_RX) +
            TITLE_BADGE_RX) {
            val next = rx.replace(title, "").trim()
                .trim('-', '·', ':', '|')
            if (next != title && next.isNotBlank()) {
                title = next
                changed = true
            }
        }
        // Bare leading rank: "1 Black Clover Season 2",
        // "10 Dragon Ball Super: Beerus",
        // "4 Overgeared" (rating already stripped).
        // Require a capitalised title after it and
        // never strip a guarded numeric title.
        val rank = Regex(
            """^(\d{1,3})\s+([A-Z][^\s]*(?:\s+.*)?)$"""
        ).find(title)
        if (rank != null) {
            val rest = rank.groupValues[2].trim()
            val firstWord = rest.substringBefore(' ')
                .lowercase().trim(':', '-', '·')
            val restWords = rest.split(' ')
                .filter { it.isNotBlank() }
            if (firstWord !in NUMERIC_TITLE_GUARD &&
                (restWords.size >= 2 ||
                    firstWord.length >= 4)
            ) {
                title = rest
                changed = true
            }
        }
        // Trailing integer rating "Beerus 8" —
        // never after season/part/cour/episode.
        val intRating = Regex(
            """^(.*\S)\s+([0-9])\s*(\.\.\.|…)?$"""
        ).find(title)
        if (intRating != null) {
            val head = intRating.groupValues[1]
            val lastWord = head.substringAfterLast(' ')
                .lowercase()
            if (lastWord !in setOf(
                    "season", "part", "cour",
                    "episode", "ep", "volume",
                    "chapter", "act", "phase"
                ) && head.split(' ').size >= 2
            ) {
                title = head.trim()
                changed = true
            }
        }
        // Leading "Watch <Title>" card verb.
        val watch = Regex(
            """^watch\s+(?=[A-Z])""",
            RegexOption.IGNORE_CASE
        )
        if (watch.containsMatchIn(title) &&
            title.split(' ').size >= 3
        ) {
            title = watch.replace(title, "").trim()
            changed = true
        }
    }
    if (title.lowercase() in NAV_WORDS) return ""
    if (title.all { it.isDigit() || it == '.' }) {
        return if (title.matches(Regex("""\d{2,4}"""))) {
            title
        } else {
            ""
        }
    }
    return title
}

/** Real-show count for catalog honesty: detail-
 *  shaped URL + clean non-nav title. Nav items
 *  never count, however many the shell states. */
fun learnedRealShowCount(items: List<LearnedItem>): Int =
    items.count { item ->
        looksLikeAnimeLink(item.url) &&
            cleanLearnedTitle(item.title).length >= 2 &&
            cleanLearnedTitle(item.title)
                .lowercase() !in NAV_WORDS
    }

/** Catalog leg honesty: a minimum of real shows,
 *  not merely non-empty (4 nav items ticked in
 *  1.22.57). Small real catalogs still browse;
 *  the leg just is not called proven below this. */
fun learnedCatalogProven(items: List<LearnedItem>): Boolean =
    learnedRealShowCount(items) >= 3

/** Search leg honesty: a result must be the probe
 *  show itself (same show key or exact clean
 *  title), never merely contain the probe word
 *  (site name in the shell ticked in 1.22.57). */
fun learnedSearchProven(
    results: List<LearnedItem>,
    probe: LearnedItem
): Boolean {
    val probeKey = learnedShowKey(probe.url)
    val probeTitle = cleanLearnedTitle(probe.title)
        .lowercase()
    if (probeTitle.isBlank()) return false
    return results.any { item ->
        learnedShowKey(item.url) == probeKey ||
            cleanLearnedTitle(item.title)
                .lowercase() == probeTitle
    }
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
        return segs[1] + "/" + stripVariant(segs[2])
    }
    if (segs.size >= 2 && segs[0] == "watch") {
        return stripVariant(segs[1])
    }
    return stripVariant(path.trimEnd('/'))
}

/** Sub/Dub variant slug folds to its show. */
private fun stripVariant(slug: String): String =
    slug.replace(
        Regex(
            "[-_](sub|dub|subbed|dubbed|" +
                "eng-sub|eng-dub)$",
            RegexOption.IGNORE_CASE),
        ""
    )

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
    "x-amz-signature", "cf_clearance",
    "access_token", "api_key", "apikey",
    "auth_token", "jwt", "code", "secret",
    "private_key", "refresh_token", "sign",
    "authkey", "accesskey", "access_key"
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
        """(?i)([?&](?:token|sig|signature|auth|key|session|pass|password|expires|exp|hash|hmac|nonce|hdnea|x-amz-signature|access_token|api_key|apikey|auth_token|jwt|code|secret|cf_[a-z_]*)=)[^&\s"'<>]+"""
    ).replace(out) { it.groupValues[1] + "<hidden>" }
    return out
}

/** Classify one observed WebView request shape.
 *  Observe-only capture learns shapes; it never
 *  proves a leg. POST is named unobservable,
 *  never invented. Pure. */
enum class LearnedCaptureKind {
    API_GET, MEDIA, SUBTITLE, EMBED,
    POST_UNOBSERVABLE, SEGMENT, AUDIO, OTHER
}

/** 1DM-style stream recognition score for one
 *  observed URL (research 2026-12-21): strong
 *  extensions first, weak path signals scored,
 *  segments are evidence never the stream,
 *  preview/trailer/ad shapes penalised. Pure. */
fun learnedStreamScore(url: String): Int {
    val path = url.lowercase().substringBefore('?')
    if (path.endsWith(".ts") || path.endsWith(".m4s") ||
        path.endsWith(".aac") && "/seg" in path
    ) {
        return -1
    }
    var score = when {
        path.endsWith(".m3u8") || path.endsWith(".m3u") ->
            if ("master" in path) 100 else 90
        path.endsWith(".mpd") -> 85
        path.endsWith(".mp4") || path.endsWith(".webm") ||
            path.endsWith(".mkv") || path.endsWith(".mov") ->
            70
        "/hls/" in path || "manifest" in path ||
            "playlist" in path || "chunklist" in path ||
            "/master" in path -> 45
        else -> 0
    }
    if (score > 0 && listOf(
            "preview", "trailer", "/ads/", "advert",
            "thumb", "sprite", "storyboard"
        ).any { it in path }
    ) {
        score -= 50
    }
    return score
}

fun classifyCapturedRequest(
    method: String,
    url: String,
    // Request headers as evidence only (Accept,
    // Sec-Fetch-Dest/Mode, Range). Values are
    // read for classification, never stored.
    headers: Map<String, String> = emptyMap()
): LearnedCaptureKind {
    val lower = url.lowercase()
    val path = lower.substringBefore('?')
    val dest = headers.entries.firstOrNull {
        it.key.equals("Sec-Fetch-Dest", true)
    }?.value?.lowercase().orEmpty()
    val accept = headers.entries.firstOrNull {
        it.key.equals("Accept", true)
    }?.value?.lowercase().orEmpty()
    val hasRange = headers.keys.any {
        it.equals("Range", true)
    }
    // Proxy-query decode, one level: ?url=<encoded
    // .m3u8> hides the real shape in the query.
    val decodedQuery = runCatching {
        java.net.URLDecoder.decode(
            lower.substringAfter('?', ""),
            "UTF-8"
        )
    }.getOrDefault("")
    if (!method.equals("GET", true)) {
        // Any POST that is not analytics/ads is a
        // road the learner cannot read (graphql,
        // resolve, play included) — named honestly.
        return if (
            listOf(
                "analytics", "beacon", "doubleclick",
                "googlesyndication", "facebook",
                "collect", "telemetry"
            ).any { it in path }
        ) {
            LearnedCaptureKind.OTHER
        } else {
            LearnedCaptureKind.POST_UNOBSERVABLE
        }
    }
    // Static page assets are honestly OTHER,
    // never API/media shapes (1.22.60): a .js
    // bundle under /api/ or a poster under
    // /episode/ must not light a pill.
    val staticAsset = listOf(
        ".js", ".css", ".png", ".jpg", ".jpeg",
        ".webp", ".gif", ".svg", ".ico", ".woff",
        ".woff2", ".ttf", ".map"
    ).any { path.endsWith(it) }
    return when {
        path.endsWith(".ts") || path.endsWith(".m4s") ->
            LearnedCaptureKind.SEGMENT
        staticAsset &&
            dest != "video" && dest != "track" &&
            dest != "audio" ->
            LearnedCaptureKind.OTHER
        learnedStreamScore(url) >= 45 ->
            LearnedCaptureKind.MEDIA
        // Header/destination widening (1.22.59):
        // extensionless media/API paths classify
        // by what the browser said it fetched.
        dest == "video" ||
            "mpegurl" in accept ||
            "dash+xml" in accept ||
            ".m3u8" in decodedQuery ||
            ".mpd" in decodedQuery ->
            LearnedCaptureKind.MEDIA
        dest == "track" || "text/vtt" in accept ||
            ".vtt" in decodedQuery ||
            ".srt" in decodedQuery ||
            ".ass" in decodedQuery ||
            "subtitle" in decodedQuery ||
            "caption" in decodedQuery ->
            LearnedCaptureKind.SUBTITLE
        dest == "audio" ->
            LearnedCaptureKind.AUDIO
        dest == "iframe" || dest == "frame" ->
            LearnedCaptureKind.EMBED
        // Range + video/octet Accept on an
        // extensionless path is media-shaped;
        // Range alone proves nothing.
        hasRange && (
            accept.startsWith("video/") ||
                "octet-stream" in accept
            ) && !path.endsWith(".js") &&
            !path.endsWith(".css") ->
            LearnedCaptureKind.MEDIA
        "application/json" in accept &&
            !path.endsWith(".js") &&
            !path.endsWith(".css") &&
            !path.endsWith(".png") &&
            !path.endsWith(".jpg") ->
            LearnedCaptureKind.API_GET
        path.endsWith(".vtt") || path.endsWith(".srt") ||
            path.endsWith(".ass") ||
            path.endsWith(".ssa") ||
            path.endsWith(".ttml") ->
            LearnedCaptureKind.SUBTITLE
        path.endsWith(".m4a") || path.endsWith(".aac") ||
            path.endsWith(".mp3") ||
            path.endsWith(".ogg") ->
            LearnedCaptureKind.AUDIO
        "/api/" in path || path.endsWith(".json") ||
            "/ajax/" in path || "ajax" in path ||
            "servers" in path || "sources" in path ||
            "stream" in path || "episode" in path ||
            "getsource" in path ||
            "watch" in path && "json" in accept ->
            LearnedCaptureKind.API_GET
        // Subtitle roads stated in the path
        // itself, extensionless included.
        "subtitle" in path || "caption" in path ||
            "/subs/" in path || "/sub/" in path ->
            LearnedCaptureKind.SUBTITLE
        "/embed" in path || "/e/" in path ||
            "/player" in path ->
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
    // Query placeholders (recipe v2): id/slug/ep/
    // server keys become placeholders so another
    // episode re-derives; plain stated keys keep
    // their plain values; secret keys were refused
    // above and opaque values are dropped, never
    // stored.
    val query = uri.rawQuery.orEmpty()
    val kept = query.split('&').mapNotNull { part ->
        if (part.isBlank()) return@mapNotNull null
        val key = part.substringBefore('=').lowercase()
        val value = part.substringAfter('=', "")
        val plain = value.isNotBlank() &&
            value.length <= 64 &&
            value.all { c ->
                c.isLetterOrDigit() || c in "-_."
            }
        when (key) {
            "id", "animeid", "anime_id", "mediaid",
            "media_id", "showid", "show_id", "aid" ->
                if (value == showId ||
                    value.all { it.isDigit() }
                ) {
                    "$key={id}"
                } else {
                    null
                }
            "slug", "title", "name" ->
                if (value == slug || plain) {
                    "$key={slug}"
                } else {
                    null
                }
            "episode", "ep", "number", "episodenumber" ->
                "$key={ep}"
            "server", "host", "source", "provider",
            "hoster" ->
                if (plain) "$key={server}" else null
            // Search road (1.22.61): the query the
            // viewer typed becomes {query} so the
            // captured SEARCH shape replays for
            // another title. Plain words only.
            "q", "query", "keyword", "search" ->
                if (plain) "$key={query}" else null
            "category", "tier", "type", "lang",
            "language", "sub", "dub", "audio",
            "quality", "limit", "page", "perpage" ->
                part.takeIf { plain }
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
    episode: String,
    server: String = "",
    query: String = ""
): String = template
    .replace("{id}", showId)
    .replace("{slug}", slug)
    .replace("{ep}", episode)
    .replace("{server}", server)
    .replace(
        "{query}",
        URLEncoder.encode(query, "UTF-8")
            .replace("+", "%20")
    )

/** Capture phase a shape was observed in, so a
 *  catalog answer is told apart from details or
 *  episode answers without guessing. Pure. */
enum class LearnedCapturePhase {
    HOME, SEARCH, DETAILS, EPISODE, UNKNOWN
}

/** Phase from the page URL the viewer is on.
 *  Pure. */
fun learnedPhaseFromUrl(url: String): LearnedCapturePhase {
    val uri = runCatching { java.net.URI(url) }
        .getOrNull() ?: return LearnedCapturePhase.UNKNOWN
    val path = uri.path.orEmpty().lowercase()
    val query = uri.rawQuery.orEmpty().lowercase()
    val segs = path.split('/').filter { it.isNotBlank() }
    return when {
        "search" in path || query.startsWith("q=") ||
            "&q=" in query || "query=" in query ||
            "keyword=" in query ->
            LearnedCapturePhase.SEARCH
        segs.any {
            it in setOf("watch", "episode", "ep", "play")
        } -> LearnedCapturePhase.EPISODE
        segs.any {
            it in setOf(
                "anime", "details", "detail", "title",
                "series", "show"
            )
        } -> LearnedCapturePhase.DETAILS
        segs.isEmpty() || segs.any {
            it in setOf(
                "browse", "popular", "latest",
                "catalog", "home", "trending"
            )
        } -> LearnedCapturePhase.HOME
        else -> LearnedCapturePhase.UNKNOWN
    }
}

/** Structural JSON kind: classification proposes,
 *  re-derivation through existing gates proves.
 *  No confidence scores. Pure. */
enum class LearnedJsonKind {
    CATALOG, DETAILS, EPISODES, SERVERS, UNKNOWN
}

fun classifyLearnedJson(
    text: String,
    baseUrl: String
): LearnedJsonKind {
    val trimmed = text.trim()
    if (!trimmed.startsWith("{") &&
        !trimmed.startsWith("[")
    ) {
        return LearnedJsonKind.UNKNOWN
    }
    val root = runCatching {
        JsonParser.parseString(trimmed)
    }.getOrNull() ?: return LearnedJsonKind.UNKNOWN
    // Servers: stated name + embed/stream road.
    var serverObjects = 0
    var detailsObject = false
    fun walk(el: com.google.gson.JsonElement, depth: Int) {
        if (depth > 8) return
        when {
            el.isJsonArray -> el.asJsonArray.forEach {
                walk(it, depth + 1)
            }
            el.isJsonObject -> {
                val obj = el.asJsonObject
                fun has(vararg keys: String) = keys.any {
                    obj.get(it)?.isJsonPrimitive == true
                }
                if (has("server", "hoster", "provider") &&
                    has("url", "embed", "file", "link")
                ) {
                    serverObjects++
                }
                if (has("title", "name") &&
                    has(
                        "synopsis", "description",
                        "overview", "plot"
                    )
                ) {
                    detailsObject = true
                }
                obj.entrySet().forEach { (_, v) ->
                    walk(v, depth + 1)
                }
            }
        }
    }
    walk(root, 0)
    val catalog = parseJsonCatalogText(text, baseUrl)
    if (learnedRealShowCount(catalog) >= 3) {
        return LearnedJsonKind.CATALOG
    }
    val episodes = parseJsonEpisodes(text, baseUrl)
    if (episodes.size >= 2) {
        return LearnedJsonKind.EPISODES
    }
    if (serverObjects >= 1) return LearnedJsonKind.SERVERS
    if (detailsObject) return LearnedJsonKind.DETAILS
    return LearnedJsonKind.UNKNOWN
}

/** Probe-head verdict: magic first, content type
 *  second. Octet-stream without magic proves
 *  nothing. DRM/login are terminal honest
 *  labels; an HLS key entry alone is not DRM.
 *  Pure. */
enum class LearnedProbeKind {
    HLS, DASH, PROGRESSIVE, SUBTITLE, JSON, LOGIN, DRM,
    RATE_LIMITED, EXPIRED, UNRECOGNISED
}

fun classifyProbeHead(
    status: Int,
    contentType: String,
    head: String
): LearnedProbeKind {
    if (status == 429) {
        return LearnedProbeKind.RATE_LIMITED
    }
    if (status == 401) return LearnedProbeKind.LOGIN
    if (status == 403 || status == 410) {
        return LearnedProbeKind.EXPIRED
    }
    if (status !in 200..299) {
        return LearnedProbeKind.UNRECOGNISED
    }
    val lower = head.lowercase()
    val type = contentType.lowercase()
    if ("widevine" in lower || "playready" in lower ||
        "fairplay" in lower ||
        "urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed" in
        lower
    ) {
        return LearnedProbeKind.DRM
    }
    if ("#extm3u" in lower &&
        ("#ext-x-stream-inf" in lower ||
            "#extinf" in lower)
    ) {
        return LearnedProbeKind.HLS
    }
    if ("<mpd" in lower) return LearnedProbeKind.DASH
    if ("webvtt" in head || "-->" in head ||
        "[Script Info]" in head
    ) {
        return LearnedProbeKind.SUBTITLE
    }
    val trimmed = head.trimStart()
    if (trimmed.startsWith("{") ||
        trimmed.startsWith("[")
    ) {
        return LearnedProbeKind.JSON
    }
    if (("text/html" in type || "<html" in lower) &&
        ("password" in lower || "sign in" in lower ||
            "log in" in lower || "login" in lower)
    ) {
        return LearnedProbeKind.LOGIN
    }
    return LearnedProbeKind.UNRECOGNISED
}

/** API Anything two-example diff, ported as
 *  method (MIT idea, our code): two captured
 *  GETs of the same road, the parts that change
 *  become placeholders, the rest is kept. A
 *  third re-derivation through the app road is
 *  the honesty gate. Signed either side = null.
 *  Pure. */
fun diffCapturedTemplates(
    urlA: String,
    urlB: String,
    showId: String = "",
    slug: String = "",
    episode: String = ""
): String? {
    if (learnedUrlLooksSigned(urlA) ||
        learnedUrlLooksSigned(urlB)
    ) {
        return null
    }
    val a = runCatching { java.net.URI(urlA) }
        .getOrNull() ?: return null
    val b = runCatching { java.net.URI(urlB) }
        .getOrNull() ?: return null
    val host = a.host?.lowercase() ?: return null
    if (host != b.host?.lowercase() ||
        a.scheme != "https" ||
        UnlockHostMarker.isPrivateOrLoopbackHost(host)
    ) {
        return null
    }
    val segsA = a.path.orEmpty().split('/')
    val segsB = b.path.orEmpty().split('/')
    if (segsA.size != segsB.size) return null
    var usedId = false
    val outSegs = segsA.mapIndexed { i, seg ->
        val other = segsB[i]
        when {
            seg == other -> seg
            seg == showId || other == showId -> "{id}"
            seg == slug || other == slug -> "{slug}"
            seg == episode || other == episode -> "{ep}"
            seg.all { it.isDigit() } &&
                other.all { it.isDigit() } &&
                seg.isNotBlank() -> {
                if (i == segsA.lastIndex) {
                    "{ep}"
                } else if (!usedId) {
                    usedId = true
                    "{id}"
                } else {
                    "{ep}"
                }
            }
            seg.isNotBlank() && other.isNotBlank() ->
                "{slug}"
            else -> return null
        }
    }
    // Query: same allowlisted keys, differing
    // plain values become key placeholders.
    fun queryMap(uri: java.net.URI): Map<String, String> =
        uri.rawQuery.orEmpty().split('&')
            .filter { it.contains('=') }
            .associate {
                it.substringBefore('=').lowercase() to
                    it.substringAfter('=')
            }
    val qa = queryMap(a)
    val qb = queryMap(b)
    val kept = qa.entries.mapNotNull { (key, value) ->
        val other = qb[key] ?: return@mapNotNull null
        val plain = value.length <= 64 &&
            value.all { it.isLetterOrDigit() || it in "-_." }
        when {
            value == other ->
                if (plain && key in setOf(
                        "category", "type", "lang",
                        "quality", "page", "limit"
                    )
                ) {
                    "$key=$value"
                } else {
                    null
                }
            key in setOf(
                "id", "animeid", "anime_id", "mediaid",
                "showid", "aid"
            ) -> "$key={id}"
            key in setOf("slug", "title", "name") ->
                "$key={slug}"
            key in setOf(
                "episode", "ep", "number"
            ) -> "$key={ep}"
            key in setOf(
                "server", "hoster", "provider", "source"
            ) -> "$key={server}"
            else -> null
        }
    }
    val base = "https://$host" + outSegs.joinToString("/")
    // Secret-shaped segment survived the diff:
    // refuse, same rule as capturedApiTemplate.
    if (outSegs.any {
            it.length >= 24 && !it.startsWith("{") &&
                it.all { c ->
                    c.isLetterOrDigit() || c in "-_."
                }
        }
    ) {
        return null
    }
    return if (kept.isEmpty()) {
        base
    } else {
        base + "?" + kept.joinToString("&")
    }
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
    "search", "browse", "browse anime", "popular",
    "latest", "genres", "genre", "schedule",
    "watch together", "settings", "profile",
    "library", "history", "download", "downloads",
    "next", "previous", "prev", "more", "view all",
    "explore", "discover", "trending", "menu",
    "anime", "movies", "movie", "tv shows",
    "top anime", "new releases", "recently added",
    "continue watching", "my list", "watchlist",
    "bookmarks", "notifications", "random",
    "a-z", "az list", "filter", "filters",
    "community", "forum", "discord", "telegram",
    "premium", "vip", "app", "download app",
    "contact", "about", "faq", "terms", "privacy",
    "dmca", "anistream", "kanzentv", "home page",
    "watch", "episodes", "servers", "sub", "dub"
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
        // Poster widening (1.22.63): walk card
        // ancestors; an ancestor's image counts
        // only when every detail link inside it is
        // this same show — never a neighbour's art.
        val myKey = learnedShowKey(url)
        var cardImg: org.jsoup.nodes.Element? = null
        var ancestor = anchor.parent()
        var depth = 0
        while (ancestor != null && depth++ < 4 &&
            cardImg == null) {
            val keys = ancestor.select("a[href]")
                .mapNotNull { link ->
                    absUrl(baseUrl, link.attr("href"))
                        ?.takeIf { looksLikeAnimeLink(it) }
                        ?.let {
                            learnedShowKey(
                                learnedDetailUrl(it)
                                    .substringBefore('?'))
                        }
                }.toSet()
            if (keys == setOf(myKey)) {
                cardImg = ancestor.selectFirst("img")
            }
            ancestor = ancestor.parent()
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
    val doc = runCatching {
        Jsoup.parse(html, baseUrl)
    }.getOrNull() ?: return emptyList()
    // Easy-site inline JSON (1.22.62): Next/Nuxt/
    // Remix/SvelteKit initial-state blobs and
    // ld+json, same nav/title/link gates below —
    // a nav blob (Explore/Schedule) learns nothing.
    val blobs = mutableListOf<String>()
    for (script in doc.select(
        "script[type*=json], script#__NEXT_DATA__, " +
            "script#__NUXT_DATA__, script#sveltekit-data"
    )) {
        blobs += script.data()
    }
    for (script in doc.select("script:not([src])")) {
        val data = script.data()
        if (data.length > 2_000_000) continue
        for (marker in listOf(
            "__NEXT_DATA__", "__NUXT__",
            "__INITIAL_STATE__", "__PRELOADED_STATE__",
            "__remixContext", "window.__DATA__"
        )) {
            val at = data.indexOf(marker)
            if (at < 0) continue
            val start = data.indexOf('{', at)
            if (start < 0) continue
            extractBalancedJson(data, start)
                ?.let { blobs += it }
        }
    }
    for (blob in blobs.distinct()) {
        if (blob.length > 2_000_000) continue
        val root = runCatching {
            JsonParser.parseString(blob.trim())
        }.getOrNull() ?: continue
        collectJsonItems(root, baseUrl, out, 0)
        if (out.size >= 60) break
    }
    return out.values.toList()
}

/** Balanced {...} slice starting at [start],
 *  string/escape aware. Null when unbalanced.
 *  Pure; hostile page text stays data. */
internal fun extractBalancedJson(
    text: String,
    start: Int
): String? {
    if (start < 0 || start >= text.length ||
        text[start] != '{'
    ) {
        return null
    }
    var depth = 0
    var inString = false
    var escaped = false
    for (i in start until text.length) {
        val c = text[i]
        when {
            escaped -> escaped = false
            inString && c == '\\' -> escaped = true
            c == '"' -> inString = !inString
            !inString && c == '{' -> depth++
            !inString && c == '}' -> {
                depth--
                if (depth == 0) {
                    return text.substring(start, i + 1)
                }
            }
        }
        if (i - start > 2_000_000) return null
    }
    return null
}

/** Catalog items from a raw JSON API answer
 *  (captured GET recipe re-derive), same nav/
 *  title/link gates as embedded JSON. Pure. */
fun parseJsonCatalogText(
    text: String,
    baseUrl: String
): List<LearnedItem> {
    val root = runCatching {
        JsonParser.parseString(text.trim())
    }.getOrNull() ?: return emptyList()
    val out = LinkedHashMap<String, LearnedItem>()
    collectJsonItems(root, baseUrl, out, 0)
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
            val cleanTitle = cleanLearnedTitle(title)
            if (cleanTitle.length >= 2 &&
                cleanTitle.lowercase() !in NAV_WORDS &&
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
                // Same gates as anchors: detail-shaped
                // URL only, cleaned title never
                // resurrected, nav slugs rejected.
                // SPA nav JSON (Explore/Schedule)
                // is catalog NOT learned.
                val slugPath = slug.substringBefore('?')
                    .trim('/').lowercase()
                val navSlug = slugPath in NAV_WORDS ||
                    NAV_WORDS.contains(
                        slugPath.substringAfterLast('/')
                    )
                if (url != null && !navSlug &&
                    looksLikeAnimeLink(url)
                ) {
                    val poster = s(
                        "cover", "poster", "image",
                        "thumbnail", "coverImage"
                    ).takeIf { it.startsWith("http") }
                    // Poster-or-id evidence: a bare
                    // title+word slug is menu-shaped.
                    val hasEvidence = poster != null ||
                        id.any { it.isDigit() } ||
                        slug.count { it == '/' } >= 2
                    if (hasEvidence) {
                        out.putIfAbsent(
                            learnedShowKey(url),
                            LearnedItem(
                                cleanTitle,
                                learnedDetailUrl(url),
                                poster
                            )
                        )
                    }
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

/** Episodes from a JSON API answer: objects
 *  with number/episode + url/id. Pure. */
fun parseJsonEpisodes(
    text: String,
    animeUrl: String
): List<LearnedEpisode> {
    val root = runCatching {
        JsonParser.parseString(text.trim())
    }.getOrNull() ?: return emptyList()
    val out = LinkedHashMap<Float, LearnedEpisode>()
    fun walk(el: com.google.gson.JsonElement, depth: Int) {
        if (depth > 8 || out.size >= 500) return
        when {
            el.isJsonArray -> el.asJsonArray.forEach {
                walk(it, depth + 1)
            }
            el.isJsonObject -> {
                val obj = el.asJsonObject
                fun str(vararg keys: String): String =
                    keys.firstNotNullOfOrNull { k ->
                        obj.get(k)?.takeIf {
                            it.isJsonPrimitive
                        }?.asString?.trim()
                            ?.takeIf { v -> v.isNotBlank() }
                    }.orEmpty()
                val number = str(
                    "number", "episode", "ep",
                    "episodeNumber"
                ).toFloatOrNull()
                val url = str("url", "href", "path")
                if (number != null &&
                    number in 0.5f..5000f
                ) {
                    val epUrl = when {
                        url.startsWith("https://") -> url
                        url.startsWith("/") ->
                            absUrl(animeUrl, url)
                        else -> animeUrl.trimEnd('/') +
                            "/" + number.toInt()
                    }
                    if (epUrl != null) {
                        out.putIfAbsent(
                            number,
                            LearnedEpisode(
                                number,
                                str("title", "name")
                                    .ifBlank {
                                        "Episode " +
                                            number.toInt()
                                    },
                                epUrl
                            )
                        )
                    }
                }
                obj.entrySet().forEach { (_, v) ->
                    walk(v, depth + 1)
                }
            }
        }
    }
    walk(root, 0)
    return out.values.sortedBy { it.number }
}

data class LearnedStreamCandidate(
    val url: String,
    val kind: String, // hls | dash | mp4 | embed
    val serverName: String = "",
    val subtitles: List<Pair<String, String>> = emptyList(),
    // Sub/Dub only on stated evidence, never guessed.
    val subDub: String = "",
    val quality: String = ""
)

private val MEDIA_URL_RX = Regex(
    """https?://[^\s"'<>\\]+?\.(?:m3u8|m3u|mpd|mp4|webm|mkv|mov)(?:\?[^\s"'<>\\]*)?""",
    RegexOption.IGNORE_CASE
)
private val SUBTITLE_RX = Regex(
    """https?://[^\s"'<>\\]+?\.(?:vtt|srt|ass|ssa|ttml)(?:\?[^\s"'<>\\]*)?""",
    RegexOption.IGNORE_CASE
)

fun learnedStreamKind(url: String): String {
    val path = url.lowercase().substringBefore('?')
    return when {
        path.endsWith(".m3u8") || path.endsWith(".m3u") ||
            "/hls/" in path || "manifest" in path ||
            "playlist" in path || "chunklist" in path ->
            "hls"
        path.endsWith(".mpd") -> "dash"
        else -> "mp4"
    }
}

/** Host-family server name as data (clean-room
 *  pattern, no extractor code): known embed
 *  families name themselves; otherwise the host
 *  label the page stated. Pure. */
fun learnedHostFamilyName(host: String): String {
    val h = host.lowercase().removePrefix("www.")
    val families = listOf(
        "dood" to "DoodStream", "filemoon" to "Filemoon",
        "streamtape" to "Streamtape",
        "vidcloud" to "Vidcloud",
        "megacloud" to "MegaCloud",
        "rapidcloud" to "RapidCloud",
        "vidsrc" to "VidSrc", "vidplay" to "Vidplay",
        "mp4upload" to "Mp4Upload",
        "streamwish" to "StreamWish",
        "filelions" to "FileLions",
        "mixdrop" to "MixDrop", "voe" to "VOE",
        "upstream" to "Upstream",
        "streamhub" to "StreamHub",
        "frostpier" to "Frostpier"
    )
    families.firstOrNull { it.first in h }
        ?.let { return it.second }
    return h.substringBefore('.')
        .replaceFirstChar { it.uppercase() }
}

private fun subtitleLang(url: String): String = when {
    url.contains("english", true) ||
        Regex("""[/_.\-]en([/_.\\-]|$)""")
            .containsMatchIn(url.lowercase()) ->
        "English"
    url.contains("hindi", true) ||
        Regex("""[/_.\-]hi([/_.\\-]|$)""")
            .containsMatchIn(url.lowercase()) ->
        "Hindi"
    url.contains("japanese", true) -> "Japanese"
    else -> "Unknown"
}

private fun statedSubDub(text: String): String {
    val t = text.lowercase()
    return when {
        "hard sub" in t || "hardsub" in t -> "Hard sub"
        "soft sub" in t || "softsub" in t -> "Soft sub"
        Regex("""\bdub\b""").containsMatchIn(t) -> "Dub"
        Regex("""\bsub\b""").containsMatchIn(t) -> "Sub"
        else -> ""
    }
}

/** JSON server list stated by an API answer:
 *  objects with url/file/src/embed + name/server
 *  + type/lang + subtitle tracks. Names and
 *  Sub/Dub only as stated. Pure. */
private fun collectJsonStreams(
    el: com.google.gson.JsonElement,
    baseUrl: String,
    out: MutableMap<String, LearnedStreamCandidate>,
    depth: Int
) {
    if (depth > 8 || out.size >= 40) return
    when {
        el.isJsonArray -> el.asJsonArray.forEach {
            collectJsonStreams(it, baseUrl, out, depth + 1)
        }
        el.isJsonObject -> {
            val obj = el.asJsonObject
            fun str(vararg keys: String): String =
                keys.firstNotNullOfOrNull { k ->
                    obj.get(k)?.takeIf {
                        it.isJsonPrimitive
                    }?.asString?.trim()
                        ?.takeIf { v -> v.isNotBlank() }
                }.orEmpty()
            val rawUrl = str(
                "url", "file", "src", "embed",
                "embedUrl", "stream", "source", "link"
            )
            val name = str(
                "name", "server", "serverName",
                "host", "hoster", "provider", "label"
            )
            val typeText = listOf(
                str("type", "category", "kind"),
                str("lang", "language", "audio"),
                name
            ).joinToString(" ")
            val isSubtitleUrl = listOf(
                ".vtt", ".srt", ".ass", ".ssa", ".ttml"
            ).any {
                rawUrl.lowercase()
                    .substringBefore('?').endsWith(it)
            }
            if (rawUrl.isNotBlank() && !isSubtitleUrl) {
                val url = absUrl(baseUrl, rawUrl)
                    ?: rawUrl.takeIf {
                        it.startsWith("https://")
                    }
                if (url != null &&
                    learnedStreamScore(url) >= 45
                ) {
                    val subs = mutableListOf<
                        Pair<String, String>>()
                    for (key in listOf(
                        "subtitles", "captions",
                        "tracks", "subs"
                    )) {
                        val arr = obj.get(key)
                            ?.takeIf { it.isJsonArray }
                            ?.asJsonArray ?: continue
                        for (t in arr) {
                            if (!t.isJsonObject) continue
                            val to = t.asJsonObject
                            fun ts(vararg ks: String) =
                                ks.firstNotNullOfOrNull { k ->
                                    to.get(k)?.takeIf {
                                        it.isJsonPrimitive
                                    }?.asString?.trim()
                                        ?.takeIf { v ->
                                            v.isNotBlank()
                                        }
                                }.orEmpty()
                            val su = ts(
                                "url", "file", "src"
                            )
                            val lang = ts(
                                "label", "lang",
                                "language", "name"
                            ).ifBlank {
                                subtitleLang(su)
                            }
                            if (su.startsWith("http")) {
                                subs += su to lang
                            }
                        }
                    }
                    out.putIfAbsent(
                        url,
                        LearnedStreamCandidate(
                            url = url,
                            kind = learnedStreamKind(url),
                            serverName = name,
                            subtitles = subs
                                .distinctBy { it.first },
                            subDub = statedSubDub(typeText),
                            quality = str(
                                "quality", "resolution"
                            )
                        )
                    )
                } else if (url != null &&
                    ("/embed" in url.lowercase() ||
                        name.isNotBlank())
                ) {
                    out.putIfAbsent(
                        url,
                        LearnedStreamCandidate(
                            url = url,
                            kind = "embed",
                            serverName = name.ifBlank {
                                learnedHostFamilyName(
                                    runCatching {
                                        java.net.URI(url)
                                            .host.orEmpty()
                                    }.getOrDefault("")
                                )
                            },
                            subDub = statedSubDub(typeText)
                        )
                    )
                }
            }
            obj.entrySet().forEach { (k, v) ->
                if (k.lowercase() !in setOf(
                        "subtitles", "captions",
                        "tracks", "subs"
                    )
                ) {
                    collectJsonStreams(
                        v, baseUrl, out, depth + 1
                    )
                }
            }
        }
    }
}

/** Stream candidates stated in a page/answer —
 *  generic ladder (yt-dlp GenericIE shape, native):
 *  direct media, video/source, og:video, JSON-LD,
 *  inline JSON server lists, base64/atob scan,
 *  embed iframes, subtitle tracks. Signed URLs
 *  carried exactly, never rewritten. Pure. */
fun parseLearnedStreams(
    html: String,
    baseUrl: String
): List<LearnedStreamCandidate> {
    val out = LinkedHashMap<String, LearnedStreamCandidate>()
    var unescaped = html.replace("\\/", "/")
        .replace("\\u0026", "&")
    // Light deobfuscation: atob("...") / base64
    // blobs that decode to a stated media URL.
    val b64 = Regex(
        """(?:atob\(["']|["'])([A-Za-z0-9+/=]{40,})["']"""
    )
    for (m in b64.findAll(unescaped).take(20)) {
        val decoded = runCatching {
            String(
                java.util.Base64.getDecoder()
                    .decode(m.groupValues[1]),
                Charsets.UTF_8
            )
        }.getOrNull() ?: continue
        if ("http" in decoded &&
            learnedStreamScore(
                decoded.substringAfter("http")
            ) >= 0 && MEDIA_URL_RX.containsMatchIn(decoded)
        ) {
            unescaped += "\n" + decoded
        }
    }
    // JSON answer: stated server list first.
    val trimmed = unescaped.trim()
    if (trimmed.startsWith("{") ||
        trimmed.startsWith("[")
    ) {
        runCatching { JsonParser.parseString(trimmed) }
            .getOrNull()?.let { root ->
                collectJsonStreams(root, baseUrl, out, 0)
            }
    }
    val subtitles = SUBTITLE_RX.findAll(unescaped)
        .map { it.value }
        .distinct()
        .map { url -> url to subtitleLang(url) }
        .toList()
    for (match in MEDIA_URL_RX.findAll(unescaped)) {
        val url = match.value.replace("\\/", "/")
        if (learnedStreamScore(url) < 45) continue
        val existing = out[url]
        if (existing == null) {
            out[url] = LearnedStreamCandidate(
                url, learnedStreamKind(url), "",
                // Page-level tracks attach only when
                // no server stated its own (below).
                emptyList()
            )
        }
    }
    val doc = runCatching { Jsoup.parse(html, baseUrl) }
        .getOrNull()
    if (doc != null) {
        // og:video / twitter stream / JSON-LD.
        val metaUrls = doc.select(
            "meta[property=og:video], " +
                "meta[property=og:video:url], " +
                "meta[property=og:video:secure_url], " +
                "meta[name=twitter:player:stream]"
        ).map { it.attr("content") }
        for (raw in metaUrls) {
            val url = absUrl(baseUrl, raw) ?: continue
            if (learnedStreamScore(url) >= 45) {
                out.putIfAbsent(
                    url,
                    LearnedStreamCandidate(
                        url, learnedStreamKind(url),
                        "", subtitles
                    )
                )
            }
        }
        for (script in doc.select(
            "script[type=application/ld+json]"
        )) {
            runCatching {
                JsonParser.parseString(script.data())
            }.getOrNull()?.let { root ->
                collectJsonStreams(root, baseUrl, out, 0)
            }
        }
        for (video in doc.select(
            "video[src], video source[src], " +
                "video[data-src], [data-video], " +
                "[data-file], [data-stream]"
        )) {
            val raw = listOf(
                "src", "data-src", "data-video",
                "data-file", "data-stream"
            ).firstNotNullOfOrNull { attr ->
                video.attr(attr).takeIf {
                    it.isNotBlank()
                }
            } ?: continue
            val url = absUrl(baseUrl, raw) ?: continue
            if (learnedStreamScore(url) >= 45) {
                out.putIfAbsent(
                    url,
                    LearnedStreamCandidate(
                        url, learnedStreamKind(url),
                        "", subtitles
                    )
                )
            }
        }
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
                    "google-analytics", "facebook.com",
                    "youtube.com", "youtu.be"
                ).any { it in host.lowercase() }
            ) {
                continue
            }
            val label = frame.attr("title")
                .ifBlank { frame.attr("name") }
            out.putIfAbsent(
                url,
                LearnedStreamCandidate(
                    url, "embed",
                    label.ifBlank {
                        learnedHostFamilyName(host)
                    },
                    subtitles,
                    subDub = statedSubDub(label)
                )
            )
        }
        for (track in doc.select("track[src]")) {
            val url = absUrl(baseUrl, track.attr("src"))
                ?: continue
            val lang = track.attr("label")
                .ifBlank { track.attr("srclang") }
                .ifBlank { "Unknown" }
            for ((key, cand) in out) {
                if (cand.subtitles.none {
                        it.first == url
                    }
                ) {
                    out[key] = cand.copy(
                        subtitles = cand.subtitles +
                            (url to lang)
                    )
                }
            }
        }
    }
    // Page-level subtitle tracks: attach only to
    // direct candidates and only when no server
    // stated its own tracks (per-server isolation).
    if (subtitles.isNotEmpty() &&
        out.values.none { it.subtitles.isNotEmpty() }
    ) {
        for ((key, cand) in out) {
            if (cand.kind != "embed") {
                out[key] = cand.copy(
                    subtitles = subtitles
                )
            }
        }
    }
    // Master/highest recognition first.
    return out.values.sortedByDescending {
        learnedStreamScore(it.url)
    }
}

/** Page classification for the learner + Unlock
 *  honesty: challenge only on evidence, 429 handled
 *  by status before this is ever called. Pure. */
/** Server class from evidence only (P3):
 *  embed iframe = Embed; direct stream on the
 *  site's own host = Built-in; anything else
 *  Unknown — never guessed from a host name.
 *  Quality/subtitles come from the active
 *  server's own manifest/candidate only. Pure. */
fun learnedServerClass(
    url: String,
    domain: String,
    kind: String
): String {
    if (kind == "embed") return "Embed"
    val host = runCatching {
        java.net.URI(url).host.orEmpty()
            .lowercase()
    }.getOrDefault("")
    return if (host == domain ||
        host.endsWith("." + domain)
    ) {
        "Built-in"
    } else {
        "Unknown"
    }
}

/** Named archetype road (1.22.65 P1): every
 *  shape gets a named road or named block.
 *  Pure; evidence strings only. */
fun learnedArchetype(
    pageKind: String,
    homeHtml: String,
    apiTemplates: List<String>,
    postRoads: List<String>,
    postShapes: List<String>
): String {
    val lower = homeHtml.lowercase()
    val roads = (apiTemplates + postRoads)
        .joinToString(" ").lowercase()
    return when {
        pageKind == "CHALLENGE" -> "CHALLENGE"
        pageKind == "LOGIN" -> "LOGIN"
        "wp-content" in lower ||
            "wp-json" in lower ||
            "wp-json" in roads -> "WORDPRESS"
        "__next_data__" in lower ||
            "__nuxt__" in lower ||
            "window.__initial_state__" in lower ->
            "INLINE_JSON"
        "graphql" in roads -> "GRAPHQL"
        postShapes.isNotEmpty() -> "POST_GUARDED"
        postRoads.isNotEmpty() -> "POST_TERMINAL"
        pageKind == "SPA_SHELL" &&
            apiTemplates.isNotEmpty() -> "SPA_JSON"
        pageKind == "SPA_SHELL" -> "SPA_SHELL"
        apiTemplates.isNotEmpty() -> "API_HARVEST"
        else -> "SSR_HTML"
    }
}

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
            @Suppress("UNNECESSARY_SAFE_CALL")
            if (parsed != null &&
                !parsed.domain.isNullOrBlank()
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
                    legs = parsed.legs?.filterValues { it != null } ?: emptyMap(),
                    verdict = parsed.verdict ?: "",
                    stageLines = parsed.stageLines?.filterNotNull()
                        ?: emptyList(),
                    apiTemplates = parsed.apiTemplates?.filterNotNull()
                        ?: emptyList(),
                    embedHosts = parsed.embedHosts?.filterNotNull()
                        ?: emptyList(),
                    captureNote = parsed.captureNote
                        ?: "",
                    serverNames = parsed.serverNames?.filterNotNull()
                        ?: emptyList(),
                    portalMode = parsed.portalMode
                        ?: "",
                    fieldMap = parsed.fieldMap?.filterValues { it != null }
                        ?: emptyMap(),
                    serverPreference =
                        parsed.serverPreference ?: "",
                    subDubPreference =
                        parsed.subDubPreference ?: "",
                    uaProfile = parsed.uaProfile ?: "",
                    apiTemplatePhases =
                        parsed.apiTemplatePhases
                            ?.filterValues { it != null }
                            ?: emptyMap(),
                    serverHosts = parsed.serverHosts
                        ?.filterValues { it != null }
                        ?: emptyMap(),
                    postRoads = parsed.postRoads
                        ?.filterNotNull() ?: emptyList(),
                    seedPageUrl = parsed.seedPageUrl
                        ?: "",
                    seedServer = parsed.seedServer
                        ?: "",
                    seedSubDub = parsed.seedSubDub
                        ?: "",
                    attemptShapes =
                        parsed.attemptShapes ?: "",
                    attemptLegsChanged =
                        parsed.attemptLegsChanged
                            ?: "",
                    nextRoad = parsed.nextRoad ?: "",
                    // Newer fields (pre-1.22.62/65
                    // profiles): repair, never null
                    // into tiers/post replay/seed.
                    legTiers = parsed.legTiers
                        ?.filterValues { it != null }
                        ?: emptyMap(),
                    postShapes = parsed.postShapes
                        ?.filterNotNull() ?: emptyList(),
                    seedTitle = parsed.seedTitle ?: "",
                    seedPoster = parsed.seedPoster ?: "",
                    seedEpisode =
                        parsed.seedEpisode ?: "",
                    seedMediaHosts =
                        parsed.seedMediaHosts
                            ?.filterNotNull()
                            ?: emptyList(),
                    seedSubtitleHosts =
                        parsed.seedSubtitleHosts
                            ?.filterNotNull()
                            ?: emptyList()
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
                    @Suppress("UNNECESSARY_SAFE_CALL")
                    val domain = parsed.domain ?: ""
                    if (domain.isBlank()) {
                        null
                    } else {
                        // Never return unrepaired:
                        // load() repairs Gson nulls.
                        load(context, domain)
                    }
                }
        }.filter {
            @Suppress("UNNECESSARY_SAFE_CALL")
            !it.domain.isNullOrBlank()
        }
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
