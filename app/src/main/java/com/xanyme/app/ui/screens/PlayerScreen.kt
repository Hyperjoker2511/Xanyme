package com.xanyme.app.ui.screens

import android.net.Uri
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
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

private fun Video.toLink(): VideoLink {
    // ALL headers the source sent ride along to playback, not just
    // UA/Referer — some hosters refuse to stream without the rest.
    val headers = mutableMapOf<String, String>()
    this.headers?.forEach { (name, value) -> headers[name] = value }
    if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
        headers["User-Agent"] = DEFAULT_UA
    }
    return VideoLink(
        url = videoUrl,
        quality = videoTitle.ifBlank { resolution?.let { "${it}p" } ?: "Auto" },
        headers = headers,
        subtitleUrls = subtitleTracks.associate { it.lang to it.url },
        hardSubbed = false
    )
}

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
                return@withContext ResolveOutcome.Success(videos.map { it.toLink() }, source.name)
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
                throw StageException(stage, t.userReason())
            }
            if (videos.isEmpty()) throw StageException(stage, "No playable videos came back")
            videos.map { it.toLink() }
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
            modifier = Modifier.align(Alignment.Center).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Couldn't play this episode.",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
            )
            Text(stage, color = com.xanyme.app.ui.theme.Accent, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
            Text(reason, color = Color(0xFFCCCCCC), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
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
    var speed by remember { mutableStateOf(1f) }
    var settingsOpen by remember { mutableStateOf(false) }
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

    val exoPlayer = remember { ExoPlayer.Builder(context).build() }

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
        val subtitles = link.subtitleUrls.map { (lang, url) ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                .setMimeType(subtitleMime(url))
                .setLanguage(lang)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
        }
        val item = MediaItem.Builder()
            .setUri(link.url)
            .setSubtitleConfigurations(subtitles)
            .build()
        exoPlayer.setMediaSource(sourceFactory.createMediaSource(item))
        exoPlayer.setPlaybackSpeed(speed)
        exoPlayer.prepare()
        if (startAtMs > 0) exoPlayer.seekTo(startAtMs)
        exoPlayer.playWhenReady = play
        streamError = null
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
                streamError = "This stream wouldn't play. The source may be down, or the link has expired. (${error.errorCodeName})"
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
            prepare(vids[0], 0L, true)
        } catch (e: StageException) {
            loadError = e
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            loadError = StageException("Loading videos", t.userReason())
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
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Couldn't play this episode.",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                )
                Text("Playing the stream", color = com.xanyme.app.ui.theme.Accent, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
                Text(streamError!!, color = Color(0xFFCCCCCC), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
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
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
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
                Box {
                    IconButton(
                        onClick = { settingsOpen = true },
                        modifier = Modifier.tvFocus(isTv, androidx.compose.foundation.shape.CircleShape, focusedScale = 1.1f)
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = "Quality and speed", tint = Color.White)
                    }
                    DropdownMenu(expanded = settingsOpen, onDismissRequest = { settingsOpen = false }) {
                        videos.forEachIndexed { idx, link ->
                            DropdownMenuItem(
                                text = { Text(link.quality) },
                                trailingIcon = {
                                    if (idx == currentIndex) {
                                        Icon(Icons.Filled.Check, contentDescription = "Selected")
                                    }
                                },
                                onClick = {
                                    settingsOpen = false
                                    if (idx != currentIndex) {
                                        currentIndex = idx
                                        prepare(link, positionMs, isPlaying)
                                    }
                                }
                            )
                        }
                        if (videos.isNotEmpty()) {
                            androidx.compose.material3.HorizontalDivider()
                        }
                        listOf(0.5f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                            DropdownMenuItem(
                                text = { Text("Speed ${s}x") },
                                trailingIcon = {
                                    if (s == speed) {
                                        Icon(Icons.Filled.Check, contentDescription = "Selected")
                                    }
                                },
                                onClick = {
                                    settingsOpen = false
                                    speed = s
                                    exoPlayer.setPlaybackSpeed(s)
                                }
                            )
                        }
                    }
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
        }
    }
}
