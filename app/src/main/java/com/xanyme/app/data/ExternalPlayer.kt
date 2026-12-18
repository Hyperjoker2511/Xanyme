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
 *  - Row 191: a stream that NEEDS its headers (or hides
 *    its format in the query — the black-cone VLC shape)
 *    is not handed over directly at all. Xanyme fetches
 *    it with every header itself and re-serves it on
 *    loopback ([ExternalStreamProxy]); the other player
 *    gets a localhost URL and no header material at all.
 *    If that road cannot be proved working (preflight),
 *    the handoff is refused plainly and the episode plays
 *    here — never a knowingly black other player.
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
        MODE_EXTERNAL -> "External player"
        MODE_ASK -> "Ask every time"
        else -> "Our player"
    }

    // ── remembered external player ─────────────────────────
    // Owner (2026-12-18): External player must REMEMBER the
    // picked app and open it directly — asking every time
    // is the Ask mode's job, and the old TV road asked on
    // every episode whenever more than one handler existed
    // (the picker had no memory at all). The pick is stored
    // as package + activity + label; a stored player that
    // is uninstalled/disabled or cannot take this stream
    // simply does not match the live choices and the picker
    // shows once more. Settings can forget it; a quick
    // bounce (<5 s, no place reported) also forgets it, so
    // a broken remembered player cannot loop forever.

    const val KEY_PLAYER_PACKAGE = "external_player_package"
    const val KEY_PLAYER_ACTIVITY = "external_player_activity"
    const val KEY_PLAYER_LABEL = "external_player_label"

    data class RememberedPlayer(
        val packageName: String,
        val activityName: String,
        val label: String
    )

    fun rememberedPlayer(
        prefs: SharedPreferences
    ): RememberedPlayer? {
        val pkg = prefs.getString(KEY_PLAYER_PACKAGE, null)
            ?.takeIf { it.isNotBlank() } ?: return null
        val activity = prefs.getString(KEY_PLAYER_ACTIVITY, null)
            ?.takeIf { it.isNotBlank() } ?: return null
        val label = prefs.getString(KEY_PLAYER_LABEL, null)
            ?.takeIf { it.isNotBlank() } ?: pkg
        return RememberedPlayer(pkg, activity, label)
    }

    fun rememberPlayer(
        prefs: SharedPreferences,
        choice: PlayerChoice
    ) {
        prefs.edit()
            .putString(KEY_PLAYER_PACKAGE, choice.packageName)
            .putString(KEY_PLAYER_ACTIVITY, choice.activityName)
            .putString(KEY_PLAYER_LABEL, choice.label)
            .apply()
    }

    fun forgetPlayer(prefs: SharedPreferences) {
        prefs.edit()
            .remove(KEY_PLAYER_PACKAGE)
            .remove(KEY_PLAYER_ACTIVITY)
            .remove(KEY_PLAYER_LABEL)
            .apply()
    }

    /** The live choice matching the remembered player, or
     *  null (never picked / gone / cannot take this stream).
     *  Package match is enough — an app update may rename
     *  its player activity, and the live handler list is
     *  the truth for what opens. */
    fun rememberedChoice(
        prefs: SharedPreferences,
        choices: List<PlayerChoice>
    ): PlayerChoice? {
        val remembered = rememberedPlayer(prefs) ?: return null
        return choices.firstOrNull {
            it.packageName == remembered.packageName
        }
    }

    /** Outcome of building a launch intent. */
    sealed interface Launch {
        data class Ready(
            val intent: Intent,
            /** True when credential headers were held back. */
            val droppedSensitiveHeaders: Boolean = false,
            /** Subtitle files downloaded + granted locally
             *  (row 184); 0 = remote URLs / none rode along. */
            val localSubtitles: Int = 0,
            /** True when the stream rides the loopback proxy
             *  (row 191) — stop it when the other player
             *  returns / the handoff is abandoned. */
            val proxied: Boolean = false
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
        val allSubs = link.subtitleUrls
            .filter { (_, subUrl) ->
                subUrl.startsWith("http://", ignoreCase = true) ||
                    subUrl.startsWith("https://", ignoreCase = true)
            }
            .distinctBy { it.second }
            .map { (lang, subUrl) -> lang to Uri.parse(subUrl) }
        // Chosen subtitle only (see prepareStreamIntent).
        val subs = listOfNotNull(
            allSubs.getOrNull(
                preferredSubtitleIndex(
                    allSubs.map { it.first }, preferredSubLang
                )
            )
        )
        val headers = shareableHeaders(link.headers)
        val intent = baseIntent(
            data = Uri.parse(url),
            mime = mimeForStream(url),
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
        preferredSubLang: String,
        // TV HLS pass-through (owner research round,
        // 2026-12-18): on TV an HLS stream rides the proxy
        // even when it carries no source headers — VLC has
        // no headers extra (its own UA fetch can be refused
        // where ours was not), the stock Video player
        // cannot play HLS at all, and the proxy hands every
        // player a truthful stream.m3u8 whose master ->
        // variant -> segment chain was proved before launch.
        // Pass-through only: no remux, no whole-episode
        // buffer, bounded proxy threads (low-end box).
        forceProxy: Boolean = false
    ): Launch {
        val url = link.url.trim()
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return Launch.Blocked(
                "This episode can't be opened in another player."
            )
        }
        // Chosen subtitle ONLY (owner research round,
        // 2026-12-18): the old road downloaded and granted
        // EVERY language file before launch — slow on a
        // 2 GB box, and several players then enabled the
        // wrong one. The viewer's chosen/preferred language
        // is the one file that rides; switching language
        // stays a Quality/Subtitles pick here, then hand
        // over again.
        val allRemoteSubs = link.subtitleUrls
            .filter { (_, subUrl) ->
                subUrl.startsWith("http://", ignoreCase = true) ||
                    subUrl.startsWith("https://", ignoreCase = true)
            }
            .distinctBy { it.second }
        val chosenSubIndex = preferredSubtitleIndex(
            allRemoteSubs.map { it.first }, preferredSubLang
        )
        val remoteSubs = listOfNotNull(
            allRemoteSubs.getOrNull(chosenSubIndex)
        )
        val localSubs = if (remoteSubs.isEmpty()) {
            emptyList()
        } else {
            downloadSubtitles(context, remoteSubs, link.headers, link.url)
        }
        val localByUrl = localSubs.toMap()
        val subs = remoteSubs.map { (lang, subUrl) ->
            lang to (localByUrl[subUrl] ?: Uri.parse(subUrl))
        }
        // Row 191: a stream that needs its headers, or
        // hides its format in the query, goes through the
        // loopback proxy — the direct handoff is the known
        // black-cone shape (VLC ignores the MX headers
        // extra, credential headers never ride the intent,
        // path-only typing called a playlist video-wildcard).
        // Preflight proves the upstream answers OUR fetch
        // (all headers applied) before anyone is handed a
        // screen; if it does not, refuse plainly and play
        // here, where failover can walk to another server.
        var mime = mimeForStream(url)
        var proxied = false
        var dataUri = Uri.parse(url)
        var droppedSensitive = false
        var keptHeaders: List<Pair<String, String>> = emptyList()
        if (forceProxy || ExternalStreamProxy.needsProxy(link)) {
            if (StreamTyping.explicitMime(url) ==
                androidx.media3.common.MimeTypes.APPLICATION_MPD
            ) {
                // DASH segment templates resolve against the
                // manifest URL; serving the manifest from
                // loopback without rewriting them would send
                // the other player to dead segment URLs.
                // Refuse plainly rather than hand over a
                // knowingly black screen.
                return Launch.Blocked(
                    "This stream type can't be handed to " +
                        "another player safely, so it will " +
                        "play here in Xanyme."
                )
            }
            // Sniff, not URL shape (reviewer P1): an
            // extension-less DASH manifest is blocked here
            // exactly like a .mpd, and an extension-less
            // playlist is handed over AS a playlist
            // (stream.m3u8 name + mpegURL type).
            val sniffed = preflight(link)
            if (sniffed == ExternalStreamProxy.SniffKind.DASH) {
                return Launch.Blocked(
                    "This stream type can't be handed to " +
                        "another player safely, so it will " +
                        "play here in Xanyme."
                )
            }
            if (sniffed == null) {
                return Launch.Blocked(
                    "This stream wouldn't answer Xanyme's " +
                        "check, so another player would only " +
                        "show a black screen. It will play " +
                        "here in Xanyme instead."
                )
            }
            val sniffedPlaylist =
                sniffed == ExternalStreamProxy.SniffKind.HLS
            if (sniffedPlaylist) mime = "application/x-mpegurl"
            val proxyUrl = withContext(Dispatchers.IO) {
                ExternalStreamProxy.start(link, sniffedPlaylist)
            }
            if (proxyUrl == null) {
                return Launch.Blocked(
                    "Xanyme couldn't prepare this stream for " +
                        "another player, so it will play here " +
                        "instead of showing a black screen there."
                )
            }
            proxied = true
            dataUri = Uri.parse(proxyUrl)
            // Headers are applied by the proxy itself; none
            // ride the intent, sensitive or otherwise.
        } else {
            val headers = shareableHeaders(link.headers)
            droppedSensitive = headers.droppedSensitive
            keptHeaders = headers.kept
        }
        val intent = baseIntent(
            data = dataUri,
            mime = mime,
            title = title,
            resumeMs = resumeMs,
            subs = subs,
            enableIndex = preferredSubtitleIndex(
                subs.map { it.first }, preferredSubLang
            ),
            headers = keptHeaders
        )
        val granted = subs.map { it.second }
            .filter { it.scheme == "content" }
        if (granted.isNotEmpty()) {
            // Name every granted file in ClipData: a chooser
            // pick otherwise receives only the data URI's
            // grant and the subtitles silently fail there.
            val clip = ClipData(
                title.ifBlank { "Xanyme episode" },
                arrayOf(mime),
                ClipData.Item(dataUri)
            )
            granted.forEach { clip.addItem(ClipData.Item(it)) }
            intent.clipData = clip
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Launch.Ready(
            intent, droppedSensitive,
            localSubtitles = granted.size,
            proxied = proxied
        )
    }

    /**
     * Start the foreground-service guard for a proxied
     * handoff ([ExternalProxyService]). Call immediately
     * BEFORE launching the other player, while Xanyme is
     * still foreground: once VLC/MX is in front, Xanyme
     * is a backgrounded process holding the only copy of
     * the stream, and a 2 GB TV box's low-memory killer
     * can reap it mid-episode. Best effort — a refused
     * FGS start never blocks the handoff.
     */
    fun startStreamProxyGuard(context: Context) =
        ExternalProxyService.start(context)

    /**
     * Stop the loopback proxy AND its guard service
     * (return / blocked / dispose). Both stops are
     * idempotent, so roads where the guard never started
     * (direct handoff, blocked before launch) call this
     * unconditionally.
     */
    fun stopStreamProxy(context: Context) {
        ExternalStreamProxy.stop()
        ExternalProxyService.stop(context)
    }

    /**
     * Prove the upstream stream answers a fetch carrying
     * the link's own headers — the exact fetch the proxy
     * will make for the other player, guard included.
     * Returns what the body sniffed as (HLS / DASH /
     * OTHER), or null when it did not answer as media.
     *
     * HLS is proved END TO END (owner research round,
     * 2026-12-18): master playlist -> best variant playlist
     * -> first media segment (ranged head). The old proof
     * stopped at the master answering, so a master whose
     * variant/segment CDN refused still handed VLC a black
     * screen. Serial, bounded reads only (playlists capped,
     * segment head 8 KB) — one handoff, no background
     * hammering, nothing buffered whole on a low-end box.
     * Any failure is a plain refusal upstream, never a
     * black cone.
     */
    private suspend fun preflight(
        link: VideoLink
    ): ExternalStreamProxy.SniffKind? =
        withContext(Dispatchers.IO) {
            try {
                val client = eu.kanade.tachiyomi.network
                    .NetworkHelper.get().client.newBuilder()
                    .cache(null)
                    .callTimeout(12, TimeUnit.SECONDS)
                    .build()
                val playlist = ExternalStreamProxy
                    .isPlaylistUrl(link.url)
                val originalHost =
                    ExternalStreamProxy.hostOf(link.url)
                // The same SSRF/credential guard the proxy
                // fetch runs: credentials only to the
                // original host (+ its redirect chain),
                // private targets refused — preflight must
                // not leak what the proxy would not.
                val credentialHosts = mutableSetOf<String>()
                originalHost?.let { credentialHosts += it }
                fun fetch(
                    url: String,
                    maxBytes: Int,
                    range: String?
                ): PreflightFetch? = fetchGuardedHead(
                    client, link, url, originalHost,
                    credentialHosts, maxBytes, range
                )
                var first = fetch(
                    link.url,
                    if (playlist) MAX_PLAYLIST_HEAD else 8192,
                    if (playlist) null else "bytes=0-8191"
                ) ?: return@withContext null
                var kind = ExternalStreamProxy.sniffKind(
                    first.contentType, first.head
                )
                // Extension-less playlist caught by a ranged
                // head: refetch whole (capped) so the
                // variant/segment lines are really there.
                if (kind == ExternalStreamProxy.SniffKind.HLS &&
                    !playlist
                ) {
                    first = fetch(link.url, MAX_PLAYLIST_HEAD, null)
                        ?: return@withContext null
                    kind = ExternalStreamProxy.sniffKind(
                        first.contentType, first.head
                    )
                }
                when {
                    kind ==
                        ExternalStreamProxy.SniffKind.DASH -> kind
                    // URL said playlist, body is not one.
                    playlist &&
                        kind != ExternalStreamProxy.SniffKind.HLS ->
                        null
                    kind != ExternalStreamProxy.SniffKind.HLS ->
                        if (isMediaHead(first)) {
                            ExternalStreamProxy.SniffKind.OTHER
                        } else {
                            null
                        }
                    else -> {
                        // HLS: master -> variant -> segment.
                        val masterText = String(
                            first.head, Charsets.UTF_8
                        )
                        val variantUrl = bestHlsVariantUrl(
                            masterText, first.finalUrl
                        )
                        val mediaText: String
                        val mediaBase: String
                        if (variantUrl != null) {
                            val variant = fetch(
                                variantUrl,
                                MAX_PLAYLIST_HEAD, null
                            ) ?: return@withContext null
                            if (ExternalStreamProxy.sniffKind(
                                    variant.contentType,
                                    variant.head
                                ) != ExternalStreamProxy.SniffKind.HLS
                            ) {
                                return@withContext null
                            }
                            mediaText = String(
                                variant.head, Charsets.UTF_8
                            )
                            mediaBase = variant.finalUrl
                        } else {
                            mediaText = masterText
                            mediaBase = first.finalUrl
                        }
                        val segmentUrl = firstHlsSegmentUrl(
                            mediaText, mediaBase
                        ) ?: return@withContext null
                        val segment = fetch(
                            segmentUrl, 8192, "bytes=0-8191"
                        ) ?: fetch(segmentUrl, 8192, null)
                        if (segment != null &&
                            isMediaHead(segment)
                        ) {
                            ExternalStreamProxy.SniffKind.HLS
                        } else {
                            null
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
        }

    private const val MAX_PLAYLIST_HEAD = 512 * 1024

    private class PreflightFetch(
        val finalUrl: String,
        val contentType: String?,
        val head: ByteArray
    )

    /** One guarded fetch, body read capped at [maxBytes];
     *  null on any refusal/failure. Caller thread only. */
    private fun fetchGuardedHead(
        client: okhttp3.OkHttpClient,
        link: VideoLink,
        url: String,
        originalHost: String?,
        credentialHosts: MutableSet<String>,
        maxBytes: Int,
        range: String?
    ): PreflightFetch? {
        val res = ExternalStreamProxy.executeGuarded(
            client, url, link.headers,
            originalHost, credentialHosts,
            range = range
        ) ?: return null
        return res.use {
            if (!it.isSuccessful) return@use null
            val stream = it.body?.byteStream()
                ?: return@use null
            val buffer = ByteArray(maxBytes)
            var filled = 0
            while (filled < buffer.size) {
                val read = stream.read(
                    buffer, filled, buffer.size - filled
                )
                if (read <= 0) break
                filled += read
            }
            PreflightFetch(
                finalUrl = it.request.url.toString(),
                contentType = it.header("Content-Type"),
                head = buffer.copyOf(filled)
            )
        }
    }

    /** Media, not an HTML refusal page wearing a 200. */
    private fun isMediaHead(fetch: PreflightFetch): Boolean {
        if (fetch.head.isEmpty()) return false
        val type = fetch.contentType?.lowercase() ?: ""
        if (type.startsWith("text/html")) return false
        val text = String(
            fetch.head.copyOf(minOf(fetch.head.size, 512)),
            Charsets.UTF_8
        ).trimStart().lowercase()
        return !text.startsWith("<!doctype html") &&
            !text.startsWith("<html")
    }

    /**
     * The master playlist's best variant URL (highest
     * BANDWIDTH; first when unstated), resolved against
     * the playlist's final URL, or null for a media
     * playlist. Pure, contract-tested.
     */
    internal fun bestHlsVariantUrl(
        playlistText: String,
        playlistUrl: String
    ): String? {
        var best: Pair<Long, String>? = null
        var pendingBandwidth: Long? = null
        for (raw in playlistText.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-STREAM-INF") -> {
                    pendingBandwidth = Regex(
                        """BANDWIDTH=(\d+)"""
                    ).find(line)?.groupValues?.get(1)
                        ?.toLongOrNull() ?: 0L
                }
                line.isNotEmpty() && !line.startsWith("#") -> {
                    val bandwidth = pendingBandwidth
                    pendingBandwidth = null
                    if (bandwidth != null) {
                        val resolved = ExternalStreamProxy
                            .resolve(playlistUrl, line)
                        if (resolved != null &&
                            (best == null ||
                                bandwidth > best!!.first)
                        ) {
                            best = bandwidth to resolved
                        }
                    }
                }
            }
        }
        return best?.second
    }

    /**
     * A media playlist's first segment URL (the EXT-X-MAP
     * init segment when no media segment line exists yet),
     * resolved against the playlist's final URL. Pure,
     * contract-tested.
     */
    internal fun firstHlsSegmentUrl(
        playlistText: String,
        playlistUrl: String
    ): String? {
        var mapUrl: String? = null
        for (raw in playlistText.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-MAP") -> {
                    if (mapUrl == null) {
                        mapUrl = Regex("""URI="([^"]+)"""")
                            .find(line)?.groupValues?.get(1)
                            ?.let {
                                ExternalStreamProxy.resolve(
                                    playlistUrl, it
                                )
                            }
                    }
                }
                line.isNotEmpty() && !line.startsWith("#") ->
                    return ExternalStreamProxy.resolve(
                        playlistUrl, line
                    ) ?: mapUrl
            }
        }
        return mapUrl
    }

    /** One other player app that can take this episode,
     *  with the explicit intent that opens exactly it.
     *  [known] = a real video player (the picker lists
     *  these first); every other handler — gallery/photo
     *  apps like JioPhotos that can play video, the stock
     *  Video player — stays available under "Other apps",
     *  never hidden, never promoted. */
    data class PlayerChoice(
        val label: String,
        val packageName: String,
        val activityName: String,
        val intent: Intent,
        val known: Boolean = false
    )

    /** Well-known players first in the picker; every
     *  other handler still follows, alphabetical. */
    private val KNOWN_PLAYER_PACKAGES = listOf(
        "org.videolan.vlc",
        "com.mxtech.videoplayer.ad",
        "com.mxtech.videoplayer.pro",
        "com.mxtech.videoplayer.television",
        "is.xyz.mpv",
        "com.brouken.player",
        "dev.anilbeesetti.nextplayer",
        "org.xbmc.kodi"
    )

    /**
     * The activity that actually PLAYS in each known
     * player. A package can expose several VIEW handlers
     * (VLC alone declares more than its player screen);
     * picking the first handler a rung returned could open
     * a non-playing activity that bounces straight back —
     * one shape of the owner's "VLC opens, returns in ~2 s,
     * no picture". When a known activity is among the
     * handlers it wins over rung order; otherwise the most
     * specific rung's handler stands, as before.
     */
    private val KNOWN_PLAYER_ACTIVITIES = mapOf(
        "org.videolan.vlc" to
            "org.videolan.vlc.gui.video.VideoPlayerActivity",
        "is.xyz.mpv" to "is.xyz.mpv.MPVActivity",
        "com.brouken.player" to
            "com.brouken.player.PlayerActivity",
        "dev.anilbeesetti.nextplayer" to
            "dev.anilbeesetti.nextplayer.MainActivity"
    )

    /**
     * MIME rungs for one handoff, most specific first:
     * exact type, its known spelling variants (HLS has two
     * spellings in the wild, Matroska/MP4 likewise — VLC
     * declares the application/-wildcard forms), then video/-wildcard,
     * then untyped for content grants only (untyped
     * http/https would match browsers).
     */
    private fun rungIntents(intent: Intent): List<Intent> {
        val data = intent.data ?: return emptyList()
        val exact = intent.type?.lowercase()
        val types = mutableListOf<String?>()
        if (exact != null) types += exact
        when (exact) {
            "application/x-mpegurl" ->
                types += "application/vnd.apple.mpegurl"
            "application/vnd.apple.mpegurl" ->
                types += "application/x-mpegurl"
            "video/x-matroska" ->
                types += "application/x-matroska"
            "application/x-matroska" ->
                types += "video/x-matroska"
            "video/mp4" -> types += "application/mp4"
            "application/mp4" -> types += "video/mp4"
        }
        if (exact != "video/*") types += "video/*"
        if (data.scheme == "content") types += null
        return types.distinct().map { type ->
            Intent(intent).apply {
                if (type == null) {
                    setDataAndType(data, null)
                } else {
                    setDataAndTypeAndNormalize(data, type)
                }
                // A rung is implicit again: drop any component
                // a previous explicit launch may have set.
                component = null
                setPackage(null)
            }
        }
    }

    private fun queryHandlers(
        context: Context,
        candidate: Intent
    ): List<android.content.pm.ResolveInfo> {
        val pm = context.packageManager
        val out = mutableListOf<android.content.pm.ResolveInfo>()
        // MATCH_DEFAULT_ONLY first (the implicit-launch set),
        // then unflagged: some TV players declare VIEW
        // without CATEGORY_DEFAULT, so an implicit launch
        // can never reach them — but an explicit component
        // launch can, and the TV picker launches explicitly.
        for (flags in listOf(
            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY,
            0
        )) {
            try {
                @Suppress("DEPRECATION")
                out += pm.queryIntentActivities(candidate, flags)
            } catch (t: Throwable) {
                // One rung failing must not hide the others.
            }
        }
        return out.filter { info ->
            val pkg = info.activityInfo?.packageName
            pkg != null && pkg != context.packageName &&
                pkg != "android" &&
                info.activityInfo.exported &&
                info.activityInfo.enabled
        }
    }

    /**
     * Row 192 (TV): every other player that can take this
     * episode, as explicit choices for Xanyme's own D-pad
     * picker. The old roads failed the owner on TV twice:
     * blind implicit launch threw and fell back to internal
     * with an error, and the system chooser is not a
     * reliable D-pad surface on TV boxes (resolver absent,
     * unfocusable, or a silent broken default). Here the
     * handlers of ALL MIME rungs are unioned — the ladder
     * no longer stops at the first rung with any handler,
     * which hid VLC behind a lone built-in/browser handler
     * for the exact type — one choice per app, keeping the
     * most specific rung that app matched, launched by
     * explicit component so no resolver/default is involved.
     */
    fun playerChoices(
        context: Context,
        intent: Intent
    ): List<PlayerChoice> {
        val pm = context.packageManager
        val byPackage = LinkedHashMap<String, PlayerChoice>()
        for (rung in rungIntents(intent)) {
            for (info in queryHandlers(context, rung)) {
                val pkg = info.activityInfo.packageName
                val existing = byPackage[pkg]
                // First (most specific rung) handler wins —
                // unless this one is the package's known
                // PLAYING activity and the stored one is not:
                // a non-playing handler bounces straight back
                // with no picture (see KNOWN_PLAYER_ACTIVITIES).
                val knownActivity = KNOWN_PLAYER_ACTIVITIES[pkg]
                if (existing != null &&
                    !(knownActivity != null &&
                        info.activityInfo.name == knownActivity &&
                        existing.activityName != knownActivity)
                ) {
                    continue
                }
                val label = try {
                    info.loadLabel(pm)?.toString()
                        ?.takeIf { it.isNotBlank() } ?: pkg
                } catch (t: Throwable) {
                    pkg
                }
                val explicit = Intent(rung).apply {
                    setClassName(pkg, info.activityInfo.name)
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                byPackage[pkg] = PlayerChoice(
                    label, pkg, info.activityInfo.name, explicit,
                    known = pkg in KNOWN_PLAYER_PACKAGES
                )
            }
        }
        return byPackage.values.sortedWith(
            compareBy<PlayerChoice> { choice ->
                KNOWN_PLAYER_PACKAGES.indexOf(choice.packageName)
                    .takeIf { it >= 0 } ?: Int.MAX_VALUE
            }.thenBy { it.label.lowercase() }
        )
    }

    /**
     * Implicit form for the phone road (a set default is
     * honoured; no default gets the system chooser) and as
     * the one retry if an explicit TV launch is refused.
     * The chooser rides the rung with the MOST handlers, so
     * a lone exact-type handler cannot hide the real
     * players that only declare video/-wildcard. Null = no handler
     * on any rung — a real failure, plainly reported.
     */
    fun launchableIntent(
        context: Context,
        intent: Intent,
        isTv: Boolean
    ): Intent? {
        val rungs = rungIntents(intent)
        var best: Intent? = null
        var bestCount = 0
        for (rung in rungs) {
            val count = queryHandlers(context, rung)
                .map { it.activityInfo.packageName }
                .distinct().size
            if (count > bestCount) {
                best = rung
                bestCount = count
            }
        }
        val winner = best ?: return null
        val noDefault = try {
            @Suppress("DEPRECATION")
            val resolved = context.packageManager
                .resolveActivity(
                    winner,
                    android.content.pm.PackageManager
                        .MATCH_DEFAULT_ONLY
                )?.activityInfo?.packageName
            resolved == null || resolved == "android" ||
                resolved == context.packageName
        } catch (t: Throwable) {
            true
        }
        return if (isTv || (bestCount > 1 && noDefault)) {
            Intent.createChooser(winner, "Play with").apply {
                // Grants must ride the chooser wrapper as
                // well as the target, or the picked app
                // receives the video without the subtitle
                // files' grants.
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = winner.clipData
            }
        } else {
            winner
        }
    }

    /** Any other player app on this device at all? Asked
     *  BEFORE the internal player is stopped, so a device
     *  with no player gets the plain message without a
     *  teardown/re-prepare cycle. Probes every scheme/MIME
     *  shape a handoff can take — the old https+content
     *  video/-wildcard pair false-negatived players that only
     *  declare HLS types or the file scheme, and the
     *  viewer got "no player found" with VLC installed. */
    fun hasAnyVideoPlayer(context: Context): Boolean {
        val probes = mutableListOf<Intent>()
        for (scheme in listOf("http", "https", "content", "file")) {
            for (mime in listOf(
                "video/*",
                "application/x-mpegurl",
                "application/vnd.apple.mpegurl",
                "application/dash+xml",
                "application/x-matroska",
                "application/mp4"
            )) {
                probes += Intent(Intent.ACTION_VIEW).apply {
                    setDataAndTypeAndNormalize(
                        Uri.parse("$scheme://127.0.0.1/stream"),
                        mime
                    )
                    addCategory(Intent.CATEGORY_DEFAULT)
                }
            }
        }
        return probes.any { probe ->
            queryHandlers(context, probe).isNotEmpty()
        }
    }

    /** Download subtitle files to cache; returns
     *  (remoteUrl -> granted content Uri) for the ones that
     *  landed. Bounded: 15 s per file, 5 MB cap, old files
     *  pruned. Headers ride OUR request only — they are
     *  never written into the intent (see shareableHeaders). */
    private suspend fun downloadSubtitles(
        context: Context,
        subs: List<Pair<String, String>>,
        headers: Map<String, String>,
        linkUrl: String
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
        // Same guard as the stream fetch: subtitle URLs
        // are source-named too, so credentials ride only
        // to the link's own host (+ its redirect chain)
        // and private targets are refused; Referer/UA
        // still ride wider, as hosters check them.
        val originalHost = ExternalStreamProxy.hostOf(linkUrl)
        val credentialHosts = mutableSetOf<String>()
        originalHost?.let { credentialHosts += it }
        val out = mutableListOf<Pair<String, Uri>>()
        for ((index, pair) in subs.withIndex()) {
            val (lang, subUrl) = pair
            try {
                val response = ExternalStreamProxy.executeGuarded(
                    client, subUrl, headers,
                    originalHost, credentialHosts
                ) ?: continue
                response.use { res ->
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
        // downloads folder ride along, each granted exactly —
        // and only the CHOSEN language (see
        // prepareStreamIntent): fewer grants, no wrong-
        // language enable in the other player.
        val allSubs = link.subtitleUrls.mapNotNull { (lang, subUrl) ->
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
        val subs = listOfNotNull(
            allSubs.getOrNull(
                preferredSubtitleIndex(
                    allSubs.map { it.first }, preferredSubLang
                )
            )
        )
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

    /**
     * MIME for a stream URL (row 191): [StreamTyping] first
     * — it reads the format declared in the QUERY too
     * (`?t.m3u8`, the MKissa/ReANIME shape the old
     * path-only guess typed video-wildcard, one leg of the VLC
     * black cone) — then the path extension.
     */
    /** Does this link declare itself HLS (path or query)?
     *  The TV pass-through decision reads this; an
     *  extension-less stream still proxies when it needs
     *  its headers, exactly as before. */
    fun isHlsStream(link: VideoLink): Boolean =
        ExternalStreamProxy.isPlaylistUrl(link.url)

    internal fun mimeForStream(url: String): String =
        // Lowercase always: intent-filter MIME matching is
        // case-sensitive, and Media3's APPLICATION_M3U8
        // constant carries a capital "URL" — a player whose
        // filter declares the lowercase form must still match.
        (StreamTyping.explicitMime(url)
            ?: mimeForName(Uri.parse(url).path ?: url))
            .lowercase()

    private fun mimeForName(name: String): String {
        val clean = name.substringBefore('?').substringBefore('#')
        return when (clean.substringAfterLast('.', "")
            .lowercase()) {
            "m3u8" -> "application/x-mpegurl"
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
            // One credential definition, shared with the
            // proxy guard (ExternalStreamProxy).
            val sensitive = ExternalStreamProxy
                .isCredentialHeader(name, value)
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
            // Normalize: lowercases scheme + MIME type so a
            // capitalised type can never miss a player's
            // case-sensitive intent filter.
            setDataAndTypeAndNormalize(data, mime.lowercase())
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
