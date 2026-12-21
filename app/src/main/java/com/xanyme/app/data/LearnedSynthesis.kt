package com.xanyme.app.data

// ============================================================
// LearnedSynthesis — capture shapes -> recipe brain
// Owns: capture seed ids, template ranking + skip
// evidence, POST-road leg naming, anti-loop verdict,
// profile merge, recipe field evidence, guided steps
// Must never break: shapes/hosts/names/counts only —
// never signed URLs, secret values, headers, cookies
// or bodies; capture proposes, re-derivation through
// the app road proves; a seed alone proves no leg;
// POST bodies are never invented or replayed
// ============================================================

/** What Done hands Learn: the page the viewer just
 *  played, shape-safe (query/fragment stripped,
 *  opaque segments refused), stated server labels +
 *  selected server, media/subtitle hosts, API
 *  templates with phases, POST roads by leg.
 *  Evidence only — every leg is still re-derived
 *  through the app road before it can tick. */
data class CaptureSeed(
    val pageUrl: String = "",
    val phase: LearnedCapturePhase =
        LearnedCapturePhase.UNKNOWN,
    val showId: String = "",
    val slug: String = "",
    val episode: String = "",
    val serverLabels: List<String> = emptyList(),
    val selectedServer: String = "",
    val subDub: String = "",
    val mediaHosts: List<String> = emptyList(),
    val subtitleHosts: List<String> = emptyList(),
    val embedHosts: List<String> = emptyList(),
    val apiTemplates: List<String> = emptyList(),
    val apiTemplatePhases: Map<String, String> =
        emptyMap(),
    val postRoads: List<String> = emptyList(),
    val uaMode: String = "",
    val capturedAt: Long = 0L,
    val stale: Boolean = false,
    // Stream/subtitles actually seen playing in
    // capture (segment/media/subtitle counters,
    // DOM tracks) even when no host shape stored
    // (blob/MSE/HLS-embedded subs) — 1.22.64.
    val streamSeen: Boolean = false,
    val subtitleSeen: Boolean = false,
    // Page title stated by the site while the
    // episode played (cleaned in Learn, never
    // invented). "" when the page stated none.
    val pageTitle: String = ""
) {
    val hasPlayedPage: Boolean
        get() = pageUrl.isNotBlank() &&
            (showId.isNotBlank() || slug.isNotBlank())
    /** Capture itself watched an episode play:
     *  media host seen + servers stated + an
     *  episode-phase (or any played) page. This
     *  opens the Assisted road and portal browse
     *  (1.22.63 circular-gate fix) — it proves NO
     *  leg; stream ticks only after a real
     *  assisted play hands a stream to Media3. */
    val hasEpisodeEvidence: Boolean
        get() = (mediaHosts.isNotEmpty() ||
            streamSeen) &&
            serverLabels.isNotEmpty() &&
            (phase == LearnedCapturePhase.EPISODE ||
                selectedServer.isNotBlank())
    /** Played page with shape-safe ids reattached
     *  (query ids only; raw query never kept), so
     *  the seed entry opens the exact episode. */
    fun seedUrl(): String {
        if (pageUrl.isBlank()) return ""
        val params = mutableListOf<String>()
        if (showId.isNotBlank() &&
            "/$showId" !in pageUrl) {
            params += "id=$showId"
        }
        if (slug.isNotBlank() &&
            slug !in pageUrl) {
            params += "slug=$slug"
        }
        if (episode.isNotBlank() &&
            !pageUrl.endsWith("/$episode")) {
            params += "ep=$episode"
        }
        return if (params.isEmpty()) {
            pageUrl
        } else {
            pageUrl + "?" + params.joinToString("&")
        }
    }
    /** Detail page for the played show, when the
     *  played URL shape states it. */
    fun detailUrl(baseUrl: String): String {
        if (pageUrl.isBlank()) return ""
        val detail = learnedDetailUrl(pageUrl)
        if (detail != pageUrl) return detail
        return if (showId.isNotBlank() &&
            slug.isNotBlank()
        ) {
            baseUrl.trimEnd('/') +
                "/anime/$showId/$slug"
        } else {
            pageUrl
        }
    }
}

/** Shape-safe page URL for the seed: https, public
 *  host, path only. Query/fragment dropped whole
 *  (they can carry session values); opaque or
 *  JWT-shaped path segments refuse the URL. Pure. */
fun learnedSeedPageUrl(url: String): String {
    val uri = runCatching { java.net.URI(url) }
        .getOrNull() ?: return ""
    val host = uri.host?.lowercase() ?: return ""
    if (uri.scheme != "https" ||
        UnlockHostMarker.isPrivateOrLoopbackHost(host)
    ) {
        return ""
    }
    val path = uri.path.orEmpty()
    for (seg in path.split('/')) {
        val opaque = seg.length >= 24 &&
            seg.all {
                it.isLetterOrDigit() || it in "-_."
            }
        if (opaque) return ""
    }
    return "https://$host$path"
}

/** Show/episode identifiers from a played page URL
 *  (shape-safe values only): numeric id segment,
 *  slug segment after it, episode number from the
 *  last numeric / episode-N segment or a plain
 *  numeric ep query. Pure. */
fun learnedSeedIds(
    url: String
): Triple<String, String, String> {
    val uri = runCatching { java.net.URI(url) }
        .getOrNull() ?: return Triple("", "", "")
    val segs = uri.path.orEmpty().split('/')
        .filter { it.isNotBlank() }
    val idIndex = segs.indexOfFirst { seg ->
        seg.all { it.isDigit() } && seg.length >= 2
    }
    val showId = if (idIndex >= 0) {
        segs[idIndex]
    } else {
        ""
    }
    var slug = ""
    if (idIndex >= 0) {
        slug = segs.getOrNull(idIndex + 1)
            ?.takeIf { seg ->
                seg.any { it.isLetter() } &&
                    seg.length in 2..80 &&
                    seg.all {
                        it.isLetterOrDigit() ||
                            it in "-_"
                    }
            }.orEmpty()
    }
    if (slug.isBlank()) {
        // /watch/<slug>/<ep> and /anime/<slug>
        // shapes: first long letter segment after
        // a known door word is the slug.
        val door = segs.indexOfFirst {
            it.lowercase() in setOf(
                "watch", "anime", "series",
                "title", "show", "detail",
                "details", "episode", "play"
            )
        }
        if (door >= 0) {
            slug = segs.getOrNull(door + 1)
                ?.takeIf { seg ->
                    seg.any { it.isLetter() } &&
                        seg.length in 2..80 &&
                        seg.all {
                            it.isLetterOrDigit() ||
                                it in "-_"
                        } &&
                        seg.lowercase() !in setOf(
                            "watch", "episode", "ep"
                        )
                }.orEmpty()
        }
    }
    // Query/hash ids, shape-safe (1.22.63): SPA
    // watch URLs carry ?id= / ?anime= / #/watch/<slug>
    // — plain id/slug values only, secret keys and
    // opaque values refused, never stored raw.
    if (showId.isBlank() || slug.isBlank()) {
        val fragSegs = uri.rawFragment.orEmpty()
            .split('/', '?', '&', '=')
            .filter { it.isNotBlank() }
        val pairs = mutableListOf<Pair<String,String>>()
        for (part in uri.rawQuery.orEmpty().split('&')) {
            pairs += part.substringBefore('=').lowercase() to
                part.substringAfter('=', "")
        }
        for (i in 0 until fragSegs.size - 1) {
            pairs += fragSegs[i].lowercase() to fragSegs[i+1]
        }
        fun plainId(v: String) = v.length in 2..12 &&
            v.all { it.isDigit() }
        fun plainSlug(v: String) = v.length in 2..80 &&
            v.any { it.isLetter() } &&
            v.all { it.isLetterOrDigit() || it in "-_" } &&
            v.lowercase() !in setOf(
                "watch","episode","ep","anime","details")
        var qId = showId; var qSlug = slug
        for ((k, v) in pairs) {
            if (k in setOf("token","auth","session",
                    "key","sig","signature","code",
                    "secret","hash")) continue
            if (qId.isBlank() && k in setOf(
                    "id","animeid","anime_id","showid",
                    "show_id","mediaid","media_id") &&
                plainId(v)) qId = v
            if (qSlug.isBlank() && k in setOf(
                    "slug","anime","show","title") &&
                plainSlug(v)) qSlug = v
        }
        // Hash route: #/watch/<slug>/<ep> shape.
        if (qSlug.isBlank()) {
            val door = fragSegs.indexOfFirst {
                it.lowercase() in setOf(
                    "watch","anime","series","title",
                    "show","detail","details","play")
            }
            if (door >= 0) {
                fragSegs.getOrNull(door + 1)
                    ?.takeIf { plainSlug(it) }
                    ?.let { qSlug = it }
            }
        }
        return Triple(qId, qSlug,
            learnedSeedEpisodeOnly(uri, segs, qId))
    }
    var episode = ""
    for (seg in segs.asReversed()) {
        val plain = seg.takeIf {
            it.all { c -> c.isDigit() } &&
                it != showId
        }
        val named = Regex(
            """^(?:episode|ep)[-_]?(\d+(?:\.\d+)?)$""",
            RegexOption.IGNORE_CASE
        ).find(seg)?.groupValues?.getOrNull(1)
        episode = plain ?: named.orEmpty()
        if (episode.isNotBlank()) break
    }
    if (episode.isBlank()) {
        val query = uri.rawQuery.orEmpty()
        for (part in query.split('&')) {
            val key = part.substringBefore('=')
                .lowercase()
            val value = part.substringAfter('=', "")
            if (key in setOf("ep", "episode") &&
                value.isNotBlank() &&
                value.all {
                    it.isDigit() || it == '.'
                }
            ) {
                episode = value
                break
            }
        }
    }
    return Triple(showId, slug, episode)
}

/** Episode number only, for query/hash seed ids. */
private fun learnedSeedEpisodeOnly(
    uri: java.net.URI,
    segs: List<String>,
    showId: String
): String {
    for (seg in segs.asReversed()) {
        val named = Regex(
            """^(?:episode|ep)[-_]?(\d+(?:\.\d+)?)$""",
            RegexOption.IGNORE_CASE
        ).find(seg)?.groupValues?.getOrNull(1)
        if (!named.isNullOrBlank()) return named
        if (seg.all { it.isDigit() } && seg != showId &&
            seg.length <= 4) return seg
    }
    for (part in uri.rawQuery.orEmpty().split('&')) {
        val k = part.substringBefore('=').lowercase()
        val v = part.substringAfter('=', "")
        if (k in setOf("ep","episode") &&
            v.isNotBlank() &&
            v.all { it.isDigit() || it == '.' }) return v
    }
    return ""
}

/** One template plus its lineage evidence, for
 *  ranking. Hosts only, never URLs with values. */
data class TemplateEvidence(
    val template: String,
    val phase: LearnedCapturePhase =
        LearnedCapturePhase.UNKNOWN,
    val host: String = "",
    val pageHost: String = "",
    val refererHost: String = "",
    val embedParentHost: String = "",
    val serverName: String = "",
    val at: Long = 0L
)

/** Ranked templates + plain skip evidence lines.
 *  Every skipped template names why (wrong phase,
 *  unfillable placeholder, host not stated, signed,
 *  POST-only) so a synthesis failure is diagnosable
 *  from Copy report alone. Pure. */
data class RankedTemplates(
    val usable: List<String>,
    val skipLines: List<String>
)

fun rankLearnedTemplates(
    evidence: List<TemplateEvidence>,
    leg: String,
    wantedPhases: Set<LearnedCapturePhase>,
    fillable: Set<String>,
    domain: String,
    statedHosts: Set<String>,
    selectedServer: String = ""
): RankedTemplates {
    val skip = mutableListOf<String>()
    val scored = mutableListOf<Pair<Int, String>>()
    val seen = mutableSetOf<String>()
    for (item in evidence) {
        val template = item.template
        if (!seen.add(template)) continue
        val host = item.host.ifBlank {
            runCatching {
                java.net.URI(template).host
                    .orEmpty().lowercase()
            }.getOrDefault("")
        }
        fun skipped(reason: String) {
            skip += "Template skipped ($leg): host " +
                host.ifBlank { "unknown" } +
                " phase=" + item.phase.name +
                " — " + reason
        }
        if (template.startsWith("POST ")) {
            skipped(
                "POST-only road, learner cannot " +
                    "read it"
            )
            continue
        }
        if (learnedUrlLooksSigned(template)) {
            skipped("signed shape, never stored or replayed")
            continue
        }
        if (item.phase != LearnedCapturePhase.UNKNOWN &&
            item.phase !in wantedPhases
        ) {
            skipped("wrong phase for this leg")
            continue
        }
        val placeholders = Regex("""\{(\w+)\}""")
            .findAll(template)
            .map { it.groupValues[1] }.toSet()
        val unfillable = placeholders - fillable
        if (unfillable.isNotEmpty()) {
            skipped(
                "unfillable placeholder " +
                    unfillable.sorted()
                        .joinToString(", ") { "{$it}" }
            )
            continue
        }
        val hostStated = host == domain ||
            host.endsWith(".$domain") ||
            domain.endsWith(".$host") ||
            host in statedHosts
        if (host.isBlank() || !hostStated) {
            skipped("host not stated by the site")
            continue
        }
        var score = 0
        // Exact phase match beats unknown phase.
        if (item.phase in wantedPhases) score += 40
        // Lineage: the request was seen from the
        // site's own page / referer / embed parent.
        if (item.pageHost == domain ||
            item.pageHost.endsWith(".$domain")
        ) {
            score += 20
        }
        if (item.refererHost.isNotBlank() &&
            (item.refererHost == domain ||
                item.refererHost.endsWith(".$domain"))
        ) {
            score += 10
        }
        if (item.embedParentHost.isNotBlank()) {
            score += 5
        }
        // Bound to the server the viewer selected.
        if (selectedServer.isNotBlank() &&
            item.serverName.equals(
                selectedServer, true
            )
        ) {
            score += 15
        }
        // Structural kind words in the path.
        val path = template.lowercase()
        val kindWords = when (leg) {
            "catalog" -> listOf(
                "catalog", "browse", "trending",
                "popular", "latest", "home"
            )
            "search" -> listOf("search")
            "details" -> listOf(
                "details", "detail", "info",
                "anime"
            )
            "episodes" -> listOf(
                "episode", "episodes"
            )
            else -> listOf(
                "server", "source", "embed",
                "stream", "watch", "episode"
            )
        }
        if (kindWords.any { it in path }) score += 10
        // Fewer placeholders = more directly
        // re-derivable for this leg.
        score += (4 - placeholders.size)
            .coerceAtLeast(0) * 2
        scored += score to template
    }
    val usable = scored
        .sortedByDescending { it.first }
        .map { it.second }
        .distinct()
        .take(6)
    return RankedTemplates(usable, skip)
}

/** Which leg a POST road belongs to, from its
 *  capture phase + path words. The body is never
 *  read, invented or replayed — naming the leg is
 *  what stops the Unlock/Repair loop. Pure. */
fun learnedPostLeg(
    phase: LearnedCapturePhase,
    template: String
): String {
    val path = template.lowercase()
        .substringAfter("://")
        .substringAfter('/', "")
    return when {
        "search" in path -> "search"
        listOf(
            "server", "source", "embed",
            "stream", "resolve", "hoster"
        ).any { it in path } -> "resolve"
        "episode" in path -> "episodes"
        listOf(
            "catalog", "browse", "trending",
            "popular", "latest", "graphql",
            "home", "schedule"
        ).any { it in path } -> "catalog"
        listOf(
            "detail", "info", "anime", "title"
        ).any { it in path } -> "details"
        else -> when (phase) {
            LearnedCapturePhase.HOME -> "catalog"
            LearnedCapturePhase.SEARCH -> "search"
            LearnedCapturePhase.DETAILS -> "details"
            LearnedCapturePhase.EPISODE -> "resolve"
            LearnedCapturePhase.UNKNOWN -> "unknown"
        }
    }
}

/** Plain POST-per-leg lines. Never "Unlock earns
 *  it" — after Unlock ran, a POST-only leg is a
 *  named terminal or a portal road. Pure. */
fun learnedPostLegLines(
    postRoads: List<String>
): List<String> {
    // postRoads entries: "<leg> <host>/<path words>"
    val legs = postRoads.map {
        it.substringBefore(' ')
    }.distinct()
    return legs.map { leg ->
        when (leg) {
            "catalog" ->
                "Catalogue comes from AniList " +
                    "for this site"
            "search" ->
                "Search is not ready for this site"
            "details" ->
                "Details are not ready for this site"
            "episodes" ->
                "Episodes are not ready for this site"
            "resolve" ->
                "Servers play with help for this site"
            else ->
                "Some parts are not ready for this site"
        }
    }
}

/** Guided capture step from phases seen so far:
 *  home -> search -> details -> episode, one plain
 *  line, no clutter. Pure. */
fun learnedGuidedStep(
    phasesSeen: Set<LearnedCapturePhase>,
    current: LearnedCapturePhase
): String = when {
    LearnedCapturePhase.EPISODE in phasesSeen ||
        current == LearnedCapturePhase.EPISODE ->
        "Play the episode, switch server " +
            "once if you can, then Done"
    LearnedCapturePhase.DETAILS in phasesSeen ||
        current == LearnedCapturePhase.DETAILS ->
        "Open an episode and play it"
    LearnedCapturePhase.SEARCH in phasesSeen ||
        current == LearnedCapturePhase.SEARCH ->
        "Open one anime from the results"
    else ->
        "Search for an anime, or open " +
            "one from the home page"
}

/** Anti-loop verdict: names what capture saw and
 *  the next DIFFERENT road. After capture just ran
 *  it never says "Unlock site, play once, then
 *  Repair" again. Persisted attempt state
 *  (previousShapes/nextRoad) escalates instead of
 *  repeating. Pure. */
data class AntiLoopVerdict(
    val verdict: String,
    val nextRoad: String
)

fun learnedAntiLoopVerdict(
    legs: Map<String, String>,
    realShows: Int,
    captureRan: Boolean,
    apiShapes: Int,
    mediaHosts: List<String>,
    postRoads: List<String>,
    phasesSeen: Set<LearnedCapturePhase>,
    attemptShapes: String,
    previousShapes: String,
    portalMode: String
): AntiLoopVerdict {
    fun proven(name: String) =
        legs[name] == LearnedLeg.PROVEN.name
    val postLegs = postRoads.map {
        it.substringBefore(' ')
    }.toSet()
    val saw = ""
    return when {
        proven("stream") && portalMode == "ANILIST" ->
            AntiLoopVerdict(
                "Browse from AniList — " +
                    "playing is ready",
                "PORTAL"
            )
        proven("stream") && realShows == 0 ->
            AntiLoopVerdict(
                "The played episode can play — " +
                    "browse is not ready yet",
                "GUIDED_PHASES"
            )
        realShows == 0 && !captureRan ->
            AntiLoopVerdict(
                "Added, catalogue not learned " +
                    "yet — Unlock site, play an " +
                    "episode once, then Done",
                "CAPTURE_PLAY"
            )
        realShows == 0 &&
            "catalog" in postLegs &&
            !proven("stream") ->
            AntiLoopVerdict(
                "Catalogue is not ready for " +
                    "this site yet — play an " +
                    "episode once so it can play " +
                    "with help",
                "POST_CATALOG_TERMINAL"
            )
        realShows == 0 && captureRan &&
            attemptShapes.isNotBlank() &&
            attemptShapes == previousShapes ->
            AntiLoopVerdict(
                "Xanyme cannot add this site " +
                    "yet. Repeating Unlock or " +
                    "Repair will not help",
                "TERMINAL"
            )
        realShows == 0 && captureRan &&
            LearnedCapturePhase.HOME !in phasesSeen &&
            LearnedCapturePhase.SEARCH !in phasesSeen ->
            AntiLoopVerdict(
                "Open the site: home, then " +
                    "search, open an anime, " +
                    "then play an episode",
                "GUIDED_PHASES"
            )
        realShows == 0 && captureRan ->
            AntiLoopVerdict(
                "Catalogue is not ready yet — " +
                    "open the site from its home " +
                    "page and play an episode",
                "GUIDED_PHASES"
            )
        else -> AntiLoopVerdict("", "NONE")
    }
}

/** Merge a relearn into the saved profile:
 *  templates/hosts/names union, phases merged
 *  (never lost while templates survive), recipe
 *  fields keep the newest evidence, seed kept
 *  when the new run saw no played page. Pure. */
fun mergeLearnedProfiles(
    learned: LearnedProfile,
    old: LearnedProfile?
): LearnedProfile {
    if (old == null) return learned
    val templates = (
        learned.apiTemplates + old.apiTemplates
        ).distinct()
    val phases = old.apiTemplatePhases +
        learned.apiTemplatePhases
    // Never downgrade (1.22.65 P0): best-of per
    // leg. A relearn that fails to re-derive a
    // leg (slow site, challenge, capture memory
    // gone after reopen) must not erase what the
    // owner already proved. PROVEN stays absent
    // a named contradiction — a weaker relearn
    // is not a contradiction.
    fun rank(state: String?): Int = when (state) {
        LearnedLeg.PROVEN.name -> 3
        "HARD_SUB" -> 2
        LearnedLeg.NOT_PROVEN.name -> 1
        LearnedLeg.FAILED.name -> 0
        else -> -1
    }
    val legNames = learned.legs.keys + old.legs.keys
    val mergedLegs = legNames.associateWith { name ->
        val fresh = learned.legs[name]
        val saved = old.legs[name]
        if (rank(saved) > rank(fresh)) {
            saved!!
        } else {
            fresh ?: saved!!
        }
    }
    val keptSavedLeg = legNames.any { name ->
        rank(old.legs[name]) >
            rank(learned.legs[name])
    }
    val assisted = learned.assistedStream ||
        (old.assistedStream &&
            mergedLegs["stream"] !=
            LearnedLeg.PROVEN.name)
    val portal = learned.portalMode.ifBlank {
        // Portal is saved evidence too: it stays
        // while merged legs still support it.
        if (old.portalMode == "ANILIST" &&
            (assisted ||
                mergedLegs["episodes"] ==
                LearnedLeg.PROVEN.name)
        ) {
            old.portalMode
        } else {
            ""
        }
    }
    // Tier best-of per leg: native proof never
    // downgrades to assisted/portal/terminal.
    fun tierRank(tier: String?): Int = when (tier) {
        "NATIVE" -> 3
        "ASSISTED" -> 2
        "PORTAL" -> 1
        "TERMINAL" -> 0
        else -> -1
    }
    val tierNames =
        learned.legTiers.keys + old.legTiers.keys
    val mergedTiers = if (tierNames.isEmpty()) {
        emptyMap()
    } else {
        tierNames.associateWith { name ->
            val fresh = learned.legTiers[name]
            val saved = old.legTiers[name]
            if (tierRank(saved) > tierRank(fresh)) {
                saved!!
            } else {
                fresh ?: saved!!
            }
        }
    }
    val note = "Relearn did not re-prove " +
        "everything — saved source kept"
    return learned.copy(
        legs = mergedLegs,
        verdict = if (keptSavedLeg &&
            old.verdict.isNotBlank()
        ) {
            if (note in old.verdict) {
                old.verdict
            } else {
                old.verdict + " · " + note
            }
        } else {
            learned.verdict
        },
        stageLines = if (keptSavedLeg) {
            learned.stageLines + note
        } else {
            learned.stageLines
        },
        captureNote = learned.captureNote
            .ifBlank { old.captureNote },
        apiTemplates = templates,
        apiTemplatePhases = phases.filterKeys {
            it in templates
        },
        embedHosts = (
            learned.embedHosts + old.embedHosts
            ).distinct(),
        searchTemplate = learned.searchTemplate
            .ifBlank { old.searchTemplate },
        serverNames = (
            learned.serverNames + old.serverNames
            ).distinct(),
        serverHosts = old.serverHosts +
            learned.serverHosts,
        fieldMap = old.fieldMap + learned.fieldMap,
        serverPreference = learned.serverPreference
            .ifBlank { old.serverPreference },
        subDubPreference = learned.subDubPreference
            .ifBlank { old.subDubPreference },
        uaProfile = learned.uaProfile
            .ifBlank { old.uaProfile },
        cookieRequired = learned.cookieRequired ||
            old.cookieRequired,
        postRoads = (
            learned.postRoads + old.postRoads
            ).distinct(),
        seedPageUrl = learned.seedPageUrl
            .ifBlank { old.seedPageUrl },
        seedServer = learned.seedServer
            .ifBlank { old.seedServer },
        seedSubDub = learned.seedSubDub
            .ifBlank { old.seedSubDub },
        seedTitle = learned.seedTitle
            .ifBlank { old.seedTitle },
        seedAniListId = if (
            learned.seedAniListId != 0
        ) {
            learned.seedAniListId
        } else {
            old.seedAniListId
        },
        seedPoster = learned.seedPoster
            .ifBlank { old.seedPoster },
        seedEpisode = learned.seedEpisode
            .ifBlank { old.seedEpisode },
        seedMediaHosts = (
            learned.seedMediaHosts +
                old.seedMediaHosts
            ).distinct(),
        seedSubtitleHosts = (
            learned.seedSubtitleHosts +
                old.seedSubtitleHosts
            ).distinct(),
        seedStreamSeen = learned.seedStreamSeen ||
            old.seedStreamSeen,
        seedSubtitleSeen =
            learned.seedSubtitleSeen ||
                old.seedSubtitleSeen,
        legTiers = mergedTiers,
        assistedStream = assisted,
        postShapes = (
            learned.postShapes + old.postShapes
            ).distinct(),
        portalMode = portal
    )
}

/** JSON key names actually seen on a successful
 *  re-derive, by role. Names only, never values.
 *  Pure. */
fun learnedFieldMapFromJson(
    text: String
): Map<String, String> {
    val trimmed = text.trim()
    if (!trimmed.startsWith("{") &&
        !trimmed.startsWith("[")
    ) {
        return emptyMap()
    }
    val root = runCatching {
        com.google.gson.JsonParser
            .parseString(trimmed)
    }.getOrNull() ?: return emptyMap()
    val roles = mapOf(
        "title" to listOf("title", "name", "romaji"),
        "id" to listOf(
            "id", "anilistId", "malId", "animeId"
        ),
        "slug" to listOf("slug", "url", "href", "path"),
        "poster" to listOf(
            "cover", "poster", "image",
            "thumbnail", "coverImage"
        ),
        "episode" to listOf(
            "episode", "number", "ep"
        ),
        "server" to listOf(
            "server", "hoster", "provider"
        ),
        "synopsis" to listOf(
            "synopsis", "description",
            "overview", "plot"
        ),
        "stream" to listOf(
            "embed", "file", "link", "source"
        )
    )
    val found = mutableMapOf<String, String>()
    fun walk(
        el: com.google.gson.JsonElement,
        depth: Int
    ) {
        if (depth > 8) return
        when {
            el.isJsonArray -> el.asJsonArray.forEach {
                walk(it, depth + 1)
            }
            el.isJsonObject -> {
                val obj = el.asJsonObject
                for ((role, keys) in roles) {
                    if (role in found) continue
                    val hit = keys.firstOrNull {
                        obj.get(it)?.isJsonPrimitive ==
                            true
                    }
                    if (hit != null) found[role] = hit
                }
                obj.entrySet().forEach { (_, v) ->
                    walk(v, depth + 1)
                }
            }
        }
    }
    walk(root, 0)
    return found
}

/** Attempt fingerprint: shape counts by
 *  kind:phase. Counts only — the anti-loop state
 *  persisted in the profile. Pure. */
fun learnedAttemptShapes(
    shapes: List<LearnedCapture.Shape>
): String = shapes
    .groupingBy { it.kind.name + ":" + it.phase.name }
    .eachCount()
    .entries.sortedBy { it.key }
    .joinToString(",") { "${it.key}=${it.value}" }
