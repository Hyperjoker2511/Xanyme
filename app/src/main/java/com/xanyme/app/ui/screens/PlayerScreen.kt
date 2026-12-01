package com.xanyme.app.ui.screens

import android.net.Uri
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.HistoryEntry
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.PlaybackStore
import com.xanyme.app.data.VideoLink
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.data.fullReason
import com.xanyme.app.data.userReason
import com.xanyme.app.isTv
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.theme.Accent
import eu.kanade.tachiyomi.animesource.model.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** A loader failure that names the stage it died at (plan Step 5:
 *  player errors name the stage and the real reason, never a bare
 *  "can't play"). */
class StageException(val stage: String, val reason: String) : Exception("$stage: $reason")

sealed interface ResolveOutcome {
    data class Success(val videos: List<VideoLink>, val sourceName: String) : ResolveOutcome
    data class Failure(val stage: String, val reason: String) : ResolveOutcome
}

private const val DEFAULT_UA =
    "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

private fun Video.toLink(baseUrl: String?): VideoLink? {
    // ALL headers the source sent ride along to playback, not just
    // UA/Referer — some hosters refuse to stream without the rest.
    val headers = mutableMapOf<String, String>()
    this.headers?.forEach { (name, value) -> headers[name] = value }
    if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
        headers["User-Agent"] = DEFAULT_UA
    }
    // Every URL is normalized by the one shared sanitizer
    // (eu.kanade.tachiyomi.network.normalizeUrlForHttp, 1.1.7):
    // absolute URLs pass through byte-identical, scheme-less
    // shapes are repaired, and a video whose own URL can't be
    // made usable is skipped by the caller (per-item tolerance) —
    // one malformed link never kills the whole list.
    val url = eu.kanade.tachiyomi.network.normalizeUrlForHttp(videoUrl, baseUrl) ?: return null
    return VideoLink(
        url = url,
        quality = videoTitle.ifBlank { resolution?.let { "${it}p" } ?: "Auto" },
        headers = headers,
        subtitleUrls = subtitleTracks.mapNotNull { t ->
            eu.kanade.tachiyomi.network.normalizeUrlForHttp(t.url, baseUrl)?.let { t.lang to it }
        }.toMap(),
        // The source's separate audio files (usually the dub) ride
        // along too — up to 1.1.5 they were dropped here, so a source
        // could offer a dub the viewer could never hear.
        audioUrls = audioTracks.mapNotNull { t ->
            eu.kanade.tachiyomi.network.normalizeUrlForHttp(t.url, baseUrl)?.let { t.lang to it }
        }.toMap(),
        hardSubbed = false
    )
}

/** Map a source's videos to playable links, skipping any single
 *  malformed item instead of failing the whole list (1.1.7). */
private fun List<Video>.toLinks(baseUrl: String?): List<VideoLink> =
    mapNotNull { v -> runCatching { v.toLink(baseUrl) }.getOrNull() }

/**
 * Staged resolver for the AniList road. Tries the preferred source
 * first, then the rest; per source it walks search -> episodes ->
 * videos and keeps each failure as one short line, so when nothing
 * works the error view can name the furthest stage reached and why.
 */
object VideoResolver {

    suspend fun resolveDetailed(
        mediaId: Int,
        episode: Int,
        preferredSourceId: String?
    ): ResolveOutcome = withContext(Dispatchers.IO) {
        val media = AniListApi.mediaById(mediaId)
            ?: return@withContext ResolveOutcome.Failure(
                "Finding the show",
                "Couldn't load this anime's details. Check the connection and try again."
            )
        val title = media.titleText()
        val romaji = media.title?.romaji ?: title
        val all = LoadedExtensions.all()
        if (all.isEmpty()) {
            return@withContext ResolveOutcome.Failure(
                "Finding the show",
                "No source is installed yet. Install one from the Sources tab, then try again."
            )
        }
        val ordered = if (preferredSourceId != null) {
            val preferred = all.filter {
                it.id.toString() == preferredSourceId || it.name.equals(preferredSourceId, ignoreCase = true)
            }
            preferred + all.filter { it !in preferred }
        } else {
            all
        }
        val stageRank = mapOf("Finding the show" to 0, "Loading episodes" to 1, "Loading videos" to 2)
        var furthestStage = "Finding the show"
        val failures = mutableListOf<String>()
        for (source in ordered) {
            var stage = "Finding the show"
            try {
                val shows = ExtensionBridge.search(source, title)
                    .ifEmpty {
                        if (romaji != title) ExtensionBridge.search(source, romaji) else emptyList()
                    }
                val show = shows.firstOrNull {
                    it.title.equals(title, ignoreCase = true) || it.title.equals(romaji, ignoreCase = true)
                } ?: shows.firstOrNull()
                    ?: throw StageException(stage, "No match for this title")
                stage = "Loading episodes"
                val eps = ExtensionBridge.episodes(source, show)
                val ep = eps.firstOrNull { it.episode_number.toInt() == episode }
                    ?: eps.getOrNull(episode - 1)
                    ?: throw StageException(stage, "Episode $episode is not in this source's list")
                stage = "Loading videos"
                val videos = ExtensionBridge.videos(source, ep)
                if (videos.isEmpty()) throw StageException(stage, "No playable videos came back")
                // Bridge returns best-first already; keep that order.
                // Malformed individual links are skipped, not fatal.
                val links = videos.toLinks((source as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl)
                if (links.isEmpty()) throw StageException(stage, "No usable video links came back")
                return@withContext ResolveOutcome.Success(links, source.name)
            } catch (e: StageException) {
                if ((stageRank[e.stage] ?: 0) > (stageRank[furthestStage] ?: 0)) furthestStage = e.stage
                failures += "${source.name} — ${e.stage}: ${e.reason}"
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if ((stageRank[stage] ?: 0) > (stageRank[furthestStage] ?: 0)) furthestStage = stage
                failures += "${source.name} — $stage: ${t.userReason()}"
            }
        }
        ResolveOutcome.Failure(
            stage = furthestStage,
            reason = failures.joinToString("  •  ").take(300)
        )
    }
}

private fun subtitleMime(url: String): String = when {
    url.contains(".srt", ignoreCase = true) -> MimeTypes.APPLICATION_SUBRIP
    url.contains(".ass", ignoreCase = true) || url.contains(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
    else -> MimeTypes.TEXT_VTT
}

/**
 * Player preferences (1.1.6): subtitle appearance, resize mode,
 * speed and the subtitle choice persist in the default
 * SharedPreferences — the same store the DNS mode lives in — so the
 * viewer's choices survive across episodes and app restarts. The
 * size/position mappings are the contract the render harness checks:
 * the DEFAULT subtitle position ("Raised") must keep captions clear
 * of a TV's overscan crop, which is what left them half buried at
 * the player's old built-in bottom padding.
 */
internal object PlayerPrefs {
    const val KEY_SUB_SIZE = "player_sub_size" // 0 Small, 1 Medium, 2 Large
    const val KEY_SUB_POSITION = "player_sub_position" // 0 Low, 1 Raised, 2 High
    const val KEY_RESIZE = "player_resize" // 0 Fit, 1 Zoom, 2 Stretch
    const val KEY_SPEED = "player_speed" // float
    const val KEY_SUB_PREF = "player_sub_pref" // "auto" | "off" | "track:<key>"

    /** Caption text height as a fraction of the video view height
     *  (SubtitleView's own default is 0.0533 — our Medium). */
    fun subtitleTextSizeFraction(size: Int): Float = when (size) {
        0 -> 0.042f
        2 -> 0.068f
        else -> 0.0533f
    }

    /** Caption block's distance from the bottom edge, as a fraction
     *  of the view height. SubtitleView's built-in default is 0.08,
     *  which a TV's overscan crop eats into — captions rendered
     *  half buried (owner, 1.1.5 box proof). Raised (0.13) is the
     *  default here: clear of overscan, not floating mid-screen. */
    fun subtitleBottomPaddingFraction(position: Int): Float = when (position) {
        0 -> 0.06f
        2 -> 0.22f
        else -> 0.13f
    }

    fun resizeMode(mode: Int): Int = when (mode) {
        1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
}

/** A display name for a language value, which sources send as a
 *  code ("en"), a name ("English") or a tag ("en-US"). */
internal fun displayLanguageName(lang: String): String {
    val trimmed = lang.trim()
    if (trimmed.isEmpty() || trimmed.equals("und", ignoreCase = true)) return "Unknown"
    val name = runCatching {
        java.util.Locale.forLanguageTag(trimmed).getDisplayLanguage(java.util.Locale.ENGLISH)
    }.getOrNull()
    return if (!name.isNullOrBlank() && !name.equals(trimmed, ignoreCase = true)) name else trimmed
}

private fun trackKey(format: Format): String =
    (format.language ?: format.label ?: "track") + "|" + (format.id ?: "")

private fun audioTrackLabel(format: Format): String {
    val base = format.label?.takeIf { it.isNotBlank() }
        ?: format.language?.let { displayLanguageName(it) }
        ?: "Audio"
    val details = mutableListOf<String>()
    when (format.channelCount) {
        6 -> details += "5.1"
        8 -> details += "7.1"
        2 -> details += "Stereo"
        1 -> details += "Mono"
    }
    format.sampleMimeType?.substringAfter('/')?.uppercase()?.let { details += it }
    return if (details.isEmpty()) base else "$base • ${details.joinToString(" • ")}"
}

/**
 * The full technical label of one audio format (1.1.8): codec
 * (mime + codec string), channel layout, sample rate and bitrate
 * — everything the stream itself declares. Shown in the settings
 * sheet as the "Playing now" line so a sound failure can be
 * reported with the file's real audio format attached.
 */
private fun audioFormatDetail(format: Format): String {
    val parts = mutableListOf<String>()
    val codec = format.codecs?.takeIf { it.isNotBlank() }
        ?: format.sampleMimeType?.substringAfter('/')?.uppercase()
    codec?.let { parts += it }
    format.sampleMimeType?.let { parts += it }
    when (format.channelCount) {
        6 -> parts += "5.1"
        8 -> parts += "7.1"
        2 -> parts += "Stereo"
        1 -> parts += "Mono"
        else -> if (format.channelCount > 0) parts += "${format.channelCount} ch"
    }
    if (format.sampleRate > 0) parts += "${format.sampleRate / 1000.0} kHz"
    if (format.averageBitrate > 0) parts += "${format.averageBitrate / 1000} kbps"
    format.language?.takeIf { it.isNotBlank() }?.let { parts += displayLanguageName(it) }
    return parts.joinToString(" • ").ifBlank { "Unknown format" }
}

private fun subtitleTrackLabel(format: Format): String {
    val base = format.label?.takeIf { it.isNotBlank() }
        ?: format.language?.let { displayLanguageName(it) }
        ?: "Subtitles"
    val details = mutableListOf<String>()
    if (format.selectionFlags and C.SELECTION_FLAG_FORCED != 0) details += "Forced"
    if (format.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0) details += "SDH"
    return if (details.isEmpty()) base else "$base • ${details.joinToString(" • ")}"
}

/**
 * One selectable row in the player's track sheet. [group] +
 * [trackIndex] address a real track inside the playing stream;
 * [externalAudioIndex] >= 0 addresses one of the source's separate
 * audio files instead, and -1 is the synthetic "the video's own
 * audio" entry shown when separate files exist. Nothing is listed
 * that the stream or the source does not actually carry.
 */
private data class TrackOption(
    val label: String,
    val selected: Boolean,
    val group: Tracks.Group? = null,
    val trackIndex: Int = -1,
    val format: Format? = null,
    val externalAudioIndex: Int = -2
)

/** AniList road: resolve by AniList id + episode number. */
@Composable
fun PlayerScreen(
    mediaId: Int,
    episode: Int,
    sourceId: String?,
    db: AppDatabase,
    onBack: () -> Unit,
    onPlayEpisode: (Int) -> Unit,
    onOpenSources: () -> Unit = {}
) {
    var title by remember { mutableStateOf("") }
    var coverUrl by remember { mutableStateOf<String?>(null) }
    var totalEpisodes by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(mediaId) {
        val m = AniListApi.mediaById(mediaId)
        if (m != null) {
            title = m.titleText()
            coverUrl = m.coverUrl()
            totalEpisodes = m.episodes
        }
    }
    PlayerCore(
        episodeLabel = "Episode $episode",
        title = title,
        loader = {
            // An explicit route argument wins; otherwise honour the
            // source the user picked on the Details page (saved pick),
            // so Home / Continue Watching play through their choice too.
            // A saved pick of "auto" is the Auto choice: no preferred
            // source — the resolver's own order IS Auto (first source
            // that returns videos, then the next).
            val preferred = sourceId
                ?: runCatching { db.source().pick(mediaId)?.sourceId }.getOrNull()
                    ?.takeUnless { it == "auto" }
            when (val out = VideoResolver.resolveDetailed(mediaId, episode, preferred)) {
                is ResolveOutcome.Success -> out.videos
                is ResolveOutcome.Failure -> throw StageException(out.stage, out.reason)
            }
        },
        mediaId = mediaId,
        episodeNumber = episode,
        coverUrl = coverUrl,
        totalEpisodes = totalEpisodes,
        db = db,
        onBack = onBack,
        onNext = if (episode < (totalEpisodes ?: Int.MAX_VALUE)) {
            { onPlayEpisode(episode + 1) }
        } else {
            null
        },
        onPrev = if (episode > 1) {
            { onPlayEpisode(episode - 1) }
        } else {
            null
        },
        onOpenSources = onOpenSources
    )
}

/** Session road (plan Step 1): play straight from the source the
 *  viewer picked on Details — no re-search. */
@Composable
fun SessionPlayerScreen(
    token: String,
    episodeNumber: Int,
    db: AppDatabase,
    onBack: () -> Unit,
    onPlayEpisode: (String, Int) -> Unit,
    onOpenSources: () -> Unit = {}
) {
    val req = remember(token) { PlaybackStore.get(token) }
    if (req == null) {
        PlayerErrorView(
            stage = "Opening the player",
            reason = "This play session expired. Go back and pick the episode again.",
            onRetry = null,
            onBack = onBack,
            onOpenSources = onOpenSources
        )
        return
    }
    val epIndex = req.episodes.indexOfFirst { it.episode_number.toInt() == episodeNumber }
    if (epIndex < 0) {
        PlayerErrorView(
            stage = "Loading episodes",
            reason = "Episode $episodeNumber isn't in ${req.source.name}'s list for this anime.",
            onRetry = null,
            onBack = onBack,
            onOpenSources = onOpenSources
        )
        return
    }
    val ep = req.episodes[epIndex]
    val nextEp = req.episodes.getOrNull(epIndex + 1)?.episode_number?.toInt()
    val prevEp = req.episodes.getOrNull(epIndex - 1)?.episode_number?.toInt()
    PlayerCore(
        episodeLabel = "Episode $episodeNumber",
        title = req.title,
        loader = {
            val stage = "Loading videos from ${req.source.name}"
            val videos = try {
                ExtensionBridge.videos(req.source, ep)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // Full cause chain, untruncated (1.1.7): the short
                // form cut the 123Anime scheme exception off at
                // 140 characters on the owner's TV.
                throw StageException(stage, t.fullReason())
            }
            if (videos.isEmpty()) throw StageException(stage, "No playable videos came back")
            val links = videos.toLinks((req.source as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl)
            if (links.isEmpty()) throw StageException(stage, "No usable video links came back")
            links
        },
        mediaId = req.mediaId,
        episodeNumber = episodeNumber,
        coverUrl = req.coverUrl,
        totalEpisodes = req.episodes.maxOfOrNull { it.episode_number.toInt() },
        db = db,
        onBack = onBack,
        onNext = nextEp?.let { n -> { onPlayEpisode(token, n) } },
        onPrev = prevEp?.let { p -> { onPlayEpisode(token, p) } },
        onOpenSources = onOpenSources
    )
}

@Composable
private fun PlayerErrorView(
    stage: String,
    reason: String,
    onRetry: (() -> Unit)?,
    onBack: () -> Unit,
    onOpenSources: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val isTvLocal = remember { context.isTv() }
    // A failure that names sources (none installed, none working,
    // the source is down) gets a direct route to the Sources screen
    // with its guidance — never a dead end on a bare error.
    val sourceRelated = reason.contains("source", ignoreCase = true) ||
        stage.contains("source", ignoreCase = true)
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Column(
            modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Couldn't play this episode.",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
            )
            Text(stage, color = com.xanyme.app.ui.theme.Accent, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
            // Selectable + scrollable (1.1.7): the reason can be a
            // full exception cause chain, and it must be readable
            // word-for-word on the TV.
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(
                    reason,
                    color = Color(0xFFCCCCCC),
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState())
                )
            }
            Row(modifier = Modifier.padding(top = 24.dp)) {
                TextButton(onClick = onBack) { Text("Back", color = com.xanyme.app.ui.theme.Accent) }
                if (onRetry != null) {
                    Spacer(modifier = Modifier.padding(8.dp))
                    Button(onClick = onRetry) { Text("Retry") }
                }
                if (onOpenSources != null && sourceRelated) {
                    Spacer(modifier = Modifier.padding(8.dp))
                    Button(
                        onClick = onOpenSources,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Accent,
                            contentColor = com.xanyme.app.ui.theme.AccentDarkText
                        ),
                        modifier = Modifier
                            .tvInitialFocusIf(isTvLocal)
                            .tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    ) { Text("Go to Sources", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                }
            }
        }
    }
}

/**
 * The one shared player core. [loader] resolves the playable videos
 * (best-first) or throws a [StageException]. Handles resume,
 * progress/history/library persistence, watched-state, next/prev,
 * quality + speed selection, and honest staged errors with a Retry
 * that really re-runs the loader.
 */
@Composable
private fun PlayerCore(
    episodeLabel: String,
    title: String,
    loader: suspend () -> List<VideoLink>,
    mediaId: Int?,
    episodeNumber: Int,
    coverUrl: String?,
    totalEpisodes: Int?,
    db: AppDatabase,
    onBack: () -> Unit,
    onNext: (() -> Unit)?,
    onPrev: (() -> Unit)?,
    onOpenSources: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val prefs = remember {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context)
    }
    var videos by remember { mutableStateOf<List<VideoLink>>(emptyList()) }
    var currentIndex by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<StageException?>(null) }
    var streamError by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    var speed by remember { mutableStateOf(prefs.getFloat(PlayerPrefs.KEY_SPEED, 1f)) }
    var settingsOpen by remember { mutableStateOf(false) }
    // Player settings + tracks (1.1.6): the stream's real track
    // list, refreshed on every onTracksChanged; the separate-file
    // audio pick (-1 = the video's own audio, >= 0 = an index into
    // the current link's audioUrls); and the persisted appearance /
    // resize / subtitle choices from PlayerPrefs.
    var tracks by remember { mutableStateOf<Tracks?>(null) }
    var audioPick by remember { mutableStateOf(-1) }
    var subSize by remember { mutableStateOf(prefs.getInt(PlayerPrefs.KEY_SUB_SIZE, 1)) }
    var subPos by remember { mutableStateOf(prefs.getInt(PlayerPrefs.KEY_SUB_POSITION, 1)) }
    var resizePref by remember { mutableStateOf(prefs.getInt(PlayerPrefs.KEY_RESIZE, 0)) }
    var subPref by remember {
        mutableStateOf(prefs.getString(PlayerPrefs.KEY_SUB_PREF, "auto") ?: "auto")
    }
    var appliedSubPrefKey by remember { mutableStateOf<String?>(null) }
    var appliedAudioKey by remember { mutableStateOf<String?>(null) }
    // Stream failover (1.1.7): when a merged separate-audio playback
    // dies, it gets ONE automatic retry as the plain video before
    // anything is shown as an error; when a video link itself dies,
    // the player walks to the next link the source returned. A
    // transient note over the picture says what it did.
    var mergeFallbackUsed by remember { mutableStateOf(false) }
    var playerNote by remember { mutableStateOf<String?>(null) }
    var pendingSeekMs by remember { mutableLongStateOf(0L) }
    var historyLogged by remember { mutableStateOf(false) }
    var watchedMarked by remember { mutableStateOf(false) }
    // Resume choice (1.1.1): when this episode has a real saved
    // position, playback waits behind two big choices — Resume from
    // mm:ss / Start over — instead of silently seeking. [startAtMs]
    // stays null until the viewer has decided (or there is nothing
    // worth asking about).
    var resumePrompt by remember { mutableStateOf<WatchProgress?>(null) }
    var startAtMs by remember { mutableStateOf<Long?>(null) }
    val isTv = remember { context.isTv() }
    val sidePad = if (isTv) 48.dp else 16.dp

    // The player. 1.1.6 ran the renderers factory in
    // EXTENSION_RENDERER_MODE_ON so the bundled FFmpeg audio
    // decoder joined the audio renderer chain — but ON only uses
    // the extension renderer when NO platform renderer claims the
    // codec. The owner's 1.1.7 box proof still had no sound on the
    // sources that play: on a cheap STB the platform decoder can
    // CLAIM AC-3 / E-AC-3 / DTS (it lists the codec) while its
    // actual output path is passthrough-only or unlicensed, which
    // yields exactly "video plays, silence" with the FFmpeg
    // renderer never engaged. 1.1.8 therefore runs
    // EXTENSION_RENDERER_MODE_PREFER: the FFmpeg software audio
    // renderer is tried FIRST for every audio track and the
    // platform decoder is only the fallback (decoder fallback
    // stays on, so a software failure still hands over instead of
    // erroring). Software audio decode is cheap — well within the
    // box's budget. The bundled decoder package carries no video
    // renderer, so video still uses the platform path. Volume is
    // pinned to full at build — nothing in the app ever lowers it,
    // and the player must not inherit a stale level. The audio
    // attributes give playback proper media focus (pre-1.1.6 there
    // was no focus handling at all).
    val exoPlayer = remember {
        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderersFactory).build().apply {
            volume = 1f
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true
            )
            setHandleAudioBecomingNoisy(true)
        }
    }

    fun prepare(link: VideoLink, startAtMs: Long, play: Boolean) {
        // Streams ride the shared OkHttp client (1.1.4) — the same
        // client the sources resolve with, including its
        // DNS-over-HTTPS resolver — instead of a separate HTTP stack
        // on the system resolver, which is exactly the resolver that
        // sinkholes source domains on the owner's network. The
        // link's own headers (UA included) ride as default request
        // properties; OkHttp follows redirects itself.
        val httpFactory = OkHttpDataSource.Factory(
            eu.kanade.tachiyomi.network.NetworkHelper.get().client
        ).setDefaultRequestProperties(link.headers)
        val sourceFactory = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(DefaultDataSource.Factory(context, httpFactory))
        // Only the FIRST soft sub is flagged default: flagging them
        // all (the pre-1.1.6 behaviour) left which one plays to the
        // track selector's tie-breaking. "Auto" now means the
        // source's first soft sub; the sheet offers the rest.
        val subtitles = link.subtitleUrls.entries.mapIndexed { idx, (lang, url) ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                .setMimeType(subtitleMime(url))
                .setLanguage(lang)
                .setSelectionFlags(if (idx == 0) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        val item = MediaItem.Builder()
            .setUri(link.url)
            .setSubtitleConfigurations(subtitles)
            .build()
        val mainSource = sourceFactory.createMediaSource(item)
        // Separate-file audio (the source's dub): merged with the
        // video as a parallel source — the way the extension model
        // intends audioTracks to be heard. audioPick < 0 plays the
        // video's own audio untouched.
        val audioEntry = if (audioPick >= 0) {
            link.audioUrls.entries.toList().getOrNull(audioPick)
        } else {
            null
        }
        val playSource = if (audioEntry != null) {
            val audioItem = MediaItem.Builder().setUri(audioEntry.value).build()
            MergingMediaSource(mainSource, sourceFactory.createMediaSource(audioItem))
        } else {
            mainSource
        }
        tracks = null
        appliedSubPrefKey = null
        appliedAudioKey = null
        exoPlayer.setMediaSource(playSource)
        exoPlayer.setPlaybackSpeed(speed)
        exoPlayer.prepare()
        if (startAtMs > 0) exoPlayer.seekTo(startAtMs)
        exoPlayer.playWhenReady = play
        streamError = null
    }

    /**
     * Apply the persisted subtitle choice: Off disables text
     * tracks, Auto clears any override (the player's default — the
     * first soft sub — wins), and a stored track key pins exactly
     * that track when the current stream carries it. If the pinned
     * track is absent from this stream, parameters stay untouched
     * and the sheet shows the stream's real selection instead.
     */
    fun applySubtitlePref(current: Tracks?) {
        val t = current ?: return
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        when {
            subPref == "off" -> builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            subPref == "auto" -> builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            subPref.startsWith("track:") -> {
                val key = subPref.removePrefix("track:")
                var found: TrackSelectionOverride? = null
                for (group in t.groups) {
                    if (group.type != C.TRACK_TYPE_TEXT) continue
                    for (i in 0 until group.length) {
                        if (trackKey(group.getTrackFormat(i)) == key) {
                            found = TrackSelectionOverride(group.mediaTrackGroup, listOf(i))
                        }
                    }
                }
                val override = found ?: return
                builder
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(override)
            }
            else -> return
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    suspend fun markWatched() {
        val mid = mediaId ?: return
        if (watchedMarked) return
        watchedMarked = true
        val now = System.currentTimeMillis()
        val status = if (totalEpisodes != null && episodeNumber >= totalEpisodes) "COMPLETED" else "WATCHING"
        val existing = db.library().get(mid)
        if (existing != null) {
            db.library().upsert(
                existing.copy(
                    watchedEpisode = maxOf(existing.watchedEpisode, episodeNumber),
                    status = status,
                    lastWatched = now
                )
            )
        } else {
            db.library().upsert(
                LibraryEntry(
                    mediaId = mid,
                    title = title,
                    coverUrl = coverUrl,
                    status = status,
                    watchedEpisode = episodeNumber,
                    totalEpisodes = totalEpisodes,
                    lastWatched = now
                )
            )
        }
    }

    suspend fun persist(pos: Long, dur: Long) {
        val mid = mediaId ?: return
        if (pos <= 0) return
        db.progress().upsert(
            WatchProgress(
                key = "$mid:$episodeNumber",
                mediaId = mid,
                episode = episodeNumber,
                positionMs = pos,
                durationMs = dur
            )
        )
        if (!historyLogged) {
            historyLogged = true
            db.history().insert(
                HistoryEntry(mediaId = mid, title = title, coverUrl = coverUrl, episode = episodeNumber)
            )
            if (db.library().get(mid) == null) {
                db.library().upsert(
                    LibraryEntry(
                        mediaId = mid,
                        title = title,
                        coverUrl = coverUrl,
                        status = "WATCHING",
                        watchedEpisode = 0,
                        totalEpisodes = totalEpisodes,
                        lastWatched = System.currentTimeMillis()
                    )
                )
            }
        }
        if (dur > 0 && pos.toDouble() / dur.toDouble() >= 0.9) markWatched()
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
                    scope.launch { persist(pos, dur) }
                }
            }

            override fun onTracksChanged(newTracks: Tracks) {
                tracks = newTracks
                // The persisted subtitle choice applies once per
                // prepared item (prepare() resets the key).
                val link = videos.getOrNull(currentIndex)
                val itemKey = link?.let { "${it.url}#$currentIndex" }
                if (itemKey != null && appliedSubPrefKey != itemKey) {
                    appliedSubPrefKey = itemKey
                    applySubtitlePref(newTracks)
                }
                // Explicit audio selection (1.1.8): if the track
                // selector left NOTHING selected in the audio
                // groups — a heuristic miss some muxes trigger —
                // pin the first track of the first audio group
                // ourselves instead of playing in silence. Runs
                // once per prepared item; a viewer's own pick in
                // the settings sheet (an override) is respected
                // because a selected track then exists.
                if (itemKey != null && appliedAudioKey != itemKey) {
                    appliedAudioKey = itemKey
                    val audioGroups = newTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                    val anySelected = audioGroups.any { g ->
                        (0 until g.length).any { g.isTrackSelected(it) }
                    }
                    val firstGroup = audioGroups.firstOrNull { it.length > 0 }
                    if (!anySelected && firstGroup != null) {
                        exoPlayer.trackSelectionParameters =
                            exoPlayer.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                .setOverrideForType(
                                    TrackSelectionOverride(firstGroup.mediaTrackGroup, listOf(0))
                                )
                                .build()
                    }
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY && pendingSeekMs > 5_000) {
                    val dur = exoPlayer.duration
                    if (dur == C.TIME_UNSET || pendingSeekMs < dur - 30_000) {
                        exoPlayer.seekTo(pendingSeekMs)
                    }
                    pendingSeekMs = 0L
                }
                if (state == Player.STATE_ENDED) {
                    scope.launch {
                        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: pos
                        persist(pos, dur)
                        markWatched()
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // The full cause chain is logged AND shown (1.1.7):
                // 1.1.6's friendly one-liner hid the real exception
                // text, and the owner could only report "https and
                // http something" from his TV.
                val chain = "${error.errorCodeName}\n${error.fullReason()}"
                android.util.Log.e("XanymePlayer", "Playback error: $chain")
                when {
                    // A merged separate-audio item that dies retries
                    // ONCE as the plain video — a bad dub file (dead
                    // host, unusable URL) must never kill the whole
                    // episode (the 1.1.6 breakage).
                    audioPick >= 0 && !mergeFallbackUsed -> {
                        mergeFallbackUsed = true
                        audioPick = -1
                        playerNote = "That audio track wouldn't play — switched to the video's own audio."
                        val link = videos.getOrNull(currentIndex)
                        if (link != null) {
                            prepare(link, exoPlayer.currentPosition.coerceAtLeast(0L), true)
                        } else {
                            streamError = chain
                        }
                    }
                    // This link is dead; the source returned more —
                    // walk to the next one before giving up.
                    currentIndex < videos.lastIndex -> {
                        currentIndex += 1
                        mergeFallbackUsed = false
                        audioPick = -1
                        playerNote = "That link wouldn't play — trying link ${currentIndex + 1} of ${videos.size}."
                        prepare(videos[currentIndex], positionMs, true)
                    }
                    else -> streamError = chain
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            // Last-chance progress save before the player goes away.
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
            if (mediaId != null && pos > 0) {
                try {
                    runBlocking { persist(pos, dur) }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e("XanymePlayer", "Final progress save failed: ${t.userReason()}")
                }
            }
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Stage 1: read the saved position. A position worth asking
    // about (past the opening, not at the credits) raises the resume
    // choice and holds playback; anything else starts directly.
    LaunchedEffect(retryTick) {
        if (startAtMs != null || resumePrompt != null) return@LaunchedEffect
        val saved = try {
            mediaId?.let { db.progress().get("$it:$episodeNumber") }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        }
        val worthAsking = saved != null && saved.positionMs > 10_000 &&
            (saved.durationMs <= 0 || saved.positionMs < saved.durationMs - 30_000)
        if (worthAsking) {
            resumePrompt = saved
            loading = false
        } else {
            startAtMs = saved?.positionMs ?: 0L
        }
    }

    // Stage 2: resolve videos once the start point is decided
    // (Retry bumps retryTick, which re-runs this).
    LaunchedEffect(retryTick, startAtMs) {
        val start = startAtMs ?: return@LaunchedEffect
        loading = true
        loadError = null
        streamError = null
        try {
            pendingSeekMs = start
            val vids = loader()
            if (vids.isEmpty()) throw StageException("Loading videos", "No playable videos came back")
            videos = vids
            currentIndex = 0
            mergeFallbackUsed = false
            // Playback starts on the video's OWN audio — the path
            // that played on the box in 1.1.5. 1.1.6 defaulted to
            // merging the first separate audio file (usually the
            // dub), and when that file's URL was unusable the whole
            // item died before a frame played. The dub is one tap
            // away in the settings sheet, and picking it there arms
            // the automatic fall-back to the plain video if the
            // merged item fails.
            audioPick = -1
            prepare(vids[0], 0L, true)
        } catch (e: StageException) {
            loadError = e
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            loadError = StageException("Loading videos", t.fullReason())
        }
        loading = false
    }

    // Controls auto-hide while playing (DESIGN-V1 Player: 5s);
    // they stay while paused, buffering or choosing in a menu.
    LaunchedEffect(controlsVisible, isPlaying, settingsOpen) {
        if (controlsVisible && isPlaying && !settingsOpen) {
            delay(5000)
            controlsVisible = false
        }
    }

    // The failover note (1.1.7) fades on its own.
    LaunchedEffect(playerNote) {
        if (playerNote != null) {
            delay(6000)
            playerNote = null
        }
    }

    // Position ticker + periodic progress save while playing.
    LaunchedEffect(Unit) {
        var ticks = 0
        while (true) {
            delay(500)
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
            ticks++
            if (ticks % 10 == 0 && exoPlayer.isPlaying) {
                persist(positionMs, durationMs)
            }
        }
    }

    fun fmt(ms: Long): String {
        if (ms <= 0) return "0:00"
        val s = (ms / 1000).toInt()
        val m = s / 60
        val sec = s % 60
        return "%d:%02d".format(m, sec)
    }

    // Track sheet data (1.1.6) — derived from the stream's REAL
    // track list plus the current link's separate audio files.
    // Nothing is offered that is not actually there.
    val currentLink = videos.getOrNull(currentIndex)
    val subtitleOptions = tracks?.groups
        ?.filter { it.type == C.TRACK_TYPE_TEXT }
        ?.flatMap { g ->
            (0 until g.length)
                .filter { g.isTrackSupported(it) }
                .map { i ->
                    val format = g.getTrackFormat(i)
                    TrackOption(subtitleTrackLabel(format), g.isTrackSelected(i), g, i, format)
                }
        } ?: emptyList()
    // While a separate audio file is merged in, IT is the audio —
    // listing the embedded tracks would just describe that same
    // file back, so the embedded list only shows for native audio.
    val embeddedAudioOptions = if (audioPick >= 0) {
        emptyList()
    } else {
        tracks?.groups
            ?.filter { it.type == C.TRACK_TYPE_AUDIO }
            ?.flatMap { g ->
                (0 until g.length)
                    .filter { g.isTrackSupported(it) }
                    .map { i ->
                        val format = g.getTrackFormat(i)
                        TrackOption(audioTrackLabel(format), g.isTrackSelected(i), g, i, format)
                    }
            } ?: emptyList()
    }
    val externalAudioOptions = currentLink?.audioUrls?.entries?.mapIndexed { idx, entry ->
        TrackOption(
            label = "Dub • ${displayLanguageName(entry.key)}",
            selected = audioPick == idx,
            externalAudioIndex = idx
        )
    } ?: emptyList()
    val audioOptions = buildList {
        if (currentLink?.audioUrls?.isNotEmpty() == true) {
            add(
                TrackOption(
                    label = "Original audio (in the video)",
                    selected = audioPick == -1,
                    externalAudioIndex = -1
                )
            )
            addAll(externalAudioOptions)
        }
        addAll(embeddedAudioOptions)
    }

    fun selectAudio(option: TrackOption) {
        when {
            option.externalAudioIndex >= 0 -> {
                audioPick = option.externalAudioIndex
                // A fresh deliberate pick gets its own fall-back
                // chance if the merged item fails.
                mergeFallbackUsed = false
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
                currentLink?.let { prepare(it, positionMs, isPlaying) }
            }
            option.externalAudioIndex == -1 -> {
                if (audioPick != -1) {
                    audioPick = -1
                    currentLink?.let { prepare(it, positionMs, isPlaying) }
                }
            }
            else -> {
                val group = option.group ?: return
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setOverrideForType(
                        TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
                    )
                    .build()
            }
        }
    }

    fun selectSubtitleMode(mode: String) {
        subPref = mode
        prefs.edit().putString(PlayerPrefs.KEY_SUB_PREF, mode).apply()
        // The once-per-item guard must not swallow the viewer's own
        // tap: mark this item applied, then apply right now.
        appliedSubPrefKey = currentLink?.let { "${it.url}#$currentIndex" }
        applySubtitlePref(tracks)
    }

    fun selectSubtitle(option: TrackOption) {
        val format = option.format ?: return
        selectSubtitleMode("track:" + trackKey(format))
    }

    if (loadError != null) {
        PlayerErrorView(
            stage = loadError!!.stage,
            reason = loadError!!.reason,
            onRetry = { retryTick++ },
            onBack = onBack,
            onOpenSources = onOpenSources
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { controlsVisible = !controlsVisible }
    ) {
        if (loading) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = com.xanyme.app.ui.theme.Accent)
                Text("Loading…", color = Color.White, modifier = Modifier.padding(top = 16.dp))
                Text(
                    if (title.isNotBlank()) "$title — $episodeLabel" else episodeLabel,
                    color = Color(0xFFCCCCCC),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        } else if (streamError != null) {
            Column(
                modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Couldn't play this episode.",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                )
                Text("Playing the stream", color = com.xanyme.app.ui.theme.Accent, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
                // The FULL exception cause chain (1.1.7), selectable
                // and scrollable: whatever the player died of is
                // readable word-for-word on the TV and copyable, so
                // a failure is exactly reportable — 1.1.6 showed a
                // friendly summary here and the real cause (an
                // http/https exception) never reached the screen.
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(
                        streamError!!,
                        color = Color(0xFFCCCCCC),
                        fontSize = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
                Row(modifier = Modifier.padding(top = 24.dp)) {
                    TextButton(onClick = onBack) { Text("Back", color = com.xanyme.app.ui.theme.Accent) }
                    Spacer(modifier = Modifier.padding(8.dp))
                    Button(onClick = {
                        val link = videos.getOrNull(currentIndex)
                        if (link != null) {
                            prepare(link, positionMs, true)
                        } else {
                            retryTick++
                        }
                    }) { Text("Retry") }
                }
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        resizeMode = PlayerPrefs.resizeMode(resizePref)
                    }
                },
                update = { view ->
                    // The viewer's resize + caption choices apply
                    // live. The caption position/size are the fix
                    // for the half-buried subtitles: SubtitleView's
                    // built-in bottom padding (0.08 of height) sits
                    // inside a TV's overscan crop, so the persisted
                    // Raised position (0.13) is applied instead,
                    // at the persisted text size.
                    view.resizeMode = PlayerPrefs.resizeMode(resizePref)
                    view.subtitleView?.apply {
                        setBottomPaddingFraction(PlayerPrefs.subtitleBottomPaddingFraction(subPos))
                        setFractionalTextSize(PlayerPrefs.subtitleTextSizeFraction(subSize))
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            if (buffering) {
                CircularProgressIndicator(
                    color = com.xanyme.app.ui.theme.Accent,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        // Resume choice — shown before playback starts when this
        // episode has a saved position. Two big focusable choices;
        // Resume takes first focus on TV.
        resumePrompt?.let { saved ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(32.dp)
                ) {
                    Text(
                        if (title.isNotBlank()) "$title — $episodeLabel" else episodeLabel,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                    )
                    Text(
                        "You left this episode at ${fmt(saved.positionMs)}.",
                        color = Color(0xFFCCCCCC),
                        fontSize = 16.sp,
                        modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
                    )
                    Button(
                        onClick = {
                            startAtMs = saved.positionMs
                            resumePrompt = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = com.xanyme.app.ui.theme.AccentDarkText),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                        modifier = Modifier
                            .height(56.dp)
                            .then(if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(28.dp), focusedScale = 1.05f)
                    ) {
                        Text("Resume from ${fmt(saved.positionMs)}", fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            startAtMs = 0L
                            resumePrompt = null
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                        modifier = Modifier.height(56.dp).tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(28.dp), focusedScale = 1.05f)
                    ) {
                        Text("Start over", fontSize = 18.sp, color = Color.White)
                    }
                    TextButton(onClick = onBack) {
                        Text("Back", color = Accent, fontSize = 16.sp)
                    }
                }
            }
        }

        // Controls overlay — gradient scrims only, never solid bars
        // (DESIGN-V1 Player).
        if (controlsVisible && !loading && streamError == null && resumePrompt == null) {
            // Top bar — on a top gradient scrim.
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = sidePad, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.tvFocus(isTv, androidx.compose.foundation.shape.CircleShape, focusedScale = 1.1f)
                ) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    if (title.isNotBlank()) {
                        Text(title, color = Color.White, fontSize = 15.sp, maxLines = 1)
                    }
                    Text(episodeLabel, color = Color.White, fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                }
                IconButton(
                    onClick = { settingsOpen = true },
                    modifier = Modifier.tvFocus(isTv, androidx.compose.foundation.shape.CircleShape, focusedScale = 1.1f)
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = "Playback settings", tint = Color.White)
                }
            }
            // Bottom bar — seek first, on a bottom gradient scrim.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
                    .padding(horizontal = sidePad, vertical = 12.dp)
            ) {
                Slider(
                    value = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f,
                    onValueChange = { frac ->
                        val target = (frac * durationMs).toLong()
                        exoPlayer.seekTo(target)
                        positionMs = target
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Accent,
                        activeTrackColor = Accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.30f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(fmt(positionMs), color = Color.White, fontSize = 15.sp)
                    Text("  /  ${fmt(durationMs)}", color = Color(0xFFCCCCCC), fontSize = 15.sp)
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = { onPrev?.invoke() },
                        enabled = onPrev != null,
                        modifier = Modifier.tvFocus(isTv, androidx.compose.foundation.shape.CircleShape, focusedScale = 1.1f)
                    ) {
                        Icon(
                            Icons.Filled.SkipPrevious,
                            contentDescription = "Previous episode",
                            tint = if (onPrev != null) Color.White else Color(0xFF666666)
                        )
                    }
                    TextButton(onClick = { exoPlayer.seekTo((positionMs - 10_000).coerceAtLeast(0)) }) {
                        Text("−10s", color = Color.White)
                    }
                    IconButton(
                        onClick = {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        },
                        // The player's primary action takes first
                        // focus when the controls are shown.
                        modifier = Modifier
                            .tvInitialFocusIf(isTv)
                            .tvFocus(isTv, androidx.compose.foundation.shape.CircleShape, focusedScale = 1.1f)
                    ) {
                        Icon(
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    TextButton(onClick = { exoPlayer.seekTo((positionMs + 10_000).coerceAtMost(durationMs.coerceAtLeast(0))) }) {
                        Text("+10s", color = Color.White)
                    }
                    IconButton(
                        onClick = { onNext?.invoke() },
                        enabled = onNext != null,
                        modifier = Modifier.tvFocus(isTv, androidx.compose.foundation.shape.CircleShape, focusedScale = 1.1f)
                    ) {
                        Icon(
                            Icons.Filled.SkipNext,
                            contentDescription = "Next episode",
                            tint = if (onNext != null) Color.White else Color(0xFF666666)
                        )
                    }
                    TextButton(onClick = {
                        speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; 2f -> 0.5f; else -> 1f }
                        exoPlayer.setPlaybackSpeed(speed)
                        prefs.edit().putFloat(PlayerPrefs.KEY_SPEED, speed).apply()
                    }) {
                        Text("${speed}x", color = Color.White)
                    }
                }
            }
            // Centre play/pause
            if (!isPlaying && !buffering && streamError == null) {
                IconButton(
                    onClick = { exoPlayer.play() },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(96.dp)
                        .tvFocus(isTv, androidx.compose.foundation.shape.CircleShape, focusedScale = 1.1f)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(72.dp))
                }
            }
            // Failover note (1.1.7): a quiet pill low on the picture
            // when the player recovered on its own (bad audio track
            // dropped, next link taken) — the viewer is told what
            // happened without playback stopping for an error screen.
            playerNote?.let { note ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 120.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(note, color = Color.White, fontSize = 15.sp)
                }
            }
            // Settings & tracks sheet (1.1.6) — replaces the old
            // gear DropdownMenu (quality + speed only, pointer-sized
            // rows, no tracks at all: the owner's "no control
            // settings, no soft sub, no hard dub").
            if (settingsOpen) {
                PlayerSettingsPanel(
                    isTv = isTv,
                    qualities = videos.map { it.quality },
                    currentQuality = currentIndex,
                    onQuality = { idx ->
                        if (idx != currentIndex) {
                            val link = videos[idx]
                            currentIndex = idx
                            if (link.audioUrls.isEmpty()) {
                                audioPick = -1
                            } else if (audioPick >= link.audioUrls.size) {
                                audioPick = -1
                            }
                            prepare(link, positionMs, isPlaying)
                        }
                    },
                    audioOptions = audioOptions,
                    onAudio = { selectAudio(it) },
                    subtitleOptions = subtitleOptions,
                    subtitleMode = subPref,
                    onSubtitleMode = { selectSubtitleMode(it) },
                    onSubtitle = { selectSubtitle(it) },
                    subSize = subSize,
                    onSubSize = {
                        subSize = it
                        prefs.edit().putInt(PlayerPrefs.KEY_SUB_SIZE, it).apply()
                    },
                    subPos = subPos,
                    onSubPos = {
                        subPos = it
                        prefs.edit().putInt(PlayerPrefs.KEY_SUB_POSITION, it).apply()
                    },
                    speed = speed,
                    onSpeed = { s ->
                        speed = s
                        exoPlayer.setPlaybackSpeed(s)
                        prefs.edit().putFloat(PlayerPrefs.KEY_SPEED, s).apply()
                    },
                    resizePref = resizePref,
                    onResize = {
                        resizePref = it
                        prefs.edit().putInt(PlayerPrefs.KEY_RESIZE, it).apply()
                    },
                    onDismiss = { settingsOpen = false }
                )
            }
        }
    }
}

/**
 * The player's settings & tracks sheet (1.1.6): a right-side panel
 * of big focusable rows — Quality / Audio / Subtitles / subtitle
 * size & position / Speed / Screen. Every row names something the
 * stream or the source really carries; a section with nothing to
 * offer does not render. Selections apply immediately and the
 * subtitle/appearance choices persist (PlayerPrefs). The panel
 * stays open while the viewer adjusts — Back or a tap on the scrim
 * closes it.
 */
@Composable
private fun PlayerSettingsPanel(
    isTv: Boolean,
    qualities: List<String>,
    currentQuality: Int,
    onQuality: (Int) -> Unit,
    audioOptions: List<TrackOption>,
    onAudio: (TrackOption) -> Unit,
    subtitleOptions: List<TrackOption>,
    subtitleMode: String,
    onSubtitleMode: (String) -> Unit,
    onSubtitle: (TrackOption) -> Unit,
    subSize: Int,
    onSubSize: (Int) -> Unit,
    subPos: Int,
    onSubPos: (Int) -> Unit,
    speed: Float,
    onSpeed: (Float) -> Unit,
    resizePref: Int,
    onResize: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable { onDismiss() }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(if (isTv) 500.dp else 340.dp)
                .background(com.xanyme.app.ui.theme.SurfaceDark)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null
                ) { }
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            Text(
                "Playback settings",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier.padding(top = 8.dp)
            ) {
                if (qualities.isNotEmpty()) {
                    item { PlayerSettingsHeader("Quality") }
                    items(qualities.size) { idx ->
                        PlayerSettingsRow(
                            label = qualities[idx],
                            selected = idx == currentQuality,
                            isTv = isTv,
                            claimFocus = idx == currentQuality,
                            onClick = { onQuality(idx) }
                        )
                    }
                }
                if (audioOptions.isNotEmpty()) {
                    item { PlayerSettingsHeader("Audio") }
                    // The playing track's real format (1.1.8): codec,
                    // channels, sample rate, bitrate — read from the
                    // stream's own Format data, so if sound ever
                    // fails again the owner can read us exactly what
                    // the file carries instead of guessing.
                    val nowPlayingFormat = audioOptions
                        .firstOrNull { it.selected && it.format != null }?.format
                    if (nowPlayingFormat != null) {
                        item {
                            Text(
                                "Playing now: ${audioFormatDetail(nowPlayingFormat)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                            )
                        }
                    }
                    items(audioOptions.size) { i ->
                        val option = audioOptions[i]
                        PlayerSettingsRow(
                            label = option.label,
                            selected = option.selected,
                            isTv = isTv,
                            claimFocus = false,
                            onClick = { onAudio(option) }
                        )
                    }
                }
                item { PlayerSettingsHeader("Subtitles") }
                item {
                    PlayerSettingsRow(
                        label = "Off",
                        selected = subtitleMode == "off",
                        isTv = isTv,
                        claimFocus = false,
                        onClick = { onSubtitleMode("off") }
                    )
                }
                item {
                    PlayerSettingsRow(
                        label = "Auto (first soft sub)",
                        selected = subtitleMode == "auto",
                        isTv = isTv,
                        claimFocus = false,
                        onClick = { onSubtitleMode("auto") }
                    )
                }
                items(subtitleOptions.size) { i ->
                    val option = subtitleOptions[i]
                    PlayerSettingsRow(
                        label = option.label,
                        selected = option.selected,
                        isTv = isTv,
                        claimFocus = false,
                        onClick = { onSubtitle(option) }
                    )
                }
                item { PlayerSettingsHeader("Subtitle size") }
                items(3) { i ->
                    PlayerSettingsRow(
                        label = listOf("Small", "Medium", "Large")[i],
                        selected = subSize == i,
                        isTv = isTv,
                        claimFocus = false,
                        onClick = { onSubSize(i) }
                    )
                }
                item { PlayerSettingsHeader("Subtitle position") }
                items(3) { i ->
                    PlayerSettingsRow(
                        label = listOf("Low", "Raised", "High")[i],
                        selected = subPos == i,
                        isTv = isTv,
                        claimFocus = false,
                        onClick = { onSubPos(i) }
                    )
                }
                item { PlayerSettingsHeader("Speed") }
                items(5) { i ->
                    val s = listOf(0.5f, 1f, 1.25f, 1.5f, 2f)[i]
                    PlayerSettingsRow(
                        label = "${s}x",
                        selected = speed == s,
                        isTv = isTv,
                        claimFocus = false,
                        onClick = { onSpeed(s) }
                    )
                }
                item { PlayerSettingsHeader("Screen") }
                items(3) { i ->
                    PlayerSettingsRow(
                        label = listOf("Fit", "Zoom — fill the screen", "Stretch")[i],
                        selected = resizePref == i,
                        isTv = isTv,
                        claimFocus = false,
                        onClick = { onResize(i) }
                    )
                }
                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun PlayerSettingsHeader(text: String) {
    Text(
        text,
        color = Accent,
        fontSize = 15.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp)
    )
}

@Composable
private fun PlayerSettingsRow(
    label: String,
    selected: Boolean,
    isTv: Boolean,
    claimFocus: Boolean,
    onClick: () -> Unit
) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .then(if (claimFocus) Modifier.tvInitialFocusIf(isTv) else Modifier)
            .tvFocus(isTv, shape, focusedScale = 1.02f)
            .clip(shape)
            .background(if (selected) Accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = 17.sp,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Accent)
        }
    }
}
