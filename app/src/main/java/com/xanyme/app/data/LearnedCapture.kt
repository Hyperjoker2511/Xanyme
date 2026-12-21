package com.xanyme.app.data

// ============================================================
// LearnedCapture — observe-only capture evidence store
// Owns: request entry/record counters, classified shapes,
// server labels stated by the page, DOM/console/HTTP
// evidence lines, plain summary + Copy-report text
// Must never break: shapes/hosts/counts only — never raw
// signed URLs, secret query values, headers, cookies or
// bodies; capture never proves a leg (recipe re-derives
// through the app road); thread-safe (WebView intercept
// runs off the UI thread); zero cost when not capturing
// ============================================================

/**
 * Observe-only capture (Patch 3): WebView requests
 * seen during Unlock/Learn, shapes only. URL path
 * templates + host + kind; never query values of
 * secret keys, never headers/cookies/bodies.
 * Capture learns shapes; it never proves a leg —
 * the recipe must re-fetch through our road.
 */
object LearnedCapture {
    data class Shape(
        val kind: LearnedCaptureKind,
        val host: String,
        val template: String,
        val at: Long,
        val phase: LearnedCapturePhase =
            LearnedCapturePhase.UNKNOWN,
        // MAIN road or service-worker (SW) road.
        val origin: String = "MAIN",
        // Lineage (1.22.61): hosts only, never
        // URLs/values — the page that asked, its
        // referer host, the embed parent host, and
        // the stated server name bound to this
        // request when the site/DOM stated one.
        val pageHost: String = "",
        val refererHost: String = "",
        val embedParentHost: String = "",
        val serverName: String = ""
    )

    private val shapes =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableList<Shape>
            >()
    private val serverNames =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableList<String>
            >()
    private val segmentEvidence =
        java.util.concurrent.ConcurrentHashMap<
            Long, Int
            >()
    // Evidence counters (1.22.59 P0): every
    // request counted by kind incl. OTHER, by
    // road (MAIN/SW) and phase. Counts only —
    // no URLs, headers, cookies or values.
    private val counters =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableMap<String, Int>
            >()
    private val latestProbe =
        java.util.concurrent.ConcurrentHashMap<
            Long, String
            >()
    // Two-example diff road: last unsigned API
    // URLs, memory only, never persisted or
    // reported. Signed URLs never enter here.
    private val apiExamples =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableList<String>
            >()

    // Synthesis session state (1.22.61): fresh
    // capture session start (stale shapes from an
    // older session are cleared/named, never
    // silently counted as fresh), played-page
    // context for the seed, selected server +
    // Sub/Dub stated by the DOM, server->hosts
    // binding, UA mode, synthesis skip evidence.
    private val sessionStartedAt =
        java.util.concurrent.ConcurrentHashMap<
            Long, Long
            >()
    private val pageContext =
        java.util.concurrent.ConcurrentHashMap<
            Long, String
            >()
    // Shape-safe seed ids from query/hash (raw URL
    // never kept; only plain id/slug/ep values).
    private val pageTitles =
        java.util.concurrent.ConcurrentHashMap<
            Long, String
            >()
    private val pageIds =
        java.util.concurrent.ConcurrentHashMap<
            Long, Triple<String, String, String>
            >()
    private val selectedServer =
        java.util.concurrent.ConcurrentHashMap<
            Long, String
            >()
    private val statedSubDub =
        java.util.concurrent.ConcurrentHashMap<
            Long, String
            >()
    private val uaMode =
        java.util.concurrent.ConcurrentHashMap<
            Long, String
            >()
    private val serverHosts =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableMap<String, String>
            >()
    // Guarded POST shapes (1.22.62): encoded
    // field-name/type/placeholder templates only,
    // already secret-refused by LearnedPostShape.
    private val postShapes =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableList<String>
            >()
    private val synthesisEvidence =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableList<String>
            >()

    /** Fresh capture session: stale shapes from a
     *  previous session are cleared so synthesis
     *  judges only what this session saw. The
     *  saved profile keeps merged templates, so
     *  clearing loses no learned recipe. */
    fun beginSession(sourceId: Long) {
        clear(sourceId)
        sessionStartedAt[sourceId] =
            System.currentTimeMillis()
    }

    fun sessionStartedAtFor(sourceId: Long): Long =
        sessionStartedAt[sourceId] ?: 0L

    /** Shapes older than this capture session (or
     *  with no session) are stale evidence. */
    fun staleShapeCount(sourceId: Long): Int {
        val started = sessionStartedAtFor(sourceId)
        if (started == 0L) return 0
        return shapesFor(sourceId).count {
            it.at < started
        }
    }

    /** Played-page context for the seed (Done
     *  hands Learn what the viewer played).
     *  Shape-safe path only; an episode page is
     *  kept over a later home page. */
    fun recordPageContext(
        sourceId: Long,
        pageUrl: String,
        pageTitle: String = ""
    ) {
        val safe = learnedSeedPageUrl(pageUrl)
        if (safe.isBlank()) return
        val existing = pageContext[sourceId]
        if (existing != null &&
            learnedPhaseFromUrl(existing) ==
            LearnedCapturePhase.EPISODE &&
            learnedPhaseFromUrl(safe) !=
            LearnedCapturePhase.EPISODE
        ) {
            return
        }
        pageContext[sourceId] = safe
        val cleanTitle = pageTitle
            .replace(Regex("\\s+"), " ").trim()
            .take(160)
        if (cleanTitle.isNotBlank() &&
            learnedPhaseFromUrl(safe) ==
            LearnedCapturePhase.EPISODE
        ) {
            pageTitles[sourceId] = cleanTitle
        }
        val ids = learnedSeedIds(pageUrl)
        if (ids.first.isNotBlank() ||
            ids.second.isNotBlank() ||
            ids.third.isNotBlank()) {
            pageIds[sourceId] = ids
        }
    }

    fun recordUaMode(sourceId: Long, mode: String) {
        val clean = mode.trim().uppercase()
        if (clean == "MOBILE" || clean == "DESKTOP") {
            uaMode[sourceId] = clean
        }
    }

    fun uaModeFor(sourceId: Long): String =
        uaMode[sourceId].orEmpty()

    fun selectedServerFor(sourceId: Long): String =
        selectedServer[sourceId].orEmpty()

    fun subDubFor(sourceId: Long): String =
        statedSubDub[sourceId].orEmpty()

    fun serverHostsFor(
        sourceId: Long
    ): Map<String, String> =
        serverHosts[sourceId]?.let {
            synchronized(it) { it.toMap() }
        }.orEmpty()

    /** Bind a stated server label to the media/
     *  subtitle hosts seen while it was selected.
     *  Hosts only. */
    private fun bindServerHosts(
        sourceId: Long,
        hosts: List<String>
    ) {
        val server = selectedServerFor(sourceId)
        if (server.isBlank()) return
        val clean = hosts.map {
            it.trim().lowercase()
        }.filter {
            it.isNotBlank() &&
                !UnlockHostMarker
                    .isPrivateOrLoopbackHost(it)
        }.distinct()
        if (clean.isEmpty()) return
        val map = atomicGetOrPut(serverHosts, sourceId) {
            java.util.Collections.synchronizedMap(
                mutableMapOf()
            )
        }
        synchronized(map) {
            val merged = (
                map[server].orEmpty()
                    .split(',').filter {
                        it.isNotBlank()
                    } + clean
                ).distinct().take(4)
            map[server] = merged.joinToString(",")
        }
    }

    /** Synthesis skip/ranking evidence for Copy
     *  report (hosts/phases/reasons only). */
    fun recordSynthesisEvidence(
        sourceId: Long,
        lines: List<String>
    ) {
        if (lines.isEmpty()) return
        val list = atomicGetOrPut(
            synthesisEvidence, sourceId
        ) {
            java.util.Collections.synchronizedList(
                mutableListOf()
            )
        }
        synchronized(list) {
            for (line in lines) {
                val clean = redactLearnedReport(line)
                    .take(220)
                if (clean.isNotBlank() &&
                    clean !in list
                ) {
                    list += clean
                }
            }
            while (list.size > 24) list.removeAt(0)
        }
    }

    fun synthesisEvidenceFor(
        sourceId: Long
    ): List<String> =
        synthesisEvidence[sourceId]?.let {
            synchronized(it) { it.toList() }
        }.orEmpty()

    /** POST roads by leg: "<leg> <host><path>".
     *  Path shape only; body never read. */
    fun postRoadsFor(sourceId: Long): List<String> =
        shapesFor(sourceId)
            .filter {
                it.kind ==
                    LearnedCaptureKind.POST_UNOBSERVABLE
            }
            .map { shape ->
                learnedPostLeg(
                    shape.phase, shape.template
                ) + " " + shape.template
                    .removePrefix("POST https://")
            }
            .distinct()

    /** Template evidence with lineage, for
     *  ranking in the interpreter/learner. */
    fun templateEvidenceFor(
        sourceId: Long
    ): List<TemplateEvidence> =
        shapesFor(sourceId)
            .filter {
                it.kind == LearnedCaptureKind.API_GET ||
                    it.kind ==
                    LearnedCaptureKind.POST_UNOBSERVABLE
            }
            .map { shape ->
                TemplateEvidence(
                    template = shape.template,
                    phase = shape.phase,
                    host = shape.host,
                    pageHost = shape.pageHost,
                    refererHost = shape.refererHost,
                    embedParentHost =
                        shape.embedParentHost,
                    serverName = shape.serverName,
                    at = shape.at
                )
            }

    /** The seed Done hands Learn. Evidence only;
     *  re-derivation proves every leg. */
    fun seedFor(sourceId: Long): CaptureSeed {
        val page = pageContext[sourceId].orEmpty()
        val pathIds = learnedSeedIds(page)
        val queryIds = pageIds[sourceId]
        val showId = pathIds.first.ifBlank {
            queryIds?.first.orEmpty() }
        val slug = pathIds.second.ifBlank {
            queryIds?.second.orEmpty() }
        val episode = pathIds.third.ifBlank {
            queryIds?.third.orEmpty() }
        val all = shapesFor(sourceId)
        fun hosts(kind: LearnedCaptureKind) = all
            .filter { it.kind == kind }
            .map { it.host }.distinct()
        val started = sessionStartedAtFor(sourceId)
        val latest = all.maxOfOrNull { it.at } ?: 0L
        return CaptureSeed(
            pageUrl = page,
            phase = if (page.isBlank()) {
                LearnedCapturePhase.UNKNOWN
            } else {
                learnedPhaseFromUrl(page)
            },
            showId = showId,
            slug = slug,
            episode = episode,
            serverLabels = serverNamesFor(sourceId),
            selectedServer =
                selectedServerFor(sourceId),
            subDub = subDubFor(sourceId),
            mediaHosts = hosts(
                LearnedCaptureKind.MEDIA
            ),
            subtitleHosts = hosts(
                LearnedCaptureKind.SUBTITLE
            ),
            embedHosts = embedHostsFor(sourceId),
            apiTemplates = apiTemplatesFor(sourceId),
            apiTemplatePhases =
                apiTemplatePhasesFor(sourceId),
            postRoads = postRoadsFor(sourceId),
            uaMode = uaModeFor(sourceId),
            capturedAt = latest,
            stale = started > 0L &&
                latest in 1 until started,
            streamSeen = hosts(
                LearnedCaptureKind.MEDIA
            ).isNotEmpty() ||
                (segmentEvidence[sourceId] ?: 0) > 0 ||
                (countersFor(sourceId)[
                    "kind:MEDIA"] ?: 0) > 0 ||
                (countersFor(sourceId)[
                    "kind:SEGMENT"] ?: 0) > 0,
            subtitleSeen = hosts(
                LearnedCaptureKind.SUBTITLE
            ).isNotEmpty() ||
                (countersFor(sourceId)[
                    "kind:SUBTITLE"] ?: 0) > 0 ||
                (countersFor(sourceId)[
                    "dom:tracks"] ?: 0) > 0,
            pageTitle = pageTitles[sourceId]
                .orEmpty()
        )
    }

    // Atomic get-or-create (1.22.60 review):
    // ConcurrentHashMap.getOrPut is not atomic,
    // and intercept threads are many — the first
    // requests of a session could each build a
    // map/list and silently lose counters.
    private fun <V> atomicGetOrPut(
        map: java.util.concurrent.ConcurrentHashMap<
            Long, V
            >,
        sourceId: Long,
        create: () -> V
    ): V {
        map[sourceId]?.let { return it }
        val fresh = create()
        return map.putIfAbsent(sourceId, fresh)
            ?: fresh
    }

    private fun count(sourceId: Long, key: String) {
        val map = atomicGetOrPut(counters, sourceId) {
            java.util.Collections.synchronizedMap(
                mutableMapOf()
            )
        }
        synchronized(map) {
            map[key] = (map[key] ?: 0) + 1
        }
    }

    fun countersFor(sourceId: Long): Map<String, Int> =
        counters[sourceId]?.let {
            synchronized(it) { it.toMap() }
        }.orEmpty()

    /** Observer entry counter (1.22.60 root-cause
     *  fix): called at the VERY entry of
     *  shouldInterceptRequest, before anything
     *  that can throw. Separates the three roads
     *  the owner proof could not: observer never
     *  fires (entry=0) vs recording fails
     *  (entry>0, total=0, errors named) vs
     *  requests seen but unrecognised
     *  (total>0, OTHER>0). Counts only. */
    fun noteInterceptEntry(
        sourceId: Long,
        origin: String
    ) {
        count(sourceId, "entry")
        count(sourceId, "entry:$origin")
    }

    /** Recording failure evidence: exception class
     *  name only, never message/URL/values. */
    fun noteInterceptError(
        sourceId: Long,
        origin: String,
        error: Throwable
    ) {
        count(sourceId, "error")
        count(
            sourceId,
            "error:$origin:" +
                error.javaClass.simpleName
        )
    }

    fun entryFor(sourceId: Long): Int =
        countersFor(sourceId)["entry"] ?: 0

    /** DOM media evidence (1.22.60): the page's
     *  own <video> host, player iframe hosts and
     *  subtitle-track count, read by the probe.
     *  Hosts/counts only — a blob:/MSE stream has
     *  no host and states nothing here; segment
     *  requests remain its evidence. This lights
     *  Stream/Subs pills from what is really on
     *  the page even when a stream road bypasses
     *  the request observer. Never proves a leg. */
    fun recordDomEvidence(
        sourceId: Long,
        mediaHost: String,
        embedHosts: List<String>,
        trackCount: Int
    ) {
        fun shape(
            kind: LearnedCaptureKind,
            host: String
        ) {
            val clean = host.trim().lowercase()
            if (clean.isBlank() ||
                UnlockHostMarker
                    .isPrivateOrLoopbackHost(clean)
            ) {
                return
            }
            val list = atomicGetOrPut(shapes, sourceId) {
                java.util.Collections
                    .synchronizedList(mutableListOf())
            }
            synchronized(list) {
                if (list.none {
                        it.kind == kind &&
                            it.host == clean
                    }
                ) {
                    list += Shape(
                        kind, clean,
                        kind.name + " https://$clean",
                        System.currentTimeMillis(),
                        LearnedCapturePhase.EPISODE,
                        "DOM",
                        pageHost = runCatching {
                            java.net.URI(
                                pageContext[sourceId]
                                    .orEmpty()
                            ).host.orEmpty().lowercase()
                        }.getOrDefault(""),
                        serverName =
                            selectedServerFor(sourceId)
                    )
                    while (list.size > 40) {
                        list.removeAt(0)
                    }
                }
            }
        }
        if (mediaHost.isNotBlank() &&
            !UnlockHostMarker
                .isPrivateOrLoopbackHost(
                    mediaHost.trim().lowercase()
                )
        ) {
            count(sourceId, "dom:media")
            shape(
                LearnedCaptureKind.MEDIA, mediaHost
            )
        }
        embedHosts.distinct().take(4).forEach { host ->
            if (host.isBlank() ||
                UnlockHostMarker
                    .isPrivateOrLoopbackHost(
                        host.trim().lowercase()
                    )
            ) {
                return@forEach
            }
            count(sourceId, "dom:embed")
            shape(
                LearnedCaptureKind.EMBED, host
            )
        }
        if (trackCount > 0) {
            count(sourceId, "dom:tracks")
        }
        bindServerHosts(
            sourceId,
            listOf(mediaHost) + embedHosts
        )
    }

    /** Pill truth from shapes as well as request
     *  kinds, so DOM evidence lights the same
     *  pills a classified request would. */
    fun hasShape(
        sourceId: Long,
        kind: LearnedCaptureKind
    ): Boolean = shapesFor(sourceId).any {
        it.kind == kind
    }

    /** Latest DOM probe only: an early no-player
     *  probe must never poison status while the
     *  video plays (owner 1.22.58 proof). */
    fun recordProbe(sourceId: Long, line: String) {
        val clean = redactLearnedReport(line).take(220)
        if (clean.isNotBlank()) {
            latestProbe[sourceId] = clean
        }
        recordEvidence(sourceId, line)
    }

    fun latestProbeFor(sourceId: Long): String =
        latestProbe[sourceId].orEmpty()

    fun latestProbeSawPlayer(sourceId: Long): Boolean {
        val line = latestProbeFor(sourceId)
        if (line.isBlank()) return false
        fun n(key: String) = Regex("$key=(\\d+)")
            .find(line)?.groupValues?.getOrNull(1)
            ?.toIntOrNull() ?: 0
        return n("video") > 0 || n("iframe") > 0 ||
            n("playerEls") > 0
    }

    /** Server labels stated on the page itself
     *  (DOM probe): plain short names only. */
    fun recordServerLabels(
        sourceId: Long,
        labels: List<String>,
        selected: String = "",
        subDub: String = ""
    ) {
        val sel = selected.trim()
        if (sel.length in 2..24 &&
            sel.all {
                it.isLetterOrDigit() || it in "-_ "
            }
        ) {
            selectedServer[sourceId] =
                sel.replaceFirstChar {
                    it.uppercase()
                }
        }
        val sd = subDub.trim().lowercase()
        if (sd == "sub" || sd == "dub") {
            statedSubDub[sourceId] =
                sd.replaceFirstChar {
                    it.uppercase()
                }
        }
        for (raw in labels) {
            val name = raw.trim()
            if (name.lowercase() in setOf(
                    "home", "login", "log in", "sign in",
                    "play", "sub", "dub", "search",
                    "browse", "schedule", "explore",
                    "next", "previous", "back", "close",
                    "done", "cancel", "settings",
                    "library", "history", "download",
                    "my list", "rate", "share",
                    "genres", "genre", "movies",
                    "movie", "tv shows", "trending",
                    "popular", "latest", "menu",
                    "profile", "premium", "vip",
                    "discord", "telegram", "dmca",
                    "about", "contact", "faq",
                    "terms", "privacy", "random",
                    "filter", "filters", "watch",
                    "episodes", "servers", "more",
                    "view all", "discover",
                    "watchlist", "bookmarks",
                    "notifications", "sign up",
                    "register", "hard sub",
                    "soft sub", "auto", "quality"
                )
            ) {
                continue
            }
            if (name.length !in 2..24 ||
                !name.all {
                    it.isLetterOrDigit() || it in "-_ "
                }
            ) {
                continue
            }
            val list = atomicGetOrPut(serverNames, sourceId) {
                java.util.Collections.synchronizedList(
                    mutableListOf()
                )
            }
            synchronized(list) {
                val clean = name.replaceFirstChar {
                    it.uppercase()
                }
                if (clean !in list &&
                    list.size < 16
                ) {
                    list += clean
                }
            }
        }
    }

    /** Two-example diff templates from captured
     *  unsigned API examples (memory only). */
    fun diffTemplatesFor(sourceId: Long): List<String> {
        val examples = apiExamples[sourceId]?.let {
            synchronized(it) { it.toList() }
        }.orEmpty()
        val out = mutableListOf<String>()
        for (i in examples.indices) {
            for (j in i + 1 until examples.size) {
                diffCapturedTemplates(
                    examples[i], examples[j]
                )?.let {
                    if (it !in out) out += it
                }
            }
        }
        return out
    }

    fun record(
        sourceId: Long,
        method: String,
        url: String,
        showId: String = "",
        slug: String = "",
        episode: String = "",
        headers: Map<String, String> = emptyMap(),
        origin: String = "MAIN",
        phase: LearnedCapturePhase =
            LearnedCapturePhase.UNKNOWN,
        pageHost: String = ""
    ) {
        // Count FIRST (1.22.60): nothing before
        // this line may throw, so a recorded
        // request can never read as "nothing
        // requested" again.
        count(sourceId, "total")
        count(sourceId, "road:$origin")
        count(sourceId, "phase:" + phase.name)
        // Stated server name in the query (server=
        // yuki): names only, plain token, never a
        // secret value.
        runCatching {
            val q = url.substringAfter('?', "")
                .substringBefore('#')
            for (part in q.split('&')) {
                val k = part.substringBefore('=')
                    .lowercase()
                val v = part.substringAfter('=', "")
                if (k in setOf(
                        "server", "hoster", "provider"
                    ) && v.length in 2..24 &&
                    v.all {
                        it.isLetterOrDigit() ||
                            it in "-_ "
                    } && !learnedUrlLooksSigned(url)
                ) {
                    val list = atomicGetOrPut(
                        serverNames, sourceId
                    ) {
                        java.util.Collections
                            .synchronizedList(
                                mutableListOf()
                            )
                    }
                    synchronized(list) {
                        val name = v.replaceFirstChar {
                            it.uppercase()
                        }
                        if (name !in list) list += name
                    }
                }
            }
        }
        val kind = runCatching {
            classifyCapturedRequest(
                method, url, headers
            )
        }.getOrElse { error ->
            noteInterceptError(sourceId, origin, error)
            LearnedCaptureKind.OTHER
        }
        count(sourceId, "kind:" + kind.name)
        // Assisted fresh handoff (memory only).
        runCatching { noteAssisted(sourceId, kind, url) }
        if (kind == LearnedCaptureKind.API_GET &&
            !learnedUrlLooksSigned(url)
        ) {
            val list = atomicGetOrPut(apiExamples, sourceId) {
                java.util.Collections.synchronizedList(
                    mutableListOf()
                )
            }
            synchronized(list) {
                if (url !in list) list += url
                while (list.size > 8) list.removeAt(0)
            }
        }
        if (kind == LearnedCaptureKind.SEGMENT) {
            segmentEvidence.merge(sourceId, 1) {
                a, b -> a + b
            }
            return
        }
        if (kind == LearnedCaptureKind.OTHER) return
        val host = runCatching {
            java.net.URI(url).host.orEmpty().lowercase()
        }.getOrDefault("")
        if (host.isBlank() ||
            UnlockHostMarker.isPrivateOrLoopbackHost(host)
        ) {
            return
        }
        val template = when (kind) {
            LearnedCaptureKind.API_GET ->
                capturedApiTemplate(
                    url, showId, slug, episode
                ) ?: return
            LearnedCaptureKind.POST_UNOBSERVABLE -> {
                // Path shape only, named
                // unobservable; opaque segments
                // refused like GET templates.
                val path = runCatching {
                    java.net.URI(url).path.orEmpty()
                }.getOrDefault("")
                if (path.split('/').any { seg ->
                        seg.length >= 24 &&
                            seg.all {
                                it.isLetterOrDigit() ||
                                    it in "-_."
                            }
                    }
                ) {
                    return
                }
                "POST https://$host" + path
            }
            else ->
                // Media/subtitle/embed: host only.
                // The URL itself may be signed or
                // single-use and is never stored.
                kind.name + " https://$host"
        }
        val list = atomicGetOrPut(shapes, sourceId) {
            java.util.Collections.synchronizedList(
                mutableListOf()
            )
        }
        synchronized(list) {
            if (list.none {
                    it.kind == kind &&
                        it.template == template
                }
            ) {
                val refererHost = runCatching {
                    val ref = headers.entries
                        .firstOrNull {
                            it.key.equals(
                                "Referer", true
                            )
                        }?.value.orEmpty()
                    java.net.URI(ref).host
                        .orEmpty().lowercase()
                }.getOrDefault("")
                val cleanPageHost = pageHost
                    .trim().lowercase()
                list += Shape(
                    kind, host, template,
                    System.currentTimeMillis(),
                    phase, origin,
                    pageHost = cleanPageHost,
                    refererHost = refererHost,
                    // Embed parent: the page host
                    // when the request went to a
                    // different (embed/media) host.
                    embedParentHost = if (
                        cleanPageHost.isNotBlank() &&
                        cleanPageHost != host
                    ) {
                        cleanPageHost
                    } else {
                        ""
                    },
                    serverName =
                        selectedServerFor(sourceId)
                )
                while (list.size > 40) list.removeAt(0)
            }
        }
        if (kind == LearnedCaptureKind.MEDIA ||
            kind == LearnedCaptureKind.SUBTITLE ||
            kind == LearnedCaptureKind.EMBED
        ) {
            bindServerHosts(sourceId, listOf(host))
        }
    }

    fun shapesFor(sourceId: Long): List<Shape> =
        shapes[sourceId]?.let {
            synchronized(it) { it.toList() }
        }.orEmpty()

    fun apiTemplatesFor(
        sourceId: Long,
        phases: Set<LearnedCapturePhase>? = null
    ): List<String> =
        shapesFor(sourceId)
            .filter {
                it.kind == LearnedCaptureKind.API_GET &&
                    (phases == null || it.phase in phases)
            }
            .map { it.template }
            .distinct()

    fun apiTemplatePhasesFor(
        sourceId: Long
    ): Map<String, String> =
        shapesFor(sourceId)
            .filter {
                it.kind == LearnedCaptureKind.API_GET
            }
            .associate { it.template to it.phase.name }

    fun embedHostsFor(sourceId: Long): List<String> =
        shapesFor(sourceId)
            .filter {
                it.kind == LearnedCaptureKind.EMBED ||
                    it.kind == LearnedCaptureKind.MEDIA
            }
            .map { it.host }
            .distinct()

    fun noteFor(sourceId: Long): String {
        val all = shapesFor(sourceId)
        if (all.isEmpty()) return ""
        val post = all.count {
            it.kind ==
                LearnedCaptureKind.POST_UNOBSERVABLE
        }
        val api = all.count {
            it.kind == LearnedCaptureKind.API_GET
        }
        return buildString {
            append(summaryFor(sourceId))
            append(" ")
            if (api > 0) {
                append(
                    "Captured $api API shape(s) " +
                        "from the site itself. "
                )
            }
            if (post > 0) {
                append(
                    learnedPostLegLines(
                        postRoadsFor(sourceId)
                    ).joinToString(". ") + "."
                )
            }
        }.trim()
    }

    fun serverNamesFor(sourceId: Long): List<String> =
        serverNames[sourceId]?.let {
            synchronized(it) { it.toList() }
        }.orEmpty()

    /** Plain capture summary for status/report:
     *  kinds + hosts + stated server names only,
     *  never URLs with values or secrets. */
    fun summaryFor(sourceId: Long): String {
        val all = shapesFor(sourceId)
        val segs = segmentEvidence[sourceId] ?: 0
        val counts = countersFor(sourceId)
        val total = counts["total"] ?: 0
        val other =
            counts["kind:OTHER"] ?: 0
        val entry = counts["entry"] ?: 0
        val errors = counts["error"] ?: 0
        if (total == 0 && all.isEmpty() && segs == 0) {
            return when {
                entry > 0 ->
                    "Observer saw $entry " +
                        "request(s) but recording " +
                        "failed ($errors error(s)) " +
                        "— Copy report names it"
                else ->
                    "Nothing requested yet — " +
                        "observer has seen no " +
                        "request; play an episode " +
                        "here once"
            }
        }
        if (all.isEmpty() && segs == 0) {
            return "$total request(s) seen, " +
                "$other unrecognised — no API " +
                "or media shape recognised yet"
        }
        val api = all.count {
            it.kind == LearnedCaptureKind.API_GET
        }
        val mediaHosts = all.filter {
            it.kind == LearnedCaptureKind.MEDIA
        }.map { it.host }.distinct()
        val subHosts = all.filter {
            it.kind == LearnedCaptureKind.SUBTITLE
        }.map { it.host }.distinct()
        val post = all.count {
            it.kind ==
                LearnedCaptureKind.POST_UNOBSERVABLE
        }
        val names = serverNamesFor(sourceId)
        return buildString {
            append("Saw ")
            val parts = mutableListOf<String>()
            if (api > 0) {
                parts += "$api API shape(s)"
            }
            if (mediaHosts.isNotEmpty()) {
                parts += "media host " +
                    mediaHosts.joinToString(", ")
            }
            if (subHosts.isNotEmpty()) {
                parts += "subtitle host " +
                    subHosts.joinToString(", ")
            }
            if (segs > 0) {
                parts += "stream segments playing"
            }
            if (post > 0) {
                parts += "$post POST road(s) " +
                    "the learner cannot read"
            }
            append(parts.joinToString(", "))
            if (other > 0) {
                append(
                    "; $other unrecognised " +
                        "request(s)"
                )
            }
            val sw = counts["road:SW"] ?: 0
            if (sw > 0) {
                append("; $sw via service worker")
            }
            if (names.isNotEmpty()) {
                append(
                    "; servers stated: " +
                        names.joinToString(", ")
                )
            }
            append(".")
        }
    }

    private val evidence =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableList<String>
            >()

    /** Player/console evidence, counts and
     *  redacted error lines only — never page
     *  content, values, or secrets. */
    fun recordEvidence(sourceId: Long, line: String) {
        val clean = redactLearnedReport(line)
            .take(220)
        if (clean.isBlank()) return
        val list = atomicGetOrPut(evidence, sourceId) {
            java.util.Collections.synchronizedList(
                mutableListOf()
            )
        }
        synchronized(list) {
            if (clean !in list) list += clean
            while (list.size > 8) list.removeAt(0)
        }
    }

    fun evidenceFor(sourceId: Long): List<String> =
        evidence[sourceId]?.let {
            synchronized(it) { it.toList() }
        }.orEmpty()

    /** Copy-report evidence: counters, phases,
     *  roads, latest probe. Kinds/hosts/counts
     *  only, never URLs with values or secrets. */
    fun reportFor(sourceId: Long): String {
        val counts = countersFor(sourceId)
        return buildString {
            appendLine(
                "Capture: " + summaryFor(sourceId)
            )
            appendLine(
                "Observer: entry=" +
                    (counts["entry"] ?: 0) +
                    " entryMain=" +
                    (counts["entry:MAIN"] ?: 0) +
                    " entryServiceWorker=" +
                    (counts["entry:SW"] ?: 0) +
                    " recorded=" +
                    (counts["total"] ?: 0) +
                    " errors=" +
                    (counts["error"] ?: 0)
            )
            val errorKinds = counts.entries
                .filter {
                    it.key.startsWith("error:")
                }
                .joinToString(", ") {
                    it.key.removePrefix("error:") +
                        "=" + it.value
                }
            if (errorKinds.isNotBlank()) {
                appendLine("Errors: $errorKinds")
            }
            appendLine(
                "Requests: total=" +
                    (counts["total"] ?: 0) +
                    " main=" +
                    (counts["road:MAIN"] ?: 0) +
                    " serviceWorker=" +
                    (counts["road:SW"] ?: 0) +
                    " unrecognised=" +
                    (counts["kind:OTHER"] ?: 0) +
                    " segments=" +
                    (segmentEvidence[sourceId] ?: 0)
            )
            val kinds = counts.entries
                .filter { it.key.startsWith("kind:") }
                .joinToString(", ") {
                    it.key.removePrefix("kind:") +
                        "=" + it.value
                }
            if (kinds.isNotBlank()) {
                appendLine("Kinds: $kinds")
            }
            val phases = counts.entries
                .filter { it.key.startsWith("phase:") }
                .joinToString(", ") {
                    it.key.removePrefix("phase:") +
                        "=" + it.value
                }
            if (phases.isNotBlank()) {
                appendLine("Phases: $phases")
            }
            val probe = latestProbeFor(sourceId)
            if (probe.isNotBlank()) {
                appendLine("Latest probe: $probe")
            }
            val stale = staleShapeCount(sourceId)
            if (stale > 0) {
                appendLine(
                    "Stale shapes: $stale (older " +
                        "than this capture session)"
                )
            }
            val seed = seedFor(sourceId)
            if (seed.pageUrl.isNotBlank()) {
                appendLine(
                    "Seed: phase=" + seed.phase.name +
                        " id=" +
                        seed.showId.ifBlank { "-" } +
                        " slug=" +
                        seed.slug.ifBlank { "-" } +
                        " ep=" +
                        seed.episode.ifBlank { "-" } +
                        " server=" +
                        seed.selectedServer
                            .ifBlank { "-" } +
                        " subDub=" +
                        seed.subDub.ifBlank { "-" } +
                        if (seed.stale) {
                            " stale"
                        } else {
                            ""
                        }
                )
            }
            if (seed.postRoads.isNotEmpty()) {
                appendLine(
                    "POST roads: " +
                        seed.postRoads
                            .joinToString(", ")
                )
                learnedPostLegLines(seed.postRoads)
                    .forEach { appendLine(it) }
            }
            val bound = serverHostsFor(sourceId)
            if (bound.isNotEmpty()) {
                appendLine(
                    "Server hosts: " + bound.entries
                        .joinToString(", ") {
                            it.key + " -> " + it.value
                        }
                )
            }
            appendLine(
                "WebView UA: " +
                    uaModeFor(sourceId)
                        .ifBlank { "MOBILE (default)" }
            )
            if (postShapesFor(sourceId).isNotEmpty()) {
                appendLine(
                    "POST shapes recorded: " +
                        postShapesFor(sourceId).size +
                        " (field names/types only)"
                )
            }
            synthesisEvidenceFor(sourceId)
                .forEach { appendLine(it) }
            shapesFor(sourceId).forEach { shape ->
                appendLine(
                    "Shape: " + shape.kind.name +
                        " " + shape.host +
                        " phase=" + shape.phase.name +
                        " road=" + shape.origin +
                        if (shape.pageHost
                                .isNotBlank()
                        ) {
                            " page=" + shape.pageHost
                        } else {
                            ""
                        } +
                        if (shape.serverName
                                .isNotBlank()
                        ) {
                            " server=" +
                                shape.serverName
                        } else {
                            ""
                        }
                )
            }
        }.trim()
    }

    fun recordPostShapes(
        sourceId: Long,
        shapes: List<String>
    ) {
        if (shapes.isEmpty()) return
        val list = atomicGetOrPut(postShapes, sourceId) {
            java.util.Collections.synchronizedList(
                mutableListOf()
            )
        }
        synchronized(list) {
            for (shape in shapes) {
                if (shape.isNotBlank() &&
                    shape !in list && list.size < 12
                ) {
                    list += shape
                }
            }
        }
    }

    fun postShapesFor(sourceId: Long): List<String> =
        postShapes[sourceId]?.let {
            synchronized(it) { it.toList() }
        }.orEmpty()

    // ---- Tier-2 assisted fresh candidates ----
    // Raw fresh media/subtitle URLs live ONLY
    // while an assisted resolve the viewer started
    // is armed, in memory, consumed once by the
    // waiting play call, then cleared. Never
    // persisted, never in Copy report, never
    // probed twice. Signed URLs are handed over
    // immediately — that is their one use.
    data class AssistedCandidate(
        val url: String,
        val kind: String,
        val subtitles: List<Pair<String, String>>,
        val serverName: String,
        val at: Long
    )

    private val assistedArmed =
        java.util.concurrent.ConcurrentHashMap<
            Long, String
            >()
    private val assistedMedia =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableList<Pair<String, Long>>
            >()
    private val assistedSubs =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableList<Pair<String, String>>
            >()

    fun armAssisted(sourceId: Long, server: String) {
        assistedArmed[sourceId] = server
        assistedMedia.remove(sourceId)
        assistedSubs.remove(sourceId)
    }

    fun disarmAssisted(sourceId: Long) {
        assistedArmed.remove(sourceId)
        assistedMedia.remove(sourceId)
        assistedSubs.remove(sourceId)
    }

    fun assistedArmedFor(sourceId: Long): Boolean =
        assistedArmed.containsKey(sourceId)

    /** Consume fresh candidates once. Only the
     *  active server's own stream/subtitles: media
     *  seen in this armed session, subtitles seen
     *  in this same session. Quality is claimed
     *  only from this manifest by the player. */
    fun consumeAssisted(
        sourceId: Long
    ): List<AssistedCandidate> {
        val server = assistedArmed.remove(sourceId)
            ?: return emptyList()
        val media = assistedMedia.remove(sourceId)
            ?.let { synchronized(it) { it.toList() } }
            .orEmpty()
        val subs = assistedSubs.remove(sourceId)
            ?.let { synchronized(it) { it.toList() } }
            .orEmpty()
            .distinctBy { it.first }
        // Active server's bound hosts first (a
        // trailer/ad manifest must not win), then
        // newest; dedupe by host+path shape.
        val boundHosts = serverHostsFor(sourceId)[
            server
        ].orEmpty().split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }.toSet()
        val seen = mutableSetOf<String>()
        return media.sortedWith(
            compareByDescending<Pair<String, Long>> {
                runCatching {
                    java.net.URI(it.first).host
                        .orEmpty().lowercase()
                }.getOrDefault("") in boundHosts
            }.thenByDescending { it.second }
        )
            .mapNotNull { (url, at) ->
                val shape = runCatching {
                    val uri = java.net.URI(url)
                    (uri.host.orEmpty()) +
                        (uri.path.orEmpty())
                }.getOrDefault(url)
                if (!seen.add(shape)) {
                    null
                } else {
                    AssistedCandidate(
                        url = url,
                        kind = learnedStreamKind(url),
                        subtitles = subs,
                        serverName = server,
                        at = at
                    )
                }
            }.take(4)
    }

    private fun noteAssisted(
        sourceId: Long,
        kind: LearnedCaptureKind,
        url: String
    ) {
        if (!assistedArmed.containsKey(sourceId)) {
            return
        }
        when (kind) {
            LearnedCaptureKind.MEDIA -> {
                if (learnedStreamKind(url) == "embed") {
                    return
                }
                val list = atomicGetOrPut(
                    assistedMedia, sourceId
                ) {
                    java.util.Collections
                        .synchronizedList(mutableListOf())
                }
                synchronized(list) {
                    list += url to
                        System.currentTimeMillis()
                    while (list.size > 12) {
                        list.removeAt(0)
                    }
                }
            }
            LearnedCaptureKind.SUBTITLE -> {
                val list = atomicGetOrPut(
                    assistedSubs, sourceId
                ) {
                    java.util.Collections
                        .synchronizedList(mutableListOf())
                }
                synchronized(list) {
                    val lower = url.lowercase()
                    val lang = when {
                        Regex(
                            "(^|[^a-z])(en|eng|" +
                                "english)([^a-z]|$)"
                        ).containsMatchIn(lower) ->
                            "English"
                        Regex(
                            "(^|[^a-z])(hi|hin|" +
                                "hindi)([^a-z]|$)"
                        ).containsMatchIn(lower) ->
                            "Hindi"
                        else -> "Subtitle"
                    }
                    if (list.none { it.first == url }) {
                        list += url to lang
                    }
                    while (list.size > 12) {
                        list.removeAt(0)
                    }
                }
            }
            else -> Unit
        }
    }

    fun clear(sourceId: Long) {
        sessionStartedAt.remove(sourceId)
        pageContext.remove(sourceId)
        pageTitles.remove(sourceId)
        pageIds.remove(sourceId)
        selectedServer.remove(sourceId)
        statedSubDub.remove(sourceId)
        uaMode.remove(sourceId)
        serverHosts.remove(sourceId)
        synthesisEvidence.remove(sourceId)
        postShapes.remove(sourceId)
        // Assisted arm survives beginSession:
        // getVideoList arms before the panel opens.
        evidence.remove(sourceId)
        shapes.remove(sourceId)
        serverNames.remove(sourceId)
        segmentEvidence.remove(sourceId)
        counters.remove(sourceId)
        latestProbe.remove(sourceId)
        apiExamples.remove(sourceId)
    }
}
