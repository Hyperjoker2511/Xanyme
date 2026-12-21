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
        val origin: String = "MAIN"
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
                        "DOM"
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
        labels: List<String>
    ) {
        for (raw in labels) {
            val name = raw.trim()
            if (name.lowercase() in setOf(
                    "home", "login", "log in", "sign in",
                    "play", "sub", "dub", "search",
                    "browse", "schedule", "explore",
                    "next", "previous", "back", "close",
                    "done", "cancel", "settings",
                    "library", "history", "download",
                    "my list", "rate", "share"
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
            LearnedCapturePhase.UNKNOWN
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
                list += Shape(
                    kind, host, template,
                    System.currentTimeMillis(),
                    phase, origin
                )
                while (list.size > 40) list.removeAt(0)
            }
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
                    "Site uses a POST road the " +
                        "learner cannot read — " +
                        "stream stays not proven " +
                        "unless Unlock earns it."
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
            shapesFor(sourceId).forEach { shape ->
                appendLine(
                    "Shape: " + shape.kind.name +
                        " " + shape.host +
                        " phase=" + shape.phase.name +
                        " road=" + shape.origin
                )
            }
        }.trim()
    }

    fun clear(sourceId: Long) {
        evidence.remove(sourceId)
        shapes.remove(sourceId)
        serverNames.remove(sourceId)
        segmentEvidence.remove(sourceId)
        counters.remove(sourceId)
        latestProbe.remove(sourceId)
        apiExamples.remove(sourceId)
    }
}
