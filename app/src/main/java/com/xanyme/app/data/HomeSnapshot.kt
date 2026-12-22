package com.xanyme.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Disk snapshot of the Home AniList rows (Patch B,
 * stale-while-revalidate): the process cache made returns
 * instant, but a cold start still painted a skeleton until
 * the whole AniList answer landed. The last good rows now
 * persist to one small file; cold Home paints them at frame
 * zero and revalidates only the rows whose per-row freshness
 * has expired. AniList catalogue rows ONLY — Continue
 * Watching (the viewer's own progress) never enters this
 * file. A corrupt/oversized/foreign file reads as no
 * snapshot, never a crash and never a half-painted Home.
 */
object HomeSnapshotStore {
    private const val FILE_NAME = "home_snapshot.json"
    private const val VERSION = 1
    private const val MAX_ROWS = 16
    private const val MAX_ITEMS_PER_ROW = 12
    private const val MAX_DESCRIPTION_CHARS = 800
    private const val MAX_FILE_BYTES = 1_500_000L

    data class Snapshot(
        val rows: Map<String, List<Media>>,
        val rowSucceededAtMs: Map<String, Long>,
        val savedAtMs: Long
    )

    fun load(context: Context, hideAdult: Boolean): Snapshot? =
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.isFile || file.length() > MAX_FILE_BYTES) {
                return null
            }
            val root = JSONObject(file.readText())
            if (root.optInt("version") != VERSION) return null
            val rowsJson = root.optJSONObject("rows") ?: return null
            val timesJson = root.optJSONObject("rowTimes")
            val rows = mutableMapOf<String, List<Media>>()
            val times = mutableMapOf<String, Long>()
            val keys = rowsJson.keys()
            while (keys.hasNext() && rows.size < MAX_ROWS) {
                val key = keys.next()
                val arr = rowsJson.optJSONArray(key) ?: continue
                val items = (0 until minOf(arr.length(), MAX_ITEMS_PER_ROW))
                    .mapNotNull { i ->
                        arr.optJSONObject(i)?.let { decodeMedia(it) }
                    }
                    .filter { !hideAdult || !it.isAdult }
                if (items.isEmpty()) continue
                rows[key] = items
                val at = timesJson?.optLong(key, 0L) ?: 0L
                // Future row stamp (clock skew): the row
                // still paints, but with NO success stamp
                // it revalidates at once instead of reading
                // fresh forever.
                if (at in 1..System.currentTimeMillis()) {
                    times[key] = at
                }
            }
            if (rows.isEmpty()) {
                null
            } else {
                val savedAt = root.optLong("savedAtMs")
                Snapshot(
                    rows, times,
                    if (savedAt in 1..System.currentTimeMillis()) {
                        savedAt
                    } else {
                        0L
                    }
                )
            }
        }.getOrNull()

    /** Write through a temp file + rename, so a kill mid-write
     *  leaves the previous good snapshot, never a torn one.
     *  Callers run this off the main thread. */
    fun save(
        context: Context,
        rows: Map<String, List<Media>>,
        rowSucceededAtMs: Map<String, Long>,
        nowMs: Long,
        hideAdult: Boolean = false
    ) {
        runCatching {
            val rowsJson = JSONObject()
            for ((key, items) in rows.entries.take(MAX_ROWS)) {
                // Save filters too (fresh review P1-2):
                // with hide-adult on, an adult title must
                // not even reach the disk file — load-side
                // filtering alone left it persisted.
                val kept = items
                    .filter { !hideAdult || !it.isAdult }
                    .take(MAX_ITEMS_PER_ROW)
                if (kept.isEmpty()) continue
                val arr = JSONArray()
                kept.forEach { media ->
                    arr.put(encodeMedia(media))
                }
                rowsJson.put(key, arr)
            }
            if (rowsJson.length() == 0) return
            val timesJson = JSONObject()
            for ((key, at) in rowSucceededAtMs) {
                if (rowsJson.has(key) && at > 0L) {
                    timesJson.put(key, at)
                }
            }
            val root = JSONObject()
                .put("version", VERSION)
                .put("savedAtMs", nowMs)
                .put("rows", rowsJson)
                .put("rowTimes", timesJson)
            val text = root.toString()
            if (text.length > MAX_FILE_BYTES) return
            val target = File(context.filesDir, FILE_NAME)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(target)) {
                target.writeText(text)
                tmp.delete()
            }
        }
    }

    /** Delete the snapshot (hide-adult flip, P1-2): rows
     *  fetched under the other filter must not paint on
     *  the next cold start. Best-effort, never throws. */
    fun clear(context: Context) {
        runCatching {
            File(context.filesDir, FILE_NAME).delete()
            File(context.filesDir, "$FILE_NAME.tmp").delete()
        }
    }

    private fun encodeMedia(media: Media): JSONObject {
        val json = JSONObject()
        json.put("id", media.id)
        media.idMal?.let { json.put("idMal", it) }
        media.title?.let { title ->
            json.put(
                "title",
                JSONObject()
                    .put("romaji", title.romaji ?: JSONObject.NULL)
                    .put("english", title.english ?: JSONObject.NULL)
                    .put("native", title.native ?: JSONObject.NULL)
            )
        }
        media.description?.take(MAX_DESCRIPTION_CHARS)
            ?.let { json.put("description", it) }
        media.coverImage?.let { cover ->
            json.put(
                "cover",
                JSONObject()
                    .put("large", cover.large ?: JSONObject.NULL)
                    .put("extraLarge", cover.extraLarge ?: JSONObject.NULL)
                    .put("color", cover.color ?: JSONObject.NULL)
            )
        }
        media.bannerImage?.let { json.put("banner", it) }
        media.averageScore?.let { json.put("score", it) }
        media.genres?.let { genres ->
            json.put("genres", JSONArray(genres.take(8)))
        }
        media.episodes?.let { json.put("episodes", it) }
        media.duration?.let { json.put("duration", it) }
        media.status?.let { json.put("status", it) }
        media.format?.let { json.put("format", it) }
        media.season?.let { json.put("season", it) }
        media.seasonYear?.let { json.put("seasonYear", it) }
        json.put("isAdult", media.isAdult)
        media.nextAiringEpisode?.let { next ->
            json.put(
                "nextAiring",
                JSONObject()
                    .put("airingAt", next.airingAt ?: JSONObject.NULL)
                    .put("episode", next.episode ?: JSONObject.NULL)
            )
        }
        media.trailer?.let { trailer ->
            json.put(
                "trailer",
                JSONObject()
                    .put("id", trailer.id ?: JSONObject.NULL)
                    .put("site", trailer.site ?: JSONObject.NULL)
            )
        }
        return json
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null

    private fun JSONObject.optLongOrNull(key: String): Long? =
        if (has(key) && !isNull(key)) optLong(key) else null

    private fun decodeMedia(json: JSONObject): Media? {
        val id = json.optInt("id")
        if (id <= 0) return null
        val title = json.optJSONObject("title")?.let {
            MediaTitle(
                romaji = it.optStringOrNull("romaji"),
                english = it.optStringOrNull("english"),
                native = it.optStringOrNull("native")
            )
        }
        val cover = json.optJSONObject("cover")?.let {
            CoverImage(
                large = it.optStringOrNull("large"),
                extraLarge = it.optStringOrNull("extraLarge"),
                color = it.optStringOrNull("color")
            )
        }
        val genres = json.optJSONArray("genres")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optString(i).takeIf { it.isNotBlank() }
            }
        }
        val next = json.optJSONObject("nextAiring")?.let {
            NextAiringEpisode(
                airingAt = it.optLongOrNull("airingAt"),
                episode = it.optIntOrNull("episode")
            )
        }
        val trailer = json.optJSONObject("trailer")?.let {
            MediaTrailer(
                id = it.optStringOrNull("id"),
                site = it.optStringOrNull("site")
            )
        }
        return Media(
            id = id,
            idMal = json.optIntOrNull("idMal"),
            title = title,
            description = json.optStringOrNull("description"),
            coverImage = cover,
            bannerImage = json.optStringOrNull("banner"),
            averageScore = json.optIntOrNull("score"),
            genres = genres,
            episodes = json.optIntOrNull("episodes"),
            duration = json.optIntOrNull("duration"),
            status = json.optStringOrNull("status"),
            format = json.optStringOrNull("format"),
            season = json.optStringOrNull("season"),
            seasonYear = json.optIntOrNull("seasonYear"),
            isAdult = json.optBoolean("isAdult"),
            nextAiringEpisode = next,
            trailer = trailer
        )
    }
}
