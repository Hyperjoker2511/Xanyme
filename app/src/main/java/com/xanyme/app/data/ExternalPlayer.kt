package com.xanyme.app.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * External player support: the viewer's player choice
 * (internal / external / ask every time) and the intent
 * building + result parsing for handing an episode to
 * another player app (MX Player, VLC, mpv, Just Player…).
 *
 * There is no single Android standard for this beyond
 * ACTION_VIEW, so the extras below are best effort, using
 * the conventions the common players document or accept:
 *
 *  - "position" (Int, ms) + "return_result" (Boolean) +
 *    "title": MX Player's documented extras; mpv-android
 *    and Just Player accept the same names.
 *  - "subs" (Array<Uri>) + "subs.name" (Array<String>) +
 *    "subs.enable" (Array<Uri>): MX Player's subtitle
 *    extras, also read by mpv-android.
 *  - "headers" (Array<String>, alternating name/value):
 *    MX Player's header extra.
 *  - "from_start" (Boolean) + "subtitles_location"
 *    (String): VLC's extras.
 *
 * A player that knows none of these still gets a plain
 * ACTION_VIEW with the stream/file and a video MIME type,
 * which is the floor every player handles. Nothing here
 * promises the other app honours resume, subtitles or
 * headers — the settings copy says so plainly.
 *
 * Safety rules, held here so no call site can break them:
 *  - Credential headers (Authorization, Cookie, anything
 *    token/secret/password/api-key shaped) NEVER ride the
 *    intent. User-Agent / Referer / Origin style headers
 *    do, because hosters often refuse without them.
 *  - A downloaded file is shared only through FileProvider
 *    and only when its canonical path sits inside
 *    filesDir/downloads/ — the exact video file and the
 *    exact subtitle files are granted, nothing else.
 *  - An HLS download (playlist.m3u8 + segment files) is
 *    refused with a plain message: another player cannot
 *    open the pieces through a single-file grant, and
 *    Xanyme does not remux or run a local server for it.
 */
object ExternalPlayer {

    /** Default-SharedPreferences key for the player choice. */
    const val KEY_MODE = "player_choice"
    const val MODE_INTERNAL = "internal"
    const val MODE_EXTERNAL = "external"
    const val MODE_ASK = "ask"

    /** Must match the provider authority in the manifest. */
    const val AUTHORITY = "com.xanyme.app.fileprovider"

    val MODES = listOf(MODE_INTERNAL, MODE_EXTERNAL, MODE_ASK)

    fun mode(prefs: SharedPreferences): String =
        prefs.getString(KEY_MODE, MODE_INTERNAL)
            ?.takeIf { it in MODES } ?: MODE_INTERNAL

    fun setMode(prefs: SharedPreferences, mode: String) {
        if (mode in MODES) {
            prefs.edit().putString(KEY_MODE, mode).apply()
        }
    }

    fun label(mode: String): String = when (mode) {
        MODE_EXTERNAL -> "Another player"
        MODE_ASK -> "Ask every time"
        else -> "Xanyme player"
    }

    /** Outcome of building a launch intent. */
    sealed interface Launch {
        data class Ready(
            val intent: Intent,
            /** True when credential headers were held back. */
            val droppedSensitiveHeaders: Boolean = false,
            /** Subtitle files downloaded + granted locally
             *  (row 184); 0 = remote URLs / none rode along. */
            val localSubtitles: Int = 0
        ) : Launch

        /** Cannot hand off; [message] is viewer-plain. */
        data class Blocked(val message: String) : Launch
    }

    /** What the other player reported back, when it did. */
    data class Returned(
        val positionMs: Long?,
        val durationMs: Long?,
        val completed: Boolean
    )

    /**
     * Stream road: [link] is an http(s) video link with its
     * source headers and subtitle files. [resumeMs] is the
     * place to continue from (0 = start). [preferredSubLang]
     * is the viewer's subtitle language preference ("" =
     * none; English is then preferred, as in the player).
     */
    fun streamIntent(
        link: VideoLink,
        title: String,
        resumeMs: Long,
        preferredSubLang: String
    ): Launch {
        val url = link.url.trim()
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return Launch.Blocked(
                "This episode can't be opened in another player."
            )
        }
        val subs = link.subtitleUrls
            .filter { (_, subUrl) ->
                subUrl.startsWith("http://", ignoreCase = true) ||
                    subUrl.startsWith("https://", ignoreCase = true)
            }
            .distinctBy { it.second }
            .map { (lang, subUrl) -> lang to Uri.parse(subUrl) }
        val headers = shareableHeaders(link.headers)
        val intent = baseIntent(
            data = Uri.parse(url),
            mime = mimeForName(Uri.parse(url).path ?: url),
            title = title,
            resumeMs = resumeMs,
            subs = subs,
            enableIndex = preferredSubtitleIndex(
                subs.map { it.first }, preferredSubLang
            ),
            headers = headers.kept
        )
        return Launch.Ready(intent, headers.droppedSensitive)
    }

    /**
     * Stream road with LOCAL subtitles (row 184, VLC): VLC
     * does not fetch a remote http subtitle from
     * "subtitles_location" (and could not send the source's
     * Referer/UA headers if it tried), so soft subs simply
     * never appeared there. Download each subtitle file
     * ourselves — with the link's headers, exactly as the
     * internal player fetches it — into cacheDir/external-subs,
     * grant those exact files through FileProvider + ClipData,
     * and hand the other player content URIs it can actually
     * read. A subtitle that fails to download falls back to
     * its remote URL (MX/mpv may still fetch it); the video
     * handoff itself never fails over a subtitle.
     */
    suspend fun prepareStreamIntent(
        context: Context,
        link: VideoLink,
        title: String,
        resumeMs: Long,
        preferredSubLang: String
    ): Launch {
        val url = link.url.trim()
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return Launch.Blocked(
                "This episode can't be opened in another player."
            )
        }
        val remoteSubs = link.subtitleUrls
            .filter { (_, subUrl) ->
                subUrl.startsWith("http://", ignoreCase = true) ||
                    subUrl.startsWith("https://", ignoreCase = true)
            }
            .distinctBy { it.second }
        val localSubs = if (remoteSubs.isEmpty()) {
            emptyList()
        } else {
            downloadSubtitles(context, remoteSubs, link.headers)
        }
        val localByUrl = localSubs.toMap()
        val subs = remoteSubs.map { (lang, subUrl) ->
            lang to (localByUrl[subUrl] ?: Uri.parse(subUrl))
        }
        val headers = shareableHeaders(link.headers)
        val intent = baseIntent(
            data = Uri.parse(url),
            mime = mimeForName(Uri.parse(url).path ?: url),
            title = title,
            resumeMs = resumeMs,
            subs = subs,
            enableIndex = preferredSubtitleIndex(
                subs.map { it.first }, preferredSubLang
            ),
            headers = headers.kept
        )
        val granted = subs.map { it.second }
            .filter { it.scheme == "content" }
        if (granted.isNotEmpty()) {
            // Name every granted file in ClipData: a chooser
            // pick otherwise receives only the data URI's
            // grant and the subtitles silently fail there.
            val clip = ClipData(
                title.ifBlank { "Xanyme episode" },
                arrayOf(mimeForName(Uri.parse(url).path ?: url)),
                ClipData.Item(Uri.parse(url))
            )
            granted.forEach { clip.addItem(ClipData.Item(it)) }
            intent.clipData = clip
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Launch.Ready(
            intent, headers.droppedSensitive,
            localSubtitles = granted.size
        )
    }

    /** Download subtitle files to cache; returns
     *  (remoteUrl -> granted content Uri) for the ones that
     *  landed. Bounded: 15 s per file, 5 MB cap, old files
     *  pruned. Headers ride OUR request only — they are
     *  never written into the intent (see shareableHeaders). */
    private suspend fun downloadSubtitles(
        context: Context,
        subs: List<Pair<String, String>>,
        headers: Map<String, String>
    ): List<Pair<String, Uri>> = withContext(Dispatchers.IO) {
        val dir = File(
            context.applicationContext.cacheDir, "external-subs"
        ).apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        dir.listFiles()?.forEach { f ->
            if (f.lastModified() < cutoff) runCatching { f.delete() }
        }
        val client = eu.kanade.tachiyomi.network.NetworkHelper.get()
            .client.newBuilder()
            .cache(null)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
        val out = mutableListOf<Pair<String, Uri>>()
        for ((index, pair) in subs.withIndex()) {
            val (lang, subUrl) = pair
            try {
                val request = Request.Builder().url(subUrl).apply {
                    for ((name, value) in headers) {
                        val n = name.trim()
                        val v = value.trim()
                        if (n.isNotEmpty() && v.isNotEmpty() &&
                            n.all { it.isLetterOrDigit() || it == '-' || it == '_' } &&
                            v.none { it == '\r' || it == '\n' }
                        ) {
                            header(n, v)
                        }
                    }
                }.build()
                client.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) return@use
                    val bytes = res.body?.bytes() ?: return@use
                    if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024) {
                        return@use
                    }
                    val head = bytes.take(4096)
                        .toByteArray().toString(Charsets.UTF_8)
                    // An HTML/JSON error page is not subtitles;
                    // handing VLC that file is worse than the
                    // remote URL fallback.
                    val trimmed = head.trimStart(
                        '\uFEFF', ' ', '\t', '\r', '\n'
                    ).lowercase()
                    if (trimmed.startsWith("<!doctype html") ||
                        trimmed.startsWith("<html") ||
                        trimmed.startsWith("{\"")
                    ) {
                        return@use
                    }
                    val ext = subtitleFileExtension(subUrl, head)
                    val safeLang = lang
                        .replace(Regex("[^A-Za-z0-9_-]"), "_")
                        .ifBlank { "sub" }
                    val stamp = Integer.toHexString(subUrl.hashCode())
                    val file = File(dir, "sub-$index-$safeLang-$stamp.$ext")
                    file.writeBytes(bytes)
                    val uri = FileProvider.getUriForFile(
                        context, AUTHORITY, file
                    )
                    out += subUrl to uri
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                // Best effort per file: remote URL fallback.
            }
        }
        out
    }

    /**
     * Downloads road: [link] is the local-mode link whose URL
     * is the downloaded file itself (file://) and whose
     * subtitle URLs are the downloaded subtitle files.
     * Direct files (mp4/mkv/…) are granted exactly; an HLS
     * playlist download is refused plainly.
     */
    fun localIntent(
        context: Context,
        link: VideoLink,
        title: String,
        resumeMs: Long,
        preferredSubLang: String = ""
    ): Launch {
        val videoFile = localFile(link.url) ?: return Launch.Blocked(
            "This download can't be opened in another player."
        )
        val downloadsDir = File(
            context.applicationContext.filesDir, "downloads"
        ).canonicalFile
        val canonicalVideo = videoFile.canonicalFile
        if (!canonicalVideo.path.startsWith(
                downloadsDir.path + File.separator
            )
        ) {
            return Launch.Blocked(
                "This download is outside Xanyme's downloads " +
                    "folder, so it can't be shared with another " +
                    "player safely. It will play here in Xanyme."
            )
        }
        val ext = canonicalVideo.extension.lowercase()
        if (ext == "m3u8" || ext == "m3u") {
            return Launch.Blocked(
                "This download is saved as many small pieces " +
                    "(HLS), so another player can't open it " +
                    "directly. It will play here in Xanyme."
            )
        }
        if (ext == "part" || !canonicalVideo.isFile) {
            return Launch.Blocked(
                "This download isn't finished, so another " +
                    "player can't open it yet."
            )
        }
        val videoUri = try {
            FileProvider.getUriForFile(
                context, AUTHORITY, canonicalVideo
            )
        } catch (t: Throwable) {
            return Launch.Blocked(
                "This download can't be shared with another " +
                    "player. It will play here in Xanyme."
            )
        }
        // Only subtitle files that are really inside the
        // downloads folder ride along, each granted exactly.
        val subs = link.subtitleUrls.mapNotNull { (lang, subUrl) ->
            val subFile = localFile(subUrl)?.canonicalFile
                ?: return@mapNotNull null
            if (!subFile.path.startsWith(
                    downloadsDir.path + File.separator
                ) || !subFile.isFile ||
                subFile.extension.lowercase() !in SUBTITLE_EXTS
            ) {
                return@mapNotNull null
            }
            val uri = try {
                FileProvider.getUriForFile(context, AUTHORITY, subFile)
            } catch (t: Throwable) {
                return@mapNotNull null
            }
            lang to uri
        }.distinctBy { it.second }
        val intent = baseIntent(
            data = videoUri,
            mime = mimeForName(canonicalVideo.name),
            title = title,
            resumeMs = resumeMs,
            subs = subs,
            enableIndex = preferredSubtitleIndex(
                subs.map { it.first }, preferredSubLang
            ),
            headers = emptyList()
        )
        // The grant must name every URI the other app may
        // read — the video plus each subtitle — or a chooser
        // pick receives the video grant only and the
        // subtitles silently fail there.
        val clip = ClipData(
            title.ifBlank { "Xanyme episode" },
            arrayOf(mimeForName(canonicalVideo.name)),
            ClipData.Item(videoUri)
        )
        subs.forEach { (_, uri) -> clip.addItem(ClipData.Item(uri)) }
        intent.clipData = clip
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Launch.Ready(intent)
    }

    /**
     * Parse what the other player sent back. MX Player (with
     * "return_result") returns "position" / "duration" in ms
     * and "end_by" ("playback_completion" or "user");
     * mpv-android returns "position" / "duration"; VLC and
     * many others return nothing usable. Returns null when
     * the intent carries no usable place — the caller then
     * asks the viewer instead of guessing.
     */
    fun parseReturned(data: Intent?): Returned? {
        val extras = data?.extras ?: return null
        fun number(vararg keys: String): Long? {
            for (key in keys) {
                val value = try {
                    @Suppress("DEPRECATION")
                    extras.get(key)
                } catch (t: Throwable) {
                    null
                }
                if (value is Number) return value.toLong()
            }
            return null
        }
        val position = number(
            "position", "position_ms", "current_position",
            "playback_position", "resume_position", "pos"
        )?.takeIf { it >= 0L }
        val duration = number(
            "duration", "duration_ms", "total_duration", "length"
        )?.takeIf { it > 0L }
        val endBy = try {
            extras.getString("end_by") ?: extras.getString("endBy")
        } catch (t: Throwable) {
            null
        }
        val completed = endBy.equals("playback_completion", true) ||
            endBy.equals("completed", true) ||
            endBy.equals("finished", true) ||
            extras.getBoolean("completed", false) ||
            extras.getBoolean("finished", false)
        if (position == null && duration == null && !completed) {
            return null
        }
        val clampedPosition = when {
            position == null -> null
            duration != null && position > duration -> duration
            else -> position
        }
        return Returned(clampedPosition, duration, completed)
    }

    /** "12:34" / "1:02:03" for plain notes. */
    fun clock(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSec = ms / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) {
            "%d:%02d:%02d".format(h, m, s)
        } else {
            "%d:%02d".format(m, s)
        }
    }

    // ── internals ──────────────────────────────────────────

    private val SUBTITLE_EXTS = setOf(
        "srt", "vtt", "ass", "ssa", "sub", "ttml", "dfxp"
    )

    /**
     * Extension for a downloaded subtitle file: the CONTENT
     * decides first (VLC picks its parser by extension, and
     * extension-less URLs commonly serve SRT/ASS — the same
     * stated-no-cues class as row 177), then the URL's own
     * extension, then WebVTT.
     */
    internal fun subtitleFileExtension(url: String, head: String): String {
        val h = head.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        val lower = h.lowercase()
        when {
            lower.startsWith("webvtt") -> return "vtt"
            lower.contains("[script info]") ||
                (lower.contains("[events]") && lower.contains("dialogue:")) ->
                return "ass"
            lower.startsWith("<?xml") || lower.startsWith("<tt") ->
                return "ttml"
            Regex("""\d{1,2}:\d{2}:\d{2},\d{3}\s*-->""")
                .containsMatchIn(h) -> return "srt"
            Regex("""(\d{1,2}:)?\d{2}:\d{2}\.\d{3}\s*-->""")
                .containsMatchIn(h) -> return "vtt"
        }
        val path = url.substringBefore('?').substringBefore('#')
        val ext = path.substringAfterLast('.', "").lowercase()
        return if (ext in SUBTITLE_EXTS) ext else "vtt"
    }

    private fun localFile(url: String): File? {
        val uri = Uri.parse(url.trim())
        if (uri.scheme != "file") return null
        val path = uri.path ?: return null
        return File(path)
    }

    private fun mimeForName(name: String): String {
        val clean = name.substringBefore('?').substringBefore('#')
        return when (clean.substringAfterLast('.', "")
            .lowercase()) {
            "m3u8" -> "application/x-mpegURL"
            "mpd" -> "application/dash+xml"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "ts" -> "video/mp2t"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "flv" -> "video/x-flv"
            "wmv" -> "video/x-ms-wmv"
            "3gp" -> "video/3gpp"
            else -> "video/*"
        }
    }

    private fun preferredSubtitleIndex(
        langs: List<String>,
        preferredSubLang: String
    ): Int {
        if (langs.isEmpty()) return -1
        val wanted = preferredSubLang.ifBlank { "English" }
        val match = langs.indexOfFirst { lang ->
            lang.isNotBlank() && (
                lang.contains(wanted, ignoreCase = true) ||
                    wanted.contains(lang, ignoreCase = true)
                )
        }
        return if (match >= 0) match else 0
    }

    private class HeaderSplit(
        val kept: List<Pair<String, String>>,
        val droppedSensitive: Boolean
    )

    /**
     * Headers that may ride to another app. Credential-shaped
     * headers are dropped, never shared: the other player is
     * a different app and a source's sign-in material must
     * not leak into it. A stream that truly needs them may
     * refuse there — the caller says so plainly.
     */
    private fun shareableHeaders(
        headers: Map<String, String>
    ): HeaderSplit {
        var droppedSensitive = false
        val kept = mutableListOf<Pair<String, String>>()
        for ((rawName, rawValue) in headers) {
            val name = rawName.trim()
            val value = rawValue.trim()
            if (name.isEmpty() || value.isEmpty()) continue
            if (!name.all { it.isLetterOrDigit() || it == '-' || it == '_' }) {
                continue
            }
            if (value.any { it == '\r' || it == '\n' }) continue
            val lower = name.lowercase()
            val sensitive = lower == "authorization" ||
                lower == "proxy-authorization" ||
                lower == "cookie" ||
                lower == "set-cookie" ||
                lower == "auth" ||
                lower.startsWith("x-auth") ||
                "token" in lower ||
                "secret" in lower ||
                "password" in lower ||
                "passwd" in lower ||
                "api-key" in lower ||
                "apikey" in lower ||
                "session" in lower ||
                "credential" in lower ||
                "private" in lower ||
                value.startsWith("Bearer ", ignoreCase = true) ||
                value.startsWith("Basic ", ignoreCase = true)
            if (sensitive) {
                droppedSensitive = true
                continue
            }
            if (kept.size >= 16 || value.length > 2048) continue
            kept += name to value
        }
        return HeaderSplit(kept, droppedSensitive)
    }

    private fun baseIntent(
        data: Uri,
        mime: String,
        title: String,
        resumeMs: Long,
        subs: List<Pair<String, Uri>>,
        enableIndex: Int,
        headers: List<Pair<String, String>>
    ): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(data, mime)
            addCategory(Intent.CATEGORY_DEFAULT)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (title.isNotBlank()) {
                putExtra("title", title)
                putExtra(Intent.EXTRA_TITLE, title)
            }
            if (resumeMs > 0L) {
                // MX Player / mpv / Just Player convention:
                // Int milliseconds. VLC reads "from_start"
                // (and its own position extra is a Long under
                // the same name, so the Int is the shared
                // denominator the others document).
                putExtra(
                    "position",
                    resumeMs.coerceAtMost(Int.MAX_VALUE.toLong())
                        .toInt()
                )
                putExtra("from_start", false)
            } else {
                putExtra("from_start", true)
            }
            // Ask the other player to report where it stopped
            // (MX Player honours this; others may ignore it).
            putExtra("return_result", true)
            if (subs.isNotEmpty()) {
                putExtra(
                    "subs",
                    subs.map { it.second }.toTypedArray()
                )
                putExtra(
                    "subs.name",
                    subs.map { it.first }.toTypedArray()
                )
                val enable = subs.getOrNull(enableIndex)
                if (enable != null) {
                    putExtra("subs.enable", arrayOf(enable.second))
                    // VLC's single-subtitle extra.
                    putExtra(
                        "subtitles_location",
                        enable.second.toString()
                    )
                }
            }
            if (headers.isNotEmpty()) {
                putExtra(
                    "headers",
                    headers.flatMap { listOf(it.first, it.second) }
                        .toTypedArray()
                )
            }
        }
    }
}
