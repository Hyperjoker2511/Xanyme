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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup

// ============================================================
// Add site (Beta) — learned source interpreter + learner
// Owns: browse/search/details/episodes/servers/stream for
// a learned profile, six-leg test-drive before Working
// Must never break: our network road only (scoped client,
// domain profile, cookies, UA), 429 never Unlock, stream
// not proven never Working, zero overhead when not learning;
// legs are independent (catalog 0 never starves stream),
// capture seed proposes, re-derivation proves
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

/**
 * One fresh POST replay through the scoped road.
 * Bounded read, plain stop words: 403/429 named
 * so the caller stops and falls back honestly.
 */
internal suspend fun learnedPostFetch(
    source: AnimeHttpSource,
    shape: LearnedPostShape,
    body: String,
    referer: String
): String = withContext(Dispatchers.IO) {
    val requestBody = body.toRequestBody(
        shape.contentType.toMediaTypeOrNull()
    )
    val builder = Request.Builder()
        .url(shape.url)
        .headers(source.headers)
        .post(requestBody)
    if (referer.isNotBlank()) {
        builder.header("Referer", referer)
    }
    source.client.newCall(builder.build()).execute()
        .use { response ->
            val text = response.body?.byteStream()
                ?.use { stream ->
                    val buffer = ByteArray(64 * 1024)
                    val out =
                        java.io.ByteArrayOutputStream()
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
                        "POST replay rate " +
                            "limited (429) — wait"
                    )
                response.code == 403 -> throw
                    LearnedSiteException(
                        "POST replay refused " +
                            "(403) — assisted/" +
                            "portal road stands"
                    )
                response.code >= 400 -> throw
                    LearnedSiteException(
                        "POST replay HTTP " +
                            response.code
                    )
                else -> text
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


// LearnedCapture lives in LearnedCapture.kt (split 1.22.60).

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
    profile: LearnedProfile
) : AnimeHttpSource() {
    var profile: LearnedProfile = profile
        private set

    override val name: String = profile.displayName
        .ifBlank { learnedDisplayName(profile.domain, "") }
    override val lang: String = "multi"
    override val id: Long = learnedSourceId(profile.domain)
    override val supportsLatest: Boolean = true

    // Bounded road (1.22.64): one hung learned
    // request dies in 20s, never minutes of
    // "Learning…" (owner AnimeGG relearn stuck).
    override val client: okhttp3.OkHttpClient
        by lazy {
            network.scopedSourceClient(id)
                .newBuilder()
                // Own dispatcher: Cancel learning
                // cancels only this learned road,
                // never repo sources sharing the
                // base client (1.22.64).
                .dispatcher(okhttp3.Dispatcher())
                .connectTimeout(
                    10, java.util.concurrent
                        .TimeUnit.SECONDS
                )
                .readTimeout(
                    10, java.util.concurrent
                        .TimeUnit.SECONDS
                )
                .callTimeout(
                    20, java.util.concurrent
                        .TimeUnit.SECONDS
                )
                .build()
        }

    // Stated base only: the scoped-client interceptor
    // rewrites to the effective domain, and Unlock
    // applies effectiveBase itself. Returning the
    // effective base here poisoned the domain panel
    // (old==new after Set main, reviewer P0).
    override val baseUrl: String
        get() = profile.baseUrl

    val statedBaseUrl: String get() = profile.baseUrl

    // Recipe evidence earned during THIS run's
    // successful re-derives (1.22.61): JSON key
    // names by role, and the last template URL
    // that answered (memory only, never persisted
    // or reported) for the cookie-required test.
    internal val fieldMapEvidence =
        mutableMapOf<String, String>()
    internal var lastSuccessfulTemplateUrl: String =
        ""
    // Learn deadline (1.22.64 reviewer P1):
    // template walks inside one leg check it too.
    @Volatile
    internal var learnDeadlineMs: Long = 0L
    // Cold replay (1.22.65 P1): when true, every
    // road reads ONLY the persisted recipe in
    // [profile] — capture memory is invisible,
    // exactly like after close/reopen. Capture
    // proposes, cold replay proves.
    @Volatile
    internal var coldReplayOnly: Boolean = false
    internal fun pastLearnDeadline(): Boolean =
        learnDeadlineMs > 0L &&
            System.currentTimeMillis() >
            learnDeadlineMs
    // Resolve reuse (1.22.63): embed hoster lists
    // per episode, memory only. Direct/signed
    // video lists are never cached — fresh every
    // play, seek/expiry honesty kept.
    private val hosterCache =
        java.util.concurrent.ConcurrentHashMap<
            String, List<Hoster>>()
    private val embedVideoCache =
        java.util.concurrent.ConcurrentHashMap<
            String, List<Video>>()
    private val episodeCache =
        java.util.concurrent.ConcurrentHashMap<
            String, List<SEpisode>>()

    internal fun noteFieldMap(body: String) {
        for ((role, key) in
            learnedFieldMapFromJson(body)) {
            fieldMapEvidence.putIfAbsent(role, key)
        }
    }

    /** Real play proved the stream: persist the
     *  leg so Working survives restart. */
    fun markStreamProven(assisted: Boolean = false) {
        // Assisted is sticky (reviewer P0): a real
        // assisted play ticking through the player
        // must never upgrade itself to plain
        // native/Working. Only a relearn whose
        // native stream leg re-derives clears it.
        val effectiveAssisted = assisted ||
            profile.assistedStream
        val subtitlesSeen =
            profile.seedSubtitleSeen ||
                profile.seedSubtitleHosts
                    .isNotEmpty()
        if (profile.streamProven &&
            profile.assistedStream ==
            effectiveAssisted &&
            (!subtitlesSeen ||
                profile.legs["subtitles"] ==
                LearnedLeg.PROVEN.name)
        ) {
            return
        }
        runCatching {
            var legs = profile.legs +
                ("stream" to LearnedLeg.PROVEN.name)
            if (subtitlesSeen) {
                legs = legs + ("subtitles" to
                    LearnedLeg.PROVEN.name)
            }
            val tiers = learnedLegTiers(
                legs, profile.portalMode,
                learnedPostLegNames(profile.postRoads),
                effectiveAssisted, profile.nextRoad
            )
            // True-pass verdict update (P2): real
            // play changes the saved verdict now,
            // session/seed remembered, no repeat
            // Unlock loop asking again.
            val updated = profile.copy(
                legs = legs,
                assistedStream = effectiveAssisted,
                legTiers = tiers.mapValues {
                    it.value.name
                },
                seedStreamSeen = true,
                verdict = learnedTierVerdict(
                    legs, tiers, profile.portalMode,
                    profile.displayName
                ) + " · " +
                    learnedSubtitleLabel(legs)
            )
            profile = updated
            LearnedStore.save(context, updated)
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
        if (items.isEmpty()) {
            // Captured SEARCH API road answers JSON,
            // not HTML cards.
            items = parseJsonCatalogText(html, baseUrl)
            if (items.isNotEmpty()) noteFieldMap(html)
        }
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

    /** Ranked templates for one leg (1.22.61):
     *  phase match, placeholder fillability, host
     *  lineage, structural kind words, selected
     *  server binding. Every skipped template
     *  leaves a plain evidence line for Copy
     *  report. A catalog road is never fetched
     *  as servers; unknown phase stays usable. */
    private fun templatesFor(
        leg: String,
        phases: Set<LearnedCapturePhase>,
        fillable: Set<String>
    ): List<String> {
        val fromProfile = profile.apiTemplates.map {
            template ->
                val phase = profile.apiTemplatePhases[
                    template
                ]?.let {
                    runCatching {
                        LearnedCapturePhase.valueOf(it)
                    }.getOrNull()
                } ?: LearnedCapturePhase.UNKNOWN
                TemplateEvidence(
                    template = template,
                    phase = phase,
                    host = runCatching {
                        java.net.URI(template).host
                            .orEmpty().lowercase()
                    }.getOrDefault("")
                )
        }
        // Capture evidence first: its lineage
        // wins the dedupe over the bare profile
        // copy of the same template.
        val evidence = if (coldReplayOnly) {
            fromProfile
        } else {
            LearnedCapture.templateEvidenceFor(id) +
                fromProfile
        }
        val statedHosts = (
            profile.embedHosts +
                (if (coldReplayOnly) {
                    emptyList()
                } else {
                    LearnedCapture.embedHostsFor(id) +
                        LearnedCapture.shapesFor(id)
                            .map { it.host }
                }) +
                profile.serverHosts.values
                    .flatMap { it.split(',') }
            ).map { it.trim().lowercase() }
            .filter { it.isNotBlank() }.toSet()
        val ranked = rankLearnedTemplates(
            evidence = evidence,
            leg = leg,
            wantedPhases = phases,
            fillable = fillable,
            domain = profile.domain,
            statedHosts = statedHosts,
            selectedServer = profile.seedServer
                .ifBlank {
                    if (coldReplayOnly) {
                        ""
                    } else {
                        LearnedCapture
                            .selectedServerFor(id)
                    }
                }
        )
        LearnedCapture.recordSynthesisEvidence(
            id, ranked.skipLines
        )
        return ranked.usable
    }

    /**
     * Guarded POST replay (1.22.62): one fresh
     * POST per recorded shape for [leg], exact
     * captured host only, never to a mirror
     * (effective domain must still be the stated
     * domain), stop on 403/429, response judged
     * by the same structural gates as GET.
     * Shape proposes, replay proves.
     */
    internal suspend fun postReplayBodies(
        leg: String,
        values: Map<String, String>,
        referer: String
    ): List<String> {
        val shapes = (
            profile.postShapes +
                (if (coldReplayOnly) {
                    emptyList()
                } else {
                    LearnedCapture.postShapesFor(id)
                })
            ).distinct()
            .mapNotNull { LearnedPostShape.decode(it) }
            .filter { it.leg == leg && it.replayable }
            .take(3)
        if (shapes.isEmpty()) return emptyList()
        // POST never replays to a mirror/clone:
        // only while effective == stated domain.
        val effective = SourceDomain.effectiveBase(
            id, profile.baseUrl
        )
        val effectiveHost = runCatching {
            java.net.URI(effective.orEmpty()).host
                .orEmpty().lowercase()
        }.getOrDefault("")
        if (effectiveHost.isNotBlank() &&
            effectiveHost != profile.domain &&
            !effectiveHost.endsWith(
                "." + profile.domain
            )
        ) {
            LearnedCapture.recordSynthesisEvidence(
                id,
                listOf(
                    "POST replay skipped: mirror " +
                        "active, POST stays on " +
                        "the captured host"
                )
            )
            return emptyList()
        }
        val out = mutableListOf<String>()
        for (shape in shapes) {
            if (pastLearnDeadline()) break
            val body = learnedPostReplayBody(
                shape, values
            ) ?: continue
            val host = runCatching {
                java.net.URI(shape.url).host
                    .orEmpty().lowercase()
            }.getOrDefault("")
            if (host != profile.domain &&
                !host.endsWith("." + profile.domain)
            ) {
                continue
            }
            val answer = try {
                learnedPostFetch(
                    this, shape, body, referer
                )
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                if ("429" in msg ||
                    "403" in msg ||
                    t is kotlinx.coroutines
                        .CancellationException
                ) {
                    // Stop: no hammering, no Unlock
                    // loop. Caller falls back to
                    // assisted/portal/terminal.
                    LearnedCapture
                        .recordSynthesisEvidence(
                            id,
                            listOf(
                                "POST replay " +
                                    "stopped for " +
                                    leg + ": " +
                                    msg.take(80)
                            )
                        )
                    if ("429" in msg) throw t
                    return out
                }
                null
            }
            if (answer != null) {
                noteFieldMap(answer)
                out += answer
            }
        }
        return out
    }

    internal suspend fun capturedCatalogItems(
        referer: String
    ): List<LearnedItem> {
        // Catalog leg: HOME shapes only (search
        // shapes belong to the search leg), ranked,
        // placeholders unfillable here are skipped
        // with evidence, never silently.
        val templates = templatesFor(
            "catalog",
            setOf(LearnedCapturePhase.HOME),
            emptySet()
        )
        for (template in templates) {
            if (pastLearnDeadline()) break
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
                } else {
                    noteFieldMap(body)
                    parseJsonCatalogText(body, baseUrl)
                        .ifEmpty {
                            parseLearnedCatalog(
                                body, baseUrl
                            )
                        }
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
                lastSuccessfulTemplateUrl = url
                return got
            }
        }
        // POST catalog shape replay, same gates.
        for (body in postReplayBodies(
            "catalog", emptyMap(), referer
        )) {
            val got = parseJsonCatalogText(
                body, baseUrl
            ).ifEmpty {
                parseLearnedCatalog(body, baseUrl)
            }
            if (learnedRealShowCount(got) >= 3) {
                return got
            }
        }
        return emptyList()
    }

    /** Captured SEARCH templates, ranked, for
     *  the learner's independent search leg. */
    internal fun capturedSearchTemplates(
    ): List<String> = templatesFor(
        "search",
        setOf(LearnedCapturePhase.SEARCH),
        setOf("query")
    ).filter { "{query}" in it }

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

    /** The played seed episode as one browse
     *  entry (assisted road). Title from slug/id
     *  shape only; never invented art. */
    private fun seedAnime(): SAnime? {
        if (!profile.assistedStream &&
            profile.portalMode != "ANILIST") return null
        val url = profile.seedPageUrl
            .takeIf { it.isNotBlank() } ?: return null
        val (_, slug, ep) = learnedSeedIds(url)
        val episode = profile.seedEpisode
            .ifBlank { ep }
        val title = profile.seedTitle.ifBlank {
            slug.replace('-', ' ')
                .replace('_', ' ').trim()
                .replaceFirstChar { it.uppercase() }
                .ifBlank { "Played episode" }
        } + if (episode.isNotBlank() &&
            "episode" !in profile.seedTitle
                .lowercase()
        ) {
            " · Episode $episode"
        } else {
            ""
        }
        return SAnime.create().apply {
            this.url = url
            this.title = title
            thumbnail_url = profile.seedPoster
                .takeIf { it.isNotBlank() }
            initialized = false
        }
    }

    /** Assisted/portal browse (1.22.64): when the
     *  site catalogue itself never worked, browse
     *  is seed + AniList first — never a native
     *  catalogue walk, never search guesses, and
     *  a failed title never jumps over the seed. */
    private val assistedBrowse: Boolean
        get() = (profile.assistedStream ||
            profile.portalMode == "ANILIST") &&
            !profile.catalogProven

    override suspend fun getPopularAnime(
        page: Int
    ): AnimesPage {
        if (assistedBrowse) {
            return assistedBrowsePage(page)
        }
        val own = try {
            catalogPage(
                profile.catalogUrl.ifBlank { baseUrl }
            )
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines
                    .CancellationException) throw t
            seedAnime()?.let {
                return AnimesPage(listOf(it), false)
            }
            throw t
        }
        if (own.animes.isNotEmpty()) return own
        seedAnime()?.let {
            return AnimesPage(listOf(it), false)
        }
        return own
    }

    /** AniList portal entry (P2): listed with
     *  real AniList title/poster and resolved
     *  through the assisted road — never dropped
     *  just because native search is unproven,
     *  never a fake end-of-list. The assisted
     *  page is the site search for the exact
     *  title when a search road is known, else
     *  the site home where the viewer picks. */
    private fun portalAnime(
        title: String,
        poster: String?,
        aniListId: Int
    ): SAnime {
        val target = if (
            profile.searchTemplate.isNotBlank()
        ) {
            learnedSearchUrl(
                profile.searchTemplate, title
            )
        } else {
            baseUrl
        }
        return SAnime.create().apply {
            url = target + "#portal=" + aniListId +
                "&title=" +
                java.net.URLEncoder.encode(
                    title, "UTF-8"
                )
            this.title = title
            thumbnail_url = poster
            initialized = false
        }
    }

    private suspend fun assistedBrowsePage(
        page: Int
    ): AnimesPage {
        val out = mutableListOf<SAnime>()
        // The episode the user actually played is
        // always first and always reachable.
        if (page <= 1) {
            seedAnime()?.let { out += it }
        }
        if (profile.portalMode != "ANILIST") {
            return AnimesPage(out, false)
        }
        // Browse AniList, resolve each title exact
        // through the site's own search road. No
        // match = skipped, never a wrong show, and
        // one title failing never ends the page.
        val portalDeadlineMs =
            System.currentTimeMillis() + 8_000L
        val trending = try {
            kotlinx.coroutines.withTimeoutOrNull(
                5_000L
            ) {
                AniListApi.trending(page, 12)
            } ?: return AnimesPage(out, false)
        } catch (e: kotlinx.coroutines
                .CancellationException) {
            throw e
        } catch (t: Throwable) {
            return AnimesPage(out, false)
        }
        // Real catalog like an extension (owner
        // gate 3): a full page of real AniList
        // titles/posters, seed first on page 1 —
        // never seed-only. Native exact resolve
        // is attempted only for the first few
        // and only when a search road is proven;
        // the rest list as assisted entries.
        var resolveBudget = if (
            profile.legs["search"] ==
            LearnedLeg.PROVEN.name ||
            profile.searchTemplate.isNotBlank()
        ) {
            4
        } else {
            0
        }
        for (media in trending.take(12)) {
            val titles = listOfNotNull(
                media.title?.english,
                media.title?.romaji
            ).map { cleanLearnedTitle(it) }
                .filter { it.isNotBlank() }
                .distinct()
            var resolved: SAnime? = null
            var stop = false
            val tryNative = resolveBudget > 0
            if (tryNative) resolveBudget--
            for (title in if (tryNative) {
                titles
            } else {
                emptyList()
            }) {
                val remainingMs = portalDeadlineMs -
                    System.currentTimeMillis()
                if (remainingMs < 500L) {
                    stop = true
                    break
                }
                val found = try {
                    kotlinx.coroutines
                        .withTimeoutOrNull(
                            remainingMs
                        ) {
                            getSearchAnime(
                                1, title,
                                AnimeFilterList()
                            ).animes
                        } ?: emptyList()
                } catch (e: kotlinx.coroutines
                        .CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    val msg = t.message.orEmpty()
                    if ("429" in msg ||
                        "cf-mitigated" in msg
                    ) {
                        // Rate limit / check: stop
                        // asking, keep seed + what
                        // already resolved.
                        stop = true
                    }
                    emptyList()
                }
                if (stop) break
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
            } else if (titles.isNotEmpty()) {
                // Native search did not resolve it:
                // list it anyway, assisted road.
                val entry = portalAnime(
                    titles.first(),
                    media.coverImage?.large,
                    media.id
                )
                if (out.none {
                        it.url == entry.url
                    }
                ) {
                    out += entry
                }
            }
            if (stop) break
        }
        // More AniList pages exist while AniList
        // keeps answering full pages — never a
        // fake end-of-list after the seed.
        return AnimesPage(
            out, trending.size >= 12
        )
    }

    override suspend fun getLatestUpdates(
        page: Int
    ): AnimesPage = getPopularAnime(page)

    override suspend fun getSearchAnime(
        page: Int,
        query: String,
        filters: AnimeFilterList
    ): AnimesPage {
        // Search leg: captured SEARCH shapes first
        // (ranked), then the learned template, then
        // static common templates.
        val captured = templatesFor(
            "search",
            setOf(LearnedCapturePhase.SEARCH),
            setOf("query")
        ).filter { "{query}" in it }
        // Static search guesses only when search
        // itself already works here. On an
        // assisted/portal site they are wasted
        // calls and a guess 404 must never become
        // the page the user sees (1.22.64).
        val guesses = if (assistedBrowse ||
            profile.legs["search"] !=
            LearnedLeg.PROVEN.name &&
            (profile.assistedStream ||
                profile.portalMode == "ANILIST")
        ) {
            emptyList()
        } else {
            learnedSearchTemplates(baseUrl)
        }
        val templates = (
            captured +
                listOf(profile.searchTemplate)
                    .filter { it.isNotBlank() } +
                guesses
            ).distinct()
        var lastError: Throwable? = null
        for (template in templates) {
            try {
                val result = catalogPage(
                    if ("{query}" in template &&
                        !template.startsWith(baseUrl)
                    ) {
                        fillCapturedTemplate(
                            template, "", "", "",
                            query = query
                        )
                    } else {
                        learnedSearchUrl(
                            template, query
                        )
                    },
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
        // POST search shape replay, exact query.
        for (body in postReplayBodies(
            "search",
            mapOf("query" to query),
            baseUrl
        )) {
            val items = parseJsonCatalogText(
                body, baseUrl
            ).ifEmpty {
                parseLearnedCatalog(body, baseUrl)
            }
            val words = query.lowercase()
                .split(' ', '-', ':')
                .filter { it.length >= 3 }
            val matched = items.filter { item ->
                words.any {
                    it in item.title.lowercase()
                }
            }
            if (matched.isNotEmpty()) {
                return AnimesPage(
                    matched.map { itemToAnime(it) },
                    false
                )
            }
        }
        // Assisted/portal search: native road
        // gave nothing, so AniList titles that
        // match the query list as assisted
        // entries (P2/P4) — search inside an
        // assisted source still works, exact
        // query words only, never wrong shows.
        if (assistedBrowse ||
            profile.assistedStream ||
            profile.portalMode == "ANILIST"
        ) {
            val words = query.lowercase()
                .split(' ', '-', ':')
                .filter { it.length >= 3 }
            val found = try {
                kotlinx.coroutines
                    .withTimeoutOrNull(5_000L) {
                        AniListApi.search(
                            query, page, 12
                        ).first
                    }.orEmpty()
            } catch (e: kotlinx.coroutines
                    .CancellationException) {
                throw e
            } catch (t: Throwable) {
                emptyList()
            }
            val entries = found.filter { media ->
                val names = listOfNotNull(
                    media.title?.english,
                    media.title?.romaji
                )
                words.isEmpty() || names.any {
                    name ->
                    words.all {
                        it in name.lowercase()
                    }
                }
            }.map { media ->
                portalAnime(
                    media.title?.english
                        ?: media.title?.romaji
                        .orEmpty(),
                    media.coverImage?.large,
                    media.id
                )
            }.filter { it.title.isNotBlank() }
            if (entries.isNotEmpty()) {
                return AnimesPage(entries, false)
            }
            val seed = seedAnime()
            if (seed != null && words.any {
                    it in seed.title.lowercase()
                }
            ) {
                return AnimesPage(
                    listOf(seed), false
                )
            }
            return AnimesPage(emptyList(), false)
        }
        lastError?.let { throw it }
        return AnimesPage(emptyList(), false)
    }

    override suspend fun getAnimeDetails(
        anime: SAnime
    ): SAnime {
        val url = anime.url
        if ("#portal=" in url) {
            return SAnime.create().apply {
                this.url = url
                title = anime.title
                thumbnail_url = anime.thumbnail_url
                description = "Plays with help — " +
                    "open the episode and pick " +
                    "it on the site page."
                initialized = true
            }
        }
        if ((profile.assistedStream ||
                profile.portalMode == "ANILIST") &&
            url == profile.seedPageUrl) {
            // SPA shell states nothing native; the
            // seed entry itself is the details.
            return SAnime.create().apply {
                this.url = url
                title = anime.title
                thumbnail_url = anime.thumbnail_url
                description = "Plays with help — " +
                    "episodes resolve with help " +
                    "on the site page."
                initialized = true
            }
        }
        val (status, html) = try {
            val got = learnedFetch(this, url)
            learnedThrowIfBlocked(
                got.second, got.first, url
            )
            got
        } catch (t: Throwable) {
            // Universal 404 (owner: not only
            // Anistream): assisted/portal details
            // never die on a guessed route — the
            // entry itself is the details, episodes
            // resolve with help on the site page.
            val msg = t.message.orEmpty()
            if ((profile.assistedStream ||
                    profile.portalMode ==
                    "ANILIST") &&
                "429" !in msg &&
                t !is kotlinx.coroutines
                    .CancellationException
            ) {
                return SAnime.create().apply {
                    this.url = url
                    title = anime.title
                    thumbnail_url =
                        anime.thumbnail_url
                    description =
                        "Plays with help — " +
                            "episodes resolve " +
                            "with help on the " +
                            "site page."
                    initialized = true
                }
            }
            throw t
        }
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
        if (out.description.isNullOrBlank()) {
            // Details leg: captured DETAILS JSON
            // road when the HTML shell states no
            // synopsis. Re-derived, never capture.
            capturedDetails(url)?.let { found ->
                if (out.description.isNullOrBlank()) {
                    out.description =
                        found.description
                }
                if (out.thumbnail_url.isNullOrBlank()) {
                    out.thumbnail_url =
                        found.thumbnail_url
                }
                if (found.title.isNotBlank() &&
                    out.title == anime.title
                ) {
                    out.title = found.title
                }
            }
        }
        out.initialized = true
        return out
    }

    /** Details through captured DETAILS/EPISODE
     *  JSON shapes: title/synopsis/poster keys
     *  actually stated in the answer. */
    private suspend fun capturedDetails(
        animeUrl: String
    ): SAnime? {
        val templates = templatesFor(
            "details",
            setOf(
                LearnedCapturePhase.DETAILS,
                LearnedCapturePhase.EPISODE
            ),
            setOf("id", "slug", "ep")
        )
        val (showId, slug, _) =
            learnedSeedIds(animeUrl)
        for (template in templates) {
            val url = fillCapturedTemplate(
                template, showId, slug, "1"
            )
            if ("{" in url ||
                learnedUrlLooksSigned(url)
            ) {
                continue
            }
            val found = try {
                val (status, body) = learnedFetch(
                    this, url, animeUrl
                )
                learnedThrowIfBlocked(body, status, url)
                val kind = classifyLearnedJson(
                    body, baseUrl
                )
                if (kind == LearnedJsonKind.CATALOG ||
                    kind == LearnedJsonKind.SERVERS
                ) {
                    null
                } else {
                    noteFieldMap(body)
                    parseCapturedDetailsJson(body)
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
                null
            }
            if (found != null &&
                (!found.description.isNullOrBlank() ||
                    !found.thumbnail_url
                        .isNullOrBlank())
            ) {
                lastSuccessfulTemplateUrl = url
                return found
            }
        }
        return null
    }

    override suspend fun getEpisodeList(
        anime: SAnime
    ): List<SEpisode> {
        if ("#portal=" in anime.url) {
            return listOf(SEpisode.create().apply {
                url = anime.url
                name = "Play with help"
                episode_number = 1f
            })
        }
        episodeCache[anime.url]?.let { return it }
        // Finish plain (owner Naruto stuck
        // loading): extra roads stop at the
        // deadline and the page offers Retry,
        // never infinite loading.
        val deadlineMs = System.currentTimeMillis() +
            30_000L
        fun pastDeadline() =
            System.currentTimeMillis() > deadlineMs
        val html = try {
            val (status, body) =
                learnedFetch(this, anime.url)
            learnedThrowIfBlocked(body, status, anime.url)
            body
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines
                    .CancellationException) throw t
            val msg = t.message.orEmpty()
            if ("429" in msg ||
                "cf-mitigated" in msg) throw t
            if (!profile.assistedStream) throw t
            ""
        }
        var episodes = if (html.isBlank()) {
            emptyList()
        } else {
            parseLearnedEpisodes(html, baseUrl)
        }
        if (episodes.isEmpty() &&
            !pastDeadline()) {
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
        if (episodes.isEmpty() &&
            !pastDeadline()) {
            episodes = capturedEpisodes(anime.url)
        }
        if (episodes.isEmpty() &&
            !pastDeadline()) {
            val (showId, slug, _) =
                learnedSeedIds(anime.url)
            for (body in postReplayBodies(
                "episodes",
                mapOf(
                    "id" to showId,
                    "slug" to slug
                ),
                anime.url
            )) {
                episodes = parseJsonEpisodes(
                    body, anime.url
                ).ifEmpty {
                    parseLearnedEpisodes(
                        body, baseUrl
                    )
                }
                if (episodes.isNotEmpty()) break
            }
        }
        if (episodes.isEmpty() &&
            (profile.assistedStream ||
                profile.portalMode == "ANILIST")) {
            // Any assisted show: one episode entry
            // at its exact page; assisted resolve
            // opens it and the viewer picks the
            // episode/server there. Never 404/empty
            // dead-end (universal, 1.22.64).
            val (_, _, epNum) =
                learnedSeedIds(anime.url)
            return listOf(SEpisode.create().apply {
                url = anime.url
                name = if (epNum.isNotBlank()) {
                    "Episode $epNum"
                } else {
                    "Played episode"
                }
                episode_number =
                    epNum.toFloatOrNull() ?: 1f
            })
        }
        if (episodes.isEmpty() && pastDeadline()) {
            throw LearnedSiteException(
                "Episodes took too long to " +
                    "load — tap Retry"
            )
        }
        val out = episodes.map { ep ->
            SEpisode.create().apply {
                url = ep.url
                name = ep.name
                episode_number = ep.number
            }
        }
        if (out.isNotEmpty()) {
            if (episodeCache.size >= 8) {
                episodeCache.clear()
            }
            episodeCache[anime.url] = out
        }
        return out
    }

    /** Episodes through captured GET API shapes
     *  (SPA details shell states none). */
    private suspend fun capturedEpisodes(
        animeUrl: String
    ): List<LearnedEpisode> {
        val templates = templatesFor(
            "episodes",
            setOf(
                LearnedCapturePhase.DETAILS,
                LearnedCapturePhase.EPISODE
            ),
            setOf("id", "slug", "ep")
        )
        val (showId, slug, _) =
            learnedSeedIds(animeUrl)
        for (template in templates) {
            if (pastLearnDeadline()) break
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
                } else {
                    noteFieldMap(body)
                    parseLearnedEpisodes(body, baseUrl)
                        .ifEmpty {
                            parseJsonEpisodes(
                                body, animeUrl
                            )
                        }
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
            if (got.isNotEmpty()) {
                lastSuccessfulTemplateUrl = url
                return got
            }
        }
        return emptyList()
    }

    /** Servers: direct streams stated on the episode
     *  page carry their videos; embed iframes become
     *  lazy hosters resolved on tap (one hop). */
    private fun assistedHosters(
        episodeUrl: String
    ): List<Hoster> {
        val names = (
            profile.serverNames +
                (if (coldReplayOnly) {
                    emptyList()
                } else {
                    LearnedCapture
                        .serverNamesFor(id)
                })
            ).distinct().take(8)
            .ifEmpty { listOf("Server") }
        val side = profile.subDubPreference
        return names.map { server ->
            Hoster(
                hosterUrl = episodeUrl +
                    "#assisted=" +
                    java.net.URLEncoder.encode(
                        server, "UTF-8"
                    ) + "&side=" +
                    java.net.URLEncoder.encode(
                        side, "UTF-8"
                    ),
                hosterName = listOf(
                    server, side, "With help"
                ).filter { it.isNotBlank() }
                    .joinToString(" · "),
                lazy = true
            )
        }
    }

    override suspend fun getHosterList(
        episode: SEpisode
    ): List<Hoster> {
        if ("#portal=" in episode.url) {
            return assistedHosters(episode.url)
        }
        // No dead-embed cache pin on assisted
        // sites (P2): embeds that stated nothing
        // must not block the assisted road for
        // the whole session.
        if (!profile.assistedStream) {
            hosterCache[episode.url]?.let {
                return it
            }
        }
        val html = try {
            val (status, body) =
                learnedFetch(this, episode.url)
            learnedThrowIfBlocked(
                body, status, episode.url)
            body
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines
                    .CancellationException) throw t
            val msg = t.message.orEmpty()
            if ("429" in msg ||
                "cf-mitigated" in msg) throw t
            if (!profile.assistedStream &&
                profile.serverNames.isEmpty()) throw t
            ""
        }
        val stated = if (html.isBlank()) {
            emptyList()
        } else {
            parseLearnedStreams(html, baseUrl)
        }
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
        // Direct streams first: Play starts on a
        // stated stream, embed resolve is the
        // slower road behind it (1.22.64).
        val candidates = merged.values
            .sortedBy { if (it.kind == "embed") 1 else 0 }
        if (candidates.isEmpty()) {
            // Tier-2 assisted road: stated servers
            // resolve one at a time on tap through
            // the exact episode page. Lazy hosters
            // only — nothing resolves until chosen,
            // and repo/native roads stay untouched.
            val assistedNames = (
                profile.serverNames +
                    (if (coldReplayOnly) {
                        emptyList()
                    } else {
                        LearnedCapture
                            .serverNamesFor(id)
                    })
                ).distinct().take(8)
            if (profile.assistedStream ||
                assistedNames.isNotEmpty()
            ) {
                return assistedHosters(episode.url)
            }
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
        val hosters = candidates.map { cand ->
            if (cand.kind == "embed") {
                Hoster(
                    // Assisted sites: carry the
                    // exact episode so a dead
                    // embed falls through to the
                    // assisted road for the same
                    // stated server (P2).
                    hosterUrl = if (
                        profile.assistedStream
                    ) {
                        cand.url + "#xep=" +
                            java.net.URLEncoder
                                .encode(
                                    episode.url,
                                    "UTF-8"
                                )
                    } else {
                        cand.url
                    },
                    hosterName = listOf(
                        cand.serverName
                            .ifBlank { "Server" },
                        cand.subDub,
                        learnedServerClass(
                            cand.url,
                            profile.domain,
                            cand.kind
                        )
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
                        cand.quality,
                        learnedServerClass(
                            cand.url,
                            profile.domain,
                            cand.kind
                        )
                    ).filter { it.isNotBlank() }
                        .joinToString(" · "),
                    videoList = listOf(
                        cand.toVideo(episode.url)
                    )
                )
            }
        }
        // Assisted hosters ALWAYS beside embeds
        // for assisted sites (P2): dead embeds
        // never hide the road that plays.
        val allHosters = if (
            profile.assistedStream
        ) {
            hosters + assistedHosters(episode.url)
                .filter { assisted ->
                    hosters.none {
                        it.hosterName ==
                            assisted.hosterName
                    }
                }
        } else {
            hosters
        }
        if (!profile.assistedStream &&
            allHosters.isNotEmpty() &&
            allHosters.all {
                it.videoList.isNullOrEmpty() &&
                    !learnedUrlLooksSigned(it.hosterUrl)
            }) {
            if (hosterCache.size >= 8) {
                hosterCache.clear()
            }
            hosterCache[episode.url] = allHosters
        }
        return allHosters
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
            "resolve",
            setOf(
                LearnedCapturePhase.EPISODE,
                LearnedCapturePhase.DETAILS
            ),
            setOf("id", "slug", "ep", "server")
        )
        val servers = (
            profile.serverNames +
                (if (coldReplayOnly) {
                    emptyList()
                } else {
                    LearnedCapture.serverNamesFor(id)
                })
            ).distinct().take(8).ifEmpty { listOf("") }
        if (templates.isEmpty()) return emptyList()
        val (showId, slug, ep) =
            learnedSeedIds(episodeUrl)
        val collected = LinkedHashMap<
            String, LearnedStreamCandidate>()
        for (template in templates) {
          if (pastLearnDeadline()) break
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
                templateHost in profile.embedHosts ||
                (!coldReplayOnly &&
                    templateHost in LearnedCapture
                        .embedHostsFor(id))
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
                noteFieldMap(body)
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
            if (got.isNotEmpty()) {
                lastSuccessfulTemplateUrl = url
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
        if (collected.isEmpty()) {
            // POST resolve shape replay: fresh,
            // exact server/id/ep placeholders.
            for (server in servers) {
                for (body in postReplayBodies(
                    "stream",
                    mapOf(
                        "id" to showId,
                        "slug" to slug,
                        "ep" to ep,
                        "server" to
                            server.lowercase()
                    ),
                    episodeUrl
                )) {
                    for (cand in parseLearnedStreams(
                        body, episodeUrl
                    )) {
                        val named = if (
                            cand.serverName.isBlank() &&
                            server.isNotBlank()
                        ) {
                            cand.copy(
                                serverName = server
                            )
                        } else {
                            cand
                        }
                        collected.putIfAbsent(
                            named.url, named
                        )
                    }
                }
                if (collected.isNotEmpty()) break
            }
        }
        return collected.values.toList()
    }

    override suspend fun getVideoList(
        hoster: Hoster
    ): List<Video> {
        hoster.videoList?.let { return it }
        if ("#assisted=" in hoster.hosterUrl) {
            return assistedVideos(hoster)
        }
        val embedUrl = hoster.hosterUrl
            .substringBefore("#xep=")
        val episodeUrl = hoster.hosterUrl
            .substringAfter("#xep=", "")
            .takeIf { it.isNotBlank() }?.let {
                java.net.URLDecoder.decode(
                    it, "UTF-8"
                )
            }
        embedVideoCache[embedUrl]?.let { return it }
        val candidates = try {
            val (status, html) = learnedFetch(
                this, embedUrl, baseUrl
            )
            learnedThrowIfBlocked(
                html, status, embedUrl
            )
            parseLearnedStreams(html, embedUrl)
                .filter { it.kind != "embed" }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines
                    .CancellationException
            ) {
                throw t
            }
            val msg = t.message.orEmpty()
            // 429 = stop/wait, never fall through
            // hammering another road.
            if ("429" in msg) throw t
            if (episodeUrl == null) throw t
            emptyList()
        }
        if (candidates.isEmpty()) {
            // Embed failure falls through to
            // assisted for the same stated
            // server (P2), exact episode page.
            if (episodeUrl != null) {
                val server = hoster.hosterName
                    .substringBefore(" · ").trim()
                    .ifBlank { "Server" }
                return assistedVideos(
                    Hoster(
                        hosterUrl = episodeUrl +
                            "#assisted=" +
                            java.net.URLEncoder
                                .encode(
                                    server, "UTF-8"
                                ) + "&side=" +
                            java.net.URLEncoder
                                .encode(
                                    profile
                                        .subDubPreference,
                                    "UTF-8"
                                ),
                        hosterName = server +
                            " · With help",
                        lazy = true
                    )
                )
            }
            throw LearnedSiteException(
                "This video server did not state a " +
                    "playable stream — try another " +
                    "server, or Unlock video server"
            )
        }
        val videos = candidates.map {
            it.toVideo(embedUrl)
        }
        // Cache only unsigned embed results; signed
        // streams re-resolve fresh (seek/expiry).
        if (videos.none { v ->
                learnedUrlLooksSigned(v.videoUrl) ||
                    v.videoUrl.substringBefore('?')
                        .split('/').any { seg ->
                            seg.length >= 32 &&
                                seg.all { c ->
                                    c.isLetterOrDigit() ||
                                        c in "-_."
                                }
                        }
            }) {
            if (embedVideoCache.size >= 8) {
                embedVideoCache.clear()
            }
            embedVideoCache[embedUrl] = videos
        }
        return videos
    }

    /**
     * Tier-2 assisted resolve for ONE stated
     * server: exact episode page in the visible
     * panel, server/Sub-Dub selected there, fresh
     * manifest/subtitles captured observe-only,
     * WebView torn down BEFORE this returns, so
     * Media3 never runs beside the renderer.
     * Fresh every play; signed URL handed over
     * immediately, never stored or probed.
     * Cancel/Back = plain failure, no loop.
     * 429 in capture = stop and wait.
     */
    private suspend fun assistedVideos(
        hoster: Hoster
    ): List<Video> {
        val episodeUrl = hoster.hosterUrl
            .substringBefore("#assisted=")
        // hosterUrl shape: #assisted=<server>&side=
        val frag = hoster.hosterUrl
            .substringAfter("#assisted=", "")
        val serverName = java.net.URLDecoder.decode(
            frag.substringBefore('&'), "UTF-8"
        ).ifBlank {
            hoster.hosterName
                .substringBefore(" · ").trim()
        }
        val params = frag.substringAfter('&', "")
            .split('&').mapNotNull { part ->
                val kv = part.split('=', limit = 2)
                if (kv.size == 2) {
                    kv[0] to java.net.URLDecoder
                        .decode(kv[1], "UTF-8")
                } else {
                    null
                }
            }.toMap()
        val side = params["side"].orEmpty()
            .ifBlank { profile.subDubPreference }
        LearnedCapture.armAssisted(id, serverName)
        val session = SourceWebUnlock
            .requestAssisted(
                this, episodeUrl, serverName, side
            )
        if (session == null) {
            LearnedCapture.disarmAssisted(id)
            throw LearnedSiteException(
                "Could not open " +
                    "this exact episode page — " +
                    "Repair can relearn the site"
            )
        }
        val result = try {
            kotlinx.coroutines.withTimeoutOrNull(
                10 * 60 * 1000L
            ) {
                SourceWebUnlock.assistedResult
                    .first { it?.session == session }
            }
        } catch (e: kotlinx.coroutines
                .CancellationException) {
            LearnedCapture.disarmAssisted(id)
            throw e
        }
        if (result?.ok != true) {
            LearnedCapture.disarmAssisted(id)
            throw LearnedSiteException(
                "Cancelled — " +
                    "tap the server again to retry"
            )
        }
        // Panel already destroyed its WebView
        // before completing (teardown-before-
        // Media3). Consume the fresh stream once.
        val fresh = LearnedCapture.consumeAssisted(id)
        if (fresh.isEmpty()) {
            throw LearnedSiteException(
                "The site player did not state a " +
                    "stream on $serverName — play " +
                    "it in the assisted page, " +
                    "then tap Done"
            )
        }
        // No tick here: stream proves only when
        // Media3 actually plays (player road
        // ticks via SourceHealth, assisted-sticky).
        return fresh.map { cand ->
            LearnedStreamCandidate(
                url = cand.url,
                kind = cand.kind,
                serverName = cand.serverName
                    .ifBlank { serverName },
                subtitles = cand.subtitles,
                subDub = side
            ).toVideo(episodeUrl)
        }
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
            // Seek polish: no fixed Range ever (the
            // player ranges progressive MP4 itself);
            // plain Accept keeps CDNs from serving
            // an HTML interstitial to segment asks.
            add("Accept", "*/*")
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

/** Title/synopsis/poster from a details JSON
 *  answer, keys actually stated. Pure. */
internal fun parseCapturedDetailsJson(
    body: String
): SAnime? {
    val trimmed = body.trim()
    if (!trimmed.startsWith("{") &&
        !trimmed.startsWith("[")
    ) {
        return null
    }
    val root = runCatching {
        com.google.gson.JsonParser
            .parseString(trimmed)
    }.getOrNull() ?: return null
    var title = ""
    var synopsis = ""
    var poster: String? = null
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
                fun s(vararg keys: String): String =
                    keys.firstNotNullOfOrNull { k ->
                        obj.get(k)?.takeIf {
                            it.isJsonPrimitive
                        }?.asString?.trim()
                            ?.takeIf { it.isNotBlank() }
                    }.orEmpty()
                val t = s("title", "name", "romaji")
                val d = s(
                    "synopsis", "description",
                    "overview", "plot"
                )
                if (t.isNotBlank() &&
                    d.isNotBlank() &&
                    synopsis.isBlank()
                ) {
                    title = cleanLearnedTitle(t)
                    synopsis = d
                    poster = s(
                        "cover", "poster", "image",
                        "thumbnail", "coverImage"
                    ).takeIf {
                        it.startsWith("https://")
                    }
                }
                obj.entrySet().forEach { (_, v) ->
                    walk(v, depth + 1)
                }
            }
        }
    }
    walk(root, 0)
    if (synopsis.isBlank() && poster == null) {
        return null
    }
    return SAnime.create().apply {
        this.title = title
        description = synopsis.ifBlank { null }
        thumbnail_url = poster
    }
}

/**
 * The learner: classify -> infer -> six-leg
 * test-drive -> profile. Bounded requests, plain
 * stage lines, cancel leaves nothing half-saved.
 * Stream leg probes the manifest only (never a
 * full segment, never a single-use link twice).
 */
object SiteLearner {

    @Volatile
    private var activeProbe: LearnedSource? = null

    /** Cancel truly stops learning: the probe's
     *  own dispatcher cancels its calls, so a
     *  blocking fetch dies now, not at timeout. */
    fun cancelActive() {
        runCatching {
            activeProbe?.client?.dispatcher
                ?.cancelAll()
        }
    }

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
        // Finish plain (1.22.64): checking stops
        // adding new roads after the deadline and
        // finishes with what already answered —
        // never stuck on "Learning…" forever.
        val deadlineMs = System.currentTimeMillis() +
            75_000L
        var deadlineNoted = false
        fun pastDeadline(): Boolean {
            val past = System.currentTimeMillis() >
                deadlineMs
            if (past && !deadlineNoted) {
                deadlineNoted = true
                stage(
                    "Site is answering slowly — " +
                        "finishing with what " +
                        "already answered"
                )
            }
            return past
        }
        val legs = mutableMapOf<String, String>()
        fun leg(name: String, state: LearnedLeg) {
            legs[name] = state.name
        }

        stage("Checking site…")
        // Draft carries capture + saved profile
        // (1.22.61): host-scope checks judge stated
        // hosts, not an empty draft, and the played
        // seed is available to every leg.
        val captureId = learnedSourceId(domain)
        val seed = LearnedCapture.seedFor(captureId)
        val savedProfile = runCatching {
            LearnedStore.load(
                context.applicationContext, domain
            )
        }.getOrNull()
        val captureTemplates = (
            LearnedCapture.apiTemplatesFor(captureId) +
                LearnedCapture
                    .diffTemplatesFor(captureId)
            ).distinct()
        val draft = LearnedProfile(
            domain = domain,
            displayName = learnedDisplayName(domain, ""),
            baseUrl = baseUrl,
            catalogUrl = savedProfile?.catalogUrl
                ?.ifBlank { baseUrl } ?: baseUrl,
            searchTemplate = savedProfile
                ?.searchTemplate.orEmpty(),
            apiTemplates = (
                captureTemplates +
                    savedProfile?.apiTemplates
                        .orEmpty()
                ).distinct(),
            embedHosts = (
                LearnedCapture.embedHostsFor(captureId) +
                    seed.mediaHosts +
                    seed.subtitleHosts +
                    // API/POST hosts the site itself
                    // stated, so the recipe still
                    // re-derives after restart when
                    // capture memory is gone.
                    LearnedCapture.shapesFor(captureId)
                        .map { it.host } +
                    savedProfile?.embedHosts.orEmpty()
                ).distinct(),
            serverNames = (
                seed.serverLabels +
                    savedProfile?.serverNames.orEmpty()
                ).distinct(),
            apiTemplatePhases =
                (savedProfile?.apiTemplatePhases
                    .orEmpty()) +
                    seed.apiTemplatePhases,
            serverHosts =
                (savedProfile?.serverHosts.orEmpty()) +
                    LearnedCapture
                        .serverHostsFor(captureId),
            postRoads = (
                seed.postRoads +
                    savedProfile?.postRoads.orEmpty()
                ).distinct(),
            seedPageUrl = seed.seedUrl().ifBlank {
                savedProfile?.seedPageUrl.orEmpty()
            },
            seedServer = seed.selectedServer.ifBlank {
                savedProfile?.seedServer.orEmpty()
            },
            seedSubDub = seed.subDub.ifBlank {
                savedProfile?.seedSubDub.orEmpty()
            },
            fieldMap = savedProfile?.fieldMap
                .orEmpty(),
            postShapes = (
                LearnedCapture.postShapesFor(captureId) +
                    savedProfile?.postShapes.orEmpty()
                ).distinct(),
            assistedStream =
                savedProfile?.assistedStream == true,
            seedTitle =
                savedProfile?.seedTitle.orEmpty(),
            seedAniListId =
                savedProfile?.seedAniListId ?: 0,
            seedPoster =
                savedProfile?.seedPoster.orEmpty(),
            seedEpisode = seed.episode.ifBlank {
                savedProfile?.seedEpisode.orEmpty()
            },
            seedMediaHosts = (
                seed.mediaHosts +
                    savedProfile?.seedMediaHosts
                        .orEmpty()
                ).distinct(),
            seedSubtitleHosts = (
                seed.subtitleHosts +
                    savedProfile?.seedSubtitleHosts
                        .orEmpty()
                ).distinct(),
            seedStreamSeen = seed.streamSeen ||
                savedProfile?.seedStreamSeen == true,
            seedSubtitleSeen = seed.subtitleSeen ||
                savedProfile?.seedSubtitleSeen ==
                true
        )
        if (seed.hasPlayedPage) {
            stage(
                "Played episode: " +
                    seed.slug.ifBlank { seed.showId } +
                    if (seed.episode.isNotBlank()) {
                        " ep " + seed.episode
                    } else {
                        ""
                    } +
                    if (seed.selectedServer
                            .isNotBlank()
                    ) {
                        " on " + seed.selectedServer
                    } else {
                        ""
                    } +
                    " — checking from it"
            )
        }
        val probe = LearnedSource(
            context.applicationContext, draft
        )
        activeProbe = probe
        probe.learnDeadlineMs = deadlineMs
        val (status, homeHtml) = try {
            val got = learnedFetch(probe, baseUrl)
            learnedThrowIfBlocked(
                got.second, got.first, baseUrl
            )
            got
        } catch (t: Throwable) {
            // Unlock played the video but the app
            // road is still challenged: do not
            // throw the whole learn away and ask
            // Unlock again (owner loop 1.22.64).
            // Seed evidence opens Plays-with-help;
            // legs stay honest not-proven.
            if (seed.hasEpisodeEvidence ||
                seed.streamSeen &&
                draft.serverNames.isNotEmpty()
            ) {
                stage(
                    "Site check still blocks " +
                        "the app road — using " +
                        "the played episode, " +
                        "plays with help"
                )
                0 to ""
            } else {
                throw t
            }
        }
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
                if (pastDeadline()) break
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
                "Catalogue not ready yet — " +
                    "checking the rest from the " +
                    "played episode"
            } else {
                "Catalogue not learned yet"
            }
        )

        stage("Checking search…")
        var searchTemplate = ""
        // Probe show must be a real show, never the
        // site name itself (shell contains it).
        val siteWords = setOf(
            domain.substringBefore('.').lowercase(),
            displayName.lowercase()
        )
        // Independent search leg: probe from the
        // catalog, or from the played seed when
        // catalog is 0 (slug words, exact show-key
        // match proves — never a fuzzy hit).
        val seedItem = if (seed.hasPlayedPage) {
            LearnedItem(
                title = seed.slug
                    .replace('-', ' ')
                    .replace('_', ' ')
                    .trim()
                    .replaceFirstChar {
                        it.uppercase()
                    }
                    .ifBlank { seed.showId },
                url = seed.detailUrl(baseUrl)
            )
        } else {
            null
        }
        val probeItem = items.firstOrNull { item ->
            cleanLearnedTitle(item.title)
                .lowercase() !in siteWords &&
                learnedRealShowCount(
                    listOf(item)
                ) == 1
        } ?: seedItem
        val probeWord = probeItem?.title
            ?.let { cleanLearnedTitle(it) }
            ?.split(' ', '-', ':')
            ?.firstOrNull { it.length >= 4 }
            .orEmpty()
        if (probeItem != null &&
            probeWord.isNotBlank()
        ) {
            // Captured SEARCH shapes replay first,
            // then static templates.
            val searchRoads = (
                probe.capturedSearchTemplates() +
                    learnedSearchTemplates(baseUrl)
                ).distinct()
            for (template in searchRoads) {
                if (pastDeadline()) break
                val got = try {
                    val url = if (
                        "{query}" in template &&
                        !template.startsWith(baseUrl)
                    ) {
                        fillCapturedTemplate(
                            template, "", "", "",
                            query = probeWord
                        )
                    } else {
                        learnedSearchUrl(
                            template, probeWord
                        )
                    }
                    val (s, h) = learnedFetch(
                        probe, url, baseUrl
                    )
                    learnedThrowIfBlocked(h, s, url)
                    val parsed =
                        parseLearnedCatalog(h, baseUrl)
                            .ifEmpty {
                                parseJsonCatalogText(
                                    h, baseUrl
                                )
                            }
                    if (parsed.isNotEmpty()) {
                        probe.noteFieldMap(h)
                    }
                    parsed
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

        stage("Checking one episode…")
        var episodes: List<SEpisode> = emptyList()
        var detailsOk = false
        // Independent details/episodes legs: seed
        // show first when catalog gave nothing.
        val candidates = (
            listOfNotNull(seedItem) + items
            ).distinctBy { learnedShowKey(it.url) }
            .take(5)
        for (item in candidates) {
            if (pastDeadline()) break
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
            // Details leg needs a real details
            // call, not episodes alone (P1), and
            // tests even when episodes fail.
            if (!detailsOk) {
                detailsOk = try {
                    val details =
                        probe.getAnimeDetails(anime)
                    !details.description
                        .isNullOrBlank() ||
                        details.title != item.title ||
                        (details.thumbnail_url !=
                            null &&
                            details.thumbnail_url !=
                            item.poster)
                } catch (t: Throwable) {
                    rethrowIfStop(t)
                    false
                }
            }
            if (eps.isNotEmpty()) {
                episodes = eps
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

        stage("Checking servers…")
        var hosters: List<Hoster> = emptyList()
        // Independent servers/stream legs: episode
        // list first, else the played seed episode
        // page itself re-derived through our road.
        // The seed alone proves nothing — hosters
        // must answer from the re-fetch.
        val seedEpisode = if (
            seed.pageUrl.isNotBlank() &&
            seed.phase ==
            LearnedCapturePhase.EPISODE
        ) {
            SEpisode.create().apply {
                url = seed.pageUrl
                name = "Episode " +
                    seed.episode.ifBlank { "1" }
                episode_number = seed.episode
                    .toFloatOrNull() ?: 1f
            }
        } else {
            null
        }
        val episodeRoads = listOfNotNull(
            episodes.firstOrNull(),
            seedEpisode
        ).distinctBy { it.url }
        for (episode in episodeRoads) {
            if (pastDeadline()) break
            hosters = try {
                probe.getHosterList(episode)
            } catch (t: Throwable) {
                rethrowIfStop(t)
                emptyList()
            }
            if (hosters.isNotEmpty()) break
        }
        leg(
            "servers",
            if (hosters.isNotEmpty()) {
                LearnedLeg.PROVEN
            } else {
                LearnedLeg.NOT_PROVEN
            }
        )

        stage("Checking playing…")
        var streamOk = false
        var subtitleNote = ""
        var probeBlock = ""
        // One chosen deduped candidate peeked
        // once; next only on plain failure.
        // Expired/rate/DRM/login stop honestly,
        // never retry-hammer (sniffer sift).
        val probedShapes = mutableSetOf<String>()
        hosterLoop@ for (hoster in hosters.take(4)) {
            if (pastDeadline()) break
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
            stage("Playing not ready yet — $probeBlock")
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
            subtitleNote.isNotBlank() ||
                seed.subtitleSeen ||
                seed.subtitleHosts.isNotEmpty() ||
                draft.seedSubtitleSeen ||
                draft.seedSubtitleHosts
                    .isNotEmpty() ->
                LearnedLeg.PROVEN.name
            hosters.any {
                it.hosterName.contains(
                    "hard sub", true
                )
            } -> "HARD_SUB"
            else -> LearnedLeg.NOT_PROVEN.name
        }
        // Merge observe-only capture shapes earned
        // during Unlock into the recipe (GET only),
        // plus everything the draft already carried.
        val apiTemplates = (
            captureTemplates +
                savedProfile?.apiTemplates.orEmpty()
            ).distinct()
        val embedHosts = draft.embedHosts
        val captureNote = LearnedCapture
            .noteFor(captureId)
        // Capture detail is report-only, never
        // a user stage line (1.22.64).
        val postRoads = draft.postRoads
        learnedPostLegLines(postRoads).forEach {
            stage(it)
        }
        // Portal only when the site catalog stays
        // opaque but search/episodes/servers/
        // stream are proven — now reachable with
        // catalog 0 because legs test independently
        // from the seed. Honest label, exact-only
        // resolve, catalog leg stays not proven.
        // Assisted road (Tier-2): capture watched
        // the site player play (media host seen)
        // and servers are stated by name, but the
        // native stream leg did not re-derive.
        // The exact episode then resolves assisted
        // on tap — labelled Assisted, never plain
        // Working. Native stream proof wins.
        // 1.22.63 circular-gate fix: seed evidence
        // itself (player/media + stated servers on
        // an episode page) opens Assisted; saved
        // assisted/server evidence keeps it open on
        // relearn. No leg ticks from this — stream
        // proves only on a real assisted play.
        val assisted = legs["stream"] !=
            LearnedLeg.PROVEN.name &&
            (seed.hasEpisodeEvidence ||
                (draft.serverNames.isNotEmpty() &&
                    (seed.mediaHosts.isNotEmpty() ||
                        seed.streamSeen ||
                        savedProfile?.assistedStream ==
                        true ||
                        draft.seedPageUrl.isNotBlank())))
        val portalMode = if (
            legs["catalog"] !=
            LearnedLeg.PROVEN.name &&
            (assisted ||
                (legs["search"] ==
                    LearnedLeg.PROVEN.name &&
                    legs["episodes"] ==
                    LearnedLeg.PROVEN.name &&
                    (legs["servers"] ==
                        LearnedLeg.PROVEN.name ||
                        assisted) &&
                    (legs["stream"] ==
                        LearnedLeg.PROVEN.name ||
                        assisted)))
        ) {
            "ANILIST"
        } else {
            ""
        }
        val legTiers = learnedLegTiers(
            legs, portalMode,
            learnedPostLegNames(postRoads),
            assisted,
            ""
        )
        val shapes = LearnedCapture
            .shapesFor(captureId)
        val attemptShapes =
            learnedAttemptShapes(shapes)
        val captureRan = shapes.isNotEmpty() ||
            seed.hasPlayedPage ||
            (LearnedCapture.countersFor(captureId)[
                "total"
            ] ?: 0) > 0
        val phasesSeen = shapes.map { it.phase }
            .toSet() + seed.phase
        val antiLoop = learnedAntiLoopVerdict(
            legs = legs,
            realShows = realShows,
            captureRan = captureRan,
            apiShapes = shapes.count {
                it.kind ==
                    LearnedCaptureKind.API_GET
            },
            mediaHosts = seed.mediaHosts,
            postRoads = postRoads,
            phasesSeen = phasesSeen,
            attemptShapes = attemptShapes,
            previousShapes = savedProfile
                ?.attemptShapes.orEmpty(),
            portalMode = portalMode
        )
        val label = learnedStatusLabel(legs, portalMode, assisted)
        val verdict = when {
            assisted || portalMode == "ANILIST" ->
                learnedTierVerdict(
                    legs, legTiers, portalMode,
                    displayName
                )
            label == "Working" ->
                "Working"
            antiLoop.verdict.isNotBlank() &&
                realShows == 0 ->
                antiLoop.verdict
            label.startsWith("Working") ->
                "$label"
            legs["stream"] ==
                LearnedLeg.PROVEN.name ->
                "Added — can play, some " +
                    "parts need repair"
            hosters.isNotEmpty() ->
                "Added — servers answer, " +
                    "playing not ready yet"
            episodes.isNotEmpty() ->
                "Added — episodes ready, " +
                    "servers not ready yet"
            else ->
                "Added — catalogue only, " +
                    "playing not ready yet"
        } + " · " + learnedSubtitleLabel(legs)
        stage(verdict)
        val legsChanged = legs.entries
            .filter { (name, state) ->
                savedProfile?.legs?.get(name) != state
            }
            .joinToString(",") { it.key }
        // Recipe fields from evidence only.
        val cookieRequired = probeCookieRequired(
            probe, baseUrl
        ) || (savedProfile?.cookieRequired == true)
        // Seed identity (P0): real title from the
        // played page / catalog match / slug, in
        // that order; poster from the catalog
        // match; AniList id+poster only on an
        // EXACT single title match (ambiguous =
        // none, never a wrong show).
        val seedCatalogItem = items.firstOrNull {
            learnedShowKey(it.url) ==
                learnedShowKey(
                    seed.detailUrl(baseUrl)
                )
        }
        var seedTitle = cleanLearnedTitle(
            seed.pageTitle
                .substringBefore('|')
                .substringBefore(" - Watch")
                .replace(
                    Regex(
                        "^watch\\s+",
                        RegexOption.IGNORE_CASE
                    ), ""
                )
                .replace(
                    Regex(
                        "\\s+episode\\s+\\d+.*$",
                        RegexOption.IGNORE_CASE
                    ), ""
                )
                .replace(
                    Regex(
                        "\\s+ep\\s+\\d+.*$",
                        RegexOption.IGNORE_CASE
                    ), ""
                )
        ).takeIf {
            it.isNotBlank() &&
                !it.equals(displayName, true) &&
                it.lowercase() !in siteWords
        } ?: seedCatalogItem?.title
            ?.let { cleanLearnedTitle(it) }
            ?.takeIf { it.isNotBlank() }
            ?: draft.seedTitle.ifBlank {
                seed.slug.replace('-', ' ')
                    .replace('_', ' ').trim()
                    .replaceFirstChar {
                        it.uppercase()
                    }
            }
        var seedAniListId = draft.seedAniListId
        var seedPoster = seedCatalogItem?.poster
            .orEmpty().ifBlank { draft.seedPoster }
        if (seedTitle.isNotBlank() &&
            seedAniListId == 0 &&
            !pastDeadline()
        ) {
            val exact = try {
                kotlinx.coroutines
                    .withTimeoutOrNull(4_000L) {
                        AniListApi.search(
                            seedTitle, 1, 10
                        ).first
                    }.orEmpty().filter { media ->
                        listOfNotNull(
                            media.title?.english,
                            media.title?.romaji
                        ).any {
                            cleanLearnedTitle(it)
                                .equals(
                                    seedTitle, true
                                )
                        }
                    }.singleOrNull()
            } catch (e: kotlinx.coroutines
                    .CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
            if (exact != null) {
                seedAniListId = exact.id
                if (seedPoster.isBlank()) {
                    seedPoster = exact.coverImage
                        ?.large.orEmpty()
                }
            }
        }
        val profile = draft.copy(
            displayName = displayName,
            catalogUrl = catalogUrl,
            searchTemplate = searchTemplate
                .ifBlank { draft.searchTemplate },
            archetype = learnedArchetype(
                kind.name, homeHtml,
                apiTemplates, postRoads,
                draft.postShapes
            ),
            legs = legs,
            verdict = verdict,
            lastTestedAt = System.currentTimeMillis(),
            stageLines = stages,
            apiTemplates = apiTemplates,
            embedHosts = embedHosts,
            captureNote = captureNote,
            serverNames = draft.serverNames,
            portalMode = portalMode,
            fieldMap = draft.fieldMap +
                probe.fieldMapEvidence,
            serverPreference = seed.selectedServer
                .ifBlank {
                    savedProfile?.serverPreference
                        .orEmpty()
                }
                .ifBlank {
                    draft.serverNames
                        .firstOrNull().orEmpty()
                },
            subDubPreference = seed.subDub.ifBlank {
                savedProfile?.subDubPreference
                    .orEmpty()
            },
            uaProfile = seed.uaMode.ifBlank {
                savedProfile?.uaProfile.orEmpty()
            },
            cookieRequired = cookieRequired,
            apiTemplatePhases =
                draft.apiTemplatePhases.filterKeys {
                    it in apiTemplates
                },
            serverHosts = draft.serverHosts,
            postRoads = postRoads,
            seedPageUrl = draft.seedPageUrl,
            seedServer = draft.seedServer,
            seedSubDub = draft.seedSubDub,
            legTiers = legTiers.mapValues {
                it.value.name
            },
            assistedStream = assisted,
            postShapes = draft.postShapes,
            seedTitle = seedTitle,
            seedAniListId = seedAniListId,
            seedPoster = seedPoster,
            seedEpisode = draft.seedEpisode,
            seedMediaHosts = draft.seedMediaHosts,
            seedSubtitleHosts =
                draft.seedSubtitleHosts,
            seedStreamSeen = draft.seedStreamSeen,
            seedSubtitleSeen =
                draft.seedSubtitleSeen,
            attemptShapes = attemptShapes,
            attemptLegsChanged = legsChanged,
            nextRoad = antiLoop.nextRoad,
            lastCaptureAt = seed.capturedAt
        )
        // Cold replay gate (P1): discard warm
        // capture memory and re-derive every
        // warm-proven leg from the persisted
        // recipe only, with a second binding
        // (different title/episode where the
        // site gave one). A leg ticks only on
        // cold proof; assisted stream never
        // ticks here — only a real assisted
        // resolve + Media3 play ticks it.
        stage(
            "Checking again from the saved " +
                "recipe…"
        )
        val cold = LearnedSource(
            context.applicationContext, profile
        )
        cold.coldReplayOnly = true
        cold.learnDeadlineMs =
            System.currentTimeMillis() + 45_000L
        activeProbe = cold
        val coldLegs = profile.legs.toMutableMap()
        fun coldProven(name: String) =
            coldLegs[name] ==
                LearnedLeg.PROVEN.name
        fun coldFail(name: String) {
            if (coldProven(name)) {
                coldLegs[name] =
                    LearnedLeg.NOT_PROVEN.name
            }
        }
        // Second binding: a different show than
        // the warm probe where available.
        val secondItem = items.firstOrNull {
            probeItem == null ||
                learnedShowKey(it.url) !=
                learnedShowKey(probeItem.url)
        } ?: probeItem
        if (coldProven("catalog") &&
            profile.portalMode != "ANILIST"
        ) {
            val page = try {
                cold.getPopularAnime(1)
            } catch (t: Throwable) {
                rethrowIfStop(t)
                null
            }
            if (page == null ||
                page.animes.size < 3
            ) {
                coldFail("catalog")
            }
        }
        if (coldProven("search") &&
            secondItem != null
        ) {
            val word = cleanLearnedTitle(
                secondItem.title
            ).split(' ', '-', ':')
                .firstOrNull { it.length >= 4 }
                .orEmpty()
            val found = if (word.isBlank()) {
                emptyList()
            } else {
                try {
                    cold.getSearchAnime(
                        1, word, AnimeFilterList()
                    ).animes
                } catch (t: Throwable) {
                    rethrowIfStop(t)
                    emptyList()
                }
            }
            val hit = found.any {
                learnedShowKey(it.url) ==
                    learnedShowKey(secondItem.url) ||
                    cleanLearnedTitle(it.title)
                        .equals(
                            cleanLearnedTitle(
                                secondItem.title
                            ), true
                        )
            }
            if (!hit) coldFail("search")
        }
        var coldEpisodes: List<SEpisode> =
            emptyList()
        if ((coldProven("details") ||
                coldProven("episodes")) &&
            secondItem != null
        ) {
            val anime = SAnime.create().apply {
                url = secondItem.url
                this.title = secondItem.title
                thumbnail_url = secondItem.poster
            }
            if (coldProven("details")) {
                val ok = try {
                    val d = cold.getAnimeDetails(
                        anime
                    )
                    !d.description.isNullOrBlank() ||
                        d.title != secondItem.title ||
                        (d.thumbnail_url != null &&
                            d.thumbnail_url !=
                            secondItem.poster)
                } catch (t: Throwable) {
                    rethrowIfStop(t)
                    false
                }
                if (!ok) coldFail("details")
            }
            if (coldProven("episodes")) {
                coldEpisodes = try {
                    cold.getEpisodeList(anime)
                } catch (t: Throwable) {
                    rethrowIfStop(t)
                    emptyList()
                }
                if (coldEpisodes.isEmpty()) {
                    coldFail("episodes")
                }
            }
        }
        if (coldProven("servers") ||
            (coldProven("stream") &&
                !profile.assistedStream)
        ) {
            // Second episode binding where the
            // list gave one; else the seed/first.
            val episode = coldEpisodes
                .getOrNull(1)
                ?: coldEpisodes.firstOrNull()
                ?: episodes.getOrNull(1)
                ?: episodes.firstOrNull()
                ?: seedEpisode
            val coldHosters = if (episode == null) {
                emptyList()
            } else {
                try {
                    cold.getHosterList(episode)
                } catch (t: Throwable) {
                    rethrowIfStop(t)
                    emptyList()
                }
            }
            if (coldHosters.isEmpty()) {
                coldFail("servers")
                if (!profile.assistedStream) {
                    coldFail("stream")
                }
            } else if (coldProven("stream") &&
                !profile.assistedStream
            ) {
                // Fresh native probe only; assisted
                // hosters are skipped, never ticked.
                var freshOk = false
                var stopped = false
                for (hoster in coldHosters
                    .filter {
                        "#assisted=" !in it.hosterUrl
                    }.take(4)) {
                    if (stopped) break
                    val videos = try {
                        cold.getVideoList(hoster)
                    } catch (t: Throwable) {
                        rethrowIfStop(t)
                        emptyList()
                    }
                    for (video in videos.take(2)) {
                        when (probeStreamKind(
                            cold, video
                        )) {
                            LearnedProbeKind.HLS,
                            LearnedProbeKind.DASH,
                            LearnedProbeKind
                                .PROGRESSIVE -> {
                                freshOk = true
                                stopped = true
                                break
                            }
                            LearnedProbeKind
                                .RATE_LIMITED,
                            LearnedProbeKind.DRM,
                            LearnedProbeKind.LOGIN -> {
                                stopped = true
                                break
                            }
                            else -> Unit
                        }
                    }
                }
                if (!freshOk) coldFail("stream")
            }
        }
        val coldChanged = coldLegs != profile.legs
        val finalProfile = if (!coldChanged) {
            profile.copy(stageLines = stages)
        } else {
            val tiers = learnedLegTiers(
                coldLegs, profile.portalMode,
                learnedPostLegNames(postRoads),
                profile.assistedStream,
                profile.nextRoad
            )
            val coldLabel = learnedStatusLabel(
                coldLegs, profile.portalMode,
                profile.assistedStream
            )
            val coldVerdict = when {
                profile.assistedStream ||
                    profile.portalMode ==
                    "ANILIST" ->
                    learnedTierVerdict(
                        coldLegs, tiers,
                        profile.portalMode,
                        displayName
                    )
                coldLabel == "Working" ->
                    "Working"
                coldLabel.startsWith("Working") ->
                    coldLabel
                coldLegs["stream"] ==
                    LearnedLeg.PROVEN.name ->
                    "Added — can play, some " +
                        "parts need repair"
                else ->
                    "Added — playing not ready " +
                        "yet, saved recipe kept"
            } + " · " +
                learnedSubtitleLabel(coldLegs)
            stage(coldVerdict)
            profile.copy(
                legs = coldLegs,
                legTiers = tiers.mapValues {
                    it.value.name
                },
                verdict = coldVerdict,
                stageLines = stages
            )
        }
        return Result(
            finalProfile,
            LearnedSource(
                context.applicationContext,
                finalProfile
            )
        )
    }

    /** Cookie-required evidence only: a template
     *  that answered WITH cookies is fetched once
     *  WITHOUT them; only fail-without +
     *  succeed-with sets the flag. One bounded
     *  request, same stated host, never on 429. */
    private suspend fun probeCookieRequired(
        probe: LearnedSource,
        baseUrl: String
    ): Boolean = withContext(Dispatchers.IO) {
        val url = probe.lastSuccessfulTemplateUrl
        if (url.isBlank() ||
            learnedUrlLooksSigned(url)
        ) {
            return@withContext false
        }
        val host = runCatching {
            java.net.URI(url).host.orEmpty()
                .lowercase()
        }.getOrDefault("")
        val domain = probe.profile.domain
        if (host != domain &&
            !host.endsWith(".$domain")
        ) {
            return@withContext false
        }
        val hasCookies = runCatching {
            !android.webkit.CookieManager
                .getInstance().getCookie(baseUrl)
                .isNullOrBlank()
        }.getOrDefault(false)
        if (!hasCookies) return@withContext false
        try {
            val client = okhttp3.OkHttpClient.Builder()
                .connectTimeout(
                    8, java.util.concurrent.TimeUnit.SECONDS
                )
                .readTimeout(
                    8, java.util.concurrent.TimeUnit.SECONDS
                )
                .build()
            val request = Request.Builder().url(url)
                .header(
                    "User-Agent",
                    probe.headers["User-Agent"]
                        ?: "Mozilla/5.0"
                )
                .header("Referer", baseUrl)
                .build()
            client.newCall(request).execute()
                .use { response ->
                    when {
                        response.code == 429 -> false
                        response.code == 401 ||
                            response.code == 403 -> true
                        !response.isSuccessful -> false
                        else -> {
                            val body = response.body
                                ?.string().orEmpty()
                                .take(200_000)
                            classifyLearnedPage(
                                body, response.code
                            ) ==
                                LearnedPageKind.CHALLENGE
                        }
                    }
                }
        } catch (e: kotlinx.coroutines
                .CancellationException) {
            throw e
        } catch (t: Throwable) {
            false
        }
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
            return@withContext LearnedProbeKind.UNRECOGNISED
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
