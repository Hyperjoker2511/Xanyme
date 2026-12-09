package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * The live mirror of the four-leg verdicts (the Room table is the
 * durable copy; this is what screens collect). MainActivity loads
 * the stored rows in at startup; every test run writes both.
 */
object SourceTestStore {
    private val _results = MutableStateFlow<Map<Long, SourceTestResult>>(emptyMap())
    val results: StateFlow<Map<Long, SourceTestResult>> = _results.asStateFlow()

    fun of(sourceId: Long): SourceTestResult? = _results.value[sourceId]

    fun set(result: SourceTestResult) {
        _results.update { it + (result.sourceId to result) }
    }

    fun loadAll(rows: List<SourceTestResult>) {
        _results.value = rows.associateBy { it.sourceId }
    }

    fun remove(sourceId: Long) {
        _results.update { it - sourceId }
    }
}

/**
 * The four-leg source check (1.1.9, the owner's stand-on-its-own
 * ruling): search → episodes → video links → playable-link check.
 * Each leg earns its own plain-words verdict, stored per source
 * and shown wherever the source's health is shown. A source is
 * "Working" only when all four legs answer; a failed leg is named
 * in words, and its full error text goes to Diagnostics.
 *
 * The probe title is a fixed, near-universal catalogue entry. The
 * later legs prefer a show the viewer has PAIRED with this source
 * (a pairing is ground truth about what the source carries) and
 * fall back to the search leg's first result.
 *
 * Fairness rule for leg 1 (2026-12-02, after two healthy-shape
 * sources failed it in one session): an empty probe answer, or a
 * single timed-out one, is not proof a source is broken — the
 * source's Popular/Latest pages then speak as reachability
 * evidence (see the fallback in the leg). A hard failure — the
 * site refusing, answering in an unreadable shape, putting up a
 * browser challenge — stays the verdict as thrown.
 */
object SourceSelfTest {

    /**
     * Consecutive-failure counters for the health write-off rule
     * (1.15.0, C-B8 slow-source grace): a source is marked down
     * (SourceStatus.Failed) only after [DOWN_AFTER_FAILURES]
     * CONSECUTIVE failed self-test outcomes; any passed outcome
     * resets its counter to zero. One slow or unlucky run must not
     * write a working source off. The counter lives here, beside
     * the single SourceHealth.set(..., Failed(...)) choke point
     * below, so no other caller can bypass the rule. In-memory
     * only: a cold start re-earns the grace, which is the patient
     * direction to err in.
     */
    private const val DOWN_AFTER_FAILURES = 2
    private val consecutiveFailures =
        java.util.concurrent.ConcurrentHashMap<Long, Int>()

    /** Test-visible read of one source's current failure streak. */
    internal fun consecutiveFailureCount(sourceId: Long): Int =
        consecutiveFailures[sourceId] ?: 0

    private const val PROBE_QUERY = "Naruto"
    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

    private data class Leg(val ok: Boolean, val note: String, val detail: String = "")

    /** True when the failure chain is a timeout — the one search
     *  failure shape that is weak evidence on its own (a slow site
     *  or a slow network minute), so the fairness fallback applies
     *  to it as it does to an empty answer. */
    private fun isTimeoutish(t: Throwable): Boolean {
        var cur: Throwable? = t
        val seen = mutableSetOf<Throwable>()
        while (cur != null && seen.add(cur)) {
            val name = cur::class.simpleName ?: ""
            if (name.contains("SocketTimeout") || name.contains("TimeoutException")) return true
            cur = cur.cause
        }
        return false
    }

    /**
     * The fairness fallback's evidence: the source's first non-empty
     * catalogue page — Popular, then Latest when the source offers
     * it — as (shows, page name). Returns an empty list when every
     * page answered empty; throws the last failure when a page
     * failed to answer at all, so the caller can report the most
     * informative error it has.
     */
    private suspend fun catalogueEvidence(source: AnimeCatalogueSource): Pair<List<SAnime>, String> {
        var lastError: Throwable? = null
        val popular = try {
            ExtensionBridge.popular(source)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            lastError = t
            emptyList()
        }
        if (popular.isNotEmpty()) return popular to "Popular"
        if (source.supportsLatest) {
            val latest = try {
                ExtensionBridge.latest(source)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                lastError = t
                emptyList()
            }
            if (latest.isNotEmpty()) return latest to "Latest"
        }
        lastError?.let { throw it }
        return emptyList<SAnime>() to ""
    }

    suspend fun run(source: AnimeCatalogueSource, db: AppDatabase?): SourceTestResult {
        SourceHealth.set(source.id, SourceStatus.Testing)

        // Leg 1 — search.
        var probeShow: SAnime? = null
        val searchLeg = try {
            // A paired show outranks the probe for the later legs.
            val pairedRef = try {
                db?.sourceShow()?.anyForSource(source.id)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
            if (pairedRef != null) {
                probeShow = SAnime.create().apply {
                    url = pairedRef.animeUrl
                    title = pairedRef.animeTitle
                }
            }
            var searchFailure: Throwable? = null
            val results = try {
                ExtensionBridge.search(source, PROBE_QUERY)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                searchFailure = t
                emptyList()
            }
            if (probeShow == null) probeShow = results.firstOrNull()
            when {
                results.isNotEmpty() ->
                    Leg(true, "Search answered with ${results.size} result${if (results.size == 1) "" else "s"}")
                // A hard failure (refused, unparseable, challenged)
                // is the verdict — it is diagnostic, not noise, and
                // a catalogue retry would only muddy it.
                searchFailure != null && !isTimeoutish(searchFailure) ->
                    throw searchFailure
                else -> {
                    // Fairness fallback (2026-12-02): an EMPTY probe
                    // answer — or one slow answer that timed out —
                    // is weak evidence. A source may not carry the
                    // probe title, or its search may need a section
                    // the bare probe never picks (AnimeWorld India's
                    // nine language doors answered empty/timeout for
                    // "Naruto" on the owner's box while the site
                    // itself was alive). The source's own Popular
                    // page (then Latest) is the reachability
                    // evidence: if it lists shows, the source works,
                    // its first show becomes the probe for the
                    // deeper legs, and the note keeps the distinction
                    // visible rather than hiding it.
                    val (shows, pageName) = try {
                        catalogueEvidence(source)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        throw (searchFailure ?: t)
                    }
                    when {
                        shows.isNotEmpty() -> {
                            if (probeShow == null) probeShow = shows.first()
                            val why = if (searchFailure != null) {
                                "Search took too long to answer"
                            } else {
                                "Search found nothing for '$PROBE_QUERY'"
                            }
                            Leg(true, "$why, but the source answers — its $pageName page lists ${shows.size} shows")
                        }
                        searchFailure != null -> throw searchFailure
                        else -> Leg(false, "Search came back empty")
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Leg(false, plainReason(t), t.fullReason())
        }

        // Leg 2 — episodes for the probe show.
        var probeEpisodes: List<eu.kanade.tachiyomi.animesource.model.SEpisode> = emptyList()
        val episodesLeg = try {
            val show = probeShow
            if (show == null) {
                Leg(false, "No show to open — the search leg found nothing")
            } else {
                probeEpisodes = ExtensionBridge.episodes(source, show)
                    .sortedBy { it.episode_number }
                if (probeEpisodes.isEmpty()) {
                    Leg(false, "The show's page listed no episodes")
                } else {
                    Leg(true, "Found ${probeEpisodes.size} episode${if (probeEpisodes.size == 1) "" else "s"}")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Leg(false, plainReason(t), t.fullReason())
        }

        // Leg 3 — video links for the first episode.
        var firstVideo: Video? = null
        val videosLeg = try {
            val ep = probeEpisodes.firstOrNull()
            if (ep == null) {
                Leg(false, "No episode to open — the episodes leg found nothing")
            } else {
                val videos = ExtensionBridge.videos(source, ep)
                firstVideo = videos.firstOrNull()
                if (videos.isEmpty()) {
                    Leg(false, "No video links came back")
                } else {
                    Leg(true, "Found ${videos.size} video link${if (videos.size == 1) "" else "s"}")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Leg(false, plainReason(t), t.fullReason())
        }

        // Leg 4 — the playable-link check: ask the first link's
        // server for its first bytes, with the headers the source
        // supplied for it. A video/playlist answers with media
        // bytes; a gated or broken link answers with a web page
        // (HTML) or an error — which is exactly the 1.1.8 failure
        // family, caught here before the viewer ever presses Play.
        val playableLeg = try {
            val video = firstVideo
            if (video == null) {
                Leg(false, "No link to check — the video-links leg found nothing")
            } else {
                checkPlayable(source, video)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Leg(false, plainReason(t), t.fullReason())
        }

        val result = SourceTestResult(
            sourceId = source.id,
            sourceName = source.name,
            testedAt = System.currentTimeMillis(),
            searchOk = searchLeg.ok,
            episodesOk = episodesLeg.ok,
            videosOk = videosLeg.ok,
            playableOk = playableLeg.ok,
            searchNote = searchLeg.note,
            episodesNote = episodesLeg.note,
            videosNote = videosLeg.note,
            playableNote = playableLeg.note
        )
        SourceTestStore.set(result)
        if (db != null) {
            try {
                db.sourceTests().upsert(result)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                // The in-memory verdict stands even if the write fails.
            }
            // Failed legs keep their full evidence in Diagnostics.
            val legs = listOf(
                "Search" to searchLeg, "Episodes" to episodesLeg,
                "Video links" to videosLeg, "Playable link" to playableLeg
            )
            for ((legName, leg) in legs) {
                if (!leg.ok) {
                    Diagnostics.record(
                        db, source.name, source.id.toString(),
                        "Source check — $legName", leg.note,
                        leg.detail.ifBlank { leg.note }
                    )
                }
            }
        }
        // The health write-off (1.15.0, C-B8): this is the tree's
        // single SourceHealth.set(..., Failed(...)) choke point,
        // and the 2-consecutive-failures rule is applied HERE. A
        // passed outcome resets the streak and earns Working at
        // once. A failed outcome only increments the streak: the
        // Failed status is written when the streak reaches
        // DOWN_AFTER_FAILURES; before that the source keeps
        // whatever status it already held (a proven Working source
        // stays Working, an unproven one stays unproven) — the
        // per-leg verdicts above are still stored and still land
        // in Diagnostics, only the write-off waits for the second
        // consecutive failure.
        if (result.allOk) {
            consecutiveFailures.remove(source.id)
            SourceHealth.set(
                source.id,
                SourceStatus.Working("Passed its check — search, episodes, videos and the play link all answered")
            )
        } else {
            val streak = consecutiveFailures.merge(source.id, 1, Int::plus) ?: 1
            if (streak >= DOWN_AFTER_FAILURES) {
                SourceHealth.set(
                    source.id,
                    SourceStatus.Failed(result.summaryLine())
                )
            }
        }
        return result
    }

    /** One bounded GET of the link's first bytes. Pass = the server
     *  answered with media-shaped bytes (anything that isn't an
     *  HTML page); the player still makes the final call at play
     *  time — this leg exists to catch dead/gated links early. */
    private suspend fun checkPlayable(source: AnimeCatalogueSource, video: Video): Leg =
        withContext(Dispatchers.IO) {
            val baseUrl = (source as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl
            val url = eu.kanade.tachiyomi.network.normalizeUrlForHttp(video.videoUrl, baseUrl)
                ?: return@withContext Leg(false, "The link's address couldn't be used")
            val headers = mutableMapOf<String, String>()
            video.headers?.forEach { (name, value) -> headers[name] = value }
            if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                headers["User-Agent"] = DEFAULT_UA
            }
            val client = NetworkHelper.get().client.newBuilder()
                .callTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url(url)
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .header("Range", "bytes=0-2047")
                .build()
            client.newCall(req).execute().use { res ->
                when {
                    res.code == 416 ->
                        Leg(true, "The play link answered")
                    !res.isSuccessful && res.code != 206 ->
                        Leg(false, "The link answered with an error (HTTP ${res.code})")
                    else -> {
                        // Manual bounded read — readNBytes needs
                        // API 33 and the box runs Android 11.
                        val stream = res.body?.byteStream()
                        val buf = ByteArray(2048)
                        var read = 0
                        if (stream != null) {
                            while (read < buf.size) {
                                val n = stream.read(buf, read, buf.size - read)
                                if (n < 0) break
                                read += n
                            }
                        }
                        val bytes = buf.copyOf(read)
                        if (bytes.isEmpty()) {
                            Leg(false, "The link answered with nothing")
                        } else if (looksLikeHtml(bytes)) {
                            Leg(false, "The link answered with a web page instead of a video")
                        } else {
                            Leg(true, "The play link answered with video data")
                        }
                    }
                }
            }
        }

    /** HTML detection on the first bytes: after whitespace/BOM, a
     *  '<' means a web page (a landing/challenge/gate), whatever
     *  the Content-Type claims. Playlists start with '#', media
     *  containers with their own magic — never '<'. */
    private fun looksLikeHtml(bytes: ByteArray): Boolean {
        var i = 0
        // UTF-8 BOM
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            i = 3
        }
        while (i < bytes.size && (bytes[i] == 0x20.toByte() || bytes[i] == 0x09.toByte() ||
                bytes[i] == 0x0A.toByte() || bytes[i] == 0x0D.toByte())
        ) {
            i++
        }
        return i < bytes.size && bytes[i] == '<'.code.toByte()
    }
}
