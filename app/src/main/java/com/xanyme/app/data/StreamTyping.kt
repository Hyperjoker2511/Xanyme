package com.xanyme.app.data

import androidx.media3.common.MimeTypes

/**
 * Explicit stream typing (1.1.9) — the fix for the 1.1.8 box
 * failure the owner photographed: "Playing the stream" died with
 * ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED /
 * UnrecognizedInputFormatException ("none of the available
 * extractors could read the stream").
 *
 * Convicted with live evidence (2026-12-02): the real 123Anime
 * flow hands the player an HLS master-playlist URL whose path has
 * NO extension (the ".m3u8" lives only in the query, `?t.m3u8`)
 * and whose bytes arrive with a lying `Content-Type: image/jpeg`.
 * The variant URLs inside are likewise extension-less. Media3
 * infers a MediaItem's type from its URI; an extension-less URI
 * infers OTHER, which routes to the progressive extractors — and
 * playlist text is not a container any of them recognises.
 *
 * The rule: when the URL itself declares the format — in its path
 * OR its query — the MediaItem carries that MIME type explicitly,
 * so the HLS/DASH source is built directly and no sniffing is
 * involved. Anything else returns null and keeps Media3's normal
 * inference (real media files sniff fine).
 */
object StreamTyping {

    private val PROGRESSIVE_EXTENSIONS = listOf(
        ".mp4", ".mkv", ".webm", ".avi", ".mov",
        ".mp3", ".m4a", ".aac", ".opus", ".ogg", ".flac", ".wav"
    )

    internal fun hasProgressiveExtension(url: String): Boolean {
        val path = url.lowercase().substringBefore('?').substringBefore('#')
        return PROGRESSIVE_EXTENSIONS.any { path.endsWith(it) }
    }

    fun explicitMime(url: String): String? {
        val u = url.lowercase()
        val path = u.substringBefore('?').substringBefore('#')
        val progressive = PROGRESSIVE_EXTENSIONS.any { path.endsWith(it) }
        return when {
            path.endsWith(".m3u8") || u.contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") || u.contains(".mpd") -> MimeTypes.APPLICATION_MPD
            !progressive && (
                u.contains("mime=hls") ||
                    u.contains("type=hls") ||
                    u.contains("format=hls") ||
                    u.contains("type=m3u8") ||
                    u.contains("format=m3u8") ||
                    path.contains("/hls/")
                ) -> MimeTypes.APPLICATION_M3U8
            !progressive && (
                u.contains("mime=dash") ||
                    u.contains("type=dash") ||
                    u.contains("format=dash") ||
                    u.contains("type=mpd") ||
                    u.contains("format=mpd") ||
                    path.contains("/dash/")
                ) -> MimeTypes.APPLICATION_MPD
            else -> null
        }
    }

    /** How a prepare() call should type its MediaItem. */
    enum class MimeOverride { AUTO, FORCE_HLS, FORCE_UNTYPED }

    /** The MIME type a MediaItem for [url] should carry under
     *  [override]: AUTO applies [explicitMime]; FORCE_HLS is the
     *  recovery retry for a stream whose bytes defeated the
     *  extractors; FORCE_UNTYPED is the reverse safety for a URL
     *  that declared a format it doesn't actually serve. */
    fun mimeFor(url: String, override: MimeOverride): String? = when (override) {
        MimeOverride.AUTO -> explicitMime(url)
        MimeOverride.FORCE_HLS -> MimeTypes.APPLICATION_M3U8
        MimeOverride.FORCE_UNTYPED -> null
    }
}
