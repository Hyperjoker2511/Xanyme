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
 */
object SourceSelfTest {

    private const val PROBE_QUERY = "Naruto"
    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

    private data class Leg(val ok: Boolean, val note: String, val detail: String = "")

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
            val results = ExtensionBridge.search(source, PROBE_QUERY)
            if (probeShow == null) probeShow = results.firstOrNull()
            if (results.isEmpty()) {
                Leg(false, "Search came back empty")
            } else {
                Leg(true, "Search answered with ${results.size} result${if (results.size == 1) "" else "s"}")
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
        SourceHealth.set(
            source.id,
            if (result.allOk) {
                SourceStatus.Working("Passed its check — search, episodes, videos and the play link all answered")
            } else {
                SourceStatus.Failed(result.summaryLine())
            }
        )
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
