package com.xanyme.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One download's state (1.16.0, brief decision D4/D5). */
enum class DownloadState { QUEUED, DOWNLOADING, DONE, FAILED }

/**
 * One downloaded (or downloading) episode, as the manifest and
 * the Downloads screen know it. [totalBytes] is -1 while the
 * size is unknown (an HLS download before its segments are
 * counted); [progressPercent] carries the transfer's own
 * percentage when bytes can't give one (HLS segment counts),
 * -1 when no percentage is known yet. [subtitlePaths] are the
 * local subtitle files downloaded beside the video, in the
 * source's own track order — the local player's subtitle list.
 * [audioPaths] (1.23.33) are the local HLS audio-rendition
 * playlists downloaded beside a master playlist, in master
 * order; the master already names them, and the paths are
 * kept so the row honestly records the sound it carries.
 * Old manifests have neither field's new key and read empty.
 */
data class DownloadItem(
    val id: String, val mediaId: Int, val title: String,
    val coverUrl: String?, val episodeNumber: Int,
    val episodeTitle: String, val sourceId: String,
    val animeUrl: String, val episodeUrl: String,
    val state: DownloadState, val downloadedBytes: Long,
    val totalBytes: Long,
    val localPath: String?,
    val plainError: String?,
    val createdAt: Long,
    val subtitlePaths: List<String> = emptyList(),
    val progressPercent: Int = -1,
    // Screen-facing quality fact (Aperture adopt: download
    // card badges). Mirrors StoredDownload.resolution;
    // enriched by DownloadStore.all()/get(), never a
    // second source of truth.
    val resolution: Int? = null,
    val audioPaths: List<String> = emptyList(),
    // Identity (1.23.36): what was chosen, stated
    // plainly on the row. Blank = not stated, never
    // invented. droppedNote names tracks that did
    // not land beside a DONE download.
    val serverName: String = "",
    val typeLabel: String = "",
    val audioLanguage: String = "",
    val subtitleLanguage: String = "",
    val droppedNote: String = ""
)

/** Download card badges (Aperture adopt), pure: quality
 *  and CC only when actually known — never invented. */
fun downloadBadges(item: DownloadItem): List<String> = listOfNotNull(
    item.typeLabel.takeIf { it.isNotBlank() },
    item.audioLanguage.takeIf { it.isNotBlank() }
        ?.let { "$it audio" },
    item.subtitleLanguage.takeIf { it.isNotBlank() }
        ?.let { "$it subs" },
    item.resolution?.takeIf { it > 0 }?.let { "${it}p" },
    if (item.subtitlePaths.isNotEmpty()) "CC" else null,
    item.droppedNote.takeIf { it.isNotBlank() }
)

/**
 * A manifest row whole: the screen-facing [DownloadItem] plus
 * the resolved stream facts the engine needs to start (or
 * restart) the transfer without re-asking the source — the
 * chosen video's URL, its headers as name/value pairs, its
 * subtitle tracks as (language, URL) pairs, and its resolution
 * (the HLS master-playlist variant pick matches on it).
 */
data class StoredDownload(
    val item: DownloadItem,
    val sourceName: String,
    val videoUrl: String,
    val headers: List<Pair<String, String>>,
    val subtitleTracks: List<Pair<String, String>>,
    val resolution: Int?,
    // Headers for the subtitle files only (1.22.67):
    // borrowed files carry the donor identity, own
    // files the link's own. Empty on old manifests —
    // engine falls back to the stream headers.
    val subtitleHeaders: List<Pair<String, String>> = emptyList()
)

/**
 * The downloads manifest (1.16.0, brief decision D4): a JSON
 * file at filesDir/downloads/manifest.json — deliberately NOT
 * Room, so this build carries no database version bump. Every
 * change is written atomically (a tmp file, then a rename over
 * the manifest), so a process death mid-write can never leave
 * a torn manifest behind: the reader sees the old file whole or
 * the new file whole. All access is serialised on one lock; the
 * in-memory list is the live copy and the file its durable twin.
 * JSON is org.json, the library Backup.kt already writes with —
 * no new dependency.
 */
object DownloadStore {

    private val lock = Any()
    private var dir: File? = null
    private var rows: MutableList<StoredDownload> = mutableListOf()
    private var loaded = false

    fun init(context: Context) {
        synchronized(lock) {
            if (loaded) return
            val d = File(context.applicationContext.filesDir, "downloads").apply { mkdirs() }
            dir = d
            rows = readManifest(File(d, "manifest.json")).toMutableList()
            loaded = true
        }
    }

    fun all(): List<DownloadItem> = synchronized(lock) {
        rows.map { it.item.copy(resolution = it.resolution) }
    }

    fun get(id: String): DownloadItem? = synchronized(lock) {
        rows.firstOrNull { it.item.id == id }
            ?.let { it.item.copy(resolution = it.resolution) }
    }

    /** The whole stored row (stream facts included), for the engine. */
    fun stored(id: String): StoredDownload? = synchronized(lock) {
        rows.firstOrNull { it.item.id == id }
    }

    fun storedAll(): List<StoredDownload> = synchronized(lock) { rows.toList() }

    /** Contract upsert: replaces the row's screen-facing half,
     *  keeping whatever stream facts the row already carries. */
    fun upsert(item: DownloadItem) {
        synchronized(lock) {
            val idx = rows.indexOfFirst { it.item.id == item.id }
            if (idx >= 0) {
                rows[idx] = scrubbed(rows[idx].copy(item = item))
            } else {
                rows += StoredDownload(item, "", "", emptyList(), emptyList(), null)
            }
            persistLocked()
        }
    }

    /** Whole-row upsert: the engine's write path. */
    fun upsertStored(row: StoredDownload) {
        synchronized(lock) {
            val clean = scrubbed(row)
            val idx = rows.indexOfFirst { it.item.id == clean.item.id }
            if (idx >= 0) rows[idx] = clean else rows += clean
            persistLocked()
        }
    }

    /**
     * Once a download is DONE its resolved stream facts are dead
     * weight with live credentials in them (signed URLs, cookie /
     * authorization headers) — drop them from memory and from the
     * manifest (2026-12-11 review). QUEUED / DOWNLOADING / FAILED
     * rows keep theirs: the engine restarts transfers from them.
     * Local subtitle file paths stay — the player needs those.
     */
    private fun scrubbed(row: StoredDownload): StoredDownload =
        if (row.item.state == DownloadState.DONE &&
            (row.videoUrl.isNotEmpty() || row.headers.isNotEmpty() ||
                row.subtitleTracks.isNotEmpty() ||
                row.subtitleHeaders.isNotEmpty())
        ) {
            row.copy(
                videoUrl = "", headers = emptyList(),
                subtitleTracks = emptyList(),
                subtitleHeaders = emptyList()
            )
        } else {
            row
        }

    fun remove(id: String) {
        synchronized(lock) {
            if (rows.removeAll { it.item.id == id }) persistLocked()
        }
    }

    /** The bytes actually on disk under downloads/ — the storage
     *  line's "used" figure. Counted from the files themselves,
     *  not the manifest, so a partial left by a dead process is
     *  counted honestly too. The manifest file itself is excluded. */
    fun totalDownloadedBytes(context: Context): Long {
        val d = File(context.applicationContext.filesDir, "downloads")
        if (!d.exists()) return 0L
        var total = 0L
        d.walkTopDown().forEach { f ->
            if (f.isFile && f.name != "manifest.json" && f.name != "manifest.json.tmp") {
                total += f.length()
            }
        }
        return total
    }

    /** One item's own folder: filesDir/downloads/<id>/. */
    fun itemDir(context: Context, id: String): File =
        File(File(context.applicationContext.filesDir, "downloads"), id)

    // ── Manifest encoding ─────────────────────────────────────

    private fun persistLocked() {
        val d = dir ?: return
        try {
            val root = JSONObject()
            val arr = JSONArray()
            for (row in rows) arr.put(encodeRow(row))
            root.put("items", arr)
            val tmp = File(d, "manifest.json.tmp")
            tmp.writeText(root.toString())
            // renameTo over an existing file is the atomic swap;
            // if the platform refuses the overwrite, fall back to
            // delete-then-rename (a torn window only on that rare
            // path, never a torn file).
            if (!tmp.renameTo(File(d, "manifest.json"))) {
                val target = File(d, "manifest.json")
                target.delete()
                tmp.renameTo(target)
            }
        } catch (t: Throwable) {
            // A manifest write failure must not crash the caller;
            // the in-memory rows still drive this session, and the
            // next change retries the write.
        }
    }

    private fun encodeRow(row: StoredDownload): JSONObject {
        val item = row.item
        return JSONObject().apply {
            put("id", item.id)
            put("mediaId", item.mediaId)
            put("title", item.title)
            item.coverUrl?.let { put("coverUrl", it) }
            put("episodeNumber", item.episodeNumber)
            put("episodeTitle", item.episodeTitle)
            put("sourceId", item.sourceId)
            put("animeUrl", item.animeUrl)
            put("episodeUrl", item.episodeUrl)
            put("state", item.state.name)
            put("downloadedBytes", item.downloadedBytes)
            put("totalBytes", item.totalBytes)
            item.localPath?.let { put("localPath", it) }
            item.plainError?.let { put("plainError", it) }
            put("createdAt", item.createdAt)
            put("subtitlePaths", JSONArray(item.subtitlePaths))
            put("audioPaths", JSONArray(item.audioPaths))
            put("progressPercent", item.progressPercent)
            put("serverName", item.serverName)
            put("typeLabel", item.typeLabel)
            put("audioLanguage", item.audioLanguage)
            put("subtitleLanguage", item.subtitleLanguage)
            put("droppedNote", item.droppedNote)
            put("sourceName", row.sourceName)
            put("videoUrl", row.videoUrl)
            val headers = JSONArray()
            for ((name, value) in row.headers) {
                headers.put(JSONObject().put("name", name).put("value", value))
            }
            put("headers", headers)
            val subs = JSONArray()
            for ((lang, url) in row.subtitleTracks) {
                subs.put(JSONObject().put("lang", lang).put("url", url))
            }
            put("subtitleTracks", subs)
            val subHeaders = JSONArray()
            for ((name, value) in row.subtitleHeaders) {
                subHeaders.put(JSONObject().put("name", name).put("value", value))
            }
            put("subtitleHeaders", subHeaders)
            row.resolution?.let { put("resolution", it) }
        }
    }

    private fun readManifest(file: File): List<StoredDownload> {
        if (!file.exists()) return emptyList()
        return try {
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("items") ?: return emptyList()
            val out = mutableListOf<StoredDownload>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val headers = mutableListOf<Pair<String, String>>()
                val hArr = o.optJSONArray("headers")
                if (hArr != null) {
                    for (j in 0 until hArr.length()) {
                        val h = hArr.optJSONObject(j) ?: continue
                        headers += h.optString("name") to h.optString("value")
                    }
                }
                val subs = mutableListOf<Pair<String, String>>()
                val sArr = o.optJSONArray("subtitleTracks")
                if (sArr != null) {
                    for (j in 0 until sArr.length()) {
                        val s = sArr.optJSONObject(j) ?: continue
                        subs += s.optString("lang") to s.optString("url")
                    }
                }
                val subHeaders = mutableListOf<Pair<String, String>>()
                val shArr = o.optJSONArray("subtitleHeaders")
                if (shArr != null) {
                    for (j in 0 until shArr.length()) {
                        val h = shArr.optJSONObject(j) ?: continue
                        subHeaders += h.optString("name") to h.optString("value")
                    }
                }
                val subPaths = mutableListOf<String>()
                val pArr = o.optJSONArray("subtitlePaths")
                if (pArr != null) {
                    for (j in 0 until pArr.length()) {
                        pArr.optString(j).takeIf { it.isNotBlank() }?.let { subPaths += it }
                    }
                }
                // 1.23.33: absent on old manifests -> empty.
                val audioPaths = mutableListOf<String>()
                val aArr = o.optJSONArray("audioPaths")
                if (aArr != null) {
                    for (j in 0 until aArr.length()) {
                        aArr.optString(j).takeIf { it.isNotBlank() }
                            ?.let { audioPaths += it }
                    }
                }
                val state = try {
                    DownloadState.valueOf(o.optString("state", "QUEUED"))
                } catch (t: Throwable) {
                    DownloadState.QUEUED
                }
                out += StoredDownload(
                    item = DownloadItem(
                        id = o.optString("id"),
                        mediaId = o.optInt("mediaId"),
                        title = o.optString("title"),
                        coverUrl = o.optString("coverUrl").ifBlank { null },
                        episodeNumber = o.optInt("episodeNumber"),
                        episodeTitle = o.optString("episodeTitle"),
                        sourceId = o.optString("sourceId"),
                        animeUrl = o.optString("animeUrl"),
                        episodeUrl = o.optString("episodeUrl"),
                        state = state,
                        downloadedBytes = o.optLong("downloadedBytes"),
                        totalBytes = o.optLong("totalBytes", -1L),
                        localPath = o.optString("localPath").ifBlank { null },
                        plainError = o.optString("plainError").ifBlank { null },
                        createdAt = o.optLong("createdAt"),
                        subtitlePaths = subPaths,
                        audioPaths = audioPaths,
                        progressPercent = o.optInt("progressPercent", -1),
                        serverName = o.optString("serverName"),
                        typeLabel = o.optString("typeLabel"),
                        audioLanguage = o.optString("audioLanguage"),
                        subtitleLanguage = o.optString("subtitleLanguage"),
                        droppedNote = o.optString("droppedNote")
                    ),
                    sourceName = o.optString("sourceName"),
                    videoUrl = o.optString("videoUrl"),
                    headers = headers,
                    subtitleTracks = subs,
                    subtitleHeaders = subHeaders,
                    resolution = if (o.has("resolution")) o.optInt("resolution") else null
                )
            }
            out.filter { it.item.id.isNotBlank() }.map { scrubbed(it) }
        } catch (t: Throwable) {
            // A manifest that can't be read starts the store empty
            // rather than crashing the app; the files on disk stay
            // where they are (counted by totalDownloadedBytes).
            emptyList()
        }
    }
}
