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

    /** VLC: the one player whose subtitle extra is a plain
     *  String path/URL for libVLC (see prepareStreamIntent). */
    const val VLC_PACKAGE = "org.videolan.vlc"

    val MODES = listOf(MODE_INTERNAL, MODE_EXTERNAL, MODE_ASK)

    fun mode(prefs: SharedPreferences): String =
        prefs.getString(KEY_MODE, MODE_INTERNAL)
            ?.takeIf { it in MODES } ?: MODE_INTERNAL

    fun setMode(prefs: SharedPreferences, mode: String) {
        if (mode in MODES) {
            prefs.edit().putString(KEY_MODE, mode).apply()
        }
    }

    // External finish auto-advance carry-over (P1,
    // 1.22.40): when the External button was used in
    // ANY mode and auto-next is on, the next episode
    // opens external too, not only in External mode.
    // The next episode is a fresh player core, so the
    // choice rides here for exactly that handoff:
    // same show, consumed once, two-minute expiry so
    // a backed-out advance can never hijack a later
    // unrelated play.
    private var continueExternalPending = false
    private var continueExternalMediaId: Int? = null
    private var continueExternalAtMs = 0L

    fun continueExternalNext(mediaId: Int?) {
        continueExternalPending = true
        continueExternalMediaId = mediaId
        continueExternalAtMs = System.currentTimeMillis()
    }

    fun consumeContinueExternal(mediaId: Int?): Boolean {
        val ok = continueExternalPending &&
            continueExternalMediaId == mediaId &&
            System.currentTimeMillis() -
            continueExternalAtMs < 120_000L
        continueExternalPending = false
        continueExternalMediaId = null
        return ok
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
    // shows once more. ONLY Settings forgets it: a quick
    // bounce records a failure scoped to that player +
    // source (below) and offers the picker for that
    // source — it never globally forgets the remembered
    // player, and Ask-every-time picks never overwrite it.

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

    // ── scoped quick-bounce failures ──────────────────────
    // A bounce is evidence about ONE player on ONE source,
    // not about the player everywhere: VLC bouncing on a
    // single hoster must not forget VLC for every other
    // source. The next play from that source shows the
    // picker (remembered player kept); a later success
    // from that source clears the mark. Source identity is
    // stored hashed — no source name/URL in prefs.

    private const val KEY_PLAYER_FAILURES =
        "external_player_failures"

    private fun failureEntry(
        packageName: String,
        sourceKey: String
    ): String = packageName + "|" +
        Integer.toHexString(sourceKey.hashCode())

    fun recordPlayerFailure(
        prefs: SharedPreferences,
        packageName: String,
        sourceKey: String
    ) {
        val current = prefs.getStringSet(
            KEY_PLAYER_FAILURES, emptySet()
        )?.toMutableSet() ?: mutableSetOf()
        if (current.size >= 32) current.clear()
        current += failureEntry(packageName, sourceKey)
        prefs.edit()
            .putStringSet(KEY_PLAYER_FAILURES, current)
            .apply()
    }

    fun hasPlayerFailure(
        prefs: SharedPreferences,
        packageName: String,
        sourceKey: String
    ): Boolean = prefs.getStringSet(
        KEY_PLAYER_FAILURES, emptySet()
    )?.contains(failureEntry(packageName, sourceKey)) == true

    fun clearPlayerFailure(
        prefs: SharedPreferences,
        packageName: String,
        sourceKey: String
    ) {
        val current = prefs.getStringSet(
            KEY_PLAYER_FAILURES, emptySet()
        )?.toMutableSet() ?: return
        if (current.remove(failureEntry(packageName, sourceKey))) {
            prefs.edit()
                .putStringSet(KEY_PLAYER_FAILURES, current)
                .apply()
        }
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
            val proxied: Boolean = false,
            /** Plain Diagnostics shape notes (no URLs):
             *  e.g. servers playlist dropped after its
             *  check, simplest-shape fallback used. */
            val diagNote: String = ""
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
        val chosenSub = allSubs.getOrNull(
            preferredSubtitleIndex(
                allSubs.map { it.first }, preferredSubLang
            )
        )
        val subs = listOfNotNull(
            chosenSub?.let { it.first to it.second }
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
     * Stream road tailored to the CHOSEN player
     * ([targetPackage] — the pick happens before prepare,
     * so the road can be right for that player):
     *
     *  - HLS to VLC / any player that cannot take headers:
     *    ALWAYS the loopback proxy, phone and TV alike. A
     *    clean-looking .m3u8 handed direct loses the
     *    browser UA + DoH fetch the internal player used,
     *    and VLC ignores the MX headers extra — the
     *    hoster 403s VLC while Xanyme plays fine.
     *  - HLS / file to a confirmed header-capable
     *    MX-family player (MX, mpv, Next, Just): direct,
     *    but only when every header is on the strict
     *    shareable allowlist. Any header outside it
     *    (credential-shaped or not) forces the proxy —
     *    credential/auth headers never ride an intent.
     *  - Clean MP4/MKV to anyone: direct.
     *  - DASH: direct only clean / allowlist-to-MX-family;
     *    otherwise refused plainly (segment templates
     *    cannot be proxied by rewriting).
     *
     * Proxied roads are proved BEFORE handoff by a bounded
     * preflight THROUGH the actual tokenized loopback URL
     * the player will open: master -> best variant ->
     * AES key / separate audio rendition -> first segment
     * (ranged ~1 KB). Playlists fetched by preflight are
     * briefly cached by the proxy, so the player's first
     * fetch does not consume a one-time signed URL twice.
     * Any leg failing = plain refusal + play here, never a
     * black other player.
     *
     * The chosen subtitle only is downloaded in-app
     * (streamed, hard 5 MB bound) and granted to the
     * target package explicitly; when proxied it is also
     * served on loopback for VLC's subtitles_location.
     * Subtitle failure never blocks the video launch.
     */
    suspend fun prepareStreamIntent(
        context: Context,
        link: VideoLink,
        title: String,
        resumeMs: Long,
        preferredSubLang: String,
        targetPackage: String? = null,
        durationMs: Long = 0L,
        preferredAudioLang: String = "",
        subtitlesOff: Boolean = false,
        // Exact separate-audio pick from the player
        // (-1 original/embedded, >=0 that entry).
        chosenAudioIndex: Int = -2,
        // Total handoff budget (reviewer fix): the
        // shape fallback shares this deadline instead
        // of earning a second full preflight.
        deadlineMs: Long =
            System.currentTimeMillis() + 20_000L
    ): Launch {
        val url = link.url.trim()
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return Launch.Blocked(
                "This episode can't be opened in another player."
            )
        }
        // Blank preference = English first, everywhere
        // (proxy rendition DEFAULT included — blank
        // used to promote the first language instead).
        val prefSubLang = preferredSubLang
            .ifBlank { "English" }
        val allRemoteSubs = link.subtitleUrls
            .filter { (_, subUrl) ->
                subUrl.startsWith("http://", ignoreCase = true) ||
                    subUrl.startsWith("https://", ignoreCase = true)
            }
            .distinctBy { it.second }
        val chosenSubIndex = if (subtitlesOff) {
            -1
        } else {
            preferredSubtitleIndex(
                allRemoteSubs.map { it.first },
                prefSubLang
            )
        }
        val remoteSubs = listOfNotNull(
            allRemoteSubs.getOrNull(chosenSubIndex)
        )
        val downloaded = if (remoteSubs.isEmpty()) {
            emptyList()
        } else {
            // Borrowed files download with the donor
            // server's headers (reviewer fix).
            downloadSubtitles(
                context, remoteSubs,
                link.headers + link.borrowedSubtitleHeaders,
                link.url
            )
        }
        val downloadedByUrl = downloaded.associateBy { it.remoteUrl }
        val subs = remoteSubs.map { (lang, subUrl) ->
            lang to (downloadedByUrl[subUrl]?.uri
                ?: Uri.parse(subUrl))
        }
        // Chosen-only shape (1.22.42, universal): ONE
        // server, ONE chosen audio, ONE chosen
        // subtitle. The full shape (every server in a
        // VLC playlist, every language as a rendition,
        // sibling qualities) is what bounced on
        // KickAss while AniDB's simpler shape played,
        // and the servers playlist also swallowed the
        // resume position. Server/audio/subtitle
        // choice happens in Xanyme before handoff;
        // the other player just plays it.
        val chosenAudio = chosenAudioEntry(
            link.audioUrls, chosenAudioIndex,
            preferredAudioLang
        )
        val slaveAudioUrl = chosenAudio?.second
            ?.takeIf {
                targetPackage == VLC_PACKAGE &&
                    audioFileNeedsSlave(it)
            }
        val effectiveLink = link.copy(
            audioUrls = if (slaveAudioUrl != null) {
                emptyList()
            } else {
                listOfNotNull(chosenAudio)
            },
            subtitleUrls = remoteSubs,
            siblingVariants = emptyList()
        )
        val isDash = StreamTyping.explicitMime(url) ==
            androidx.media3.common.MimeTypes.APPLICATION_MPD ||
            url.substringBefore('?').substringBefore('#')
                .lowercase().endsWith(".mpd")
        if (isDash && (hasHeadersOutsideAllowlist(link.headers) ||
                (sourceHeaders(link).isNotEmpty() &&
                    targetPackage !in HEADER_CAPABLE_PACKAGES))
        ) {
            return Launch.Blocked(
                "This stream type can't be handed to " +
                    "another player safely, so it will " +
                    "play here in Xanyme."
            )
        }
        var mime = mimeForStream(url)
        var proxied = false
        var dataUri = Uri.parse(url)
        var droppedSensitive = false
        var keptHeaders: List<Pair<String, String>> = emptyList()
        var subtitleLocation: String? = null
        var diagNote = ""
        // Chosen separate audio on a non-HLS video to a
        // non-VLC player has no honest road (input-slave
        // is VLC's; a rendition needs an HLS master):
        // plain block, never wrong/no audio (P0).
        if (chosenAudio != null &&
            targetPackage != VLC_PACKAGE &&
            !isHlsStream(link)
        ) {
            return Launch.Blocked(
                "The chosen audio can't be handed to " +
                    "that player with this stream, so " +
                    "it will play here in Xanyme " +
                    "instead of playing the wrong audio."
            )
        }
        // The slave was stripped from effectiveLink, so
        // a clean direct MP4/MKV read as "no proxy
        // needed" and the chosen audio was silently
        // dropped (P0): a slave ALWAYS forces the
        // proxy + single-item input-slave playlist.
        if (slaveAudioUrl != null ||
            shouldProxy(effectiveLink, targetPackage)
        ) {
            val proxyUrl = withContext(Dispatchers.IO) {
                ExternalStreamProxy.start(
                    effectiveLink, isHlsStream(effectiveLink),
                    chosenAudio?.first
                        ?.takeIf { it.isNotBlank() }
                        ?: preferredAudioLang,
                    preferredSubLang = prefSubLang,
                    serverLinks = emptyList(),
                    durationMs = durationMs,
                    resumeMs = resumeMs,
                    subtitlesOff = subtitlesOff
                )
            }
            if (proxyUrl == null) {
                return Launch.Blocked(
                    "Xanyme couldn't prepare this stream for " +
                        "another player, so it will play here " +
                        "instead of showing a black screen there."
                )
            }
            // Register the chosen subtitle BEFORE preflight
            // (1.22.34): preflight caches the rewritten
            // master playlist, and a master cached before
            // registration carries no subtitle rendition —
            // VLC then plays soft/dub with no text.
            downloaded.firstOrNull()?.let { sub ->
                val vlcFile = withContext(Dispatchers.IO) {
                    vlcSubtitleFile(context, sub.file)
                }
                subtitleLocation =
                    ExternalStreamProxy.registerSubtitle(vlcFile)
            }
            // Prove the exact road the player will use.
            val preflight = preflightThroughProxy(
                proxyUrl, deadlineMs
            )
            val kind = preflight.kind
            // No shape fallback retry (1.22.42): the
            // chosen-only shape IS the simplest honest
            // shape now; retrying it only added the
            // changed-server delay. A failed check is
            // the plain blocked dialog below.
            if (kind == null ||
                kind == ExternalStreamProxy.SniffKind.DASH
            ) {
                ExternalStreamProxy.stop()
                return Launch.Blocked(
                    if (kind ==
                        ExternalStreamProxy.SniffKind.DASH
                    ) {
                        "This stream type can't be handed to " +
                            "another player safely, so it will " +
                            "play here in Xanyme."
                    } else {
                        "This stream wouldn't answer Xanyme's " +
                            "check, so another player would only " +
                            "show a black screen. It will play " +
                            "here in Xanyme instead."
                    }
                )
            }
            proxied = true
            if (kind == ExternalStreamProxy.SniffKind.HLS) {
                mime = "application/x-mpegurl"
                dataUri = Uri.parse(
                    if (effectiveLink.audioUrls.isNotEmpty() ||
                        effectiveLink.subtitleUrls.isNotEmpty()
                    ) {
                        proxyUrl
                    } else {
                        ExternalStreamProxy.currentUrl(
                            effectiveLink.url, "stream.m3u8"
                        ) ?: proxyUrl
                    }
                )
            } else {
                dataUri = Uri.parse(proxyUrl)
            }
            if (slaveAudioUrl != null) {
                // Separate audio FILE to VLC: one
                // playlist item, audio as input-slave
                // (see audioFileNeedsSlave). Prove
                // the slave road through the proxy
                // first — silent dub is a bounce
                // with picture, never acceptable.
                val slaveProxyUrl =
                    ExternalStreamProxy.currentUrl(
                        slaveAudioUrl,
                        ExternalStreamProxy
                            .proxyFileName(slaveAudioUrl)
                    )
                val slaveOk = slaveProxyUrl != null &&
                    withContext(Dispatchers.IO) {
                        fetchLoopback(
                            slaveProxyUrl, 2048,
                            "bytes=0-1023", deadlineMs
                        )?.let { isMediaHead(it) } == true
                    }
                val itemUrl = if (slaveOk) {
                    ExternalStreamProxy
                        .singleItemPlaylistUrl(
                            slaveAudioUrl
                        )
                } else {
                    null
                }
                if (itemUrl == null) {
                    ExternalStreamProxy.stop()
                    return Launch.Blocked(
                        "The chosen audio wouldn't " +
                            "answer Xanyme's check, so " +
                            "another player would play " +
                            "without sound. It will " +
                            "play here in Xanyme instead."
                    )
                }
                mime = "audio/x-mpegurl"
                dataUri = Uri.parse(itemUrl)
                diagNote = "audioSlave=1"
            }
            // Subtitle already registered above, before
            // preflight (converted to SRT for VLC there).
            // Headers are applied by the proxy itself; none
            // ride the intent, sensitive or otherwise.
        } else {
            val headers = shareableHeaders(link.headers)
            droppedSensitive = headers.droppedSensitive
            keptHeaders = headers.kept
            // Direct video (clean MP4/MKV, DASH) to VLC:
            // the video needs no proxy, but VLC's
            // subtitles_location must STILL be a loopback
            // http URL. The old road handed it the granted
            // content:// URI as a String — libVLC cannot
            // open that (the grant rides ClipData, which
            // VLC never reads for this extra), so soft-sub
            // and dub episodes played picture with NO
            // subtitles on TV. A subtitle-only loopback
            // server serves the one chosen file; proxied=
            // true below gives it the same guard + stop-on-
            // return lifecycle as the stream proxy. When
            // the subtitle download itself failed, the
            // remote URL string remains the last resort.
            if (targetPackage == VLC_PACKAGE) {
                downloaded.firstOrNull()?.let { sub ->
                    subtitleLocation = withContext(Dispatchers.IO) {
                        ExternalStreamProxy.startSubtitleOnly(
                            vlcSubtitleFile(context, sub.file)
                        )
                    }
                    if (subtitleLocation != null) proxied = true
                }
            }
        }
        val intent = baseIntent(
            data = dataUri,
            mime = mime,
            title = title,
            resumeMs = resumeMs,
            subs = subs,
            enableIndex = if (subtitlesOff) {
                -1
            } else {
                preferredSubtitleIndex(
                    subs.map { it.first }, prefSubLang
                )
            },
            headers = keptHeaders,
            targetPackage = targetPackage,
            durationMs = durationMs,
            subtitleLocationOverride = subtitleLocation
        )
        val granted = subs.map { it.second }
            .filter { it.scheme == "content" }
        if (granted.isNotEmpty()) {
            val clip = ClipData(
                title.ifBlank { "Xanyme episode" },
                arrayOf(mime),
                ClipData.Item(dataUri)
            )
            granted.forEach { clip.addItem(ClipData.Item(it)) }
            intent.clipData = clip
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // Explicit grant to the chosen package: ClipData
            // alone does not reach every explicit-component
            // launch shape.
            if (targetPackage != null) {
                granted.forEach { uri ->
                    runCatching {
                        context.grantUriPermission(
                            targetPackage, uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                }
            }
        }
        return Launch.Ready(
            intent, droppedSensitive,
            localSubtitles = granted.size,
            proxied = proxied,
            diagNote = diagNote
        )
    }

    /** Probe intent for resolving player choices BEFORE
     *  prepare: right data/MIME shape, no headers/subs.
     *  The final intent is built for the chosen player. */
    fun probeStreamIntent(
        link: VideoLink,
        title: String,
        resumeMs: Long
    ): Launch {
        val url = link.url.trim()
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return Launch.Blocked(
                "This episode can't be opened in another player."
            )
        }
        return Launch.Ready(
            baseIntent(
                data = Uri.parse(url),
                mime = mimeForStream(url),
                title = title,
                resumeMs = resumeMs,
                subs = emptyList(),
                enableIndex = -1,
                headers = emptyList()
            )
        )
    }

    /** Players confirmed to read the MX headers extra. */
    val HEADER_CAPABLE_PACKAGES = setOf(
        "com.mxtech.videoplayer.ad",
        "com.mxtech.videoplayer.pro",
        "com.mxtech.videoplayer.television",
        "is.xyz.mpv",
        "dev.anilbeesetti.nextplayer",
        "com.brouken.player"
    )

    /** Source headers beyond the app's own UA. */
    internal fun sourceHeaders(
        link: VideoLink
    ): Map<String, String> = link.headers.filter { (name, value) ->
        name.isNotBlank() && value.isNotBlank() &&
            !(name.equals("User-Agent", ignoreCase = true) &&
                value.trim() == APP_USER_AGENT_FOR_PROXY)
    }

    private const val APP_USER_AGENT_FOR_PROXY =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

    /**
     * Proxy decision for the chosen player. HLS proxies
     * for every non-header-capable player (VLC first) on
     * phone and TV; header-capable MX-family goes direct
     * only with allowlist-only headers; anything outside
     * the allowlist forces the proxy; clean MP4/MKV and
     * clean DASH go direct. Pure, contract-tested.
     */
    internal fun shouldProxy(
        link: VideoLink,
        targetPackage: String?
    ): Boolean {
        val url = link.url.trim()
        val isDash = StreamTyping.explicitMime(url) ==
            androidx.media3.common.MimeTypes.APPLICATION_MPD ||
            url.substringBefore('?').substringBefore('#')
                .lowercase().endsWith(".mpd")
        // Chosen separate audio must ride (1.22.42):
        // a clean direct video would play the wrong
        // or no audio in the other player. Checked
        // BEFORE the DASH direct road — DASH with a
        // chosen separate audio proxies, preflight
        // names it DASH, and the handoff blocks
        // plainly instead of dropping the audio (P0).
        if (link.audioUrls.isNotEmpty()) return true
        if (isDash) return false
        // Full tracks to VLC via proxy master (1.22.36).
        if (isHlsStream(link) && (link.audioUrls.isNotEmpty() ||
            link.subtitleUrls.isNotEmpty() ||
            link.siblingVariants.isNotEmpty())
        ) return true
        if (hasHeadersOutsideAllowlist(link.headers)) return true
        val capable = targetPackage in HEADER_CAPABLE_PACKAGES
        if (isHlsStream(link)) return !capable
        if (!ExternalStreamProxy.needsProxy(link)) return false
        // needsProxy here = allowlist headers on a known
        // file (MX-family direct, others proxy) or a
        // hidden/extension-less format (proxy so it is
        // sniffed and named truthfully for everyone).
        val ext = url.substringBefore('?').substringBefore('#')
            .substringAfterLast('.', "").lowercase()
        val knownFile = ext in setOf(
            "mp4", "m4v", "mkv", "webm", "ts", "avi", "mov",
            "flv", "wmv", "3gp"
        )
        return !(capable && knownFile)
    }

    /** Strict shareable-header allowlist. Anything else —
     *  credential-shaped or merely unknown — never rides
     *  an intent and forces the proxy road. */
    internal val SHAREABLE_HEADER_NAMES = mapOf(
        "user-agent" to "User-Agent",
        "referer" to "Referer",
        "origin" to "Origin",
        "accept" to "Accept",
        "accept-language" to "Accept-Language"
    )

    internal fun hasHeadersOutsideAllowlist(
        headers: Map<String, String>
    ): Boolean = headers.any { (name, value) ->
        name.isNotBlank() && value.isNotBlank() &&
            name.trim().lowercase() !in SHAREABLE_HEADER_NAMES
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

    /** Start the guard and wait briefly (~1.2 s) for it
     *  to reach foreground before launching the other
     *  player. Call off the main thread. Timeout/refusal
     *  never blocks the launch. */
    fun startStreamProxyGuardAndAwait(context: Context) {
        ExternalProxyService.start(context)
        ExternalProxyService.awaitReady(1_200L)
    }

    /** Sanitized proxy diagnostics (count/status/kind). */
    fun proxyDiagnostics(): String =
        ExternalStreamProxy.diagnostics()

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
     * Bounded preflight THROUGH the actual tokenized
     * loopback proxy URL the player will open — not a
     * side fetch with OkHttp, which proved a road the
     * player never travels. HLS: master -> best variant
     * -> AES key + separate audio rendition (+ its first
     * segment) + EXT-X-MAP init + first media segment,
     * segments/keys ranged ~1 KB. Playlists are cached
     * briefly by the proxy, so this does not consume
     * one-time signed playlist URLs twice. Non-HLS: one
     * ranged head. Returns the sniffed kind, or null when
     * any leg fails. Total deadline ~15 s, serial, few
     * requests — no hammering, nothing buffered whole.
     */
    /** Preflight outcome: [refused] = the host
     *  answered 429 / a Cloudflare challenge shape —
     *  no shape fallback may retry against it. */
    private class Preflight(
        val kind: ExternalStreamProxy.SniffKind?,
        val refused: Boolean = false
    )

    private suspend fun preflightThroughProxy(
        proxyUrl: String,
        overallDeadlineMs: Long =
            System.currentTimeMillis() + 20_000L
    ): Preflight =
        withContext(Dispatchers.IO) {
            var refused = false
            try {
                val deadline = minOf(
                    System.currentTimeMillis() + 15_000L,
                    overallDeadlineMs
                )
                fun fetch(
                    url: String,
                    maxBytes: Int,
                    range: String?
                ): LoopbackFetch? {
                    val got = fetchLoopback(
                        url, maxBytes, range, deadline
                    ) ?: return null
                    if (got.status !in setOf(200, 206)) {
                        val bodyText = String(
                            got.body, Charsets.UTF_8
                        ).lowercase()
                        if (got.status == 429 ||
                            "cloudflare" in bodyText ||
                            "just a moment" in bodyText ||
                            "challenge" in bodyText ||
                            "captcha" in bodyText
                        ) {
                            refused = true
                        }
                        return null
                    }
                    // A 200 HTML challenge page wearing a
                    // playlist URL is a refusal too.
                    val head = String(
                        got.body.copyOf(
                            minOf(got.body.size, 2048)
                        ),
                        Charsets.UTF_8
                    ).lowercase()
                    if ("just a moment" in head ||
                        "challenges.cloudflare.com" in head ||
                        "/cdn-cgi/challenge" in head
                    ) {
                        refused = true
                        return null
                    }
                    return got
                }
                // Ranged head first: a playlist answer comes
                // back whole from the proxy (it refetches
                // upstream un-ranged), a media file answers
                // 206 with just the head.
                val first = fetch(
                    proxyUrl, MAX_PLAYLIST_HEAD, "bytes=0-8191"
                ) ?: return@withContext Preflight(null, refused)
                val kind = ExternalStreamProxy.sniffKind(
                    first.contentType, first.body
                )
                when {
                    kind ==
                        ExternalStreamProxy.SniffKind.DASH ->
                        Preflight(kind, refused)
                    kind != ExternalStreamProxy.SniffKind.HLS ->
                        if (isMediaHead(first)) {
                            Preflight(
                                ExternalStreamProxy
                                    .SniffKind.OTHER,
                                refused
                            )
                        } else {
                            Preflight(null, refused)
                        }
                    else -> {
                        val masterText = String(
                            first.body, Charsets.UTF_8
                        )
                        // Separate audio rendition (dub road):
                        // its playlist + first segment must
                        // answer too, or the dub is silent.
                        val audioUrl = hlsAudioRenditionUrl(
                            masterText, proxyUrl
                        )
                        if (audioUrl != null) {
                            val audio = fetch(
                                audioUrl, MAX_PLAYLIST_HEAD, null
                            ) ?: return@withContext Preflight(null, refused)
                            if (ExternalStreamProxy.sniffKind(
                                    audio.contentType, audio.body
                                ) !=
                                ExternalStreamProxy.SniffKind.HLS
                            ) {
                                return@withContext Preflight(null, refused)
                            }
                            val audioSeg = firstHlsSegmentUrl(
                                String(audio.body, Charsets.UTF_8),
                                audioUrl
                            )
                            if (audioSeg != null) {
                                val seg = fetch(
                                    audioSeg, 2048, "bytes=0-1023"
                                )
                                if (seg == null ||
                                    !isMediaHead(seg) ||
                                    isInvalidHlsSegment(
                                        seg,
                                        String(
                                            audio.body,
                                            Charsets.UTF_8
                                        )
                                    )
                                ) {
                                    return@withContext Preflight(null, refused)
                                }
                            }
                        }
                        // Subtitle rendition leg (1.22.41):
                        // a dead subtitle rendition in a
                        // master-only shape can bounce VLC
                        // before the picture — prove its
                        // playlist + first segment too, so
                        // the simpler-shape fallback above
                        // gets its chance instead.
                        val subUrl = hlsSubtitleRenditionUrl(
                            masterText, proxyUrl
                        )
                        if (subUrl != null) {
                            val sub = fetch(
                                subUrl, MAX_PLAYLIST_HEAD, null
                            ) ?: return@withContext Preflight(null, refused)
                            if (ExternalStreamProxy.sniffKind(
                                    sub.contentType, sub.body
                                ) !=
                                ExternalStreamProxy.SniffKind.HLS
                            ) {
                                return@withContext Preflight(null, refused)
                            }
                            val subSeg = firstHlsSegmentUrl(
                                String(sub.body, Charsets.UTF_8),
                                subUrl
                            )
                            if (subSeg != null) {
                                val seg = fetch(
                                    subSeg, 2048, "bytes=0-1023"
                                )
                                if (seg == null ||
                                    !isMediaHead(seg)
                                ) {
                                    return@withContext Preflight(null, refused)
                                }
                            }
                        }
                        val variantUrl = bestHlsVariantUrl(
                            masterText, proxyUrl
                        )
                        val mediaText: String
                        val mediaBase: String
                        if (variantUrl != null) {
                            val variant = fetch(
                                variantUrl,
                                MAX_PLAYLIST_HEAD, null
                            ) ?: return@withContext Preflight(null, refused)
                            if (ExternalStreamProxy.sniffKind(
                                    variant.contentType,
                                    variant.body
                                ) !=
                                ExternalStreamProxy.SniffKind.HLS
                            ) {
                                return@withContext Preflight(null, refused)
                            }
                            mediaText = String(
                                variant.body, Charsets.UTF_8
                            )
                            mediaBase = variantUrl
                        } else {
                            mediaText = masterText
                            mediaBase = proxyUrl
                        }
                        // AES key leg: a dead key host is a
                        // black screen with a perfect playlist.
                        val keyUrl = hlsKeyUrl(mediaText, mediaBase)
                        if (keyUrl != null) {
                            val key = fetch(
                                keyUrl, 2048, "bytes=0-1023"
                            )
                            if (key == null || key.body.isEmpty() ||
                                !isMediaHead(key)
                            ) {
                                return@withContext Preflight(null, refused)
                            }
                        }
                        val mapUrl = hlsMapUrl(mediaText, mediaBase)
                        if (mapUrl != null) {
                            val map = fetch(
                                mapUrl, 2048, "bytes=0-1023"
                            )
                            if (map == null || !isMediaHead(map)) {
                                return@withContext Preflight(null, refused)
                            }
                        }
                        val segmentUrl = firstHlsSegmentUrl(
                            mediaText, mediaBase
                        ) ?: return@withContext Preflight(null, refused)
                        val segment = fetch(
                            segmentUrl, 2048, "bytes=0-1023"
                        ) ?: fetch(segmentUrl, 2048, null)
                        if (segment != null &&
                            isMediaHead(segment) &&
                            !isInvalidHlsSegment(
                                segment, mediaText
                            )
                        ) {
                            Preflight(
                                ExternalStreamProxy
                                    .SniffKind.HLS,
                                refused
                            )
                        } else {
                            Preflight(null, refused)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Preflight(null, refused)
            }
        }

    private const val MAX_PLAYLIST_HEAD = 2 * 1024 * 1024

    private class LoopbackFetch(
        val contentType: String?,
        val body: ByteArray,
        val status: Int = 200
    )

    /** One bounded loopback GET; null on any failure.
     *  Reads at most [maxBytes]; a ranged media answer
     *  that ignores Range is cut at the cap, not drained. */
    private fun fetchLoopback(
        url: String,
        maxBytes: Int,
        range: String?,
        deadlineMs: Long
    ): LoopbackFetch? {
        val remaining = deadlineMs - System.currentTimeMillis()
        if (remaining <= 0L) return null
        var conn: java.net.HttpURLConnection? = null
        return try {
            conn = (java.net.URL(url).openConnection()
                as java.net.HttpURLConnection).apply {
                connectTimeout =
                    minOf(5_000L, remaining).toInt()
                        .coerceAtLeast(1)
                readTimeout =
                    minOf(8_000L, remaining).toInt()
                        .coerceAtLeast(1)
                instanceFollowRedirects = false
                setRequestProperty("Accept-Encoding", "identity")
                range?.let { setRequestProperty("Range", it) }
            }
            val code = conn.responseCode
            if (code != 200 && code != 206) {
                // Status + a small error head ride back
                // so preflight can tell a 429/challenge
                // refusal from a shape failure.
                val err = runCatching {
                    conn.errorStream?.use { stream ->
                        val buf = ByteArray(8192)
                        var filled = 0
                        while (filled < buf.size) {
                            val n = stream.read(
                                buf, filled, buf.size - filled
                            )
                            if (n <= 0) break
                            filled += n
                        }
                        buf.copyOf(filled)
                    }
                }.getOrNull() ?: ByteArray(0)
                return LoopbackFetch(
                    conn.contentType, err, code
                )
            }
            val stream = conn.inputStream
            val buffer = ByteArray(maxBytes)
            var filled = 0
            while (filled < buffer.size) {
                val read = stream.read(
                    buffer, filled, buffer.size - filled
                )
                if (read <= 0) break
                filled += read
            }
            // A playlist larger than the cap is a refusal,
            // not a truncated proof.
            if (filled == buffer.size &&
                maxBytes >= MAX_PLAYLIST_HEAD &&
                stream.read() >= 0
            ) {
                return null
            }
            LoopbackFetch(
                conn.contentType, buffer.copyOf(filled),
                code
            )
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /** An MP4/M4A file head (ftyp box) as an HLS
     *  segment with no EXT-X-MAP init is a shape VLC
     *  rejects after loading — preflight must not
     *  pass it as media (1.22.42). */
    private fun isInvalidHlsSegment(
        fetch: LoopbackFetch,
        playlistText: String
    ): Boolean {
        if (playlistText.contains("#EXT-X-MAP")) {
            return false
        }
        val b = fetch.body
        return b.size > 8 &&
            b[4] == 'f'.code.toByte() &&
            b[5] == 't'.code.toByte() &&
            b[6] == 'y'.code.toByte() &&
            b[7] == 'p'.code.toByte()
    }

    /** Media, not an HTML refusal page wearing a 200. */
    private fun isMediaHead(fetch: LoopbackFetch): Boolean {
        if (fetch.body.isEmpty()) return false
        val type = fetch.contentType?.lowercase() ?: ""
        if (type.startsWith("text/html")) return false
        val text = String(
            fetch.body.copyOf(minOf(fetch.body.size, 512)),
            Charsets.UTF_8
        ).trimStart().lowercase()
        return !text.startsWith("<!doctype html") &&
            !text.startsWith("<html")
    }

    /** First separate-audio rendition playlist URI
     *  (EXT-X-MEDIA TYPE=AUDIO), resolved. Pure. */
    internal fun hlsAudioRenditionUrl(
        playlistText: String,
        playlistUrl: String
    ): String? {
        var first: String? = null
        for (raw in playlistText.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXT-X-MEDIA") &&
                line.contains("TYPE=AUDIO")
            ) {
                val uri = Regex("""URI="([^"]+)""")
                    .find(line)?.groupValues?.get(1)
                    ?: continue
                val resolved = ExternalStreamProxy.resolve(
                    playlistUrl, uri
                ) ?: continue
                // DEFAULT is the chosen rendition:
                // preflight proves THAT road.
                if (line.contains("DEFAULT=YES")) {
                    return resolved
                }
                if (first == null) first = resolved
            }
        }
        return first
    }

    /** First subtitle rendition playlist URI
     *  (EXT-X-MEDIA TYPE=SUBTITLES), resolved. Pure. */
    internal fun hlsSubtitleRenditionUrl(
        playlistText: String,
        playlistUrl: String
    ): String? {
        var first: String? = null
        for (raw in playlistText.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXT-X-MEDIA") &&
                line.contains("TYPE=SUBTITLES")
            ) {
                val uri = Regex("""URI="([^"]+)""")
                    .find(line)?.groupValues?.get(1)
                    ?: continue
                val resolved = ExternalStreamProxy.resolve(
                    playlistUrl, uri
                ) ?: continue
                // DEFAULT is the chosen rendition:
                // preflight proves THAT road.
                if (line.contains("DEFAULT=YES")) {
                    return resolved
                }
                if (first == null) first = resolved
            }
        }
        return first
    }

    /** First AES key URI (EXT-X-KEY), resolved. Pure. */
    internal fun hlsKeyUrl(
        playlistText: String,
        playlistUrl: String
    ): String? {
        for (raw in playlistText.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXT-X-KEY") &&
                !line.contains("METHOD=NONE")
            ) {
                val uri = Regex("""URI="([^"]+)"""")
                    .find(line)?.groupValues?.get(1)
                if (uri != null) {
                    return ExternalStreamProxy.resolve(
                        playlistUrl, uri
                    )
                }
            }
        }
        return null
    }

    /** EXT-X-MAP init-segment URI, resolved. Pure. */
    internal fun hlsMapUrl(
        playlistText: String,
        playlistUrl: String
    ): String? {
        for (raw in playlistText.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXT-X-MAP")) {
                val uri = Regex("""URI="([^"]+)"""")
                    .find(line)?.groupValues?.get(1)
                if (uri != null) {
                    return ExternalStreamProxy.resolve(
                        playlistUrl, uri
                    )
                }
            }
        }
        return null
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
        "com.mxtech.videoplayer.ad" to
            "com.mxtech.videoplayer.ActivityScreen",
        "com.mxtech.videoplayer.pro" to
            "com.mxtech.videoplayer.ActivityScreen",
        "com.mxtech.videoplayer.television" to
            "com.mxtech.videoplayer.television.ActivityScreen",
        "is.xyz.mpv" to "is.xyz.mpv.MPVActivity",
        "com.brouken.player" to
            "com.brouken.player.PlayerActivity",
        // Next Player's playing screen, not its launcher
        // MainActivity (which ignores VIEW data on some
        // builds and bounces straight back).
        "dev.anilbeesetti.nextplayer" to
            "dev.anilbeesetti.nextplayer.feature.player.PlayerActivity"
    )

    /** Stock gallery/video packages that cannot play HLS
     *  and are not offered for HLS/proxied streams. Other
     *  generic apps (JioPhotos — it CAN play videos) stay
     *  under "Other apps", demoted with a plain label. */
    private val STOCK_NON_HLS_PACKAGES = setOf(
        "com.android.gallery3d",
        "com.google.android.gallery3d",
        "com.google.android.videos"
    )

    /** A known activity is used only when it really
     *  exists, is exported and enabled, in an enabled
     *  package; otherwise the handler the rungs found
     *  (package-launch fallback) stands. */
    private fun validatedKnownActivity(
        context: Context,
        packageName: String
    ): String? {
        val activity = KNOWN_PLAYER_ACTIVITIES[packageName]
            ?: return null
        return try {
            val pm = context.packageManager
            val app = pm.getApplicationInfo(packageName, 0)
            if (!app.enabled) return null
            val info = pm.getActivityInfo(
                android.content.ComponentName(
                    packageName, activity
                ),
                0
            )
            if (info.exported && info.enabled) activity else null
        } catch (t: Throwable) {
            null
        }
    }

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
        intent: Intent,
        isHls: Boolean = false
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
        if (isHls) {
            STOCK_NON_HLS_PACKAGES.forEach { byPackage.remove(it) }
        }
        // Known playing activities, gated on exported/
        // enabled validation: replace a handler that is
        // not the playing screen, and synthesize a choice
        // for an installed known player whose filters did
        // not match this MIME shape (explicit component is
        // the documented road for MX result reporting).
        // Validation failure keeps the rung handler — the
        // package-launch fallback.
        for (pkg in KNOWN_PLAYER_PACKAGES) {
            val knownActivity = validatedKnownActivity(context, pkg)
                ?: continue
            val existing = byPackage[pkg]
            if (existing != null &&
                existing.activityName != knownActivity
            ) {
                byPackage[pkg] = existing.copy(
                    activityName = knownActivity,
                    intent = Intent(existing.intent).apply {
                        setClassName(pkg, knownActivity)
                        addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                )
            } else if (existing == null) {
                val label = try {
                    val pm = context.packageManager
                    pm.getApplicationLabel(
                        pm.getApplicationInfo(pkg, 0)
                    )?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                } catch (t: Throwable) {
                    pkg
                }
                val explicit = Intent(intent).apply {
                    setClassName(pkg, knownActivity)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                byPackage[pkg] = PlayerChoice(
                    label, pkg, knownActivity, explicit,
                    known = true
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

    /** One downloaded chosen subtitle: remote URL, granted
     *  content URI, and the file itself (loopback road). */
    private class DownloadedSubtitle(
        val remoteUrl: String,
        val uri: Uri,
        val file: File
    )

    /** Download the chosen subtitle file to cache, STREAMED
     *  with a hard 5 MB bound (never whole-body in memory
     *  first — a hostile/huge body must not OOM a 2 GB
     *  box before the cap is checked). Headers ride OUR
     *  request only. Failure = remote-URL fallback and the
     *  video still launches. */
    private suspend fun downloadSubtitles(
        context: Context,
        subs: List<Pair<String, String>>,
        headers: Map<String, String>,
        linkUrl: String
    ): List<DownloadedSubtitle> = withContext(Dispatchers.IO) {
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
        val originalHost = ExternalStreamProxy.hostOf(linkUrl)
        val credentialHosts = mutableSetOf<String>()
        originalHost?.let { credentialHosts += it }
        // The SOURCE named these subtitle URLs itself, and
        // the internal player fetches them with the link's
        // full headers — subtitle CDNs are routinely a
        // different host than the video and refuse without
        // the Cookie/Referer. Trusting only the video host
        // dropped credential headers cross-host, the
        // download 403'd, and VLC fell back to the bare
        // remote URL it also cannot fetch: no subtitles.
        // Each subtitle's own host is therefore trusted
        // for the link headers, exactly as internal play.
        subs.forEach { (_, subUrl) ->
            ExternalStreamProxy.hostOf(subUrl)?.let {
                credentialHosts += it
            }
        }
        val out = mutableListOf<DownloadedSubtitle>()
        for ((index, pair) in subs.withIndex()) {
            val (lang, subUrl) = pair
            var partFile: File? = null
            try {
                val response = ExternalStreamProxy.executeGuarded(
                    client, subUrl, headers,
                    originalHost, credentialHosts
                ) ?: continue
                response.use { res ->
                    if (!res.isSuccessful) return@use
                    val body = res.body ?: return@use
                    if (body.contentLength() > MAX_SUBTITLE_BYTES) {
                        return@use
                    }
                    val stream = body.byteStream()
                    val headBuffer = ByteArray(4096)
                    var headFilled = 0
                    while (headFilled < headBuffer.size) {
                        val read = stream.read(
                            headBuffer, headFilled,
                            headBuffer.size - headFilled
                        )
                        if (read <= 0) break
                        headFilled += read
                    }
                    if (headFilled == 0) return@use
                    val head = String(
                        headBuffer, 0, headFilled, Charsets.UTF_8
                    )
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
                    val file = File(
                        dir, "sub-$index-$safeLang-$stamp.$ext"
                    )
                    val part = File(dir, file.name + ".part")
                    partFile = part
                    var total = 0L
                    var tooBig = false
                    part.outputStream().use { sink ->
                        sink.write(headBuffer, 0, headFilled)
                        total += headFilled
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_SUBTITLE_BYTES) {
                                tooBig = true
                                break
                            }
                            sink.write(buffer, 0, read)
                        }
                    }
                    if (tooBig || total == 0L) {
                        runCatching { part.delete() }
                        return@use
                    }
                    runCatching { file.delete() }
                    if (!part.renameTo(file)) {
                        runCatching { part.delete() }
                        return@use
                    }
                    partFile = null
                    val uri = FileProvider.getUriForFile(
                        context, AUTHORITY, file
                    )
                    out += DownloadedSubtitle(subUrl, uri, file)
                }
            } catch (e: CancellationException) {
                partFile?.let { runCatching { it.delete() } }
                throw e
            } catch (t: Throwable) {
                partFile?.let { runCatching { it.delete() } }
                // Best effort: remote URL fallback, video
                // launch is never blocked by a subtitle.
            }
        }
        out
    }

    private const val MAX_SUBTITLE_BYTES = 5L * 1024 * 1024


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
        preferredSubLang: String = "",
        targetPackage: String? = null,
        durationMs: Long = 0L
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
            Triple(lang, uri, subFile)
        }.distinctBy { it.second }
        val chosenSub = allSubs.getOrNull(
            preferredSubtitleIndex(
                allSubs.map { it.first }, preferredSubLang
            )
        )
        val subs = listOfNotNull(
            chosenSub?.let { it.first to it.second }
        )
        // VLC + a downloaded subtitle: same loopback rule
        // as the stream road — a content:// string in
        // subtitles_location is invisible in VLC. The one
        // chosen subtitle file is served on loopback
        // (SRT-converted when WebVTT); proxied=true gives
        // it the guard + stop-on-return lifecycle. The
        // probe call passes no target package, so no
        // server starts while the picker is open.
        var subtitleLocation: String? = null
        var subtitleProxied = false
        if (targetPackage == VLC_PACKAGE && chosenSub != null) {
            val chosenFile = chosenSub.third
            if (chosenFile.isFile) {
                subtitleLocation =
                    ExternalStreamProxy.startSubtitleOnly(
                        vlcSubtitleFile(context, chosenFile)
                    )
                subtitleProxied = subtitleLocation != null
            }
        }
        val intent = baseIntent(
            data = videoUri,
            mime = mimeForName(canonicalVideo.name),
            title = title,
            resumeMs = resumeMs,
            subs = subs,
            enableIndex = preferredSubtitleIndex(
                subs.map { it.first }, preferredSubLang
            ),
            headers = emptyList(),
            targetPackage = targetPackage,
            durationMs = durationMs,
            subtitleLocationOverride = subtitleLocation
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
        if (targetPackage != null) {
            (listOf(videoUri) + subs.map { it.second })
                .forEach { uri ->
                    runCatching {
                        context.grantUriPermission(
                            targetPackage, uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                }
        }
        return Launch.Ready(intent, proxied = subtitleProxied)
    }

    /**
     * Parse what the other player sent back. MX Player (with
     * "return_result") returns "position" / "duration" in ms
     * and "end_by" ("playback_completion" or "user");
     * mpv-android returns "position" / "duration"; VLC
     * returns "extra_position" / "extra_duration" (Long ms)
     * when it reports at all. Returns null when
     * the intent carries no usable place — the caller then
     * asks the viewer instead of guessing.
     */
    fun parseReturned(
        data: Intent?,
        playerPackage: String? = null
    ): Returned? {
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
        // Per-player shapes (Patch 2): VLC reports ONLY
        // extra_position/extra_duration and no completion
        // word — completion is judged from the place
        // (>=92%) in returnVerdict. MX Player reports
        // position/duration + end_by. mpv/Just Player use
        // position/duration. Keys are read in the launched
        // player's own order first so a stray extra from
        // another shape never wins over its real report.
        val isVlc = playerPackage == VLC_PACKAGE
        val isMx = playerPackage?.startsWith(
            "com.mxtech.videoplayer"
        ) == true
        val positionKeys = when {
            isVlc -> arrayOf("extra_position")
            isMx -> arrayOf("position")
            else -> arrayOf(
                "extra_position",
                "position", "position_ms", "current_position",
                "playback_position", "resume_position", "pos"
            )
        }
        val durationKeys = when {
            isVlc -> arrayOf("extra_duration")
            isMx -> arrayOf("duration")
            else -> arrayOf(
                "extra_duration",
                "duration", "duration_ms", "total_duration",
                "length"
            )
        }
        val position = number(*positionKeys)
            ?.takeIf { it >= 0L }
        val duration = number(*durationKeys)
            ?.takeIf { it > 0L }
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

    /**
     * What a return from the other player means
     * (1.22.42, KickAss bounce root cause): the old
     * rule needed ZERO new segments or a sub-5 s
     * return, so VLC loading, fetching a few
     * segments, then bouncing at 0:04 read as a
     * watch — silent note, place overwritten by the
     * 4 s report. Now: a quick return with no place,
     * or a place far behind the resume place, is a
     * bounce (plain fallback dialog, place kept)
     * however many segments were fetched. A place
     * at/ahead of resume, or a long watch, is real.
     * Pure, contract-tested.
     */
    enum class ReturnVerdict { FINISHED, PLACE, BOUNCE, ASK }

    internal fun returnVerdict(
        elapsedMs: Long,
        returnedPosMs: Long?,
        resumeMs: Long,
        completed: Boolean,
        durationMs: Long = 0L,
        // Mark-watched pick (Patch F3); default keeps the
        // old fixed bar for pure callers/tests.
        finishedFraction: Double = 0.92
    ): ReturnVerdict {
        // Finished sanity (reviewer P1): a finished /
        // completed report seconds after a mid-episode
        // handoff is a bounce wearing a finish, not a
        // watch — unless the resume place was already
        // near the end. A real seek-to-end-and-finish
        // takes longer than the loading bounce.
        val nearEndAtLaunch = durationMs > 0L &&
            resumeMs.toDouble() >=
            durationMs.toDouble() * 0.85
        val atEnd = completed ||
            (durationMs > 0L &&
                (returnedPosMs ?: 0L) > 0L &&
                (returnedPosMs ?: 0L).toDouble() >=
                durationMs.toDouble() * finishedFraction)
        if (atEnd) {
            return if (nearEndAtLaunch ||
                elapsedMs >= 30_000L
            ) {
                ReturnVerdict.FINISHED
            } else {
                ReturnVerdict.BOUNCE
            }
        }
        return when {
            // Slow bounce (reviewer P1): VLC loading
            // for over a minute, then back at 0:04
            // from the middle, is still a bounce —
            // elapsed alone never acquits a near-start
            // report far behind the resume place.
            returnedPosMs != null &&
                returnedPosMs in 1L..20_000L &&
                resumeMs > returnedPosMs + 30_000L &&
                elapsedMs < 600_000L ->
                ReturnVerdict.BOUNCE
            // Deliberate rewind (reviewer P1): a place
            // well into the episode, behind the resume
            // place, is the viewer's own seek back —
            // honoured as their place, never bounced.
            returnedPosMs != null &&
                returnedPosMs > 0L ->
                ReturnVerdict.PLACE
            elapsedMs < 30_000L -> ReturnVerdict.BOUNCE
            else -> ReturnVerdict.ASK
        }
    }

    /**
     * Must the player picker show? (Patch 2, Ask = ONE
     * ask.) Ask mode's single ask IS the picker — it
     * lists every player plus "Watch in Xanyme" — so the
     * old mode dialog in front of a forced picker is
     * gone. External mode with a remembered player never
     * asks; a first pick (nothing remembered), a scoped
     * bounce failure, or an explicit "choose another"
     * shows the picker once. Pure, contract-tested.
     */
    /** Auto-next after an external finish: the next
     *  episode goes external again only when External
     *  was the standing choice (External mode, or the
     *  viewer hand-picked External in Our-player mode).
     *  Ask mode asks EVERY time — carrying the choice
     *  over silently turned Ask into External from the
     *  second episode on. Pure, contract-tested. */
    internal fun continueExternalOnAutoNext(
        mode: String
    ): Boolean = mode != MODE_ASK

    internal fun mustPickPlayer(
        mode: String,
        forcePicker: Boolean,
        hasRemembered: Boolean,
        rememberedFailed: Boolean
    ): Boolean = forcePicker ||
        mode == MODE_ASK ||
        !hasRemembered || rememberedFailed

    /**
     * The place to park at after a return (Patch 2):
     * a reported place wins only on a PLACE verdict;
     * bounce, no-report (ASK) and finish never overwrite
     * the handed-over place with a 0:04 / missing report.
     * Pure, contract-tested.
     */
    internal fun returnParkMs(
        verdict: ReturnVerdict,
        reportedPosMs: Long?,
        keptPlaceMs: Long,
        durationMs: Long = 0L
    ): Long = when (verdict) {
        ReturnVerdict.PLACE -> {
            val pos = reportedPosMs?.coerceAtLeast(0L)
                ?: keptPlaceMs
            if (durationMs > 1_000L) {
                pos.coerceAtMost(durationMs - 1_000L)
            } else {
                pos
            }
        }
        else -> keptPlaceMs.coerceAtLeast(0L)
    }

    /**
     * Failover is NAMED, never silent (Patch 2): when
     * the Details-selected source/server could not be
     * handed over and another one is, the note says
     * both names before the external player opens.
     * Null when nothing changed. Pure.
     */
    internal fun externalFailoverNote(
        fromSource: String?,
        toSource: String?,
        toServer: String? = null
    ): String? {
        val from = fromSource?.trim().orEmpty()
        val to = toSource?.trim().orEmpty()
        if (to.isEmpty() || from.equals(to, true)) {
            return null
        }
        val server = toServer?.trim().orEmpty()
        return if (from.isEmpty()) {
            if (server.isEmpty()) {
                "Opening $to in the other player"
            } else {
                "Opening $to · $server in the other player"
            }
        } else if (server.isEmpty()) {
            "$from couldn't play — opening $to " +
                "in the other player"
        } else {
            "$from couldn't play — opening $to · $server " +
                "in the other player"
        }
    }

    /** A manual pending-server pick goes straight to
     *  the external player when this episode is already
     *  on the external road (External mode, or External
     *  was used and the viewer came back to change
     *  server); in Our-player mode it plays here and the
     *  External row remains the explicit door. Pure. */
    internal fun pendingPickGoesExternal(
        mode: String,
        externalUsedThisEpisode: Boolean
    ): Boolean = mode == MODE_EXTERNAL ||
        externalUsedThisEpisode

    /** Chosen separate-audio entry for the handoff:
     *  exact index wins, -1 = original/embedded (no
     *  separate rendition), -2 = legacy unknown
     *  (preferred language, else first). Pure. */
    internal fun chosenAudioEntry(
        audioUrls: List<Pair<String, String>>,
        chosenAudioIndex: Int,
        preferredAudioLang: String
    ): Pair<String, String>? = when {
        chosenAudioIndex >= 0 ->
            audioUrls.getOrNull(chosenAudioIndex)
        chosenAudioIndex == -1 -> null
        else -> audioUrls.firstOrNull {
            preferredAudioLang.isNotBlank() &&
                it.first.contains(preferredAudioLang, true)
        } ?: audioUrls.firstOrNull()
    }

    /** A separate audio FILE (mp4/m4a/…) cannot ride
     *  as an HLS rendition segment — VLC's HLS demux
     *  rejects it after loading (preflight's
     *  not-HTML head check passed it). Playlists and
     *  TS/AAC segment shapes can. Pure. */
    internal fun audioFileNeedsSlave(url: String): Boolean {
        val ext = url.substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('.', "").lowercase()
        return ext in setOf(
            "mp4", "m4a", "mkv", "webm", "mp3", "flac",
            "ogg", "wav", "opus"
        )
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

    /**
     * The file VLC's loopback subtitle URL serves: the
     * chosen subtitle converted to UTF-8 SRT when it is
     * WebVTT (or an SRT needing charset repair), the
     * original file otherwise (ASS/SSA are VLC-native;
     * a clean SRT passes through). Conversion failure
     * returns the original — a maybe-subtitle beats none.
     * Written beside the download in cache/external-subs,
     * never over a downloaded episode's own subtitle file.
     */
    internal fun vlcSubtitleFile(
        context: Context,
        file: File
    ): File {
        val ext = file.extension.lowercase()
        if (ext !in setOf("vtt", "srt", "ttml", "dfxp", "sub")) {
            return file
        }
        return try {
            if (file.length() > MAX_SUBTITLE_BYTES) return file
            val text = decodeSubtitleText(file.readBytes())
            val srt = subtitleTextToSrt(text) ?: return file
            if (ext == "srt" && srt == text) return file
            val dir = File(
                context.applicationContext.cacheDir,
                "external-subs"
            ).apply { mkdirs() }
            val out = File(
                dir,
                file.nameWithoutExtension + ".vlc.srt"
            )
            out.writeText(srt, Charsets.UTF_8)
            out
        } catch (t: Throwable) {
            file
        }
    }

    /** Subtitle bytes as text: BOM forms first, strict
     *  UTF-8, then Shift_JIS (Japanese soft subs are the
     *  common non-UTF8 case and VLC's own detection over
     *  http is unreliable), then windows-1252. */
    internal fun decodeSubtitleText(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xFE.toByte()
        ) {
            return String(bytes, Charsets.UTF_16LE)
                .trimStart('\uFEFF')
        }
        if (bytes.size >= 2 &&
            bytes[0] == 0xFE.toByte() &&
            bytes[1] == 0xFF.toByte()
        ) {
            return String(bytes, Charsets.UTF_16BE)
                .trimStart('\uFEFF')
        }
        val strictUtf8 = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(
                    java.nio.charset.CodingErrorAction.REPORT
                )
                .onUnmappableCharacter(
                    java.nio.charset.CodingErrorAction.REPORT
                )
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } catch (t: Throwable) {
            null
        }
        if (strictUtf8 != null) return strictUtf8
        return try {
            String(bytes, charset("Shift_JIS"))
        } catch (t: Throwable) {
            String(bytes, charset("windows-1252"))
        }
    }

    /**
     * WebVTT / SRT cue text as plain SRT, or null when no
     * cue parses (caller serves the original). VTT header,
     * NOTE/STYLE/REGION blocks, cue identifiers and cue
     * settings are dropped; timestamps become
     * HH:MM:SS,mmm; positioning tags are stripped while
     * basic <i>/<b>/<u> survive (SRT renders them).
     * Pure, contract-tested.
     */
    internal fun subtitleTextToSrt(raw: String): String? {
        val text = raw.trimStart('\uFEFF')
            .replace("\r\n", "\n").replace('\r', '\n')
        val cueTime = Regex(
            """(?:(\d{1,2}):)?(\d{2}):(\d{2})[.,](\d{1,3})\s*-->\s*""" +
                """(?:(\d{1,2}):)?(\d{2}):(\d{2})[.,](\d{1,3})"""
        )
        fun stamp(h: String, m: String, sec: String, ms: String) =
            "%02d:%s:%s,%s".format(
                h.toIntOrNull() ?: 0, m, sec,
                ms.padEnd(3, '0')
            )
        val blocks = text.split(Regex("\n\\s*\n"))
        val out = StringBuilder()
        var index = 0
        for (block in blocks) {
            val lines = block.lines()
                .map { it.trimEnd() }
                .filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val first = lines.first().trim()
            if (first.startsWith("WEBVTT", ignoreCase = true) ||
                first.startsWith("NOTE", ignoreCase = true) ||
                first.equals("STYLE", ignoreCase = true) ||
                first.equals("REGION", ignoreCase = true)
            ) {
                continue
            }
            val timeLine = lines.indexOfFirst {
                cueTime.containsMatchIn(it)
            }
            if (timeLine < 0) continue
            val match = cueTime.find(lines[timeLine]) ?: continue
            val g = match.groupValues
            val body = lines.drop(timeLine + 1)
                .joinToString("\n") { line ->
                    line.replace(
                        Regex(
                            """</?(?!i>|b>|u>|/i>|/b>|/u>)[^>]+>"""
                        ), ""
                    ).trim()
                }
                .trim()
            if (body.isBlank()) continue
            index++
            out.append(index).append('\n')
                .append(stamp(g[1], g[2], g[3], g[4]))
                .append(" --> ")
                .append(stamp(g[5], g[6], g[7], g[8]))
                .append('\n')
                .append(body).append("\n\n")
        }
        return if (index > 0) out.toString() else null
    }

    internal fun preferredSubtitleIndex(
        langs: List<String>,
        preferredSubLang: String
    ): Int {
        if (langs.isEmpty()) return -1
        // Remembered Off: no chosen file rides at all.
        if (preferredSubLang.equals("off", true)) return -1
        val wanted = preferredSubLang.ifBlank { "English" }
        // Language codes too: "en" must match "English"
        // (the old contains-only test missed it and the
        // first file — often another language — rode to
        // VLC, so the chosen subtitle never showed).
        val codes = mapOf(
            "english" to setOf("en", "eng"),
            "hindi" to setOf("hi", "hin"),
            "japanese" to setOf("ja", "jpn"),
            "tamil" to setOf("ta", "tam"),
            "telugu" to setOf("te", "tel"),
            "malayalam" to setOf("ml", "mal"),
            "kannada" to setOf("kn", "kan"),
            "bengali" to setOf("bn", "ben")
        )
        val wantedCodes = codes[wanted.lowercase()]
            ?: setOf(wanted.lowercase())
        val match = langs.indexOfFirst { lang ->
            val l = lang.trim().lowercase()
            l.isNotBlank() && (
                l in wantedCodes ||
                    l.contains(wanted, ignoreCase = true) ||
                    wanted.contains(lang, ignoreCase = true)
                )
        }
        // No index-0 wrong-language fallback (1.22.34):
        // when several languages are offered and none is
        // the wanted one, handing VLC the first (wrong)
        // language is worse than none. A single offered
        // file still rides — it is the only choice.
        return when {
            match >= 0 -> match
            langs.size == 1 -> 0
            else -> -1
        }
    }

    internal class HeaderSplit(
        val kept: List<Pair<String, String>>,
        val droppedSensitive: Boolean
    )

    /**
     * Headers that may ride to another app: STRICT
     * allowlist only (User-Agent, Referer, Origin, Accept,
     * Accept-Language). The old denylist let unknown
     * credential-shaped headers through; now anything not
     * named here is dropped from the intent and forces the
     * proxy road in [shouldProxy], so the stream still
     * plays without leaking sign-in material.
     */
    internal fun shareableHeaders(
        headers: Map<String, String>
    ): HeaderSplit {
        var droppedSensitive = false
        val kept = mutableListOf<Pair<String, String>>()
        for ((rawName, rawValue) in headers) {
            val name = rawName.trim()
            val value = rawValue.trim()
            if (name.isEmpty() || value.isEmpty()) continue
            val canonical =
                SHAREABLE_HEADER_NAMES[name.lowercase()]
            if (canonical == null) {
                droppedSensitive = true
                continue
            }
            if (value.any { it == '\r' || it == '\n' }) continue
            if (kept.size >= 5 || value.length > 2048) continue
            if (kept.none { it.first == canonical }) {
                kept += canonical to value
            }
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
        headers: List<Pair<String, String>>,
        targetPackage: String? = null,
        durationMs: Long = 0L,
        subtitleLocationOverride: String? = null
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
                if (targetPackage == VLC_PACKAGE) {
                    // VLC's position extra is a Long; an Int
                    // under the same name is ignored by its
                    // typed getter, losing the resume place.
                    putExtra("position", resumeMs)
                    putExtra("extra_position", resumeMs)
                    if (durationMs > 0L) {
                        putExtra("extra_duration", durationMs)
                        putExtra("duration", durationMs)
                    }
                } else {
                    // MX Player / mpv / Next / Just Player
                    // convention: Int milliseconds.
                    putExtra(
                        "position",
                        resumeMs.coerceAtMost(
                            Int.MAX_VALUE.toLong()
                        ).toInt()
                    )
                }
                putExtra("from_start", false)
            } else {
                putExtra("from_start", true)
                if (targetPackage == VLC_PACKAGE &&
                    durationMs > 0L
                ) {
                    putExtra("extra_duration", durationMs)
                    putExtra("duration", durationMs)
                }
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
                    // VLC's single-subtitle extra: the
                    // loopback http URL whenever VLC is the
                    // target and the chosen subtitle was
                    // downloaded (proxied stream, direct
                    // stream and local roads alike); the
                    // content/remote URI string is only the
                    // download-failed last resort.
                    putExtra(
                        "subtitles_location",
                        subtitleLocationOverride
                            ?: enable.second.toString()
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
