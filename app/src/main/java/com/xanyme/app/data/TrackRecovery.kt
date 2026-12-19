package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.model.Track
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Universal track recovery (1.22.37): app-level, shape-based,
 * for EVERY source and title — never one source/title.
 *
 * Shapes covered: HLS master split into quality variants with
 * EXT-X-MEDIA audio/subtitle renditions dropped by the
 * extension; a master handed over directly; separate
 * audioTracks/subtitleTracks (kept as-is by the caller);
 * DASH AdaptationSets with language / generic / bandwidth
 * labels; embedded-only (both legs missing); hard-sub video
 * with separate audio; soft-sub video with separate original
 * audio; multi-audio + multi-subtitle; same URL under
 * several labels (dedupe is label+URL, never URL alone).
 *
 * A derived master candidate is accepted ONLY when verified:
 * it declares EXT-X-STREAM-INF, carries EXT-X-MEDIA audio or
 * subtitle renditions, and one of its stream URIs resolves
 * to the variant URL the extension handed out (host+path;
 * signed queries may differ). The handed-over URL itself,
 * when it IS a master with renditions, is accepted as-is.
 * Nothing here guesses a track into existence.
 */
object TrackRecovery {

    data class Recovered(
        val audio: List<Track>,
        val subs: List<Track>,
        /** Plain result words for Diagnostics. */
        val result: String,
        /** host+path of every stream URI the master listed,
         *  so a cached master re-verifies against each new
         *  variant before donating (never same-host trust). */
        val streamHostPaths: List<String> = emptyList()
    )

    private val QUALITY_TOKEN = Regex(
        "(?i)(2160p?|1440p?|1080p?|720p?|576p?|480p?|360p?|240p?|4k|uhd|fhd|hd|sd)"
    )

    /**
     * Master candidates for a variant [url], bounded to 4,
     * serial order: the URL itself (it may already be the
     * master), quality-token filename rewritten to master,
     * same-directory master.m3u8, parent-directory
     * master.m3u8 (then index/playlist shapes fill any
     * remaining slots). The variant's query (signed token)
     * is preserved on every derived candidate.
     */
    fun masterCandidates(url: String): List<String> {
        val parsed = url.trim().toHttpUrlOrNull() ?: return emptyList()
        // Extension-less / query-typed variant URLs are a
        // real shape (1.22.38): deriving only for .m3u8
        // paths meant recovery never even tried and no
        // diagnostics note was written. Derive the same
        // bounded candidates for any non-file path.
        val lowerPath = parsed.encodedPath.lowercase()
        if (lowerPath.endsWith(".mp4") || lowerPath.endsWith(".mkv") ||
            lowerPath.endsWith(".webm") || lowerPath.endsWith(".mpd")
        ) {
            return listOf(url.trim())
        }
        val out = linkedSetOf<String>()
        out += parsed.toString()
        val segments = parsed.pathSegments
        val file = segments.lastOrNull().orEmpty()
        val dir = segments.dropLast(1)
        fun build(segs: List<String>): String =
            parsed.newBuilder()
                .encodedPath("/" + segs.joinToString("/") { encodeSeg(it) })
                .build().toString()
        // Quality-token filename: vid_720p.m3u8 -> vid_master.m3u8,
        // 1080.m3u8 -> master.m3u8.
        if (QUALITY_TOKEN.containsMatchIn(file)) {
            val replaced = QUALITY_TOKEN.replace(file, "master")
                .replace(Regex("[-_]{2,}"), "_")
            if (!replaced.equals(file, ignoreCase = true)) {
                out += build(dir + replaced)
            }
        }
        // Quality-token directory: /720p/index.m3u8 -> /master.m3u8
        // shapes are covered by the parent candidate below.
        for (name in listOf("master.m3u8", "index.m3u8", "playlist.m3u8")) {
            if (out.size >= 4) break
            if (!file.equals(name, ignoreCase = true)) {
                out += build(dir + name)
            }
        }
        if (out.size < 4 && dir.isNotEmpty()) {
            out += build(dir.dropLast(1) + "master.m3u8")
        }
        return out.take(4)
    }

    private fun encodeSeg(seg: String): String =
        seg.replace(" ", "%20")

    private fun attr(line: String, name: String): String? =
        Regex(name + "=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
            .find(line)?.groupValues?.get(1)
            ?: Regex(name + "=([^,]+)", RegexOption.IGNORE_CASE)
                .find(line)?.groupValues?.get(1)?.trim()

    /** Honest rendition label: NAME, else LANGUAGE, both
     *  when they differ ("Hindi [hi]" keeps the code the
     *  player can match a preference against). */
    fun renditionLabel(name: String?, language: String?): String? {
        val n = name?.trim()?.takeIf { it.isNotBlank() }
        val l = language?.trim()?.takeIf { it.isNotBlank() }
        return when {
            n != null && l != null &&
                !n.equals(l, ignoreCase = true) -> "$n [$l]"
            n != null -> n
            else -> l
        }
    }

    /**
     * Parse + verify a candidate master [text] fetched from
     * [candidateUrl] for the extension's [variantUrl].
     * Null = not a verified master for this variant.
     */
    fun parseVerifiedMaster(
        text: String,
        candidateUrl: String,
        variantUrl: String
    ): Recovered? {
        val base = candidateUrl.toHttpUrlOrNull() ?: return null
        if (!text.contains("#EXT-X-STREAM-INF")) return null
        val audio = mutableListOf<Track>()
        val subs = mutableListOf<Track>()
        val streamUris = mutableListOf<String>()
        var nextIsStream = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-STREAM-INF", true) ->
                    nextIsStream = true
                line.startsWith("#EXT-X-MEDIA", true) -> {
                    val type = attr(line, "TYPE")?.uppercase()
                        ?: continue
                    if (type != "AUDIO" && type != "SUBTITLES") continue
                    val uri = attr(line, "URI") ?: continue
                    val resolved = base.resolve(uri)?.toString()
                        ?: continue
                    val label = renditionLabel(
                        attr(line, "NAME"), attr(line, "LANGUAGE")
                    ) ?: attr(line, "GROUP-ID") ?: continue
                    val track = Track(resolved, label)
                    if (type == "AUDIO") audio += track else subs += track
                }
                line.isNotBlank() && !line.startsWith("#") -> {
                    if (nextIsStream) {
                        base.resolve(line)?.toString()
                            ?.let { streamUris += it }
                    }
                    nextIsStream = false
                }
            }
        }
        val variant = variantUrl.trim().toHttpUrlOrNull()
        val selfIsMaster = sameHostPath(candidateUrl, variantUrl)
        // Verified: exact stream URI, or same host+directory
        // with the same quality token (signed variant paths
        // differ from the master's listed URI on some
        // hosters; directory+quality is still proof, a
        // guessed neighbour in another directory is not).
        fun dirOf(u: String): String =
            u.trim().toHttpUrlOrNull()?.let {
                it.host + it.encodedPath.substringBeforeLast('/')
            } ?: ""
        fun qualityOf(u: String): String =
            QUALITY_TOKEN.find(
                u.trim().toHttpUrlOrNull()?.encodedPath ?: ""
            )?.value?.lowercase() ?: ""
        val verified = selfIsMaster || streamUris.any { uri ->
            variant != null && (sameHostPath(uri, variantUrl) ||
                (dirOf(uri) == dirOf(variantUrl) &&
                    dirOf(uri).isNotBlank() &&
                    qualityOf(uri).isNotBlank() &&
                    qualityOf(uri) == qualityOf(variantUrl)))
        }
        if (!verified) return null
        if (audio.isEmpty() && subs.isEmpty()) {
            // Verified master, no separate renditions:
            // embedded audio is the honest answer, named
            // in Diagnostics instead of silent Default.
            return Recovered(
                emptyList(), emptyList(),
                "verified master, no separate audio/subtitle " +
                    "renditions (embedded audio only)",
                streamUris.mapNotNull { uri ->
                    uri.toHttpUrlOrNull()?.let { it.host + it.encodedPath }
                }
            )
        }
        return Recovered(
            audio.distinctBy { it.lang.lowercase() + "|" + it.url },
            subs.distinctBy { it.lang.lowercase() + "|" + it.url },
            if (selfIsMaster) {
                "master as handed over: ${audio.size} audio, ${subs.size} subtitle renditions"
            } else {
                "verified derived master: ${audio.size} audio, ${subs.size} subtitle renditions"
            },
            streamUris.mapNotNull { uri ->
                uri.toHttpUrlOrNull()?.let { it.host + it.encodedPath }
            }
        )
    }

    /** Host+path equality (signed queries may differ). */
    fun sameHostPath(a: String, b: String): Boolean {
        val pa = a.trim().toHttpUrlOrNull() ?: return false
        val pb = b.trim().toHttpUrlOrNull() ?: return false
        return pa.host.equals(pb.host, ignoreCase = true) &&
            pa.encodedPath == pb.encodedPath
    }

    /** Host+path of a URL (signed query dropped), null
     *  when unparseable. */
    fun hostPath(url: String): String? =
        url.trim().toHttpUrlOrNull()
            ?.let { it.host + it.encodedPath }

    /**
     * Verified in-stream audio (reviewer P0, 1.22.40):
     * when the handed-over URL IS a master, the host+paths
     * of its EXT-X-MEDIA AUDIO renditions. Those tracks
     * already play in-stream; handing them back as
     * separate audio made prepare() merge master + its
     * own rendition (the AniHub split-merge). A variant /
     * media playlist, or a master with no audio
     * renditions, answers empty — a separate dub playlist
     * is then kept and merged, wherever it lives. This
     * verified distinction replaces the old
     * same-directory guess, which killed a genuine
     * separate dub sharing the variant's directory and
     * missed a rendition in another directory.
     */
    fun inStreamAudioHostPaths(
        text: String,
        masterUrl: String
    ): Set<String> =
        parseVerifiedMaster(text, masterUrl, masterUrl)
            ?.audio
            ?.mapNotNull { hostPath(it.url) }
            ?.toSet()
            ?: emptySet()

    /** True when [audioUrl] (relative resolved against
     *  [masterUrl]) is one of the verified in-stream
     *  rendition host+paths. */
    fun isInStreamAudio(
        audioUrl: String,
        masterUrl: String,
        hostPaths: Set<String>
    ): Boolean {
        if (hostPaths.isEmpty()) return false
        val resolved = masterUrl.trim().toHttpUrlOrNull()
            ?.resolve(audioUrl.trim())
            ?: audioUrl.trim().toHttpUrlOrNull()
            ?: return false
        return (resolved.host + resolved.encodedPath) in hostPaths
    }

    /**
     * DASH AdaptationSets: language label when stated, else
     * the set's Label / Role, else an honest generic label
     * with bandwidth when the Representation states it.
     * Only sets with a playable BaseURL become tracks —
     * SegmentTemplate sets stay embedded in the manifest
     * (the player reads them there) and are counted in the
     * result words, never faked as files.
     */
    fun parseDashTracks(text: String, manifestUrl: String): Recovered? {
        if (!text.contains("<MPD", true)) return null
        val base = manifestUrl.toHttpUrlOrNull() ?: return null
        val audio = mutableListOf<Track>()
        val subs = mutableListOf<Track>()
        var embeddedOnly = 0
        val sets = Regex(
            "<AdaptationSet\\b[^>]*>(.*?)</AdaptationSet>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).findAll(text)
        var audioIdx = 0
        var subIdx = 0
        for (m in sets) {
            val head = m.value.substringBefore(">")
            val mime = Regex("mimeType=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
                .find(head)?.groupValues?.get(1)?.lowercase()
                ?: Regex("contentType=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
                    .find(head)?.groupValues?.get(1)?.lowercase()
                ?: ""
            val isAudio = mime.startsWith("audio") || mime == "audio"
            val isText = mime.startsWith("text") ||
                mime.contains("vtt") || mime.contains("ttml")
            if (!isAudio && !isText) continue
            val lang = Regex("lang=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
                .find(head)?.groupValues?.get(1)
            val labelEl = Regex(
                "<Label[^>]*>([^<]+)</Label>", RegexOption.IGNORE_CASE
            ).find(m.value)?.groupValues?.get(1)?.trim()
            val bandwidth = Regex(
                "bandwidth=\"(\\d+)\"", RegexOption.IGNORE_CASE
            ).find(m.value)?.groupValues?.get(1)?.toLongOrNull()
            val baseUrl = Regex(
                "<BaseURL>([^<]+)</BaseURL>", RegexOption.IGNORE_CASE
            ).find(m.value)?.groupValues?.get(1)?.trim()
            if (baseUrl.isNullOrBlank()) {
                embeddedOnly++
                continue
            }
            val resolved = base.resolve(baseUrl)?.toString() ?: continue
            val label = renditionLabel(labelEl, lang) ?: run {
                val n = if (isAudio) ++audioIdx else ++subIdx
                val kind = if (isAudio) "Audio" else "Subtitle"
                if (bandwidth != null && bandwidth > 0) {
                    "$kind $n (${bandwidth / 1000} kbps)"
                } else {
                    "$kind $n"
                }
            }
            val track = Track(resolved, label)
            if (isAudio) audio += track else subs += track
        }
        if (audio.isEmpty() && subs.isEmpty() && embeddedOnly == 0) {
            return null
        }
        return Recovered(
            audio.distinctBy { it.lang.lowercase() + "|" + it.url },
            subs.distinctBy { it.lang.lowercase() + "|" + it.url },
            "DASH: ${audio.size} audio, ${subs.size} subtitle files" +
                if (embeddedOnly > 0) {
                    ", $embeddedOnly embedded-only set(s) in manifest"
                } else {
                    ""
                }
        )
    }

    /**
     * Redacted path shape for Diagnostics: host + segment
     * shapes only — never a signed URL, token or secret.
     * "/hls/720p/index.m3u8" -> "host/hls/<quality>/index.m3u8";
     * long/opaque segments become <id>.
     */
    fun redactedShape(url: String): String {
        val parsed = url.trim().toHttpUrlOrNull()
            ?: return "(unreadable address)"
        val shaped = parsed.pathSegments.map { seg ->
            when {
                seg.isBlank() -> seg
                QUALITY_TOKEN.matches(seg) -> "<quality>"
                seg.length > 24 ||
                    Regex("[0-9a-fA-F]{16,}").containsMatchIn(seg) ->
                    if (seg.contains('.')) {
                        "<id>." + seg.substringAfterLast('.')
                    } else {
                        "<id>"
                    }
                else -> seg
            }
        }
        return parsed.host + "/" + shaped.joinToString("/")
    }
}
