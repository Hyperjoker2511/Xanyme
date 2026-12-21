package com.xanyme.app.data

import android.content.Context
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup

// ============================================================
// Add site (Beta) — learned source interpreter + learner
// Owns: browse/search/details/episodes/servers/stream for
// a learned profile, six-leg test-drive before Working
// Must never break: our network road only (scoped client,
// domain profile, cookies, UA), 429 never Unlock, stream
// not proven never Working, zero overhead when not learning
// ============================================================

class LearnedSiteException(message: String) :
    Exception(message)

/** Fetch one page on the source's scoped road.
 *  Plain failures: 429 = wait (never Unlock),
 *  challenge evidence = Unlock road, login named. */
internal suspend fun learnedFetch(
    source: AnimeHttpSource,
    url: String,
    referer: String? = null
): Pair<Int, String> = withContext(Dispatchers.IO) {
    val uri = runCatching { java.net.URI(url) }
        .getOrNull()
    val host = uri?.host.orEmpty().lowercase()
    if (uri?.scheme != "https" || host.isBlank() ||
        UnlockHostMarker.isPrivateOrLoopbackHost(host)
    ) {
        throw LearnedSiteException(
            "This address is not a public https site"
        )
    }
    val builder = Request.Builder().url(url)
        .headers(source.headers)
    if (!referer.isNullOrBlank()) {
        builder.header("Referer", referer)
    }
    source.client.newCall(builder.build()).execute()
        .use { response ->
            // Bounded read: never download an
            // unbounded hostile page into RAM.
            val body = response.body?.byteStream()
                ?.use { stream ->
                    val buffer = ByteArray(64 * 1024)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (total < 2_500_000) {
                        val read = stream.read(
                            buffer, 0,
                            minOf(
                                buffer.size,
                                2_500_000 - total
                            )
                        )
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                    out.toString("UTF-8")
                }.orEmpty()
            when {
                response.code == 429 -> throw
                    LearnedSiteException(
                        "This site is rate limiting " +
                            "(429) — wait a little, " +
                            "Unlock will not help"
                    )
                response.code == 401 -> throw
                    LearnedSiteException(
                        "This site needs sign-in — " +
                            "login sites are not " +
                            "supported yet"
                    )
                else -> response.code to body
            }
        }
}

internal fun learnedThrowIfBlocked(
    html: String,
    status: Int,
    url: String
) {
    when (classifyLearnedPage(html, status)) {
        LearnedPageKind.CHALLENGE -> throw
            LearnedSiteException(
                "cf-mitigated challenge at $url — " +
                    "Unlock site can pass this check"
            )
        LearnedPageKind.LOGIN -> throw
            LearnedSiteException(
                "This site needs sign-in — login " +
                    "sites are not supported yet"
            )
        else -> Unit
    }
    if (status >= 400) {
        throw LearnedSiteException(
            "Site answered HTTP $status for $url"
        )
    }
}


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

    private fun count(sourceId: Long, key: String) {
        val map = counters.getOrPut(sourceId) {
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
            val list = serverNames.getOrPut(sourceId) {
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
                    val list = serverNames.getOrPut(
                        sourceId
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
        val kind = classifyCapturedRequest(
            method, url, headers
        )
        count(sourceId, "total")
        count(sourceId, "kind:" + kind.name)
        count(sourceId, "road:$origin")
        count(sourceId, "phase:" + phase.name)
        if (kind == LearnedCaptureKind.API_GET &&
            !learnedUrlLooksSigned(url)
        ) {
            val list = apiExamples.getOrPut(sourceId) {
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
        val list = shapes.getOrPut(sourceId) {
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
        if (total == 0 && all.isEmpty() && segs == 0) {
            return "Nothing requested yet — " +
                "play an episode here once"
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
        val list = evidence.getOrPut(sourceId) {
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

/** Learned external/download gate: only a proven
 *  plain stream may leave the app. Signed or
 *  session streams stay inside, plainly. Pure. */
fun learnedExternalAllowed(
    profile: LearnedProfile,
    videoUrl: String
): Boolean = profile.streamProven &&
    !profile.cookieRequired &&
    !learnedUrlLooksSigned(videoUrl)

fun learnedDownloadAllowed(
    profile: LearnedProfile,
    videoUrl: String
): Boolean = learnedExternalAllowed(profile, videoUrl)

class LearnedSource(
    @Suppress("unused") private val context: Context,
    val profile: LearnedProfile
) : AnimeHttpSource() {

    override val name: String = profile.displayName
        .ifBlank { learnedDisplayName(profile.domain, "") }
    override val lang: String = "multi"
    override val id: Long = learnedSourceId(profile.domain)
    override val supportsLatest: Boolean = true

    // Stated base only: the scoped-client interceptor
    // rewrites to the effective domain, and Unlock
    // applies effectiveBase itself. Returning the
    // effective base here poisoned the domain panel
    // (old==new after Set main, reviewer P0).
    override val baseUrl: String
        get() = profile.baseUrl

    val statedBaseUrl: String get() = profile.baseUrl

    /** Real play proved the stream: persist the
     *  leg so Working survives restart. */
    fun markStreamProven() {
        if (profile.streamProven) return
        runCatching {
            LearnedStore.save(
                context,
                profile.copy(
                    legs = profile.legs +
                        ("stream" to
                            LearnedLeg.PROVEN.name)
                )
            )
        }
    }

    private fun itemToAnime(item: LearnedItem): SAnime =
        SAnime.create().apply {
            url = item.url
            title = item.title
            thumbnail_url = item.poster
            initialized = false
        }

    private suspend fun catalogPage(
        url: String,
        searchQuery: String? = null
    ): AnimesPage {
        val (status, html) = learnedFetch(this, url)
        learnedThrowIfBlocked(html, status, url)
        var items = parseLearnedCatalog(html, baseUrl)
        if (searchQuery != null) {
            // Search never returns the catalog:
            // results must match the query words.
            val words = searchQuery.lowercase()
                .split(' ', '-', ':')
                .filter { it.length >= 3 }
            items = items.filter { item ->
                words.any { w ->
                    w in item.title.lowercase()
                }
            }
        }
        if (searchQuery == null &&
            learnedRealShowCount(items) < 3
        ) {
            // SPA catalog: re-derive through captured
            // GET API shapes, same nav/title gates.
            val captured = capturedCatalogItems(url)
            if (learnedRealShowCount(captured) >
                learnedRealShowCount(items)
            ) {
                items = captured
            }
        }
        val animes = items.map { itemToAnime(it) }
        enrichLearnedPosters(animes)
        return AnimesPage(animes, false)
    }

    /** Phase-filtered templates: a catalog
     *  road is never fetched as servers, an
     *  episode road never as catalog. Unknown
     *  phase (old profiles) stays usable. */
    private fun templatesFor(
        phases: Set<LearnedCapturePhase>
    ): List<String> {
        val fromProfile = profile.apiTemplates
            .filter { template ->
                val phase = profile.apiTemplatePhases[
                    template
                ]?.let {
                    runCatching {
                        LearnedCapturePhase.valueOf(it)
                    }.getOrNull()
                } ?: LearnedCapturePhase.UNKNOWN
                phase in phases ||
                    phase ==
                    LearnedCapturePhase.UNKNOWN
            }
        return (
            fromProfile +
                LearnedCapture.apiTemplatesFor(
                    id, phases + LearnedCapturePhase
                        .UNKNOWN
                )
            ).distinct().take(6)
    }

    internal suspend fun capturedCatalogItems(
        referer: String
    ): List<LearnedItem> {
        val templates = templatesFor(
            setOf(
                LearnedCapturePhase.HOME,
                LearnedCapturePhase.SEARCH
            )
        )
        for (template in templates) {
            if ("{ep}" in template ||
                "{server}" in template ||
                "{id}" in template ||
                "{slug}" in template
            ) {
                continue
            }
            val tHost = runCatching {
                java.net.URI(template).host
                    .orEmpty().lowercase()
            }.getOrDefault("")
            if (tHost != profile.domain &&
                !tHost.endsWith("." + profile.domain) &&
                tHost !in profile.embedHosts
            ) {
                continue
            }
            val url = fillCapturedTemplate(
                template, "", "", ""
            )
            if ("{" in url ||
                learnedUrlLooksSigned(url)
            ) {
                continue
            }
            val got = try {
                val (status, body) = learnedFetch(
                    this, url, referer
                )
                learnedThrowIfBlocked(body, status, url)
                // Structural proposal, gates prove:
                // an episodes/servers answer is
                // never read as a catalog.
                val jsonKind = classifyLearnedJson(
                    body, baseUrl
                )
                if (jsonKind ==
                    LearnedJsonKind.EPISODES ||
                    jsonKind == LearnedJsonKind.SERVERS
                ) {
                    emptyList()
                } else parseJsonCatalogText(body, baseUrl)
                    .ifEmpty {
                        parseLearnedCatalog(body, baseUrl)
                    }
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                if ("429" in msg ||
                    "cf-mitigated" in msg ||
                    t is kotlinx.coroutines
                        .CancellationException
                ) {
                    throw t
                }
                emptyList()
            }
            if (learnedRealShowCount(got) >= 3) {
                return got
            }
        }
        return emptyList()
    }

    /** AniList exact poster fill, missing only,
     *  cleaned titles, batched + paced by the
     *  AniList rate gate, answered-only publish
     *  to the observable art map. Blank beats
     *  wrong; never blocks catalog or play. */
    private suspend fun enrichLearnedPosters(
        animes: List<SAnime>
    ) {
        val blanks = animes.filter {
            it.thumbnail_url.isNullOrBlank()
        }.distinctBy { it.title.lowercase() }
            .take(24)
        if (blanks.isEmpty()) return
        val titles = blanks.map { it.title }
        val found = try {
            kotlinx.coroutines.withTimeoutOrNull(3_500L) {
                AniListApi.postersByTitles(
                    titles, maxGateWaitMs = 2_500L
                )
            }
        } catch (e: kotlinx.coroutines
                .CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        } ?: return
        val publish = mutableMapOf<String, String>()
        titles.forEachIndexed { i, title ->
            val candidates = found.getOrNull(i)
            if (!seanimePosterCacheable(candidates)) {
                return@forEachIndexed
            }
            val cover = seanimePosterExactMatch(
                title, candidates
            )
            if (!cover.isNullOrBlank()) {
                animes.filter {
                    it.title.equals(title, true) &&
                        it.thumbnail_url.isNullOrBlank()
                }.forEach { it.thumbnail_url = cover }
                publish[title] = cover
            }
        }
        SeanimePosterArt.publish(publish)
    }

    override suspend fun getPopularAnime(
        page: Int
    ): AnimesPage {
        val own = catalogPage(
            profile.catalogUrl.ifBlank { baseUrl }
        )
        if (own.animes.size >= 3 ||
            profile.portalMode != "ANILIST"
        ) {
            return own
        }
        // AniList portal (honest): browse AniList,
        // resolve each title exact through the
        // learned site search. No match = blank,
        // never a wrong show. Catalog leg stays
        // not proven for the site itself.
        val trending = try {
            AniListApi.trending(page, 12)
        } catch (e: kotlinx.coroutines
                .CancellationException) {
            throw e
        } catch (t: Throwable) {
            return own
        }
        val out = mutableListOf<SAnime>()
        for (media in trending.take(4)) {
            val titles = listOfNotNull(
                media.title?.english,
                media.title?.romaji
            ).map { cleanLearnedTitle(it) }
                .filter { it.isNotBlank() }
                .distinct()
            var resolved: SAnime? = null
            for (title in titles) {
                val found = getSearchAnime(
                    1, title, AnimeFilterList()
                ).animes
                val exact = found.filter { item ->
                    cleanLearnedTitle(item.title)
                        .equals(title, true)
                }
                // Same-title remakes: ambiguous
                // exact matches resolve to none,
                // never the wrong show.
                resolved = exact.singleOrNull()
                if (resolved != null) break
            }
            if (resolved != null &&
                out.none { it.url == resolved.url }
            ) {
                if (resolved.thumbnail_url
                        .isNullOrBlank()
                ) {
                    resolved.thumbnail_url =
                        media.coverImage?.large
                }
                out += resolved
            }
        }
        return if (out.isEmpty()) {
            own
        } else {
            AnimesPage(out, false)
        }
    }

    override suspend fun getLatestUpdates(
        page: Int
    ): AnimesPage = getPopularAnime(page)

    override suspend fun getSearchAnime(
        page: Int,
        query: String,
        filters: AnimeFilterList
    ): AnimesPage {
        val templates = if (
            profile.searchTemplate.isNotBlank()
        ) {
            listOf(profile.searchTemplate)
        } else {
            learnedSearchTemplates(baseUrl)
        }
        var lastError: Throwable? = null
        for (template in templates) {
            try {
                val result = catalogPage(
                    learnedSearchUrl(template, query),
                    searchQuery = query
                )
                if (result.animes.isNotEmpty()) {
                    return result
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines
                        .CancellationException
                ) {
                    throw t
                }
                lastError = t
                // Rate limit / challenge stops the walk:
                // trying more templates only hammers.
                val msg = t.message.orEmpty()
                if ("429" in msg ||
                    "cf-mitigated" in msg
                ) {
                    throw t
                }
            }
        }
        lastError?.let { throw it }
        return AnimesPage(emptyList(), false)
    }

    override suspend fun getAnimeDetails(
        anime: SAnime
    ): SAnime {
        val url = anime.url
        val (status, html) = learnedFetch(this, url)
        learnedThrowIfBlocked(html, status, url)
        val doc = Jsoup.parse(html, baseUrl)
        val out = SAnime.create()
        out.url = url
        out.title = doc.selectFirst("h1")?.text()
            ?.trim()?.ifBlank { anime.title }
            ?: anime.title
        out.description = doc
            .selectFirst(
                "meta[property=og:description]"
            )?.attr("content")
            ?: doc.selectFirst(
                "[class*=synopsis], [class*=description]"
            )?.text()
        out.thumbnail_url = doc
            .selectFirst("meta[property=og:image]")
            ?.attr("content") ?: anime.thumbnail_url
        out.initialized = true
        return out
    }

    override suspend fun getEpisodeList(
        anime: SAnime
    ): List<SEpisode> {
        val (status, html) = learnedFetch(this, anime.url)
        learnedThrowIfBlocked(html, status, anime.url)
        var episodes = parseLearnedEpisodes(html, baseUrl)
        if (episodes.isEmpty()) {
            // Details page may link a watch page whose
            // own list carries every episode.
            val animeSegs = anime.url
                .substringAfter("://")
                .split('/').filter { it.isNotBlank() }
                .drop(1).toSet()
            val watch = parseLearnedCatalog(html, baseUrl)
                .firstOrNull { item ->
                    item.url.contains("/watch/", true) &&
                        item.url.substringAfter("://")
                            .split('/')
                            .any { it in animeSegs }
                }
            if (watch != null && watch.url != anime.url) {
                val (s2, h2) = learnedFetch(
                    this, watch.url, anime.url
                )
                learnedThrowIfBlocked(h2, s2, watch.url)
                episodes = parseLearnedEpisodes(h2, baseUrl)
            }
        }
        if (episodes.isEmpty()) {
            episodes = capturedEpisodes(anime.url)
        }
        return episodes.map { ep ->
            SEpisode.create().apply {
                url = ep.url
                name = ep.name
                episode_number = ep.number
            }
        }
    }

    /** Episodes through captured GET API shapes
     *  (SPA details shell states none). */
    private suspend fun capturedEpisodes(
        animeUrl: String
    ): List<LearnedEpisode> {
        val templates = templatesFor(
            setOf(
                LearnedCapturePhase.DETAILS,
                LearnedCapturePhase.EPISODE
            )
        )
        val segs = runCatching {
            java.net.URI(animeUrl).path.orEmpty()
        }.getOrDefault("")
            .split('/').filter { it.isNotBlank() }
        val showId = segs.firstOrNull {
            it.all { c -> c.isDigit() }
        }.orEmpty()
        val slug = segs.getOrNull(
            segs.indexOf(showId) + 1
        ).orEmpty()
        for (template in templates) {
            if ("{server}" in template) continue
            val url = fillCapturedTemplate(
                template, showId, slug, "1"
            )
            if ("{" in url ||
                learnedUrlLooksSigned(url)
            ) {
                continue
            }
            val got = try {
                val (status, body) = learnedFetch(
                    this, url, animeUrl
                )
                learnedThrowIfBlocked(body, status, url)
                if (classifyLearnedJson(
                        body, baseUrl
                    ) == LearnedJsonKind.CATALOG
                ) {
                    emptyList()
                } else parseLearnedEpisodes(body, baseUrl)
                    .ifEmpty {
                        parseJsonEpisodes(body, animeUrl)
                    }
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                if ("429" in msg ||
                    "cf-mitigated" in msg ||
                    t is kotlinx.coroutines
                        .CancellationException
                ) {
                    throw t
                }
                emptyList()
            }
            if (got.isNotEmpty()) return got
        }
        return emptyList()
    }

    /** Servers: direct streams stated on the episode
     *  page carry their videos; embed iframes become
     *  lazy hosters resolved on tap (one hop). */
    override suspend fun getHosterList(
        episode: SEpisode
    ): List<Hoster> {
        val (status, html) = learnedFetch(this, episode.url)
        learnedThrowIfBlocked(html, status, episode.url)
        val stated = parseLearnedStreams(html, baseUrl)
        // Fast road protected: captured re-derive
        // only when static HTML stated nothing.
        val captured = if (stated.isEmpty()) {
            capturedCandidates(episode.url)
        } else {
            emptyList()
        }
        // Merge, never replace: stated servers keep
        // their names, captured recipe adds the
        // SPA road static HTML cannot state.
        val merged = LinkedHashMap<
            String, LearnedStreamCandidate>()
        for (cand in stated + captured) {
            val key = cand.url
            val existing = merged[key]
            merged[key] = if (existing == null) {
                cand
            } else {
                existing.copy(
                    serverName = existing.serverName
                        .ifBlank { cand.serverName },
                    subDub = existing.subDub
                        .ifBlank { cand.subDub },
                    subtitles = (
                        existing.subtitles +
                            cand.subtitles
                        ).distinctBy { it.first }
                )
            }
        }
        val candidates = merged.values.toList()
        if (candidates.isEmpty()) {
            val note = LearnedCapture.noteFor(id)
            throw LearnedSiteException(
                "No server or stream stated on this " +
                    "episode page — Repair can relearn, " +
                    "or Unlock site if a check is hiding it" +
                    if (note.isNotBlank()) {
                        ". $note"
                    } else {
                        ""
                    }
            )
        }
        return candidates.map { cand ->
            if (cand.kind == "embed") {
                Hoster(
                    hosterUrl = cand.url,
                    hosterName = listOf(
                        cand.serverName
                            .ifBlank { "Server" },
                        cand.subDub
                    ).filter { it.isNotBlank() }
                        .joinToString(" · "),
                    lazy = true
                )
            } else {
                Hoster(
                    hosterUrl = episode.url + "#" +
                        cand.url.hashCode(),
                    hosterName = listOf(
                        cand.serverName.ifBlank {
                            "Server " + (
                                candidates
                                    .indexOf(cand) + 1
                                )
                        },
                        cand.subDub,
                        cand.quality
                    ).filter { it.isNotBlank() }
                        .joinToString(" · "),
                    videoList = listOf(
                        cand.toVideo(episode.url)
                    )
                )
            }
        }
    }

    /** Re-derive servers through captured GET API
     *  shapes: fill {id}/{slug}/{ep} from this
     *  episode URL, fetch through our road, parse
     *  stated streams/embeds from the answer.
     *  POST shapes are never invented; signed
     *  templates were refused at capture. */
    private suspend fun capturedCandidates(
        episodeUrl: String
    ): List<LearnedStreamCandidate> {
        val templates = templatesFor(
            setOf(
                LearnedCapturePhase.EPISODE,
                LearnedCapturePhase.DETAILS
            )
        )
        val servers = (
            profile.serverNames +
                LearnedCapture.serverNamesFor(id)
            ).distinct().take(8).ifEmpty { listOf("") }
        if (templates.isEmpty()) return emptyList()
        val segs = runCatching {
            java.net.URI(episodeUrl).path.orEmpty()
        }.getOrDefault("")
            .split('/').filter { it.isNotBlank() }
        val showId = segs.firstOrNull {
            it.all { c -> c.isDigit() }
        }.orEmpty()
        val slug = segs.getOrNull(
            segs.indexOf(showId) + 1
        ).orEmpty()
        val ep = segs.lastOrNull {
            it.all { c -> c.isDigit() }
        }.orEmpty()
        val collected = LinkedHashMap<
            String, LearnedStreamCandidate>()
        for (template in templates) {
          val serverLoop = if ("{server}" in template) {
              servers
          } else {
              listOf("")
          }
          for (server in serverLoop) {
            val url = fillCapturedTemplate(
                template, showId, slug, ep,
                server.lowercase()
            )
            if ("{" in url ||
                learnedUrlLooksSigned(url)
            ) {
                continue
            }
            val templateHost = runCatching {
                java.net.URI(url).host.orEmpty()
                    .lowercase()
            }.getOrDefault("")
            val hostOk = templateHost ==
                profile.domain ||
                templateHost.endsWith(
                    "." + profile.domain
                ) ||
                profile.domain.endsWith(
                    "." + templateHost
                ) ||
                templateHost in profile.embedHosts
            if (!hostOk ||
                UnlockHostMarker
                    .isPrivateOrLoopbackHost(
                        templateHost
                    )
            ) {
                continue
            }
            val got = try {
                val (status, body) = learnedFetch(
                    this, url, episodeUrl
                )
                learnedThrowIfBlocked(body, status, url)
                parseLearnedStreams(body, url)
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                if ("429" in msg ||
                    "cf-mitigated" in msg ||
                    t is kotlinx.coroutines
                        .CancellationException
                ) {
                    throw t
                }
                emptyList()
            }
            for (cand in got) {
                val named = if (
                    cand.serverName.isBlank() &&
                    server.isNotBlank()
                ) {
                    cand.copy(serverName = server)
                } else {
                    cand
                }
                collected.putIfAbsent(
                    named.url, named
                )
            }
            if (collected.size >= 20) break
          }
        }
        return collected.values.toList()
    }

    override suspend fun getVideoList(
        hoster: Hoster
    ): List<Video> {
        hoster.videoList?.let { return it }
        val embedUrl = hoster.hosterUrl
        val (status, html) = learnedFetch(
            this, embedUrl, baseUrl
        )
        learnedThrowIfBlocked(html, status, embedUrl)
        val candidates = parseLearnedStreams(html, embedUrl)
            .filter { it.kind != "embed" }
        if (candidates.isEmpty()) {
            throw LearnedSiteException(
                "This video server did not state a " +
                    "playable stream — try another " +
                    "server, or Unlock video server"
            )
        }
        return candidates.map { it.toVideo(embedUrl) }
    }

    private fun LearnedStreamCandidate.toVideo(
        referer: String
    ): Video = Video(
        videoUrl = url,
        videoTitle = listOf(
            serverName.ifBlank { "Server" },
            kind.uppercase(),
            quality,
            when {
                subDub.isNotBlank() -> subDub
                serverName.contains("dub", true) ->
                    "Dub"
                subtitles.isNotEmpty() -> "Soft sub"
                serverName.contains("hard", true) ->
                    "Hard sub"
                else -> "Type not stated"
            }
        ).filter { it.isNotBlank() }
            .joinToString(" · "),
        // Header/cookie/UA assembly at handoff:
        // allowlist only, carried to manifest,
        // segments, keys and subtitles by Media3.
        headers = Headers.Builder().apply {
            add("Referer", referer)
            runCatching {
                val uri = java.net.URI(referer)
                if (uri.scheme != null &&
                    uri.host != null
                ) {
                    add(
                        "Origin",
                        uri.scheme + "://" + uri.host
                    )
                }
            }
            headers["User-Agent"]?.let {
                add("User-Agent", it)
            }
            runCatching {
                val cm = android.webkit.CookieManager
                    .getInstance()
                // Media-host cookies only: site
                // session cookies never leak to a
                // CDN/embed host.
                val cookies = listOfNotNull(
                    cm.getCookie(url)
                ).flatMap { it.split(';') }
                    .map { it.trim() }
                    .filter { it.contains('=') }
                    .distinctBy {
                        it.substringBefore('=')
                            .lowercase()
                    }
                if (cookies.isNotEmpty()) {
                    add(
                        "Cookie",
                        cookies.joinToString("; ")
                    )
                }
            }
        }.build(),
        subtitleTracks = subtitles.map { (u, lang) ->
            Track(u, lang)
        }
    )

    // Request/parse pairs are not this road: the
    // suspend overrides above are the interpreter.
    private fun unsupported(): Nothing = throw
        LearnedSiteException(
            "Learned source internal road"
        )

    override fun popularAnimeRequest(page: Int): Request =
        unsupported()
    override fun popularAnimeParse(
        response: Response
    ): AnimesPage = unsupported()
    override fun searchAnimeRequest(
        page: Int,
        query: String,
        filters: AnimeFilterList
    ): Request = unsupported()
    override fun searchAnimeParse(
        response: Response
    ): AnimesPage = unsupported()
    override fun latestUpdatesRequest(page: Int): Request =
        unsupported()
    override fun latestUpdatesParse(
        response: Response
    ): AnimesPage = unsupported()
    override fun animeDetailsParse(
        response: Response
    ): SAnime = unsupported()
    override fun episodeListParse(
        response: Response
    ): List<SEpisode> = unsupported()
    override fun seasonListParse(
        response: Response
    ): List<SAnime> = unsupported()
    override fun hosterListParse(
        response: Response
    ): List<Hoster> = unsupported()
}

/**
 * The learner: classify -> infer -> six-leg
 * test-drive -> profile. Bounded requests, plain
 * stage lines, cancel leaves nothing half-saved.
 * Stream leg probes the manifest only (never a
 * full segment, never a single-use link twice).
 */
object SiteLearner {

    private fun rethrowIfStop(t: Throwable) {
        val msg = t.message.orEmpty()
        if ("429" in msg || "cf-mitigated" in msg ||
            t is kotlinx.coroutines.CancellationException
        ) {
            throw t
        }
    }

    data class Result(
        val profile: LearnedProfile,
        val source: LearnedSource
    )

    suspend fun learn(
        context: Context,
        rawInput: String,
        onStage: (String) -> Unit = {}
    ): Result {
        val (domain, baseUrl) = normalizeSiteInput(rawInput)
            ?: throw LearnedSiteException(
                "That address is not a public https " +
                    "site — check it and try again"
            )
        val stages = mutableListOf<String>()
        fun stage(line: String) {
            stages += line
            onStage(line)
        }
        val legs = mutableMapOf<String, String>()
        fun leg(name: String, state: LearnedLeg) {
            legs[name] = state.name
        }

        stage("Checking site…")
        val draft = LearnedProfile(
            domain = domain,
            displayName = learnedDisplayName(domain, ""),
            baseUrl = baseUrl,
            catalogUrl = baseUrl
        )
        val probe = LearnedSource(
            context.applicationContext, draft
        )
        val (status, homeHtml) = learnedFetch(
            probe, baseUrl
        )
        learnedThrowIfBlocked(homeHtml, status, baseUrl)
        val kind = classifyLearnedPage(homeHtml, status)
        val title = runCatching {
            Jsoup.parse(homeHtml, baseUrl).title()
        }.getOrDefault("")
        val displayName = learnedDisplayName(domain, title)

        stage("Learning catalogue…")
        var items = parseLearnedCatalog(homeHtml, baseUrl)
        var catalogUrl = baseUrl
        if (items.size < 4) {
            for (path in listOf(
                "/browse", "/anime", "/catalog",
                "/popular", "/latest"
            )) {
                val url = baseUrl + path
                val got = try {
                    val (s, h) = learnedFetch(probe, url)
                    learnedThrowIfBlocked(h, s, url)
                    parseLearnedCatalog(h, baseUrl)
                } catch (t: Throwable) {
                    rethrowIfStop(t)
                    emptyList()
                }
                if (got.size > items.size) {
                    items = got
                    catalogUrl = url
                }
                if (items.size >= 8) break
            }
        }
        // Catalog honesty: minimum real shows.
        // Nav-only / SPA shell saves honest
        // not-proven and offers capture-learn;
        // it never ticks catalog (1.22.57).
        if (learnedRealShowCount(items) < 3) {
            // SPA relearn after capture: captured
            // catalog API shapes count, same gates.
            val capturedItems = try {
                probe.capturedCatalogItems(baseUrl)
            } catch (t: Throwable) {
                rethrowIfStop(t)
                emptyList()
            }
            if (learnedRealShowCount(capturedItems) >
                learnedRealShowCount(items)
            ) {
                items = capturedItems
            }
        }
        val realShows = learnedRealShowCount(items)
        leg(
            "catalog",
            when {
                learnedCatalogProven(items) ->
                    LearnedLeg.PROVEN
                items.isEmpty() -> LearnedLeg.FAILED
                else -> LearnedLeg.NOT_PROVEN
            }
        )
        stage(
            if (realShows > 0) {
                "Catalogue learned · $realShows anime"
            } else if (
                kind == LearnedPageKind.SPA_SHELL
            ) {
                "Catalogue not learned yet — " +
                    "site loads it with scripts; " +
                    "Unlock site can learn it " +
                    "while it plays"
            } else {
                "Catalogue not learned yet"
            }
        )

        stage("Testing search…")
        var searchTemplate = ""
        // Probe show must be a real show, never the
        // site name itself (shell contains it).
        val siteWords = setOf(
            domain.substringBefore('.').lowercase(),
            displayName.lowercase()
        )
        val probeItem = items.firstOrNull { item ->
            cleanLearnedTitle(item.title)
                .lowercase() !in siteWords &&
                learnedRealShowCount(
                    listOf(item)
                ) == 1
        }
        val probeWord = probeItem?.title
            ?.let { cleanLearnedTitle(it) }
            ?.split(' ', '-', ':')
            ?.firstOrNull { it.length >= 4 }
            .orEmpty()
        if (probeItem != null &&
            probeWord.isNotBlank()
        ) {
            for (template in
                learnedSearchTemplates(baseUrl)) {
                val got = try {
                    val url = learnedSearchUrl(
                        template, probeWord
                    )
                    val (s, h) = learnedFetch(probe, url)
                    learnedThrowIfBlocked(h, s, url)
                    parseLearnedCatalog(h, baseUrl)
                } catch (t: Throwable) {
                    rethrowIfStop(t)
                    emptyList()
                }
                if (learnedSearchProven(
                        got, probeItem
                    )
                ) {
                    searchTemplate = template
                    break
                }
            }
        }
        leg(
            "search",
            if (searchTemplate.isNotBlank()) {
                LearnedLeg.PROVEN
            } else {
                LearnedLeg.NOT_PROVEN
            }
        )

        stage("Testing one episode…")
        var episodes: List<SEpisode> = emptyList()
        var detailsOk = false
        for (item in items.take(5)) {
            val anime = SAnime.create().apply {
                url = item.url
                this.title = item.title
                thumbnail_url = item.poster
            }
            val eps = try {
                probe.getEpisodeList(anime)
            } catch (t: Throwable) {
                rethrowIfStop(t)
                emptyList()
            }
            if (eps.isNotEmpty()) {
                episodes = eps
                // Details leg needs a real details
                // call, not episodes alone (P1).
                detailsOk = try {
                    val details =
                        probe.getAnimeDetails(anime)
                    !details.description.isNullOrBlank() ||
                        details.title != item.title ||
                        (details.thumbnail_url != null &&
                            details.thumbnail_url !=
                            item.poster)
                } catch (t: Throwable) {
                    rethrowIfStop(t)
                    false
                }
                break
            }
        }
        leg(
            "details",
            if (detailsOk) {
                LearnedLeg.PROVEN
            } else {
                LearnedLeg.NOT_PROVEN
            }
        )
        leg(
            "episodes",
            if (episodes.isNotEmpty()) {
                LearnedLeg.PROVEN
            } else {
                LearnedLeg.NOT_PROVEN
            }
        )

        stage("Testing servers…")
        var hosters: List<Hoster> = emptyList()
        if (episodes.isNotEmpty()) {
            hosters = try {
                probe.getHosterList(episodes.first())
            } catch (t: Throwable) {
                rethrowIfStop(t)
                emptyList()
            }
        }
        leg(
            "servers",
            if (hosters.isNotEmpty()) {
                LearnedLeg.PROVEN
            } else {
                LearnedLeg.NOT_PROVEN
            }
        )

        stage("Testing stream…")
        var streamOk = false
        var subtitleNote = ""
        var probeBlock = ""
        // One chosen deduped candidate peeked
        // once; next only on plain failure.
        // Expired/rate/DRM/login stop honestly,
        // never retry-hammer (sniffer sift).
        val probedShapes = mutableSetOf<String>()
        hosterLoop@ for (hoster in hosters.take(4)) {
            val videos = try {
                probe.getVideoList(hoster)
            } catch (t: Throwable) {
                rethrowIfStop(t)
                emptyList()
            }
            for (video in videos.take(2)) {
                val shape = runCatching {
                    val uri = java.net.URI(video.videoUrl)
                    (uri.host.orEmpty()) +
                        (uri.path.orEmpty())
                }.getOrDefault(video.videoUrl)
                if (!probedShapes.add(shape)) continue
                when (probeStreamKind(probe, video)) {
                    LearnedProbeKind.HLS,
                    LearnedProbeKind.DASH,
                    LearnedProbeKind.PROGRESSIVE -> {
                        streamOk = true
                        val track = video.subtitleTracks
                            .firstOrNull()
                        if (track != null &&
                            probeSubtitle(
                                probe, track.url
                            )
                        ) {
                            subtitleNote = video
                                .subtitleTracks
                                .joinToString(", ") {
                                    it.lang
                                }
                        }
                        break@hosterLoop
                    }
                    LearnedProbeKind.EXPIRED -> {
                        // One refused server never
                        // blocks probing the rest.
                        probeBlock =
                            "stream link expired " +
                                "or refused (403/410)"
                    }
                    LearnedProbeKind.RATE_LIMITED -> {
                        probeBlock =
                            "rate limited (429) — wait"
                        break@hosterLoop
                    }
                    LearnedProbeKind.DRM -> {
                        probeBlock = "DRM protected"
                        break@hosterLoop
                    }
                    LearnedProbeKind.LOGIN -> {
                        probeBlock = "login required"
                        break@hosterLoop
                    }
                    else -> Unit
                }
            }
        }
        if (probeBlock.isNotBlank()) {
            stage("Stream not proven — $probeBlock")
        }
        leg(
            "stream",
            if (streamOk) {
                LearnedLeg.PROVEN
            } else {
                LearnedLeg.NOT_PROVEN
            }
        )
        legs["subtitles"] = when {
            subtitleNote.isNotBlank() ->
                LearnedLeg.PROVEN.name
            hosters.any {
                it.hosterName.contains(
                    "hard sub", true
                )
            } -> "HARD_SUB"
            else -> LearnedLeg.NOT_PROVEN.name
        }
        // Merge observe-only capture shapes earned
        // during Unlock into the recipe (GET only).
        val captureId = learnedSourceId(domain)
        val apiTemplates = (
            LearnedCapture.apiTemplatesFor(captureId) +
                LearnedCapture
                    .diffTemplatesFor(captureId)
            ).distinct()
        val embedHosts = LearnedCapture
            .embedHostsFor(captureId)
        val captureNote = LearnedCapture
            .noteFor(captureId)
        if (captureNote.isNotBlank()) {
            stage(captureNote)
        }
        // Portal only when the site catalog stays
        // opaque but search/episodes/servers/
        // stream are proven. Honest label, the
        // catalog leg itself stays not proven.
        val portalMode = if (
            legs["catalog"] !=
            LearnedLeg.PROVEN.name &&
            legs["search"] == LearnedLeg.PROVEN.name &&
            legs["episodes"] ==
            LearnedLeg.PROVEN.name &&
            legs["servers"] == LearnedLeg.PROVEN.name &&
            legs["stream"] == LearnedLeg.PROVEN.name
        ) {
            "ANILIST"
        } else {
            ""
        }
        val label = learnedStatusLabel(legs, portalMode)
        val verdict = when {
            label == "Working" ->
                "Working — catalogue to stream proved"
            label.startsWith("AniList portal") ->
                "AniList portal — site catalogue " +
                    "not learned, stream proved " +
                    "through learned search"
            label.startsWith("Working") ->
                "$label — stream proved, " +
                    "search not proved"
            legs["stream"] ==
                LearnedLeg.PROVEN.name ->
                "Added, stream proven — repair " +
                    "needed for the missing legs"
            hosters.isNotEmpty() ->
                "Added, stream not proven — servers " +
                    "answer, playable stream not proved"
            episodes.isNotEmpty() ->
                "Added, stream not proven — episodes " +
                    "learned, servers not proved"
            realShows == 0 ->
                "Added, catalogue not learned yet — " +
                    "Unlock site, play an episode " +
                    "once, then Repair"
            else ->
                "Added, stream not proven — catalogue " +
                    "learned only"
        } + " · " + learnedSubtitleLabel(legs)
        stage(verdict)
        val profile = draft.copy(
            displayName = displayName,
            catalogUrl = catalogUrl,
            searchTemplate = searchTemplate,
            archetype = kind.name,
            legs = legs,
            verdict = verdict,
            lastTestedAt = System.currentTimeMillis(),
            stageLines = stages,
            apiTemplates = apiTemplates,
            embedHosts = embedHosts,
            captureNote = captureNote,
            serverNames = LearnedCapture
                .serverNamesFor(captureId),
            portalMode = portalMode,
            serverPreference = LearnedCapture
                .serverNamesFor(captureId)
                .firstOrNull().orEmpty(),
            subDubPreference = "",
            uaProfile = "",
            apiTemplatePhases = LearnedCapture
                .apiTemplatePhasesFor(captureId)
        )
        return Result(
            profile,
            LearnedSource(
                context.applicationContext, profile
            )
        )
    }

    /** Subtitle proof: fetch head, must look like
     *  a subtitle file. Regex alone never proves. */
    private suspend fun probeSubtitle(
        source: LearnedSource,
        url: String
    ): Boolean = withContext(Dispatchers.IO) {
        // Signed/single-use links are re-derived
        // at play, never peeked (probe guard).
        if (learnedUrlLooksSigned(url)) {
            return@withContext false
        }
        try {
            val request = Request.Builder().url(url)
                .headers(source.headers)
                .header("Range", "bytes=0-4095")
                .build()
            source.client.newCall(request).execute()
                .use { response ->
                    if (!response.isSuccessful) {
                        return@use false
                    }
                    val head = response.body
                        ?.byteStream()?.use { stream ->
                            val buffer = ByteArray(4096)
                            val read = stream.read(buffer)
                            if (read > 0) {
                                String(
                                    buffer, 0, read,
                                    Charsets.UTF_8
                                )
                            } else {
                                ""
                            }
                        }.orEmpty()
                    classifyProbeHead(
                        response.code,
                        response.header(
                            "Content-Type"
                        ).orEmpty(),
                        head
                    ) == LearnedProbeKind.SUBTITLE
                }
        } catch (e: kotlinx.coroutines
                .CancellationException) {
            throw e
        } catch (t: Throwable) {
            false
        }
    }

    /** Manifest probe: bounded Range head,
     *  magic first, content type second.
     *  Signed candidates refused inside the
     *  probe itself. Never downloads media. */
    private suspend fun probeStreamKind(
        source: LearnedSource,
        video: Video
    ): LearnedProbeKind = withContext(Dispatchers.IO) {
        if (learnedUrlLooksSigned(video.videoUrl)) {
            return@withContext
                LearnedProbeKind.UNRECOGNISED
        }
        try {
            val builder = Request.Builder()
                .url(video.videoUrl)
                .headers(
                    video.headers ?: source.headers
                )
                .header("Range", "bytes=0-8191")
            source.client.newCall(builder.build())
                .execute().use { response ->
                    val type = response.header(
                        "Content-Type"
                    ).orEmpty().lowercase()
                    val buffer = ByteArray(4096)
                    val read = response.body
                        ?.byteStream()
                        ?.read(buffer) ?: 0
                    val head = if (read > 0) {
                        String(
                            buffer, 0, read,
                            Charsets.UTF_8
                        )
                    } else {
                        ""
                    }
                    val kind = classifyProbeHead(
                        response.code, type, head
                    )
                    when {
                        kind !=
                            LearnedProbeKind
                                .UNRECOGNISED -> kind
                        // Progressive file: video
                        // content type on a media
                        // extension. Octet-stream
                        // alone proves nothing.
                        response.isSuccessful &&
                            type.startsWith("video/") &&
                            learnedStreamScore(
                                video.videoUrl
                            ) >= 70 ->
                            LearnedProbeKind.PROGRESSIVE
                        else ->
                            LearnedProbeKind
                                .UNRECOGNISED
                    }
                }
        } catch (e: kotlinx.coroutines
                .CancellationException) {
            throw e
        } catch (t: Throwable) {
            LearnedProbeKind.UNRECOGNISED
        }
    }
}
