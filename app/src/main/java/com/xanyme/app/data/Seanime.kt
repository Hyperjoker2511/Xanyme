package com.xanyme.app.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest

/**
 * Seanime marketplace adapter (Patch 3) — pure layer.
 *
 * Clean-room from the public extension contract only
 * (manifest shape + onlinestream Provider methods as
 * documented in FUTURE-SEANIME-MARKETPLACE.md); no
 * Seanime code is copied (Seanime core is GPL-3.0,
 * Xanyme is MIT). Provider payloads are user-installed
 * code fetched at runtime from their authors' own
 * URLs, exactly like repo APKs — never bundled.
 *
 * The Bas1874 marketplace index is fetched LIVE from
 * its raw URL on every catalogue refresh and is never
 * bundled, cached to disk as a copy, or re-hosted
 * (the marketplace's own terms forbid re-hosting).
 * Phase 1 is onlinestream-provider only; manga /
 * torrent / plugin / custom-source entries are not
 * listed. Every language lists as the author intended
 * (owner ruling: no language-preference filter);
 * NSFW entries are hidden by denylist (the index has
 * no nsfw field).
 */

/** Live marketplace index (Bas1874). Fetched, never
 *  bundled or re-hosted. */
const val REPO_SEANIME =
    "https://raw.githubusercontent.com/Bas1874/" +
        "Seanime-Marketplace/refs/heads/main/" +
        "Marketplace/Main.json"

/** Package-shaped identity for a Seanime source, so
 *  every existing road (identity key, uninstall by
 *  package, update detection, grouping) works the
 *  same as for a repo extension. */
fun seanimePkg(providerId: String): String =
    "seanime." + providerId.trim().lowercase()
        .filter { it.isLetterOrDigit() || it == '-' || it == '_' }

fun isSeanimePkg(pkg: String?): Boolean =
    pkg != null && pkg.startsWith("seanime.") &&
        pkg.length > "seanime.".length

fun seanimeProviderIdOfPkg(pkg: String): String =
    pkg.removePrefix("seanime.")

/** Stable numeric source id (the registry/DB roads
 *  key on Long ids). MD5 of the provider identity,
 *  sign bit cleared — same shape AnimeHttpSource
 *  generates, different namespace so a Seanime source
 *  never collides with a same-named repo source. */
fun seanimeSourceId(providerId: String): Long {
    val key = "seanime/" + providerId.trim().lowercase()
    val md5 = MessageDigest.getInstance("MD5")
        .digest(key.toByteArray(Charsets.UTF_8))
    var id = 0L
    for (i in 0 until 8) {
        id = (id shl 8) or (md5[i].toLong() and 0xFF)
    }
    return id and Long.MAX_VALUE
}

/** Dotted version -> comparable code for the existing
 *  update road ("1.0.3" -> 10003). Non-numeric or
 *  missing segments count as 0. */
fun seanimeVersionCode(version: String): Int {
    val parts = version.trim().split('.', '-', '_')
        .map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
    val major = parts.getOrElse(0) { 0 }.coerceIn(0, 999)
    val minor = parts.getOrElse(1) { 0 }.coerceIn(0, 99)
    val patch = parts.getOrElse(2) { 0 }.coerceIn(0, 99)
    return major * 10_000 + minor * 100 + patch
}

/** One marketplace entry, the fields Xanyme uses. */
data class SeanimeEntry(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val language: String, // typescript | javascript
    val lang: String, // ISO / multi, as authored
    val manifestUri: String,
    val payloadUri: String,
    val website: String,
    val working: Boolean,
    val broken: Boolean,
    val deprecated: Boolean
) {
    val isTypeScript: Boolean
        get() = language.equals("typescript", true)

    /** Plain catalogue note: payload kind always named
     *  before the install tap (TypeScript providers
     *  run through the type stripper and are checked
     *  before anything installs — never a silent
     *  surprise), plus the marketplace's own
     *  broken/deprecated tags. */
    val note: String
        get() = buildString {
            append(
                if (isTypeScript) {
                    "TypeScript · checked at install"
                } else {
                    "JavaScript"
                }
            )
            if (broken) append(" · reported broken")
            if (deprecated) append(" · deprecated")
        }

    fun toSourceInfo(): SourceInfo = SourceInfo(
        id = seanimeSourceId(id).toString(),
        name = name,
        language = lang.ifBlank { "multi" },
        version = version,
        repoUrl = REPO_SEANIME,
        implemented = true,
        pkg = seanimePkg(id),
        // apkUrl carries the manifest URL: it is the
        // install road's download address for this
        // repo kind (manifest + payload, no APK).
        apkUrl = manifestUri,
        versionCode = seanimeVersionCode(version),
        note = note
    )
}

// NSFW denylist (owner ruling: hidden always). The
// index carries no nsfw field, so identity words in
// id/name decide, with strong words in the
// description as a second net. Deliberately narrow
// on description ("adult" alone would hide normal
// sources that mention adult swim etc.).
private val SEANIME_NSFW_ID_WORDS = listOf(
    "hentai", "hanime", "nsfw", "porn", "eporner",
    "cornhub", "oppai", "rule34", "nhentai", "xxx",
    "jav", "ecchi-haven", "adult-anime",
    "adult-hentai", "adultvideo"
)
private val SEANIME_NSFW_DESC_WORDS = listOf(
    "hentai", "porn", "nsfw", "xxx videos",
    "adult videos", "erotic anime"
)

fun seanimeIsNsfw(
    id: String,
    name: String,
    description: String
): Boolean {
    val identity = (id + " " + name).lowercase()
    if (SEANIME_NSFW_ID_WORDS.any { it in identity }) {
        return true
    }
    val desc = description.lowercase()
    return SEANIME_NSFW_DESC_WORDS.any { it in desc }
}

private fun JsonObject.str(key: String): String =
    runCatching {
        get(key)?.takeIf { it.isJsonPrimitive }
            ?.asString.orEmpty()
    }.getOrDefault("")

private fun JsonObject.bool(key: String): Boolean =
    runCatching {
        get(key)?.takeIf { it.isJsonPrimitive }
            ?.asBoolean ?: false
    }.getOrDefault(false)

/**
 * Parse the live marketplace index body into the
 * installable onlinestream entries. Null when the
 * body is not a JSON array at all (repo didn't
 * answer in shape); an answered index with no usable
 * entries is an empty list. Pure, contract-tested.
 * ALL languages pass; only type, NSFW denylist and
 * unusable identity/URLs filter.
 */
fun parseSeanimeMarketplace(body: String): List<SeanimeEntry>? {
    val arr = runCatching {
        JsonParser.parseString(body).asJsonArray
    }.getOrNull() ?: return null
    val out = mutableListOf<SeanimeEntry>()
    val seen = mutableSetOf<String>()
    for (el in arr) {
        val obj = runCatching { el.asJsonObject }
            .getOrNull() ?: continue
        if (!obj.str("type")
                .equals("onlinestream-provider", true)
        ) {
            continue
        }
        val id = obj.str("id").trim()
        val name = obj.str("name").trim()
        val manifestUri = obj.str("manifestURI").trim()
        if (id.isBlank() || name.isBlank()) continue
        // Manifest is executable-code metadata: HTTPS
        // only, same rule as repo indexes.
        if (!manifestUri.startsWith("https://", true)) {
            continue
        }
        if (!seen.add(id.lowercase())) continue
        val description = obj.str("description")
        if (seanimeIsNsfw(id, name, description)) continue
        out += SeanimeEntry(
            id = id,
            name = name,
            version = obj.str("version").trim()
                .ifBlank { "1.0.0" },
            author = obj.str("author").trim(),
            description = description.trim(),
            language = obj.str("language").trim()
                .ifBlank { "javascript" },
            lang = obj.str("lang").trim()
                .ifBlank { "multi" },
            manifestUri = manifestUri,
            payloadUri = obj.str("payloadURI").trim(),
            website = obj.str("website").trim(),
            working = obj.bool("workingTag"),
            broken = obj.bool("brokenTag"),
            deprecated = obj.bool("deprecatedTag")
        )
    }
    return out.sortedBy { it.name.lowercase() }
}

/** One userConfig field from a manifest. */
data class SeanimeUserConfigField(
    val type: String, // text | switch | select
    val name: String,
    val label: String,
    val defaultValue: String,
    val options: List<Pair<String, String>> // value to label
)

/** A provider manifest (the author's own JSON). */
data class SeanimeManifest(
    val id: String,
    val name: String,
    val version: String,
    val language: String,
    val lang: String,
    val manifestUri: String,
    val payloadUri: String,
    val payload: String, // inline code, may be blank
    val website: String,
    val userConfig: List<SeanimeUserConfigField>
) {
    val isTypeScript: Boolean
        get() = language.equals("typescript", true) ||
            payloadUri.endsWith(".ts", true)
}

/** Parse a manifest body. Null when it is not a
 *  usable onlinestream manifest. Pure. */
fun parseSeanimeManifest(
    body: String,
    fallbackManifestUri: String
): SeanimeManifest? {
    val obj = runCatching {
        JsonParser.parseString(body).asJsonObject
    }.getOrNull() ?: return null
    val type = obj.str("type")
    if (type.isNotBlank() &&
        !type.equals("onlinestream-provider", true)
    ) {
        return null
    }
    val id = obj.str("id").trim()
    val name = obj.str("name").trim()
    if (id.isBlank() || name.isBlank()) return null
    val payload = obj.str("payload")
    val payloadUri = obj.str("payloadURI").trim()
    if (payload.isBlank() &&
        !payloadUri.startsWith("https://", true)
    ) {
        return null
    }
    val fields = mutableListOf<SeanimeUserConfigField>()
    val config = runCatching {
        obj.getAsJsonArray("userConfig")
    }.getOrNull()
    if (config != null) {
        for (el in config) {
            val f = runCatching { el.asJsonObject }
                .getOrNull() ?: continue
            val fieldName = f.str("name").trim()
            if (fieldName.isBlank()) continue
            val options = mutableListOf<Pair<String, String>>()
            val opts = runCatching {
                f.getAsJsonArray("options")
            }.getOrNull()
            if (opts != null) {
                for (o in opts) {
                    val oo = runCatching { o.asJsonObject }
                        .getOrNull() ?: continue
                    val value = oo.str("value")
                    if (value.isBlank()) continue
                    options += value to oo.str("label")
                        .ifBlank { value }
                }
            }
            fields += SeanimeUserConfigField(
                type = f.str("type").trim()
                    .ifBlank { "text" }.lowercase(),
                name = fieldName,
                label = f.str("label").trim()
                    .ifBlank { fieldName },
                defaultValue = f.str("default"),
                options = options
            )
        }
    }
    return SeanimeManifest(
        id = id,
        name = name,
        version = obj.str("version").trim()
            .ifBlank { "1.0.0" },
        language = obj.str("language").trim()
            .ifBlank { "javascript" },
        lang = obj.str("lang").trim().ifBlank { "multi" },
        manifestUri = obj.str("manifestURI").trim()
            .ifBlank { fallbackManifestUri },
        payloadUri = payloadUri,
        payload = payload,
        website = obj.str("website").trim(),
        userConfig = fields
    )
}

/** ChromeDP needs a desktop headless Chrome; on
 *  Android it can never work. Detected at install so
 *  the viewer is told plainly instead of installing
 *  a source that only fails. Pure. */
fun seanimeUsesChromeDp(payload: String): Boolean =
    Regex("""\bChromeDP\b""").containsMatchIn(payload)

/** Payload size cap: a provider script is tens of KB;
 *  anything near this is not a provider. */
const val SEANIME_MAX_PAYLOAD_BYTES = 2 * 1024 * 1024

/** Private / loopback / link-local host test for the
 *  sandbox fetch road: provider code must never reach
 *  the viewer's LAN, the TV box itself, or cloud
 *  metadata addresses. Hostname literals only here;
 *  the runtime also checks resolved addresses.
 *  Pure, contract-tested. */
fun seanimeHostIsPrivate(hostRaw: String): Boolean {
    val host = hostRaw.trim().lowercase()
        .removePrefix("[").removeSuffix("]")
        .trimEnd('.')
    if (host.isBlank()) return true
    if (host == "localhost" ||
        host.endsWith(".localhost") ||
        host.endsWith(".local") ||
        host.endsWith(".internal") ||
        host.endsWith(".home") ||
        host.endsWith(".lan")
    ) {
        return true
    }
    // IPv6 literals: loopback, link-local, unique-local.
    // IPv4-mapped (::ffff:127.0.0.1) judges as its IPv4.
    if (host.contains(':')) {
        val mapped = host.removePrefix("::ffff:")
        if (mapped != host && mapped.contains('.')) {
            return seanimeHostIsPrivate(mapped)
        }
        return host == "::1" || host == "::" ||
            host.startsWith("fe8") ||
            host.startsWith("fe9") ||
            host.startsWith("fea") ||
            host.startsWith("feb") ||
            host.startsWith("fc") ||
            host.startsWith("fd")
    }
    val parts = host.split('.')
    if (parts.size == 4 &&
        parts.all { p ->
            p.isNotEmpty() && p.all { it.isDigit() }
        }
    ) {
        val nums = parts.map { it.toIntOrNull() ?: -1 }
        if (nums.any { it !in 0..255 }) return true
        val a = nums[0]
        val b = nums[1]
        return a == 0 || a == 10 || a == 127 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 169 && b == 254) ||
            (a == 100 && b in 64..127) ||
            a >= 224
    }
    // A bare name with no dot is a LAN name, not a
    // public site.
    if (!host.contains('.')) return true
    return false
}

/** Plain Sub/Dub words for a provider's subOrDub, for
 *  server grouping. "both" stays both — never guessed
 *  into one side. Pure. */
fun seanimeSubOrDubWords(subOrDub: String): String =
    when (subOrDub.trim().lowercase()) {
        "sub" -> "Sub"
        "dub" -> "Dub"
        "both" -> "Sub/Dub"
        else -> ""
    }

/** Server row name the player groups by: the plain
 *  Sub/Dub side first, then the provider's server
 *  name — the same shape repo sources' hoster names
 *  carry, so Quality grouping needs no special case. */
fun seanimeServerName(
    subOrDub: String,
    server: String
): String {
    val side = seanimeSubOrDubWords(subOrDub)
    val clean = server.trim().ifBlank { "Server" }
    return if (side.isBlank()) clean else "$side · $clean"
}

/** Marker in a deterministic install refusal: the
 *  payload itself cannot run, so an immediate Retry
 *  would only repeat the same answer. The install
 *  row reads this to offer no meaningless Retry. */
const val SEANIME_CANNOT_RUN_YET = "cannot run yet"

/** Video row title: side + quality/label as the
 *  provider stated them, plain.
 *
 *  Subtitle truth rides in the side words, because
 *  the player's Quality/Subtitles labels read them:
 *  a Sub stream WITH subtitle tracks is Soft sub; a
 *  Sub stream with NO tracks can only be watched
 *  with the subtitles in the picture, so it says
 *  Hard sub — never "Subtitles: none" for a stream
 *  whose subtitles are built in. A Dub with no
 *  tracks stays Dub (the player then says subtitles
 *  are not stated, or none only when it actually
 *  knows). An unstated side with no tracks says
 *  nothing about subtitles at all. Explicit hard/
 *  soft/dub words in the provider's own label are
 *  never contradicted or doubled. */
fun seanimeVideoTitle(
    subOrDub: String,
    quality: String,
    label: String,
    hasSubtitleTracks: Boolean? = null
): String {
    val q = quality.trim()
    val l = label.trim()
    val main = when {
        q.isNotBlank() && l.isNotBlank() &&
            !l.equals(q, true) -> "$q · $l"
        q.isNotBlank() -> q
        l.isNotBlank() -> l
        else -> "Default"
    }
    val side = when (subOrDub.trim().lowercase()) {
        "sub" -> when (hasSubtitleTracks) {
            true -> "Soft sub"
            false -> "Hard sub"
            null -> "Sub"
        }
        "dub" -> "Dub"
        "both" -> when (hasSubtitleTracks) {
            false -> "Hard sub/Dub"
            else -> "Sub/Dub"
        }
        else -> if (hasSubtitleTracks == true) {
            "Soft sub"
        } else {
            ""
        }
    }
    val mainLower = main.lowercase()
    val mainSaysHard = Regex(
        """\b(h-?sub|hard\s?-?sub(bed)?|hardsubbed|burn(ed|t)[- ]?in)\b"""
    ).containsMatchIn(mainLower)
    val mainSaysSoft = Regex(
        """\b(soft|multi)\s?-?sub(bed|s)?\b"""
    ).containsMatchIn(mainLower)
    val mainSaysDub = Regex("""\bdub(bed|bing)?\b""")
        .containsMatchIn(mainLower)
    val cleanSide = when {
        side.isBlank() -> ""
        // The provider's own label already states
        // the subtitle kind; only a Dub side it
        // didn't mention still adds information.
        mainSaysHard || mainSaysSoft ->
            if (side.contains("Dub") && !mainSaysDub) {
                "Dub"
            } else {
                ""
            }
        mainSaysDub && side == "Dub" -> ""
        mainSaysDub && side == "Hard sub/Dub" ->
            "Hard sub"
        mainSaysDub && side == "Sub/Dub" -> "Sub"
        else -> side
    }
    return if (cleanSide.isBlank()) {
        main
    } else {
        "$cleanSide · $main"
    }
}

/** A bracketed side tag a provider appends to a
 *  title ("Foo (Dub)", "Foo [Hard Sub]"): it states
 *  the audio side, never a different show, so poster
 *  matching and the AniList search word both strip
 *  it — identically on the result title and on every
 *  candidate name. Only the bracketed tag goes; a
 *  title that merely contains the word keeps it. */
private val SEANIME_SIDE_TAG = Regex(
    """(?i)[\(\[]\s*(?:hard\s*-?\s*sub(?:bed)?|soft\s*-?\s*sub(?:bed|s)?|multi\s*-?\s*sub(?:bed|s)?|sub(?:bed|s)?|dub(?:bed|bing)?|sub\s*/\s*dub|dub\s*/\s*sub)\s*[\)\]]"""
)

/** The title as AniList should be asked for it:
 *  side tags stripped, spacing tidied, the show's
 *  own words untouched. Pure. */
fun seanimePosterSearchTitle(title: String): String =
    title.replace(SEANIME_SIDE_TAG, " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .trim('-', '·', ':', ' ')
        .ifBlank { title.trim() }

/** Normalised title for poster matching: case,
 *  punctuation, spacing and bracketed (Sub)/(Dub)
 *  side tags never decide; native-script titles
 *  keep their letters. The SAME normalisation
 *  runs on the result title and on every candidate
 *  name, so the comparison is always like with
 *  like. Pure. */
fun seanimeTitleNorm(title: String): String =
    seanimePosterSearchTitle(title).lowercase()
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()
        .replace(Regex("""\s+"""), " ")

private val SEANIME_ROMAN = mapOf(
    "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5,
    "vi" to 6, "vii" to 7, "viii" to 8
)

/** Canonical title for poster matching (Patch 3):
 *  the SAME season/part/format facts written the
 *  provider way and the AniList way compare equal
 *  — "Foo Season 2" = "Foo 2nd Season" = "Foo II"
 *  = "Foo 2", "Foo Part 2" = "Foo Cour 2",
 *  "Foo (2024)" = "Foo", "Tom & Jerry" = "Tom and
 *  Jerry", leading "The" and trailing "TV" never
 *  decide, OVA/ONA/Special/Movie stay DISTINCT
 *  facts (an OVA card never takes the TV poster
 *  through this road). Applied identically to the
 *  result title and every candidate name. Pure. */
fun seanimeTitleCanon(title: String): String {
    val words = seanimePosterSearchTitle(title)
        .lowercase()
        .replace("&", " and ")
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()
        .split(Regex("""\s+"""))
        .filter { it.isNotBlank() }
        .toMutableList()
    if (words.size > 1 && words.first() == "the") {
        words.removeAt(0)
    }
    // Trailing year / TV tag never decide.
    if (words.size > 1 &&
        words.last().matches(Regex("""(19|20)\d\d"""))
    ) {
        words.removeAt(words.lastIndex)
    }
    if (words.size > 1 && words.last() == "tv") {
        words.removeAt(words.lastIndex)
    }
    // Format words normalised, never dropped:
    // "the movie"/"film" -> movie, plurals singular.
    if (words.size > 2 &&
        words[words.lastIndex - 1] == "the" &&
        words.last() == "movie"
    ) {
        words.removeAt(words.lastIndex - 1)
    }
    if (words.size > 1) {
        when (words.lastOrNull()) {
            "film" -> words[words.lastIndex] = "movie"
            "specials" ->
                words[words.lastIndex] = "special"
            "ovas" -> words[words.lastIndex] = "ova"
            "onas" -> words[words.lastIndex] = "ona"
        }
    }
    fun numberOf(word: String): Int? =
        word.toIntOrNull()
            ?: Regex("""(\d+)(?:st|nd|rd|th)""")
                .matchEntire(word)
                ?.groupValues?.get(1)?.toIntOrNull()
            ?: SEANIME_ROMAN[word]
    val out = mutableListOf<String>()
    var i = 0
    while (i < words.size) {
        val word = words[i]
        val next = words.getOrNull(i + 1)
        when {
            // "season 2" / "season ii"
            word == "season" && next != null &&
                numberOf(next) != null -> {
                out += "season${numberOf(next)}"
                i += 2
            }
            // "2nd season"
            next == "season" &&
                numberOf(word) != null -> {
                out += "season${numberOf(word)}"
                i += 2
            }
            // "part 2" / "cour 2"
            (word == "part" || word == "cour") &&
                next != null &&
                numberOf(next) != null -> {
                out += "part${numberOf(next)}"
                i += 2
            }
            else -> {
                out += word
                i++
            }
        }
    }
    // Trailing roman / bare digit = that season
    // ("Overlord IV", "Foo 2"), only when a real
    // title stands before it and no season/part
    // fact is already stated.
    if (out.size > 1 &&
        out.none {
            it.startsWith("season") ||
                it.startsWith("part")
        }
    ) {
        val last = out.last()
        val season = SEANIME_ROMAN[last]
            ?: last.toIntOrNull()
                ?.takeIf { it in 2..9 }
        if (season != null) {
            out[out.lastIndex] = "season$season"
        }
    }
    return out.joinToString(" ")
}

/**
 * Poster for one search result from AniList
 * candidates (each: its name set to its cover URL).
 * Exact normalised name match first; then the
 * canonical season/part/format form (Patch 3),
 * accepted ONLY when exactly one distinct cover
 * matches it — two different shows collapsing to
 * one canonical form is ambiguity, and ambiguity
 * stays blank. Never loose containment, in either
 * direction: "One Piece" art on a "One Piece
 * Film: Red" card (or the reverse) is a wrong
 * poster, and a wrong poster is worse than a
 * blank one. Pure.
 */
fun seanimePosterMatch(
    resultTitle: String,
    candidates: List<Pair<List<String>, String>>
): String? {
    val norm = seanimeTitleNorm(resultTitle)
    if (norm.isBlank()) return null
    for ((names, cover) in candidates) {
        if (cover.isBlank()) continue
        if (names.any { seanimeTitleNorm(it) == norm }) {
            return cover
        }
    }
    val canon = seanimeTitleCanon(resultTitle)
    if (canon.isBlank() || canon == norm) return null
    val covers = candidates
        .filter { (names, cover) ->
            cover.isNotBlank() && names.any {
                seanimeTitleCanon(it) == canon
            }
        }
        .map { it.second }
        .distinct()
    return covers.singleOrNull()
}

/** Retry search word for an answered-no-match
 *  title (Patch 3): the base title with trailing
 *  season/part/format/year facts stripped, so
 *  AniList search can surface the exact entry
 *  (its synonym may be the full provider title,
 *  e.g. "Hakuouki OVA") that the full-title
 *  search ranked below the candidate window.
 *  Acceptance stays exact/canonical-unique —
 *  this only widens WHICH candidates are seen.
 *  Null when stripping changes nothing. Pure. */
fun seanimePosterRetrySearchTitle(
    title: String
): String? {
    var words = seanimePosterSearchTitle(title)
        .split(Regex("""\s+"""))
        .filter { it.isNotBlank() }
        .toMutableList()
    fun bare(word: String) = word.lowercase()
        .trim('(', ')', '[', ']', ':', '-', '·')
    var changed = true
    while (changed && words.size > 1) {
        changed = false
        val last = bare(words.last())
        val prev = words.getOrNull(
            words.lastIndex - 1
        )?.let { bare(it) }
        when {
            last in setOf(
                "ova", "ovas", "ona", "onas",
                "special", "specials", "movie",
                "film", "tv"
            ) -> {
                words.removeAt(words.lastIndex)
                changed = true
            }
            last.matches(Regex("""\(?(19|20)\d\d\)?""")) -> {
                words.removeAt(words.lastIndex)
                changed = true
            }
            prev in setOf("season", "part", "cour") &&
                (last.toIntOrNull() != null ||
                    last in SEANIME_ROMAN ||
                    last.matches(
                        Regex("""\d+(st|nd|rd|th)""")
                    )) -> {
                words.removeAt(words.lastIndex)
                words.removeAt(words.lastIndex)
                changed = true
            }
            last == "season" && prev != null &&
                prev.matches(
                    Regex("""\d+(st|nd|rd|th)""")
                ) -> {
                words.removeAt(words.lastIndex)
                words.removeAt(words.lastIndex)
                changed = true
            }
        }
    }
    val retry = words.joinToString(" ")
        .trim('-', '·', ':', ' ')
    if (retry.isBlank() ||
        seanimeTitleNorm(retry) ==
        seanimeTitleNorm(title)
    ) {
        return null
    }
    return retry
}

/** Exact-name poster match for title-batched
 *  lookup: AniList's search hits for a title (up
 *  to ten candidates, Patch 3) are accepted only
 *  when one
 *  candidate's name IS that title (normalised,
 *  side tags stripped on both sides) — the first
 *  hit alone rejected the correct season whenever
 *  AniList ranked a sibling first, and containment
 *  is never enough. Null candidates = AniList did
 *  not answer that alias (rejection/error), which
 *  is NOT "no poster" and must never be cached.
 *  Pure. */
fun seanimePosterExactMatch(
    resultTitle: String,
    candidates: List<Pair<List<String>, String>>?
): String? {
    if (candidates == null) return null
    return seanimePosterMatch(
        resultTitle, candidates.take(10)
    )
}

/** Whether a title's poster answer may be cached:
 *  only an ANSWERED alias (candidates present,
 *  possibly empty, possibly with no exact match).
 *  A rejected/errored alias is unknown — caching
 *  it would blank the card for the cache's whole
 *  life on one transient failure. Pure. */
fun seanimePosterCacheable(
    candidates: List<Pair<List<String>, String>>?
): Boolean = candidates != null

/** Aliased AniList poster query for [count] titles:
 *  one GraphQL request, one `Page(perPage: 10)`
 *  alias per title (`a0`, `a1`, …), variables
 *  `s0`, `s1`, …. Page, never a bare `Media`
 *  alias: AniList answers a no-match Media search
 *  with HTTP 404 + partial data, Retrofit throws,
 *  and ONE obscure title used to kill the whole
 *  whole chunk (every card blank). A Page with
 *  no hits is a plain empty list — an answered
 *  "no candidates", never a chunk failure — and
 *  ten hits let exact-match find the right season
 *  even when AniList ranks a sibling first. Pure. */
fun seanimePosterBatchQuery(count: Int): String {
    val n = count.coerceIn(1, 25)
    val vars = (0 until n).joinToString(", ") {
        "\$s$it: String"
    }
    val fields = (0 until n).joinToString("\n") {
        "a$it: Page(page: 1, perPage: 10) { " +
            "media(search: \$s$it, type: ANIME, " +
            "isAdult: false, sort: SEARCH_MATCH) " +
            "{ title { romaji english native } " +
            "synonyms coverImage " +
            "{ large extraLarge } } }"
    }
    return "query($vars) {\n$fields\n}"
}

/** Merge freshly found poster art into the
 *  observable poster map (normalised title to
 *  cover URL), returning a NEW map instance so
 *  collectors always see the change — background
 *  fills appear on the grid without a scroll or a
 *  recomposition miss, phone and TV alike. Blank
 *  covers never enter; the map is bounded (oldest
 *  entries drop first). Pure. */
fun seanimePosterArtMerge(
    current: Map<String, String>,
    found: Map<String, String>
): Map<String, String> {
    val additions = LinkedHashMap<String, String>()
    for ((title, cover) in found) {
        val key = seanimeTitleNorm(title)
        if (key.isNotBlank() && cover.isNotBlank()) {
            additions[key] = cover
        }
    }
    if (additions.isEmpty()) return current
    val merged = LinkedHashMap(current)
    merged.putAll(additions)
    while (merged.size > 512) {
        merged.remove(merged.keys.first())
    }
    return merged
}

/** A provider-stated poster URL, cleaned: web URLs
 *  only, protocol-relative and site-relative forms
 *  resolved against the result's own address.
 *  Null when nothing usable was stated. Pure. */
fun seanimePosterUrl(
    stated: String,
    resultUrl: String
): String? {
    val clean = stated.trim()
    if (clean.isBlank()) return null
    if (clean.startsWith("https://", true) ||
        clean.startsWith("http://", true)
    ) {
        return clean
    }
    val origin = Regex(
        """^(https?://[^/]+)""", RegexOption.IGNORE_CASE
    ).find(resultUrl.trim())?.groupValues?.get(1)
        ?: return null
    return when {
        clean.startsWith("//") ->
            origin.substringBefore("://") + ":" + clean
        clean.startsWith("/") -> origin + clean
        else -> null
    }
}

/** Resolution number from a quality/label string
 *  ("1080p", "720"), else null — never invented. */
fun seanimeResolutionOf(text: String): Int? {
    val m = Regex("""(\d{3,4})\s*p\b""", RegexOption.IGNORE_CASE)
        .find(text)
    val n = m?.groupValues?.get(1)?.toIntOrNull()
        ?: text.trim().toIntOrNull()
    return n?.takeIf { it in 144..4320 }
}

/** SHA-256 hex pin of an installed payload. */
fun seanimeSha256(text: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
