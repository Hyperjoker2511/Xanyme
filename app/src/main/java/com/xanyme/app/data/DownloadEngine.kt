package com.xanyme.app.data

import android.content.Context
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

// ── Download content guards (1.23.33) ────────────────────────
// Pure helpers, unit-tested in DownloadFix12333Test. The rule
// they serve: a manifest is never a finished download, and a
// stated separate sound track is never silently dropped.

/** One EXT-X-MEDIA rendition of an HLS master playlist. */
internal data class HlsMediaRendition(
    val type: String,
    val groupId: String,
    val name: String,
    val language: String?,
    val uri: String?,
    val isDefault: Boolean,
    val forced: Boolean = false,
    val autoSelect: Boolean = false,
    val characteristics: String = "",
    val channels: String = "",
    val stableRenditionId: String = "",
    val assocLanguage: String = ""
) {
    val identity: String
        get() = listOf(
            type, groupId, name, language.orEmpty(),
            uri.orEmpty(), isDefault, forced,
            autoSelect, characteristics, channels,
            stableRenditionId, assocLanguage
        ).joinToString("|")
}

/** Content-Range facts: (start,total) either may
 *  be null when unstated/star. Pure. */
internal fun parseContentRange(
    header: String?
): Pair<Long?, Long?> {
    val m = Regex(
        """bytes\s+(\d+)-(\d+)/(\d+|\*)"""
    ).find(header.orEmpty())
    if (m != null) {
        return m.groupValues[1].toLongOrNull() to
            m.groupValues[3].toLongOrNull()
    }
    val star = Regex("""bytes\s+\*/(\d+)""")
        .find(header.orEmpty())
    return null to star?.groupValues?.get(1)
        ?.toLongOrNull()
}

/** A 416 proves whole only when stated total
 *  equals bytes already on disk. Pure. */
internal fun range416ProvesWhole(
    existing: Long, header: String?
): Boolean {
    val total = parseContentRange(header).second
    return existing > 0 && total != null &&
        total == existing
}

/** The chosen EXT-X-STREAM-INF variant and the rendition
 *  groups it names (AUDIO= / SUBTITLES=), when it names any. */
internal data class HlsVariant(
    val uri: String,
    val bandwidth: Long,
    val height: Int?,
    val audioGroup: String?,
    val subtitlesGroup: String?
)

/** Attribute list of an HLS tag line, quote-aware: a NAME may
 *  itself contain commas and '=' signs. */
internal fun parseHlsAttributes(line: String): Map<String, String> {
    val attrs = mutableMapOf<String, String>()
    val body = line.substringAfter(':', "")
    for (m in Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""").findAll(body)) {
        attrs[m.groupValues[1]] =
            m.groupValues[2].removeSurrounding("\"").trim()
    }
    return attrs
}

/** Every EXT-X-MEDIA rendition a master playlist states, in
 *  playlist order — audio, subtitles, video, captions alike.
 *  Nothing stated is hidden from the download decision. */
internal fun parseHlsMediaRenditions(
    masterText: String
): List<HlsMediaRendition> =
    masterText.lines().mapNotNull { raw ->
        val line = raw.trim()
        if (!line.startsWith("#EXT-X-MEDIA:")) return@mapNotNull null
        val a = parseHlsAttributes(line)
        HlsMediaRendition(
            type = a["TYPE"].orEmpty().uppercase(),
            groupId = a["GROUP-ID"].orEmpty(),
            name = a["NAME"].orEmpty(),
            language = a["LANGUAGE"]?.ifBlank { null },
            uri = a["URI"]?.ifBlank { null },
            isDefault = a["DEFAULT"].equals("YES", ignoreCase = true),
            forced = a["FORCED"].equals("YES", true),
            autoSelect = a["AUTOSELECT"].equals("YES", true),
            characteristics = a["CHARACTERISTICS"].orEmpty(),
            channels = a["CHANNELS"].orEmpty(),
            stableRenditionId =
                a["STABLE-RENDITION-ID"].orEmpty(),
            assocLanguage = a["ASSOC-LANGUAGE"].orEmpty()
        )
    }

/** Remove one attribute from an HLS tag line — used when a
 *  rendition group could not land, so the rewritten master
 *  does not name a group that is not in it. */
internal fun droppedRenditionNote(names: List<String>): String? =
    names.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }
        ?.let { "Some tracks were not downloaded: " + it.joinToString(", ") }

internal fun stripHlsAttribute(line: String, name: String): String =
    line.replace(Regex(""",?\s*$name=("[^"]*"|[^,]*)"""), "")
        .replace(":,", ":")

/** A .mpd path (query/fragment ignored) is a DASH manifest. */
internal fun isDashManifestUrl(url: String): Boolean =
    url.substringBefore('?').substringBefore('#')
        .endsWith(".mpd", ignoreCase = true)

internal fun isDashContentType(contentType: String): Boolean {
    val t = contentType.lowercase()
    return t.contains("dash+xml") || t.contains("mpeg.dash") ||
        t.contains("vnd.mpeg.dash")
}

/** The head of a DASH manifest: an <MPD root, usually behind
 *  an XML declaration. A media file's binary head does not
 *  carry this text. */
internal fun looksLikeDashManifest(head: String): Boolean {
    val h = head.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    return h.contains("<MPD") &&
        (h.startsWith("<") || h.contains("urn:mpeg:dash"))
}

internal fun looksLikeHtml(head: String): Boolean {
    val h = head.trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()
    return h.startsWith("<!doctype html") || h.startsWith("<html") ||
        h.startsWith("<head") || h.startsWith("<body")
}

/** The subtitle format a file's head actually is, by its own
 *  markers — never by the URL's claim alone. Null when the
 *  head is empty, a web page, or no known subtitle shape. */
internal fun detectSubtitleExtension(head: String): String? {
    val h = head.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    if (h.isBlank() || looksLikeHtml(h)) return null
    return when {
        h.startsWith("WEBVTT") -> ".vtt"
        h.contains("<tt") || h.contains("<dfxp") -> ".ttml"
        h.contains("[Script Info]") || h.contains("Dialogue:") -> ".ass"
        h.contains("-->") -> ".srt"
        else -> null
    }
}

/** A subtitle sidecar counts only when its content is a real
 *  subtitle (1.23.33): an HTML error page or an empty body
 *  saved as .vtt used to count as a landed track. */
internal fun subtitleContentLooksValid(head: String): Boolean =
    detectSubtitleExtension(head) != null

/** The sidecar extension a subtitle URL states, TTML kept as
 *  TTML (it used to be renamed .vtt, which no parser reads
 *  as TTML). Null when the URL states no known subtitle type. */
internal fun statedSubtitleExtension(url: String): String? {
    val path = url.substringBefore('?').substringBefore('#')
    val dot = path.lastIndexOf('.')
    if (dot < 0 || dot < path.lastIndexOf('/')) return null
    val ext = path.substring(dot).lowercase()
    return ext.takeIf {
        it in setOf(".vtt", ".srt", ".ass", ".ssa", ".ttml", ".dfxp")
    }
}

/**
 * The downloads engine (1.16.0, brief decision D5): in-process,
 * on an application-scope IO scope, ONE transfer at a time — the
 * box has ~2 GB of RAM, and a sequential queue is the honest
 * shape for it. No foreground service, no new permissions: files
 * land in app-private storage. If the process dies mid-transfer
 * the item reverts to QUEUED at the next [init] and the queue
 * resumes — the recorded, honest limitation of the in-process
 * road.
 *
 * Resolution mirrors the PLAYER's own path, at enqueue time,
 * with the live objects in hand: the extension road goes through
 * [ExtensionBridge.videos]; the AniList road through
 * [com.xanyme.app.ui.screens.VideoResolver.resolveDetailed].
 * The player's first-pick rule, which this engine copies: the
 * bridge returns its videos best-first — ExtensionBridge ends
 * with `out.sortedByDescending { it.resolution ?: 0 }` — and
 * the player then ranks by the viewer's preferred sub-type
 * (hard-sub by default) and starts from index 0. Downloads
 * follow the SAME preference on both roads (1.22.9 fresh
 * review: they used to take the raw first video / the
 * resolver's default ranking, so a Soft/Dub preference was
 * honoured in playback and ignored in downloads). The
 * chosen URL + headers + subtitle tracks are
 * persisted in the manifest at enqueue, so a queued download
 * survives a restart without re-asking the source; only when a
 * stored URL refuses at transfer start (HTTP 4xx) is the source
 * asked again, once, by rebuilding it (see [reResolve]).
 *
 * Transfers stream in 64 KB chunks — a whole file is NEVER held
 * in memory. Every failure lands as FAILED with a plain-words
 * reason on the row and the full detail in Diagnostics.
 */
object DownloadEngine {

    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

    /** The protected-stream sentence, verbatim from the brief:
     *  an encrypted HLS stream (EXT-X-KEY) cannot be downloaded. */
    private const val PROTECTED_PLAIN =
        "This episode's stream is protected, so it can't be downloaded."

    /** 1.23.33: a DASH manifest is not a video file. Saving
     *  the .mpd and calling it DONE was a silent broken
     *  download; the row now fails in plain words (and the
     *  re-resolve road first tries another offered server). */
    private const val DASH_PLAIN =
        "This server uses a DASH stream, which can't be downloaded yet — pick another server to download"

    /** 1.23.33: sound in a separate file the local player
     *  cannot attach. One sentence everywhere this is said. */
    private const val SEPARATE_AUDIO_PLAIN =
        "This server keeps sound in a separate file, so the download would be silent — pick another server to download"

    /** Resolution must answer within this, or the row fails in
     *  plain words instead of spinning forever (1.18.4). */
    private const val RESOLVE_TIMEOUT_MS = 120_000L

    /** No byte progress for this long = stalled: the watchdog
     *  stops the transfer and the row fails plainly (or the
     *  next offered video is tried once) instead of an endless
     *  spinner on a dead/slow host (1.18.4). */
    private const val STALL_TIMEOUT_MS = 75_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _items = MutableStateFlow<List<DownloadItem>>(emptyList())
    val items: StateFlow<List<DownloadItem>> = _items.asStateFlow()

    private val started = AtomicBoolean(false)

    @Volatile private var appContext: Context? = null
    @Volatile private var db: AppDatabase? = null

    private val queueLock = Any()
    private var queueJob: Job? = null
    private val transferJobs = ConcurrentHashMap<String, Job>()

    /** Ids the viewer cancelled/deleted: their transfers stop at
     *  the next chunk and their late writes are dropped. */
    private val cancelled = ConcurrentHashMap.newKeySet<String>()

    /** (mediaId, episode, sourceId) triples with a resolution in
     *  flight, so a double-tap can't enqueue the same episode
     *  twice while the first tap is still resolving. */
    private val resolving = ConcurrentHashMap.newKeySet<String>()

    /** Row ids whose stream link is still being resolved (1.18.4):
     *  the row exists from the tap (QUEUED, no URL yet) so the
     *  viewer sees it immediately; the queue must not pick it
     *  up until resolution fills the URL in. */
    private val resolvingIds = ConcurrentHashMap.newKeySet<String>()

    /** The live HTTP call of each transfer, so cancel and the
     *  stall watchdog can stop a blocking read at once instead
     *  of waiting for the next chunk check. */
    private val activeCalls = ConcurrentHashMap<String, Call>()

    /** Last byte-progress moment per transfer (stall watchdog). */
    private val lastProgressAt = ConcurrentHashMap<String, Long>()

    /** Ids the watchdog declared stalled (not viewer-cancelled). */
    private val stalled = ConcurrentHashMap.newKeySet<String>()

    /** A kick that arrived while the queue was finishing: the
     *  queue loops once more instead of stranding the new row
     *  QUEUED forever (the lost-wakeup race). Guarded by
     *  [queueLock]. */
    private var pendingKick = false

    /**
     * Idempotent startup: load the manifest, revert any
     * DOWNLOADING item to QUEUED (its process died mid-transfer),
     * and resume the queue. Called from MainActivity.onCreate.
     */
    fun init(context: Context) {
        appContext = context.applicationContext
        DownloadStore.init(context.applicationContext)
        if (db == null) db = AppDatabase.get(context.applicationContext)
        if (!started.compareAndSet(false, true)) {
            publish()
            kick()
            return
        }
        for (row in DownloadStore.storedAll()) {
            if (row.item.state == DownloadState.DOWNLOADING) {
                DownloadStore.upsertStored(
                    row.copy(
                        item = row.item.copy(
                            state = DownloadState.QUEUED,
                            progressPercent = -1
                        )
                    )
                )
            }
        }
        publish()
        kick()
    }

    /**
     * The download pick from a raw video list: the player's
     * ranking (preferred sub-type first, named types before
     * unnamed, bridge resolution order inside each rank —
     * stable sort), first of the result. [excludeUrl] skips
     * the URL that just refused (re-resolve).
     */
    private fun pickVideo(
        videos: List<Video>,
        preferredSubType: String,
        excludeUrl: String? = null,
        row: StoredDownload? = null,
        source: AnimeCatalogueSource? = null
    ): Video? =
        // 1.23.33: a video whose sound is a separate file
        // cannot be downloaded whole, so a muxed offer always
        // ranks ahead of it — the download then succeeds on
        // the feasible server instead of failing on the first.
        videos.sortedWith(
            compareBy<Video> { it.audioTracks.isNotEmpty() }
                .thenBy { v ->
                    com.xanyme.app.ui.screens.subTypeRank(
                        com.xanyme.app.ui.screens.parseSubType(
                            v.videoTitle,
                            v.subtitleTracks.isNotEmpty(),
                            v.audioTracks.map { it.lang }
                        ),
                        preferredSubType
                    )
                }
        ).firstOrNull { v ->
            excludeUrl == null || row == null || source == null ||
                rowFromVideo(row, v, source).videoUrl != excludeUrl
        }

    // ── Enqueue ───────────────────────────────────────────────

    /**
     * Extension road (the contract entry): resolve IMMEDIATELY
     * from the live source/anime/episode the caller holds — the
     * same objects Play would use — persist the chosen stream,
     * and queue the transfer. A duplicate of a QUEUED /
     * DOWNLOADING / DONE row is a no-op.
     */
    fun enqueue(
        context: Context,
        mediaId: Int, title: String,
        coverUrl: String?, episodeNumber: Int, episodeTitle: String,
        source: AnimeCatalogueSource, anime: SAnime, episode: SEpisode
    ) {
        init(context)
        val sourceId = source.id.toString()
        val key = tripleKey(mediaId, episodeNumber, sourceId)
        if (isDuplicate(mediaId, episodeNumber, sourceId)) return
        if (!resolving.add(key)) return
        // 1.18.4: the row exists from the tap. Before, no row
        // appeared until resolution finished, so a slow or hung
        // source looked like a dead button / endless spinner
        // with nothing on the Downloads screen either.
        val base = DownloadItem(
            id = UUID.randomUUID().toString(),
            mediaId = mediaId, title = title, coverUrl = coverUrl,
            episodeNumber = episodeNumber, episodeTitle = episodeTitle,
            sourceId = sourceId,
            animeUrl = anime.url, episodeUrl = episode.url,
            state = DownloadState.QUEUED,
            downloadedBytes = 0L, totalBytes = -1L,
            localPath = null, plainError = null,
            createdAt = System.currentTimeMillis()
        )
        clearFailedTriple(base)
        resolvingIds += base.id
        DownloadStore.upsertStored(
            StoredDownload(base, source.name, "", emptyList(), emptyList(), null)
        )
        publish()
        scope.launch {
            try {
                val videos = try {
                    withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
                        // The viewer's Download tap: manual resolve,
                        // never gate-blocked.
                        ExtensionBridge.videos(source, episode, manual = true, origin = StreamWalkPolicy.RoadOrigin.DOWNLOAD)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    insertFailed(base, source.name, t.plainUserReason(), t.fullReason())
                    return@launch
                }
                if (videos == null) {
                    insertFailed(
                        base, source.name,
                        "The source took too long to give a download link — tap Retry",
                        "ExtensionBridge.videos did not answer within ${RESOLVE_TIMEOUT_MS}ms for ${episode.url}"
                    )
                    return@launch
                }
                // The player's pick (see the class doc):
                // preferred sub-type ranking over the
                // best-first list, take the first.
                val video = pickVideo(
                    videos,
                    PlaybackSettings.preferredSubType(context)
                )
                if (video == null) {
                    insertFailed(
                        base, source.name,
                        "No playable videos came back",
                        "ExtensionBridge.videos returned an empty list for ${episode.url}"
                    )
                    return@launch
                }
                if (cancelled.contains(base.id)) return@launch
                if (video.audioTracks.isNotEmpty()) {
                    insertFailed(base, source.name,
                        SEPARATE_AUDIO_PLAIN,
                        "Separate audio tracks: " + video.audioTracks.map { it.lang })
                    return@launch
                }
                insertResolved(rowFromVideo(StoredDownload(base, source.name, "", emptyList(), emptyList(), null), video, source))
            } finally {
                resolving.remove(key)
                resolvingIds.remove(base.id)
                kick()
            }
        }
    }

    /**
     * AniList road: resolve through the player's own resolver
     * (preferred source first, then the rest) and queue its
     * first link. Used by callers that hold an AniList identity
     * rather than a live source session. Row-first like
     * [enqueue] (1.18.4).
     */
    fun enqueueAniList(
        context: Context,
        mediaId: Int, title: String,
        coverUrl: String?, episodeNumber: Int, episodeTitle: String,
        preferredSourceId: String?
    ) {
        init(context)
        val pref = preferredSourceId?.takeUnless { it == "auto" }
        if (DownloadStore.all().any {
                it.mediaId == mediaId && it.episodeNumber == episodeNumber &&
                    it.state != DownloadState.FAILED
            }
        ) return
        val base = DownloadItem(
            id = UUID.randomUUID().toString(),
            mediaId = mediaId, title = title, coverUrl = coverUrl,
            episodeNumber = episodeNumber, episodeTitle = episodeTitle,
            sourceId = pref ?: "",
            animeUrl = "", episodeUrl = "",
            state = DownloadState.QUEUED,
            downloadedBytes = 0L, totalBytes = -1L,
            localPath = null, plainError = null,
            createdAt = System.currentTimeMillis()
        )
        clearFailedTriple(base)
        resolvingIds += base.id
        DownloadStore.upsertStored(
            StoredDownload(base, "", "", emptyList(), emptyList(), null)
        )
        publish()
        scope.launch {
            try {
                val database = db
                if (database == null) {
                    insertFailed(base, "", "Downloads aren't ready yet — tap Retry", "AppDatabase was null at enqueue")
                    return@launch
                }
                val out = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
                    com.xanyme.app.ui.screens.VideoResolver.resolveDetailed(
                        mediaId, episodeNumber, pref, database, manual = true,
                        origin = StreamWalkPolicy.RoadOrigin.DOWNLOAD,
                        preferredSubType =
                            PlaybackSettings.preferredSubType(context)
                    )
                }
                if (out == null) {
                    insertFailed(
                        base, "",
                        "The source took too long to give a download link — tap Retry",
                        "VideoResolver did not answer within ${RESOLVE_TIMEOUT_MS}ms"
                    )
                    return@launch
                }
                when (out) {
                    is com.xanyme.app.ui.screens.ResolveOutcome.Success -> {
                        // 1.23.33: prefer a muxed offer over a
                        // separate-sound one (see pickVideo).
                        val link = out.videos.firstOrNull {
                            it.audioUrls.isEmpty()
                        } ?: out.videos.firstOrNull()
                        if (link == null) {
                            insertFailed(base, out.sourceName, "No playable videos came back", "Resolver returned no links")
                            return@launch
                        }
                        if (cancelled.contains(base.id)) return@launch
                        if (link.audioUrls.isNotEmpty()) {
                            insertFailed(base, out.sourceName,
                                SEPARATE_AUDIO_PLAIN,
                                "Separate audio: " + link.audioUrls.map { it.first })
                            return@launch
                        }
                        insertResolved(
                            StoredDownload(
                                item = base.copy(sourceId = out.sourceId.toString()),
                                sourceName = out.sourceName,
                                videoUrl = link.url,
                                headers = link.headers.entries.map { it.key to it.value },
                                subtitleTracks = link.subtitleUrls,
                                subtitleHeaders = subtitleHeadersFor(link)
                                    .entries.map { it.key to it.value },
                                resolution = parseQuality(link.quality)
                            )
                        )
                    }
                    is com.xanyme.app.ui.screens.ResolveOutcome.Failure -> {
                        insertFailed(base, "", out.reason, out.detail)
                    }
                }
            } finally {
                resolvingIds.remove(base.id)
                kick()
            }
        }
    }

    // ── Row actions ───────────────────────────────────────────

    /** Cancel: stop the transfer, delete the partial, remove the row. */
    fun cancel(id: String) {
        cancelled += id
        activeCalls[id]?.cancel()
        transferJobs[id]?.cancel()
        DownloadStore.remove(id)
        appContext?.let { DownloadStore.itemDir(it, id).deleteRecursively() }
        publish()
    }

    /** Retry: a FAILED (or stuck) row goes back to QUEUED with
     *  its stored stream facts; the 4xx re-resolution at transfer
     *  start covers a stream that has since moved. */
    fun retry(id: String) {
        val row = DownloadStore.stored(id) ?: return
        cancelled.remove(id)
        stalled.remove(id)
        DownloadStore.upsertStored(
            row.copy(
                item = row.item.copy(
                    state = DownloadState.QUEUED,
                    plainError = null,
                    downloadedBytes = 0L,
                    progressPercent = -1
                )
            )
        )
        publish()
        kick()
    }

    /** One press: the files and the row are gone. */
    fun deleteItem(context: Context, id: String) {
        cancelled += id
        activeCalls[id]?.cancel()
        transferJobs[id]?.cancel()
        DownloadStore.remove(id)
        DownloadStore.itemDir(context, id).deleteRecursively()
        publish()
    }

    /** Settings switch (Round 1): delete an episode's download
     *  once it has been watched. Default OFF. */
    const val KEY_DELETE_WATCHED = "delete_watched_downloads"

    /**
     * Delete-watched-downloads (Round 1): when the Settings
     * switch is on, remove every DONE download of exactly this
     * episode (files + row, through [deleteItem]). Callers own
     * the TIMING, which is the trap this feature carries:
     * watched-marking fires at 92% of playback, and deleting
     * then would break the last 8% of a downloaded file still
     * playing — so the player calls this only at episode END,
     * on leaving the player, or when advancing, never from the
     * 92% mark. A manual mark-watched outside the player is
     * safe to call immediately. Returns true when a download
     * was actually removed.
     */
    fun deleteWatchedIfEnabled(
        context: Context,
        mediaId: Int,
        episodeNumber: Int
    ): Boolean {
        @Suppress("DEPRECATION")
        val enabled = android.preference.PreferenceManager
            .getDefaultSharedPreferences(context)
            .getBoolean(KEY_DELETE_WATCHED, false)
        if (!enabled) return false
        DownloadStore.init(context.applicationContext)
        val matches = DownloadStore.all().filter {
            it.mediaId == mediaId &&
                it.episodeNumber == episodeNumber &&
                it.state == DownloadState.DONE
        }
        for (item in matches) deleteItem(context, item.id)
        return matches.isNotEmpty()
    }

    // ── Queue ─────────────────────────────────────────────────

    private fun kick() {
        synchronized(queueLock) {
            if (queueJob?.isActive == true) {
                // The queue may be about to exit; make it look
                // once more rather than stranding this row.
                pendingKick = true
                return
            }
            queueJob = scope.launch { runQueue() }
        }
    }

    private suspend fun runQueue() {
        while (true) {
            val next = DownloadStore.storedAll()
                .filter {
                    it.item.state == DownloadState.QUEUED &&
                        it.item.id !in resolvingIds
                }
                .minByOrNull { it.item.createdAt }
            if (next == null) {
                val again = synchronized(queueLock) {
                    if (pendingKick) {
                        pendingKick = false
                        true
                    } else {
                        queueJob = null
                        false
                    }
                }
                if (again) continue else break
            }
            // The transfer runs as its own job so cancel(id) can
            // stop IT without stopping the queue behind it.
            val job = scope.async { doTransfer(next.item.id) }
            transferJobs[next.item.id] = job
            try {
                job.await()
            } catch (e: CancellationException) {
                // The transfer was cancelled by the viewer (its
                // row is already removed); the queue moves on.
            } finally {
                transferJobs.remove(next.item.id, job)
            }
        }
    }

    private suspend fun doTransfer(id: String) {
        var row = DownloadStore.stored(id) ?: return
        if (cancelled.contains(id)) return
        // A row enqueued before its resolution failed carries no
        // URL: re-resolve before anything else.
        if (row.videoUrl.isBlank()) {
            val fresh = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { reResolve(row) }
            if (fresh == null) {
                fail(row, "Couldn't get a fresh link for this episode. Check the connection and try again.",
                    "Stored row had no video URL and re-resolution found nothing")
                return
            }
            row = fresh
        }
        row = row.copy(
            item = row.item.copy(
                state = DownloadState.DOWNLOADING,
                plainError = null,
                downloadedBytes = 0L,
                progressPercent = -1
            )
        )
        DownloadStore.upsertStored(row)
        publish()
        lastProgressAt[id] = System.currentTimeMillis()
        // Stall watchdog (1.18.4): a host that stops sending
        // (or trickles) used to spin forever with no progress
        // and no failure. No byte progress for
        // STALL_TIMEOUT_MS stops the live call; the transfer
        // then fails plainly or tries the next offered video.
        val watchdog = scope.launch {
            while (isActive) {
                delay(10_000)
                val last = lastProgressAt[id] ?: break
                if (System.currentTimeMillis() - last > STALL_TIMEOUT_MS &&
                    !cancelled.contains(id)
                ) {
                    // Fire, then RE-ARM for the retry/alternate
                    // attempt that follows — a one-shot
                    // watchdog left later attempts unguarded.
                    stalled += id
                    activeCalls[id]?.cancel()
                    lastProgressAt[id] = System.currentTimeMillis()
                }
            }
        }
        try {
            performTransfer(row, allowReResolve = true)
        } catch (e: CancellationException) {
            // Cancelled by the viewer: cancel() already removed
            // the row and the partial. Nothing to record.
        } catch (e: ProtectedStream) {
            if (!cancelled.contains(id)) {
                fail(row, PROTECTED_PLAIN, "The HLS playlist carries an EXT-X-KEY (encrypted stream)")
            }
        } catch (e: Stall) {
            if (!cancelled.contains(id)) {
                fail(
                    row,
                    "The download stalled — the source stopped sending. Tap Retry",
                    "No byte progress for ${STALL_TIMEOUT_MS}ms"
                )
            }
        } catch (t: Throwable) {
            if (!cancelled.contains(id)) {
                fail(row, t.plainUserReason(), t.fullReason())
            }
        } finally {
            watchdog.cancel()
            lastProgressAt.remove(id)
            stalled.remove(id)
            activeCalls.remove(id)
        }
    }

    // ── Transfer ──────────────────────────────────────────────

    private class HttpStatus(val code: Int) : Exception("HTTP $code")
    private class ProtectedStream : Exception("EXT-X-KEY")
    private class Stall : Exception("stalled")

    /** 1.23.33: this stream shape can never land as a whole
     *  local file (DASH manifest, separate sound that could
     *  not be fetched). Carries its plain sentence. It is an
     *  IOException so the re-resolve road still tries another
     *  offered server, but the resume-retry road must not
     *  re-ask the same stream — it would answer the same. */
    private class NotDownloadable(plain: String) :
        java.io.IOException(plain)

    /** Download transfers never ride the shared 10 MB HTTP
     *  cache (1.18.4): segment/file bodies churned it and a
     *  cached playlist could go stale. Same DNS/cookies/UA. */
    private fun downloadClient(): OkHttpClient =
        NetworkHelper.get().client.newBuilder().cache(null).build()

    /** Run one request with its call registered, so cancel /
     *  the stall watchdog can stop the blocking read at once.
     *  A watchdog-cancelled call surfaces as [Stall]. */
    private inline fun <T> executeTracked(
        id: String,
        client: OkHttpClient,
        request: Request,
        block: (Response) -> T
    ): T {
        val call = client.newCall(request)
        activeCalls[id] = call
        try {
            return call.execute().use(block)
        } catch (e: java.io.IOException) {
            if (stalled.contains(id)) throw Stall()
            throw e
        } finally {
            activeCalls.remove(id, call)
        }
    }

    private fun touchProgress(id: String) {
        lastProgressAt[id] = System.currentTimeMillis()
    }

    private suspend fun performTransfer(row: StoredDownload, allowReResolve: Boolean, resumeAttemptsLeft: Int = 2) {
        val ctx = appContext ?: throw IllegalStateException("DownloadEngine not initialised")
        val dir = DownloadStore.itemDir(ctx, row.item.id).apply { mkdirs() }
        if (dir.usableSpace in 1 until 200L * 1024 * 1024) {
            throw java.io.IOException("Not enough storage left to download — free some space and tap Retry")
        }
        touchProgress(row.item.id)
        try {
            // 1.23.33: a .mpd is a manifest, never the video.
            if (isDashManifestUrl(row.videoUrl)) {
                throw NotDownloadable(DASH_PLAIN)
            }
            val isHls = sniffIsHls(row)
            if (isHls) {
                performHls(row, dir)
            } else {
                performDirect(row, dir)
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            // 1.18.4: the first offered video is not the only
            // chance. A dead/refusing/protected/stalled first
            // host gets ONE re-resolution that picks a
            // DIFFERENT offered video before the row fails —
            // before, the same first pick was retried or the
            // row simply spun/failed.
            // Auto-retry with resume first (owner evidence:
            // "Software caused connection abort" mid-download
            // left manual Retry/Delete only): a dropped
            // connection retries the SAME stream a few times
            // with backoff, resuming from the partial bytes
            // already on disk — progress is never thrown away.
            if ((t is java.io.IOException || t is Stall) &&
                t !is NotDownloadable &&
                resumeAttemptsLeft > 0 && !cancelled.contains(row.item.id)
            ) {
                stalled.remove(row.item.id)
                val stored = DownloadStore.stored(row.item.id)
                if (stored != null) {
                    DownloadStore.upsertStored(
                        stored.copy(
                            item = stored.item.copy(
                                plainError = "Connection dropped — retrying, keeping your progress"
                            )
                        )
                    )
                    publish()
                }
                delay(if (resumeAttemptsLeft == 2) 3_000 else 8_000)
                touchProgress(row.item.id)
                performTransfer(row, allowReResolve, resumeAttemptsLeft - 1)
                return
            }
            val retryable = t is HttpStatus || t is Stall ||
                t is ProtectedStream || t is java.io.IOException
            if (allowReResolve && retryable && !cancelled.contains(row.item.id)) {
                touchProgress(row.item.id)
                val fresh = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
                    reResolve(row, excludeUrl = row.videoUrl)
                }
                touchProgress(row.item.id)
                if (fresh != null && fresh.videoUrl.isNotBlank() &&
                    fresh.videoUrl != row.videoUrl
                ) {
                    stalled.remove(row.item.id)
                    val resumed = fresh.copy(
                        item = fresh.item.copy(
                            state = DownloadState.DOWNLOADING,
                            downloadedBytes = 0L,
                            progressPercent = -1
                        )
                    )
                    DownloadStore.upsertStored(resumed)
                    publish()
                    dir.deleteRecursively()
                    performTransfer(resumed, allowReResolve = false)
                    return
                }
            }
            if (t is HttpStatus) {
                throw java.io.IOException("HTTP ${t.code} downloading ${row.videoUrl}")
            }
            throw t
        }
    }

    /**
     * HLS by CONTENT (1.17.11, audit D12): the road used to be
     * chosen by a ".m3u8" substring test on the URL, so an
     * extension-less playlist URL went down the direct road
     * and landed as a DONE text file no player can open. A
     * ".m3u8" in the URL still short-circuits to HLS (no
     * extra request); otherwise the first bytes decide — an
     * mpegurl Content-Type or an "#EXTM3U" prefix means HLS.
     * Any sniff failure answers false, so the direct road
     * runs and its own error / re-resolve path reports
     * honestly, exactly as before.
     */
    private fun sniffIsHls(row: StoredDownload): Boolean {
        if (row.videoUrl.contains(".m3u8", ignoreCase = true)) return true
        return try {
            val client = downloadClient()
            val request = buildRequest(row.videoUrl, row.headers)
                .newBuilder()
                .header("Range", "bytes=0-2047")
                .build()
            executeTracked(row.item.id, client, request) { res ->
                if (!res.isSuccessful) return false
                val type = res.body?.contentType()?.toString().orEmpty()
                // 1.23.33: DASH by content type or by its
                // <MPD head (extension-less manifest URLs
                // used to land as a DONE manifest file).
                if (isDashContentType(type)) {
                    throw NotDownloadable(DASH_PLAIN)
                }
                if (type.contains("mpegurl", ignoreCase = true) ||
                    type.contains("m3u8", ignoreCase = true)
                ) {
                    return true
                }
                val head = res.peekBody(4096).bytes()
                    .toString(Charsets.UTF_8)
                if (looksLikeDashManifest(head)) {
                    throw NotDownloadable(DASH_PLAIN)
                }
                head.trimStart().startsWith("#EXTM3U")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Stall) {
            throw e
        } catch (e: NotDownloadable) {
            throw e
        } catch (t: Throwable) {
            false
        }
    }

    /** 1.23.33: the last gate before DONE on the direct road.
     *  An empty file, a DASH manifest, an HLS playlist or a
     *  web page is not a downloaded episode, whatever the
     *  server called it. */
    private fun validateDirectFile(file: File) {
        if (!file.exists() || file.length() <= 0L) {
            throw java.io.IOException(
                "The server sent an empty file instead of the video — tap Retry"
            )
        }
        if (isDashManifestUrl(file.name)) {
            throw NotDownloadable(DASH_PLAIN)
        }
        val head = file.inputStream().use { input ->
            val buf = ByteArray(4096)
            val n = input.read(buf)
            if (n <= 0) "" else String(buf, 0, n, Charsets.UTF_8)
        }
        when {
            looksLikeDashManifest(head) ->
                throw NotDownloadable(DASH_PLAIN)
            looksLikeHtml(head) -> throw java.io.IOException(
                "The server sent a web page instead of the video — tap Retry"
            )
            head.trimStart().startsWith("#EXTM3U") ->
                throw NotDownloadable(
                    "This server sent a playlist instead of the video file, so it can't be downloaded — pick another server"
                )
        }
    }

    private fun performDirect(row: StoredDownload, dir: File) {
        val client = downloadClient()
        val name = directFileName(row.videoUrl)
        val part = File(dir, "$name.part")
        val target = File(dir, name)
        // Resume (1.18.4/1.19.0): bytes already on disk are
        // kept and a Range request continues from there; a
        // server that ignores Range (200) restarts cleanly.
        val existing = if (part.exists()) part.length() else 0L
        val request = buildRequest(row.videoUrl, row.headers).newBuilder()
            .apply { if (existing > 0) header("Range", "bytes=$existing-") }
            .build()
        executeTracked(row.item.id, client, request) { res ->
            if (res.code == 416 && existing > 0 &&
                !range416ProvesWhole(
                    existing,
                    res.header("Content-Range")
                )
            ) {
                part.delete()
                throw java.io.IOException(
                    "The saved partial did not match the server file — tap Retry"
                )
            }
            if (res.code == 416 && existing > 0) {
                // Range beyond end: the partial is already
                // whole — but whole WHAT? A manifest partial
                // from an older build must not finish DONE.
                try {
                    validateDirectFile(part)
                } catch (t: Throwable) {
                    part.delete()
                    throw t
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true); part.delete()
                }
                val subs = downloadSubtitles(row, dir)
                finishDone(row, target.absolutePath, target.length(), subs)
                return@executeTracked
            }
            if (!res.isSuccessful) throw HttpStatus(res.code)
            val ctype = res.header("Content-Type")?.lowercase().orEmpty()
            if (isDashContentType(ctype)) {
                throw NotDownloadable(DASH_PLAIN)
            }
            if (ctype.contains("text/html")) {
                throw java.io.IOException("The server sent a web page instead of the video — tap Retry")
            }
            val body = res.body ?: throw java.io.IOException("Empty body for ${row.videoUrl}")
            if (res.code == 206) {
                val (rangeStart, _) = parseContentRange(
                    res.header("Content-Range")
                )
                if (rangeStart == null ||
                    rangeStart != existing
                ) {
                    throw java.io.IOException(
                        "The server resumed from the wrong place — tap Retry"
                    )
                }
            }
            val appending = existing > 0 && res.code == 206
            if (!appending) {
                // Head check before a byte is saved (1.23.33):
                // manifest / playlist / web page bodies are
                // refused here, not discovered after DONE.
                val head = res.peekBody(4096).bytes()
                    .toString(Charsets.UTF_8)
                when {
                    looksLikeDashManifest(head) ->
                        throw NotDownloadable(DASH_PLAIN)
                    looksLikeHtml(head) -> throw java.io.IOException(
                        "The server sent a web page instead of the video — tap Retry"
                    )
                    head.trimStart().startsWith("#EXTM3U") ->
                        throw NotDownloadable(
                            "This server sent a playlist instead of the video file, so it can't be downloaded — pick another server"
                        )
                }
            }
            val total = if (body.contentLength() > 0) {
                (if (appending) existing else 0L) + body.contentLength()
            } else {
                -1L
            }
            var written = if (appending) existing else 0L
            var lastFlush = written
            var lastFlushAt = System.currentTimeMillis()
            if (written > 0) progress(row, written, total)
            body.byteStream().use { input ->
                java.io.FileOutputStream(part, appending).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelled.contains(row.item.id)) throw CancellationException("cancelled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        written += n
                        touchProgress(row.item.id)
                        val now = System.currentTimeMillis()
                        if (written - lastFlush >= 256 * 1024 ||
                            now - lastFlushAt >= 1_000
                        ) {
                            lastFlush = written
                            lastFlushAt = now
                            progress(row, written, total)
                        }
                    }
                }
            }
            if (total > 0 && written < total) {
                throw java.io.IOException("Download stopped early ($written of $total bytes) — tap Retry to continue")
            }
            // Final content gate (1.23.33); an invalid partial
            // is deleted so a retry cannot resume onto it.
            try {
                validateDirectFile(part)
            } catch (t: Throwable) {
                part.delete()
                throw t
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            val subs = downloadSubtitles(row, dir)
            finishDone(row, target.absolutePath, target.length(), subs)
        }
    }

    /**
     * HLS download (1.23.33 rendition-complete): a media
     * playlist downloads as before (segments + rewritten
     * playlist.m3u8). A MASTER playlist now downloads the
     * chosen variant AND every feasible EXT-X-MEDIA rendition
     * in the groups that variant names — audio and subtitles
     * each into their own folder — and the local master.m3u8
     * points only at files actually on disk. Before, the
     * variant alone was saved and a separate-audio master
     * finished DONE silent. Now the default (or first) audio
     * rendition MUST land or the row fails in plain words;
     * extra audio languages and subtitle renditions are
     * best-effort and are dropped from the rewritten master
     * when they cannot land, so the local playlist never
     * claims a track that is not there.
     */
    private fun performHls(row: StoredDownload, dir: File) {
        val playlistUrl = row.videoUrl
        val text = fetchPlaylistText(row.item.id, playlistUrl, row.headers)
        if (!text.contains("#EXT-X-STREAM-INF")) {
            val bytes = downloadMediaPlaylist(row, playlistUrl, text, dir)
            val subs = downloadSubtitles(row, dir)
            finishDone(
                row, File(dir, "playlist.m3u8").absolutePath, bytes, subs
            )
            return
        }
        val variant = pickVariant(text, row.resolution)
            ?: throw java.io.IOException("The master playlist listed no variants")
        val renditions = parseHlsMediaRenditions(text)
        fun inGroup(type: String, group: String?) = renditions.filter {
            it.type == type && it.uri != null &&
                (group == null || it.groupId == group)
        }
        val audioRenditions = inGroup("AUDIO", variant.audioGroup)
            .distinctBy { it.identity }
        val subtitleRenditions = inGroup("SUBTITLES", variant.subtitlesGroup)
            .distinctBy { it.identity }

        var totalBytes = 0L
        val variantUrl = resolveUrl(playlistUrl, variant.uri)
        val variantText = fetchPlaylistText(row.item.id, variantUrl, row.headers)
        if (variantText.contains("#EXT-X-STREAM-INF")) {
            throw java.io.IOException("The playlist kept answering with a master playlist")
        }
        val variantDir = File(dir, "variant").apply { mkdirs() }
        totalBytes += downloadMediaPlaylist(
            row, variantUrl, variantText, variantDir,
            // Percent only when the variant is the whole
            // job; with renditions still to land, 100%
            // here would be a lie.
            reportPercent = audioRenditions.isEmpty() &&
                subtitleRenditions.isEmpty()
        )

        // Local playlist path per downloaded rendition URI.
        val localByUri = mutableMapOf<String, String>()
        val audioPaths = mutableListOf<String>()
        val sidecarSubs = mutableListOf<String>()

        val requiredAudioUri = audioRenditions.firstOrNull { it.isDefault }?.uri
            ?: audioRenditions.firstOrNull()?.uri
        for ((index, rendition) in audioRenditions.withIndex()) {
            val uri = rendition.uri ?: continue
            try {
                val rDir = File(dir, "audio$index").apply { mkdirs() }
                val rUrl = resolveUrl(playlistUrl, uri)
                val rText = fetchPlaylistText(row.item.id, rUrl, row.headers)
                if (rText.contains("#EXT-X-STREAM-INF")) {
                    throw java.io.IOException("Audio rendition answered with a master playlist")
                }
                totalBytes += downloadMediaPlaylist(
                    row, rUrl, rText, rDir, reportPercent = false
                )
                val local = "audio$index/playlist.m3u8"
                localByUri[uri] = local
                audioPaths += File(dir, local).absolutePath
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (uri == requiredAudioUri) {
                    // Stated separate sound that cannot land:
                    // never a silent DONE.
                    throw NotDownloadable(
                        if (t is ProtectedStream) {
                            "This server keeps sound in a separate protected file, so it can't be downloaded — pick another server"
                        } else {
                            SEPARATE_AUDIO_PLAIN
                        }
                    )
                }
                // An extra language that cannot land is
                // dropped from the rewritten master below.
            }
        }

        for ((index, rendition) in subtitleRenditions.withIndex()) {
            val uri = rendition.uri ?: continue
            try {
                val rDir = File(dir, "subs$index").apply { mkdirs() }
                val rUrl = resolveUrl(playlistUrl, uri)
                val rText = fetchPlaylistText(row.item.id, rUrl, row.headers)
                if (rText.contains("#EXT-X-STREAM-INF")) {
                    throw java.io.IOException("Subtitle rendition answered with a master playlist")
                }
                totalBytes += downloadMediaPlaylist(
                    row, rUrl, rText, rDir, reportPercent = false
                )
                localByUri[uri] = "subs$index/playlist.m3u8"
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                // Some servers state a direct subtitle file
                // as the rendition URI instead of a playlist:
                // land it as a validated sidecar instead.
                downloadSubtitleFile(
                    row, resolveUrl(playlistUrl, uri), dir,
                    "hls-sub-$index", row.headers
                )?.let { sidecarSubs += it }
            }
        }

        // Groups the rewritten master may still name: a group
        // with a downloaded rendition, or a muxed (no-URI)
        // rendition of a chosen group, which rides inside
        // the variant itself.
        val keptGroups = renditions.filter { r ->
            (r.uri != null && localByUri.containsKey(r.uri)) ||
                (r.uri == null &&
                    ((r.type == "AUDIO" && r.groupId == variant.audioGroup) ||
                        (r.type == "SUBTITLES" &&
                            r.groupId == variant.subtitlesGroup)))
        }.map { "${it.type}:${it.groupId}" }.toSet()

        val outLines = mutableListOf<String>()
        var pendingVariantLine: String? = null
        var variantKept = false
        for (raw in text.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-STREAM-INF") ->
                    pendingVariantLine = line
                pendingVariantLine != null && line.isNotEmpty() &&
                    !line.startsWith("#") -> {
                    if (!variantKept && line == variant.uri) {
                        var vLine = pendingVariantLine!!
                        if (variant.audioGroup != null &&
                            "AUDIO:${variant.audioGroup}" !in keptGroups
                        ) {
                            vLine = stripHlsAttribute(vLine, "AUDIO")
                        }
                        if (variant.subtitlesGroup != null &&
                            "SUBTITLES:${variant.subtitlesGroup}" !in keptGroups
                        ) {
                            vLine = stripHlsAttribute(vLine, "SUBTITLES")
                        }
                        // A master that states renditions but
                        // names no group on the variant: name
                        // the downloaded group, or the player
                        // may never attach the sound/subs.
                        if (variant.audioGroup == null) {
                            audioRenditions.firstOrNull {
                                it.uri != null &&
                                    localByUri.containsKey(it.uri)
                            }?.let {
                                vLine += ",AUDIO=\"${it.groupId}\""
                            }
                        }
                        if (variant.subtitlesGroup == null) {
                            subtitleRenditions.firstOrNull {
                                it.uri != null &&
                                    localByUri.containsKey(it.uri)
                            }?.let {
                                vLine += ",SUBTITLES=\"${it.groupId}\""
                            }
                        }
                        outLines += vLine
                        outLines += "variant/playlist.m3u8"
                        variantKept = true
                    }
                    pendingVariantLine = null
                }
                line.startsWith("#EXT-X-MEDIA:") -> {
                    val r = parseHlsMediaRenditions(line).firstOrNull()
                    val local = r?.uri?.let { localByUri[it] }
                    when {
                        local != null -> outLines += line.replace(
                            Regex("""URI="[^"]+""""), "URI=\"$local\""
                        )
                        r != null && r.uri == null &&
                            "${r.type}:${r.groupId}" in keptGroups ->
                            outLines += line
                        // Not downloaded: the local master must
                        // not claim it. Dropped, honestly.
                    }
                }
                // I-frame trickplay variants were not
                // downloaded; naming one would dangle.
                line.startsWith("#EXT-X-I-FRAME-STREAM-INF") -> Unit
                line.isNotEmpty() -> outLines += line
            }
        }
        if (!variantKept) {
            throw java.io.IOException(
                "The master playlist's chosen variant could not be kept locally"
            )
        }
        val masterFile = File(dir, "master.m3u8")
        masterFile.writeText(outLines.joinToString("\n") + "\n")
        val subs = sidecarSubs + downloadSubtitles(row, dir)
        finishDone(row, masterFile.absolutePath, totalBytes, subs, audioPaths)
    }

    /** One media playlist's segments into [dir], playlist
     *  rewritten to bare local names; returns bytes landed.
     *  Shared by the variant and every rendition (1.23.33). */
    private fun downloadMediaPlaylist(
        row: StoredDownload,
        playlistUrl: String,
        text: String,
        dir: File,
        reportPercent: Boolean = true
    ): Long {
        if (text.contains("#EXT-X-KEY")) throw ProtectedStream()
        if (!text.contains("#EXT-X-ENDLIST")) {
            throw java.io.IOException(
                "This is a live playlist that has not finished — it can't be downloaded complete yet"
            )
        }
        dir.mkdirs()

        // The media playlist's entries, in order: segment lines,
        // plus the EXT-X-MAP init segment when one is declared.
        data class Entry(val lineIndex: Int, val uri: String, val isMap: Boolean)
        val lines = text.lines().toMutableList()
        val entries = mutableListOf<Entry>()
        for ((i, raw) in lines.withIndex()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-MAP") -> {
                    val uri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1)
                    if (uri != null) entries += Entry(i, uri, isMap = true)
                }
                line.isNotEmpty() && !line.startsWith("#") ->
                    entries += Entry(i, line, isMap = false)
            }
        }
        if (entries.isEmpty()) {
            throw java.io.IOException("The playlist listed no segments")
        }

        val client = downloadClient()
        var totalBytes = 0L
        var doneSegments = 0
        for ((segIndex, entry) in entries.withIndex()) {
            if (cancelled.contains(row.item.id)) {
                throw CancellationException("cancelled")
            }
            val segUrl = resolveUrl(playlistUrl, entry.uri)
            val ext = extensionOf(segUrl) ?: if (entry.isMap) ".mp4" else ".ts"
            val name = if (entry.isMap) "init$ext" else "seg%05d%s".format(segIndex, ext)
            val file = File(dir, name)
            val alreadyLanded = if (file.exists() && file.length() > 0) {
                try {
                    validateDirectFile(file)
                    true
                } catch (t: Throwable) {
                    // A manifest/web-page "segment" from an
                    // older attempt is not resume material.
                    file.delete()
                    false
                }
            } else {
                false
            }
            if (!alreadyLanded) {
                val partFile = File(dir, "$name.part")
                executeTracked(row.item.id, client, buildRequest(segUrl, row.headers)) { res ->
                    if (!res.isSuccessful) throw HttpStatus(res.code)
                    val ctype = res.header("Content-Type")
                        ?.lowercase().orEmpty()
                    if (isDashContentType(ctype)) {
                        throw NotDownloadable(DASH_PLAIN)
                    }
                    if (ctype.contains("text/html")) {
                        throw java.io.IOException(
                            "The server sent a web page instead of a segment — tap Retry"
                        )
                    }
                    val body = res.body
                        ?: throw java.io.IOException("Empty segment body")
                    val expectedSeg =
                        body.contentLength()
                    var segWritten = 0L
                    body.byteStream().use { input ->
                        partFile.outputStream().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                if (cancelled.contains(row.item.id)) {
                                    throw CancellationException("cancelled")
                                }
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                segWritten += n
                                touchProgress(row.item.id)
                            }
                        }
                    }
                    if (expectedSeg > 0 &&
                        segWritten < expectedSeg
                    ) {
                        throw java.io.IOException(
                            "A segment stopped early — tap Retry"
                        )
                    }
                }
                try {
                    validateDirectFile(partFile)
                } catch (t: Throwable) {
                    partFile.delete()
                    throw t
                }
                if (file.exists()) file.delete()
                if (!partFile.renameTo(file)) {
                    partFile.copyTo(file, overwrite = true)
                    partFile.delete()
                }
            }
            totalBytes += file.length()
            // The rewritten playlist names bare local files only.
            lines[entry.lineIndex] = if (entry.isMap) {
                lines[entry.lineIndex].replace(
                    Regex("URI=\"[^\"]+\""), "URI=\"$name\""
                )
            } else {
                name
            }
            doneSegments++
            progress(
                row, totalBytes, -1L,
                percent = if (reportPercent) {
                    doneSegments * 100 / entries.size
                } else {
                    -1
                }
            )
        }
        File(dir, "playlist.m3u8").writeText(lines.joinToString("\n"))
        return totalBytes
    }

    private fun fetchPlaylistText(id: String, url: String, headers: List<Pair<String, String>>): String {
        val client = downloadClient()
        executeTracked(id, client, buildRequest(url, headers)) { res ->
            if (!res.isSuccessful) throw HttpStatus(res.code)
            val text = res.body?.string() ?: throw java.io.IOException("Empty playlist body")
            if (!text.trimStart().startsWith("#EXTM3U")) {
                throw java.io.IOException("The link didn't serve a playlist")
            }
            return text
        }
    }

    /** The master-playlist variant pick: the variant whose
     *  RESOLUTION height equals the chosen Video's resolution
     *  when one matches; otherwise the highest BANDWIDTH.
     *  The pick carries its AUDIO=/SUBTITLES= group names so
     *  the rendition download knows what it must fetch. */
    private fun pickVariant(masterText: String, resolution: Int?): HlsVariant? {
        val variants = mutableListOf<HlsVariant>()
        var pending: Map<String, String>? = null
        for (raw in masterText.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-STREAM-INF") ->
                    pending = parseHlsAttributes(line)
                pending != null && line.isNotEmpty() &&
                    !line.startsWith("#") -> {
                    val a = pending!!
                    variants += HlsVariant(
                        uri = line,
                        bandwidth = a["BANDWIDTH"]?.toLongOrNull() ?: 0L,
                        height = a["RESOLUTION"]
                            ?.substringAfter('x', "")
                            ?.toIntOrNull(),
                        audioGroup = a["AUDIO"]?.ifBlank { null },
                        subtitlesGroup = a["SUBTITLES"]?.ifBlank { null }
                    )
                    pending = null
                }
            }
        }
        if (variants.isEmpty()) return null
        if (resolution != null) {
            variants.firstOrNull { it.height == resolution }
                ?.let { return it }
        }
        return variants.maxByOrNull { it.bandwidth }
    }

    /** The first bytes of a landed file as text, for the
     *  content gates. Binary heads decode lossily, which is
     *  fine: the gates look for text markers only. */
    private fun readHead(file: File, maxBytes: Int = 8192): String {
        if (!file.exists()) return ""
        return file.inputStream().use { input ->
            val buf = ByteArray(maxBytes)
            val n = input.read(buf)
            if (n <= 0) "" else String(buf, 0, n, Charsets.UTF_8)
        }
    }

    /**
     * One subtitle file, validated by content (1.23.33): an
     * HTML error page, an empty body, or bytes with no
     * subtitle marker do NOT count as a landed track and
     * leave no file behind. The landed extension follows
     * the content — TTML stays .ttml (a stated .dfxp stays
     * .dfxp) instead of being renamed .vtt. Null on any
     * failure: subtitles stay best-effort, never a reason
     * to fail the episode itself.
     */
    private fun downloadSubtitleFile(
        row: StoredDownload,
        url: String,
        dir: File,
        baseName: String,
        headers: List<Pair<String, String>>
    ): String? {
        if (cancelled.contains(row.item.id)) {
            throw CancellationException("cancelled")
        }
        touchProgress(row.item.id)
        val stated = statedSubtitleExtension(url)
        val part = File(dir, "$baseName.part")
        return try {
            var landed = false
            executeTracked(
                row.item.id, downloadClient(), buildRequest(url, headers)
            ) { res ->
                if (!res.isSuccessful) return@executeTracked
                val ctype = res.header("Content-Type")
                    ?.lowercase().orEmpty()
                if (ctype.contains("text/html")) return@executeTracked
                val body = res.body ?: return@executeTracked
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        input.copyTo(output, 64 * 1024)
                    }
                }
                landed = true
            }
            if (!landed || part.length() <= 0L) {
                part.delete()
                return null
            }
            val detected = detectSubtitleExtension(readHead(part))
            if (detected == null) {
                part.delete()
                return null
            }
            val ext = if (detected == ".ttml" && stated == ".dfxp") {
                ".dfxp"
            } else {
                detected
            }
            val file = File(dir, "$baseName$ext")
            if (file.exists()) file.delete()
            if (!part.renameTo(file)) {
                part.copyTo(file, overwrite = true)
                part.delete()
            }
            file.absolutePath
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            part.delete()
            null
        }
    }

    /** Subtitle tracks of the chosen video, downloaded beside it.
     *  Best effort by design: a failed subtitle never fails the
     *  download — the paths that landed are what the item keeps. */
    private fun downloadSubtitles(row: StoredDownload, dir: File): List<String> {
        if (row.subtitleTracks.isEmpty()) return emptyList()
        touchProgress(row.item.id)
        val out = mutableListOf<String>()
        // Borrowed files fetch with donor identity
        // (subtitleHeaders), never the stream's
        // (1.22.67); old rows fall back to headers.
        val subHeaders = row.subtitleHeaders.ifEmpty { row.headers }
        for ((index, track) in row.subtitleTracks.withIndex()) {
            val (lang, url) = track
            val safeLang = lang.replace(Regex("[^A-Za-z0-9_-]"), "_")
                .ifBlank { "sub" }
            downloadSubtitleFile(
                row, url, dir, "sub-$index-$safeLang", subHeaders
            )?.let { out += it }
        }
        return out
    }

    // ── Re-resolution ─────────────────────────────────────────

    /**
     * Rebuild the source from the stored identity and ask it for
     * the episode's videos again — the SourceSelfTest pattern:
     * the installed source by id, an SAnime built from the stored
     * animeUrl, its episode list, the episode matched by its
     * stored URL, then its videos, first pick as at enqueue. When
     * no live source matches (or the row came from the AniList
     * road), the player's resolver is the fallback road.
     */
    private suspend fun reResolve(row: StoredDownload, excludeUrl: String? = null): StoredDownload? {
        val item = row.item
        try {
            val sourceIdLong = item.sourceId.toLongOrNull()
            val source = sourceIdLong?.let { LoadedExtensions.byId(it) }
                ?: LoadedExtensions.all().firstOrNull {
                    it.id.toString() == item.sourceId || it.name == item.sourceId
                }
            if (source != null && item.animeUrl.isNotBlank()) {
                val anime = SAnime.create().apply { url = item.animeUrl }
                val episodes = ExtensionBridge.episodes(source, anime)
                val episode = episodes.firstOrNull { it.url == item.episodeUrl }
                    ?: episodes.firstOrNull { it.episode_number.toInt() == item.episodeNumber }
                    ?: return null
                val videos = ExtensionBridge.videos(source, episode, manual = false, origin = StreamWalkPolicy.RoadOrigin.DOWNLOAD)
                val video = pickVideo(
                    videos,
                    appContext?.let {
                        PlaybackSettings.preferredSubType(it)
                    } ?: PlaybackSettings.DEFAULT_SUB_TYPE,
                    excludeUrl, row, source
                ) ?: return null
                // 1.23.33: enqueue refused separate sound,
                // but re-resolution used to store it anyway
                // and finish DONE silent. Same plain refusal
                // here (pickVideo already ranked muxed first,
                // so this means no feasible offer exists).
                if (video.audioTracks.isNotEmpty()) {
                    throw NotDownloadable(SEPARATE_AUDIO_PLAIN)
                }
                return rowFromVideo(row, video, source)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NotDownloadable) {
            throw e
        } catch (t: Throwable) {
            // Fall through to the AniList road below.
        }
        val database = db ?: return null
        return try {
            when (val out = com.xanyme.app.ui.screens.VideoResolver.resolveDetailed(
                item.mediaId, item.episodeNumber,
                item.sourceId.takeUnless { it.isBlank() || it == "auto" },
                database, manual = false,
                origin = StreamWalkPolicy.RoadOrigin.DOWNLOAD,
                preferredSubType = appContext?.let {
                    PlaybackSettings.preferredSubType(it)
                } ?: PlaybackSettings.DEFAULT_SUB_TYPE
            )) {
                is com.xanyme.app.ui.screens.ResolveOutcome.Success -> {
                    val candidates = out.videos.filter {
                        it.url != excludeUrl
                    }
                    // Muxed first; separate sound alone is a
                    // plain refusal, never a silent DONE.
                    val link = candidates.firstOrNull {
                        it.audioUrls.isEmpty()
                    } ?: if (candidates.isNotEmpty()) {
                        throw NotDownloadable(SEPARATE_AUDIO_PLAIN)
                    } else {
                        return null
                    }
                    row.copy(
                        item = row.item.copy(
                            serverName = link.serverLabel
                                .ifBlank { link.quality },
                            typeLabel = when (link.subType) {
                                "dub" -> "Dub"
                                "hard" -> "Hard sub"
                                "soft" -> "Soft sub"
                                else -> row.item.typeLabel
                            },
                            audioLanguage = link.audioUrls
                                .firstOrNull()?.first
                                ?: row.item.audioLanguage,
                            subtitleLanguage = link
                                .subtitleUrls
                                .firstOrNull()?.first
                                ?: row.item.subtitleLanguage
                        ),
                        sourceName = out.sourceName,
                        videoUrl = link.url,
                        headers = link.headers.entries.map { it.key to it.value },
                        subtitleTracks = link.subtitleUrls,
                        subtitleHeaders = subtitleHeadersFor(link)
                            .entries.map { it.key to it.value },
                        resolution = parseQuality(link.quality)
                    )
                }
                is com.xanyme.app.ui.screens.ResolveOutcome.Failure -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NotDownloadable) {
            throw e
        } catch (t: Throwable) {
            null
        }
    }

    // ── Row bookkeeping ───────────────────────────────────────

    private fun rowFromVideo(row: StoredDownload, video: Video, source: AnimeCatalogueSource): StoredDownload {
        // Mirrors the player's Video.toLink: every header the
        // source sent rides along (with the default UA filled
        // in), and every URL passes the one shared sanitizer.
        val baseUrl = SourceDomain.validatedSiteBase(
            (source as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl
        )
        val headers = mutableListOf<Pair<String, String>>()
        video.headers?.forEach { (name, value) -> headers += name to value }
        // Headers exact: UA only when none stated.
        if (headers.isEmpty()) {
            headers += "User-Agent" to DEFAULT_UA
        }
        val url = eu.kanade.tachiyomi.network.normalizeUrlForHttp(video.videoUrl, baseUrl)
            ?: video.videoUrl
        // Hard subs are burned in: separate soft files would
        // double-subtitle the download (the player drops
        // them for the same reason).
        val isHard = com.xanyme.app.ui.screens.parseSubType(
            video.videoTitle,
            video.subtitleTracks.isNotEmpty(),
            video.audioTracks.map { it.lang }
        ) == "hard"
        val subs = if (isHard) {
            emptyList()
        } else {
            video.subtitleTracks.mapNotNull { t ->
                eu.kanade.tachiyomi.network.normalizeUrlForHttp(t.url, baseUrl)?.let { t.lang to it }
            }
        }
        val type = com.xanyme.app.ui.screens.parseSubType(
            video.videoTitle,
            video.subtitleTracks.isNotEmpty(),
            video.audioTracks.map { it.lang }
        )
        return row.copy(
            item = row.item.copy(
                serverName = StreamWalkPolicy
                    .hosterDisplayLabel(video.videoTitle),
                typeLabel = when (type) {
                    "dub" -> "Dub"
                    "hard" -> "Hard sub"
                    "soft" -> "Soft sub"
                    else -> ""
                },
                audioLanguage = video.audioTracks
                    .firstOrNull()?.lang.orEmpty(),
                subtitleLanguage = video.subtitleTracks
                    .firstOrNull()?.lang.orEmpty()
            ),
            sourceName = source.name,
            videoUrl = url,
            headers = headers,
            subtitleTracks = subs,
            // Own subtitle files: same stated headers.
            subtitleHeaders = headers,
            resolution = video.resolution
        )
    }

    private fun insertResolved(row: StoredDownload) {
        if (cancelled.contains(row.item.id)) return
        if (DownloadStore.stored(row.item.id) == null) return
        clearFailedTriple(row.item)
        DownloadStore.upsertStored(row)
        publish()
        kick()
    }

    private fun insertFailed(base: DownloadItem, sourceName: String, plain: String, detail: String) {
        if (cancelled.contains(base.id)) return
        val failed = base.copy(state = DownloadState.FAILED, plainError = plain)
        clearFailedTriple(failed)
        DownloadStore.upsertStored(StoredDownload(failed, sourceName, "", emptyList(), emptyList(), null))
        publish()
        recordDiagnostic(failed, sourceName, plain, detail)
    }

    /** A fresh row for a triple replaces its old FAILED row —
     *  the screen never shows the same episode failed twice. */
    private fun clearFailedTriple(item: DownloadItem) {
        for (row in DownloadStore.storedAll()) {
            if (row.item.state == DownloadState.FAILED &&
                row.item.id != item.id &&
                row.item.mediaId == item.mediaId &&
                row.item.episodeNumber == item.episodeNumber
            ) {
                DownloadStore.remove(row.item.id)
            }
        }
    }

    private fun isDuplicate(mediaId: Int, episodeNumber: Int, sourceId: String): Boolean =
        DownloadStore.all().any {
            it.mediaId == mediaId && it.episodeNumber == episodeNumber &&
                it.sourceId == sourceId && it.state != DownloadState.FAILED
        }

    private fun tripleKey(mediaId: Int, episodeNumber: Int, sourceId: String): String =
        "$mediaId:$episodeNumber:$sourceId"

    private fun progress(row: StoredDownload, downloaded: Long, total: Long, percent: Int = -1) {
        touchProgress(row.item.id)
        if (cancelled.contains(row.item.id)) return
        val stored = DownloadStore.stored(row.item.id) ?: return
        val pct = when {
            percent >= 0 -> percent
            total > 0 -> (downloaded * 100 / total).toInt()
            else -> stored.item.progressPercent
        }
        DownloadStore.upsertStored(
            stored.copy(
                item = stored.item.copy(
                    plainError = null,
                    downloadedBytes = downloaded,
                    totalBytes = if (total > 0) total else stored.item.totalBytes,
                    progressPercent = pct
                )
            )
        )
        publish()
    }

    private fun finishDone(
        row: StoredDownload,
        localPath: String,
        bytes: Long,
        subtitlePaths: List<String>,
        audioPaths: List<String> = emptyList()
    ) {
        if (cancelled.contains(row.item.id)) return
        // 1.23.33 final gate, every road: DONE means a real
        // local file — never a manifest, never empty. An HLS
        // playlist.m3u8/master.m3u8 is the one text file that
        // may finish, and only with its segments beside it
        // (downloadMediaPlaylist already landed them).
        val file = File(localPath)
        if (!file.exists() || file.length() <= 0L || bytes <= 0L) {
            throw java.io.IOException(
                "The download finished empty — tap Retry"
            )
        }
        if (isDashManifestUrl(file.name) ||
            looksLikeDashManifest(readHead(file))
        ) {
            throw NotDownloadable(DASH_PLAIN)
        }
        val stored = DownloadStore.stored(row.item.id) ?: return
        DownloadStore.upsertStored(
            stored.copy(
                item = stored.item.copy(
                    state = DownloadState.DONE,
                    downloadedBytes = bytes,
                    totalBytes = bytes,
                    localPath = localPath,
                    plainError = null,
                    progressPercent = 100,
                    subtitlePaths = subtitlePaths,
                    audioPaths = audioPaths,
                    droppedNote = if (
                        subtitlePaths.size <
                            stored.subtitleTracks.size
                    ) {
                        droppedRenditionNote(listOf(
                            (stored.subtitleTracks.size -
                                subtitlePaths.size)
                                .toString() +
                                " subtitle track(s)"
                        )).orEmpty()
                    } else ""
                )
            )
        )
        publish()
    }

    private fun fail(row: StoredDownload, plain: String, detail: String) {
        if (cancelled.contains(row.item.id)) return
        val stored = DownloadStore.stored(row.item.id) ?: return
        val failed = stored.copy(
            item = stored.item.copy(
                state = DownloadState.FAILED,
                plainError = plain,
                progressPercent = -1
            )
        )
        DownloadStore.upsertStored(failed)
        publish()
        recordDiagnostic(failed.item, failed.sourceName, plain, detail)
    }

    private fun recordDiagnostic(item: DownloadItem, sourceName: String, plain: String, detail: String) {
        val database = db ?: return
        scope.launch {
            Diagnostics.record(
                database,
                sourceName.ifBlank { item.sourceId },
                item.sourceId,
                "Downloading an episode",
                plain,
                detail
            )
        }
    }

    private fun publish() {
        _items.value = DownloadStore.all().sortedBy { it.createdAt }
    }

    // ── Small helpers ─────────────────────────────────────────

    private fun buildRequest(url: String, headers: List<Pair<String, String>>): Request {
        val builder = Request.Builder().url(url)
        // Transport headers never ride stated:
        // a stated Range would save a partial as
        // DONE, gzip would save compressed bytes.
        val banned = setOf(
            "range", "host", "content-length",
            "connection", "accept-encoding",
            "transfer-encoding"
        )
        val cookies = headers.filter {
            it.first.equals("Cookie", true)
        }.map { it.second }
        for ((name, value) in headers) {
            if (name.lowercase() in banned) continue
            if (name.equals("Cookie", true)) continue
            builder.header(name, value)
        }
        if (cookies.isNotEmpty()) {
            builder.header(
                "Cookie", cookies.joinToString("; ")
            )
        }
        // App-road marker (stripped by the shared
        // interceptor): downloads are never
        // deadline-cancelled by a resolving candidate.
        builder.header("X-Xanyme-App-Road", "1")
        return builder.build()
    }

    private fun resolveUrl(base: String, relative: String): String {
        val baseHttp = base.toHttpUrlOrNull() ?: return relative
        return baseHttp.resolve(relative)?.toString() ?: relative
    }

    /** ".mp4"-style extension of a URL's path, or null. */
    private fun extensionOf(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#')
        val dot = path.lastIndexOf('.')
        if (dot < 0 || dot < path.lastIndexOf('/')) return null
        val ext = path.substring(dot).lowercase()
        return if (ext.length in 2..6 && ext.drop(1).all { it.isLetterOrDigit() }) ext else null
    }

    /** The direct-download filename: the URL's last path segment
     *  made filesystem-safe, with .mp4 when it carries no
     *  extension of its own. */
    private fun directFileName(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        var name = path.substringAfterLast('/').ifBlank { "video" }
        name = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (extensionOf(name) == null) name += ".mp4"
        return name
    }

    /** "1080p" → 1080, for the HLS variant pick on the AniList road. */
    private fun parseQuality(quality: String): Int? =
        Regex("""(\d{3,4})p""").find(quality)?.groupValues?.get(1)?.toIntOrNull()
}
