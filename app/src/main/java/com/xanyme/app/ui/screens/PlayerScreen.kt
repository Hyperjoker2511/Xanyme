package com.xanyme.app.ui.screens


import androidx.compose.foundation.shape.RoundedCornerShape

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.hls.HlsManifest
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AnimeSourcePick
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.HistoryEntry
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LastPlayedIdentity
import com.xanyme.app.data.LastPlayedStore
import com.xanyme.app.data.LibraryStore
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.LocalPlaybackStore
import com.xanyme.app.data.LocalProxyServers
import com.xanyme.app.data.PlaybackCache
import com.xanyme.app.data.SubtitleHeaderRoutingFactory
import com.xanyme.app.data.sanitiseStreamHeaders
import com.xanyme.app.data.streamHeadersFor
import com.xanyme.app.data.subtitleHeadersFor
import com.xanyme.app.data.PlaybackSettings
import com.xanyme.app.data.PlaybackStore
import com.xanyme.app.data.VideoLink
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.data.fullReason
import com.xanyme.app.data.plainUserReason
import com.xanyme.app.data.userReason
import com.xanyme.app.isTv
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.theme.PlayerOverlayColors
import com.xanyme.app.ui.tv.LocalTvSafeFrame
import com.xanyme.app.ui.tv.TvColors
import com.xanyme.app.ui.tv.TvPlayerChrome
import com.xanyme.app.ui.tv.TvSwap
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.su
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.trackFocusGate
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvClaimFocusUntilDelivered
import com.xanyme.app.ui.components.tvInitialFocusIf
import eu.kanade.tachiyomi.animesource.model.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import coil.size.Precision
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// ============================================================
// Player entry doors and PlayerCore
// Owns: PlayerScreen/SessionPlayerScreen/LocalPlayerScreen entry and the PlayerCore playback engine wiring
// Must never break: previous fast direct playback on phone+TV, resume position, failover notes, remote/touch controls
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

@Composable
fun PlayerScreen(
    mediaId: Int,
    episode: Int,
    sourceId: String?,
    db: AppDatabase,
    onBack: () -> Unit,
    onPlayEpisode: (Int) -> Unit,
    onOpenSources: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {}
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var coverUrl by remember { mutableStateOf<String?>(null) }
    var totalEpisodes by remember { mutableStateOf<Int?>(null) }
    var airedEpisodes by remember { mutableStateOf<Int?>(null) }
    // AniList per-episode duration (minutes): the external-
    // player handoff's duration fallback when neither the
    // internal player nor saved progress knows it yet.
    var episodeDurationMins by remember {
        mutableStateOf<Int?>(null)
    }
    // Cross-source failover session (1.1.9): the sources this play
    // attempt has already tried, and the one currently playing.
    // The loader marks its winner; the failover loader excludes the
    // tried set, so "next source" always moves forward.
    var triedSourceIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var currentSourceName by remember { mutableStateOf<String?>(null) }
    // The saved pick, loaded once: it decides whether playback
    // failover may switch sources on its own (Auto / no pick) or
    // must offer the switch (a manual pick never switches silently).
    var savedPick by remember { mutableStateOf<String?>(null) }
    // In-player source switching (1.17.0, spec §4): the options
    // (Auto + the sources that HAVE this anime) and the active
    // key. The key starts at the route's source, else the saved
    // pick, else "auto" — the same precedence the loader uses.
    var sourceOptions by remember { mutableStateOf(instantSourceOptions()) }
    var activeKey by remember { mutableStateOf<String?>(sourceId) }
    var refineMedia by remember {
        mutableStateOf<com.xanyme.app.data.Media?>(null)
    }
    LaunchedEffect(mediaId) {
        val m = AniListApi.mediaById(mediaId)
        refineMedia = m
        if (m != null) {
            title = m.titleText()
            coverUrl = m.coverUrl()
            totalEpisodes = m.episodes
            episodeDurationMins = m.duration
            airedEpisodes = m.nextAiringEpisode?.episode
                ?.minus(1)?.takeIf { it > 0 }
        }
        savedPick = runCatching { db.source().pick(mediaId)?.sourceId }.getOrNull()
        if (activeKey == null) {
            activeKey = savedPick ?: "auto"
        }
    }
    // The switcher's notes refine as the matcher answers,
    // one source at a time — the list itself is instant
    // (instantSourceOptions), never awaitAll-gated.
    // Source notes refine only on explicit Source switcher open (serial).
    val isAutoPick = sourceId == null && (savedPick == null || savedPick == "auto")
    // Patch B: the viewer's chosen server/type for
    // this show leads the extraction walk (exact-name,
    // type gate still wins in the bridge). Read at
    // resolve time inside each loader below so a
    // manual Quality pick this session is honoured by
    // the next resolve, not a stale composition copy.
    fun intentNow() = storedPlaybackIntent(
        context, "anilist:$mediaId"
    )
    // Patch A: what actually played last for this show.
    // Separate from the manual intent: the intent's type
    // still leads; with no intent, the last-played type
    // leads instead of the global default, and the direct
    // one-source road runs in the resolver.
    val lastPlayed = remember(mediaId) {
        LastPlayedStore.load(context, mediaId)
    }
    fun intentTypeNow(): String =
        intentNow()?.type?.takeIf { it.isNotBlank() }
            ?: lastPlayed?.type?.takeIf { it.isNotBlank() }
            ?: PlaybackSettings.preferredSubType(context)
    PlayerCore(PlayerCoreArgs(
        episodeLabel = "Episode $episode",
        title = title,
        sourceName = currentSourceName,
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
            when (val out = VideoResolver.resolveDetailed(
                mediaId, episode, preferred, db,
                preferredSubType = intentTypeNow(),
                preferredLanguage = preferredHosterLanguage(context, intentTypeNow(), intentNow(), lastPlayedAsIntent(lastPlayed)),
                recordDoor = true,
                preferredServer = intentNow()?.server.orEmpty(),
                preferredServerSourceName =
                    intentNow()?.sourceName.orEmpty(),
                lastPlayed = lastPlayed
            )) {
                is ResolveOutcome.Success -> LoadedLinks(
                    out.videos, out.dropped,
                    out.sourceName, out.sourceId,
                    episodeUrl = out.episodeUrl,
                    animeUrl = out.anime?.url.orEmpty(),
                    animeTitle = out.anime?.title.orEmpty(),
                    commit = {
                        triedSourceIds = triedSourceIds + out.sourceId
                        currentSourceName = out.sourceName
                    }
                )
                is ResolveOutcome.Failure -> throw StageException(out.stage, out.reason, out.detail)
            }
        },
        nextSourceLoader = {
            // The next source that has this title, excluding every
            // source this attempt already tried.
            when (val out = VideoResolver.resolveDetailed(
                mediaId, episode, null, db, exclude = triedSourceIds,
                preferredSubType = intentTypeNow(),
                preferredLanguage = preferredHosterLanguage(context, intentTypeNow(), intentNow(), lastPlayedAsIntent(lastPlayed)),
                recordDoor = true,
                preferredServer = intentNow()?.server.orEmpty(),
                preferredServerSourceName =
                    intentNow()?.sourceName.orEmpty(),
                lastPlayed = lastPlayed
            )) {
                is ResolveOutcome.Success -> LoadedLinks(
                    out.videos, out.dropped,
                    out.sourceName, out.sourceId,
                    episodeUrl = out.episodeUrl,
                    animeUrl = out.anime?.url.orEmpty(),
                    animeTitle = out.anime?.title.orEmpty(),
                    commit = {
                        triedSourceIds = triedSourceIds + out.sourceId
                        currentSourceName = out.sourceName
                        activeKey = out.sourceId.toString()
                    }
                )
                // Honest failover (1.23.30): the real
                // per-source reasons ride back instead
                // of collapsing to null.
                is ResolveOutcome.Failure -> LoadedLinks(
                    emptyList(),
                    failureReason = out.reason,
                    failureDetail = out.detail
                )
            }
        },
        autoFailover = isAutoPick,
        onOpenDiagnostics = onOpenDiagnostics,
        mediaId = mediaId,
        episodeNumber = episode,
        coverUrl = coverUrl,
        totalEpisodes = totalEpisodes,
        verifiedTotalEpisodes = totalEpisodes?.takeIf {
            it > 0 && airedEpisodes == null
        },
        db = db,
        onBack = onBack,
        onNext = if (hasNextEpisode(episode, totalEpisodes, airedEpisodes)) {
            { onPlayEpisode(episode + 1) }
        } else {
            null
        },
        onPrev = if (episode > 1) {
            { onPlayEpisode(episode - 1) }
        } else {
            null
        },
        onOpenSources = onOpenSources,
        // In-player source switching (1.17.0, spec §4): resolve
        // the SAME episode through the picked source (or Auto
        // when the key is "auto"); a successful switch PERSISTS
        // the pick in the same store Details uses and refreshes
        // savedPick, so isAutoPick re-derives — a manual pick
        // never auto-fails-over afterwards (the existing rule).
        sourceOptions = sourceOptions,
        activeSourceKey = activeKey,
        switchLoader = { key, unlockPreferredType ->
            when (val out = VideoResolver.resolveDetailed(
                mediaId, episode, key.takeUnless { it == "auto" }, db,
                // Unlock retry asks for the door's own
                // side (a Dub door retries Dub); an
                // ordinary pick rides the viewer's
                // Settings default (reviewer P1).
                preferredSubType = unlockPreferredType
                    ?: intentTypeNow(),
                preferredLanguage = preferredHosterLanguage(context, unlockPreferredType ?: intentTypeNow(), intentNow(), lastPlayedAsIntent(lastPlayed)),
                preferredServer = intentNow()?.server.orEmpty(),
                preferredServerSourceName =
                    intentNow()?.sourceName.orEmpty(),
                // Manual pick is EXCLUSIVE: only the picked
                // source may serve, or the switch fails
                // plainly and playback stays where it was.
                exclusive = key != "auto",
                recordDoor = true,
                lastPlayed = lastPlayed
            )) {
                is ResolveOutcome.Success -> SourceSwitchOutcome.Success(
                    out.videos, out.sourceName, out.dropped,
                    sourceId = out.sourceId,
                    episodeUrl = out.episodeUrl,
                    animeUrl = out.anime?.url.orEmpty(),
                    animeTitle = out.anime?.title.orEmpty(),
                    commit = {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            runCatching { db.source().setPick(AnimeSourcePick(mediaId, key)) }
                        }
                        savedPick = key
                        activeKey = key
                        triedSourceIds = triedSourceIds + out.sourceId
                        currentSourceName = out.sourceName
                    }
                )
                is ResolveOutcome.Failure -> SourceSwitchOutcome.Failure(out.reason)
            }
        },
        // Prefetch (1.15.0, C-B8): the next episode resolves
        // through the same AniList resolver, parameterised by
        // EPISODE NUMBER, honouring the same preferred source as
        // this episode's loader (the per-anime picked source).
        nextLoader = if (hasNextEpisode(episode, totalEpisodes, airedEpisodes)) {
            {
                val preferred = sourceId
                    ?: runCatching { db.source().pick(mediaId)?.sourceId }.getOrNull()
                        ?.takeUnless { it == "auto" }
                when (val out = VideoResolver.resolveDetailed(
                    mediaId, episode + 1, preferred, db, manual = false,
                    preferredSubType = intentTypeNow(),
                    preferredLanguage = preferredHosterLanguage(context, intentTypeNow(), intentNow(), lastPlayedAsIntent(lastPlayed)),
                    preferredServer =
                        intentNow()?.server.orEmpty(),
                    preferredServerSourceName =
                        intentNow()?.sourceName.orEmpty(),
                    lastPlayed = lastPlayed
                )) {
                    is ResolveOutcome.Success -> LoadedLinks(
                        out.videos, out.dropped,
                        out.sourceName, out.sourceId,
                        episodeUrl = out.episodeUrl,
                        animeUrl = out.anime?.url.orEmpty(),
                        animeTitle = out.anime?.title.orEmpty()
                    )
                    is ResolveOutcome.Failure -> LoadedLinks(
                        emptyList(),
                        failureReason = out.reason,
                        failureDetail = out.detail
                    )
                }
            }
        } else {
            null
        },
        currentPrefetchKey = "anilist:$mediaId:$episode",
        nextPrefetchKey = "anilist:$mediaId:${episode + 1}",
        // Airing shows have no AniList total — the pill must
        // not vanish: aired count (next-1), else up to here.
        episodeNumbers = (1..maxOf(
            totalEpisodes ?: 0, airedEpisodes ?: 0, episode
        )).toList(),
        onSelectEpisode = { onPlayEpisode(it) },
        intentIdentityOverride = "anilist:$mediaId",
        episodeDurationMins = episodeDurationMins,
        lastPlayedIdentity = lastPlayed,
        // Explicit switcher open only: serial refine,
        // cancelled on close/pick (effect disposal).
        onSourcesPanelOpen = {
            refineMedia?.let { media ->
                refineSourceOptionsDeferred(
                    media, db, lastPlayed
                ) { refined ->
                    sourceOptions = sourceOptions.map {
                        if (it.key == refined.key) {
                            refined
                        } else {
                            it
                        }
                    }
                }
            }
        }
    ))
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
    onOpenSources: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {}
) {
    val context = LocalContext.current
    val req = remember(token) { PlaybackStore.get(token) }
    if (req == null) {
        PlayerErrorView(
            stage = "Opening the player",
            reason = "This play session expired. Go back and pick the episode again.",
            onRetry = null,
            onBack = onBack,
            onOpenSources = onOpenSources,
            onOpenDiagnostics = onOpenDiagnostics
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
            onOpenSources = onOpenSources,
            onOpenDiagnostics = onOpenDiagnostics
        )
        return
    }
    val ep = req.episodes[epIndex]
    // Source-switch carry (1.17.11, audit D11): [activeReq]
    // starts as this session's request; a successful
    // in-player source switch replaces it - and [navToken] -
    // with a request against the NEW source (see the switch
    // loader below), so Next / Prev / episode picks /
    // prefetch resolve there too. The PLAYING episode never
    // moves: its own loader and identity keep [req] / [ep].
    // When the new source's list does not carry this episode
    // number, the neighbours fall back to the session's own
    // list, exactly the pre-1.17.11 behaviour.
    var activeReq by remember { mutableStateOf(req) }
    var navToken by remember { mutableStateOf(token) }
    val navEpIndex = activeReq.episodes
        .indexOfFirst { it.episode_number.toInt() == episodeNumber }
    // 1.22.13 (TV Next intermittent, back after exit/replay):
    // after an in-player source switch, [activeReq] is the NEW
    // source's list — when that list carries this episode but
    // NOT the next one (shorter list), Next used to vanish for
    // the rest of the session; exit/replay reset activeReq to
    // the original request and Next returned. Now each
    // neighbour falls back to the ORIGINAL list when the
    // switched list has none, and carries the token of the
    // list it came from, so the jump resolves on a source
    // that actually has that episode.
    // Neighbours must be whole-numbered: the route carries an
    // Int, so a 7.5 special as "next" truncated to 7 and Next
    // replayed the current episode (and prefetched the special
    // while playing 7).
    fun whole(
        eps: List<eu.kanade.tachiyomi.animesource.model.SEpisode>
    ) = eps.filter { it.episode_number % 1f == 0f }
    val nextInActive = if (navEpIndex >= 0) {
        nextEpisodeInList(whole(activeReq.episodes), episodeNumber)
    } else {
        null
    }
    val nextEpObj = nextInActive
        ?: nextEpisodeInList(whole(req.episodes), episodeNumber)
    val nextToken = if (nextInActive != null) navToken else token
    val nextEp = nextEpObj?.episode_number?.toInt()
    val prevInActive = if (navEpIndex >= 0) {
        prevEpisodeInList(whole(activeReq.episodes), episodeNumber)
    } else {
        null
    }
    val prevEpObj = prevInActive
        ?: prevEpisodeInList(whole(req.episodes), episodeNumber)
    val prevToken = if (prevInActive != null) navToken else token
    val prevEp = prevEpObj?.episode_number?.toInt()
    val navSource = if (nextInActive != null) activeReq.source else req.source
    // AniSkip identity (1.5.0): the request's own mediaId wins;
    // when it carries none (a direct Play from SourceBrowse), the
    // manual pairing for this source+show is the next identity —
    // the pairing layer is consulted before any title matching
    // (PlayerCore falls back to the exact-title resolution only
    // when both are absent).
    var pairingMediaId by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(req.source.id, req.anime.url) {
        pairingMediaId = runCatching {
            db.sourceShow().refByShow(req.source.id, req.anime.url)?.mediaId
        }.getOrNull()?.takeIf { it > 0 }
    }
    // In-player source switching (1.17.0, spec §4): only when
    // this session carries an AniList identity (the request's
    // own mediaId, else the manual pairing's) — the switch
    // resolves through the AniList road for the same episode
    // number and persists the pick the same way PlayerScreen
    // does. With no identity there is nothing to switch
    // through, so no switchLoader is passed and no Source pill
    // renders. (The old session seam - Next/Prev kept riding
    // the ORIGINAL source after a switch - is closed as of
    // 1.17.11: the switch loader re-points the navigation
    // token at the new source; see [activeReq] above.)
    val sessionMediaId = req.mediaId ?: pairingMediaId
    // Patch B: chosen server/type for this show leads
    // the walk on the session roads too (same intent
    // identity PlayerCore uses below).
    fun sessionIntentNow() = storedPlaybackIntent(
        context,
        req.mediaId?.let { "anilist:$it" }
            ?: "source:${req.source.id}:${req.anime.url}"
    )
    // Patch A: last-played identity for this session —
    // by AniList id when the session carries one, else by
    // this source+show. Manual intent still leads type
    // and server; the identity only fills the gaps.
    val sessionLastPlayed = remember(req.source.id, req.anime.url) {
        req.mediaId?.takeIf { it > 0 }
            ?.let { LastPlayedStore.load(context, it) }
            ?: LastPlayedStore.loadForSourceShow(
                context, req.source.id, req.anime.url
            )
    }
    fun sessionIntentTypeNow(): String =
        sessionIntentNow()?.type?.takeIf { it.isNotBlank() }
            ?: sessionLastPlayed?.type?.takeIf { it.isNotBlank() }
            ?: PlaybackSettings.preferredSubType(context)
    fun sessionChosenServerFor(
        sourceName: String,
        // Exclusive switch pick: a blank-source legacy
        // intent server must not lead a same-named
        // server on the newly picked source. Type and
        // language still carry (sessionIntentTypeNow /
        // preferredHosterLanguage at the call sites).
        exclusivePick: Boolean = false
    ): String? =
        sessionIntentNow()?.takeIf {
            it.server.isNotBlank() &&
                ((it.sourceName.isBlank() &&
                    !exclusivePick) ||
                    it.sourceName.equals(
                        sourceName, ignoreCase = true
                    ))
        }?.server ?: sessionLastPlayed?.takeIf {
            it.sourceName.equals(sourceName, ignoreCase = true) &&
                it.serverName.isNotBlank()
        }?.serverName
    // Instant options on the session road too — the Source
    // door exists from the first frame, matcher notes refine
    // behind it, and with no AniList identity the switcher
    // still works by title search (below).
    var sessionSourceOptions by remember {
        mutableStateOf(instantSourceOptions())
    }
    var sessionActiveKey by remember {
        mutableStateOf<String?>(req.source.id.toString())
    }
    var sessionEpisodeDurationMins by remember {
        mutableStateOf<Int?>(null)
    }
    var sessionTriedIds by remember {
        mutableStateOf(setOf(req.source.id))
    }
    // Source notes refine only on explicit Source switcher open (serial).

    // Title-search road for a session with no AniList
    // identity: search the other source by this show's
    // title, take the closest title match, find the same
    // episode number, resolve its videos. Manual picks are
    // exclusive (only the picked source); Auto/failover walk
    // the enabled sources in order, excluding tried ones.
    suspend fun resolveByTitle(
        source: eu.kanade.tachiyomi.animesource.AnimeCatalogueSource,
        // Session-road total deadline + auto type
        // gate (1.22.46 P1-C): the candidate loop
        // used to stack search+episodes+videos per
        // source with no total cap and no Sub/Dub
        // gate. Manual exclusive pick bypasses the
        // gate, never the deadline.
        deadlineAtMs: Long = Long.MAX_VALUE,
        autoTypeGate: Boolean = false,
        // Alternative failover probe (1.22.54): short
        // shares, background lane/strikes.
        probe: Boolean = false,
        // Unlock retry: the door's own side, carried
        // through the switch loader (reviewer P1).
        preferredTypeOverride: String? = null,
        exclusivePick: Boolean = false
    ): SessionResolve? {
        fun legMs(capMs: Long): Long =
            (deadlineAtMs - System.currentTimeMillis())
                .coerceIn(0L, capMs)
        // Catalog-leg failures carry their plain reason
        // (reviewer P1): collapsing them to null lost
        // the 429 stop wording and left a generic line
        // beside the Unlock door.
        fun fail(reason: String) = SessionResolve(
            emptyList(), source.name, source.id,
            emptyList(), null, failureReason = reason
        )
        val results = try {
            if (legMs(6_000L) < 1_000L) {
                return fail(
                    "${source.name} took too long to answer"
                )
            }
            withTimeoutOrNull(legMs(6_000L)) {
                ExtensionBridge.search(
                    source, req.title, manual = !probe
                )
            } ?: return fail(
                "${source.name} took too long to answer"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return fail(t.plainUserReason())
        }
        // Identity acceptance, same gate as
        // TitleMatcher: best distinctive-token score,
        // below threshold = not this show (never
        // rank-first wrong anime).
        val anime = results
            .map { it to com.xanyme.app.data
                .TitleMatcher.titleScore(
                    it.title, listOf(req.title)
                ) }
            .filter { it.second >= 0.5 }
            .maxByOrNull { it.second }?.first
            ?: return fail(
                "Couldn't find it on ${source.name}"
            )
        val episodes = try {
            if (legMs(6_000L) < 1_000L) {
                return fail(
                    "${source.name} took too long to answer"
                )
            }
            withTimeoutOrNull(legMs(6_000L)) {
                ExtensionBridge.episodes(
                    source, anime, manual = !probe
                )
            } ?: return fail(
                "${source.name} took too long to answer"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return fail(t.plainUserReason())
        }
        val epObj = episodes.firstOrNull {
            it.episode_number.toInt() == episodeNumber &&
                it.episode_number % 1f == 0f
        } ?: return fail(
            "Episode $episodeNumber is not in " +
                "${source.name}'s list"
        )
        val preferredType = preferredTypeOverride
            ?: sessionIntentTypeNow()
        val videos = try {
            // Manual attempt cap coherent with the
            // bridge/walk budgets (64 > 63 > 60).
            val attemptMs = if (probe) {
                com.xanyme.app.data.StreamWalkPolicy
                    .FAILOVER_ALT_PROBE_MS + 3_000L
            } else {
                com.xanyme.app.data.StreamWalkPolicy
                    .PLAYER_VIDEO_ATTEMPT_MS
            }
            if (legMs(attemptMs) < 1_000L) {
                return fail(
                    "${source.name} took too long to answer"
                )
            }
            withTimeoutOrNull(legMs(attemptMs)) {
                ExtensionBridge.videos(
                    source, epObj, manual = true,
                    preferredType = preferredType,
                    preferredLanguage = preferredHosterLanguage(
                        context, preferredType,
                        sessionIntentNow(),
                        lastPlayedAsIntent(sessionLastPlayed)
                    ).ifBlank { null },
                    preferredServer = sessionChosenServerFor(
                        source.name, exclusivePick
                    ),
                    autoTypeGate = autoTypeGate,
                    probeBudgetMs = if (probe) {
                        com.xanyme.app.data
                            .StreamWalkPolicy
                            .FAILOVER_ALT_PROBE_MS
                    } else {
                        null
                    },
                    recordDoor = true,
                    doorMediaId = sessionMediaId
                )
            } ?: return fail(
                "${source.name} took too long to answer"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return fail(t.plainUserReason())
        }
        // Post-extraction backstop (pre-extraction
        // hoster-name gate is primary): auto road
        // never plays only-the-other-side silently.
        if (autoTypeGate &&
            !com.xanyme.app.data.StreamWalkPolicy
                .failoverTypeAllowed(
                    preferredType,
                    videos.map {
                        com.xanyme.app.data.StreamWalkPolicy
                            .statedType(it.videoTitle)
                    }
                )
        ) {
            LocalProxyServers.releaseForVideos(videos)
            val side = if (
                com.xanyme.app.data.StreamWalkPolicy
                    .sideOf(preferredType) == "dub"
            ) "Sub" else "Dub"
            return fail(
                "${source.name} only has the $side side " +
                    "for this episode — not auto-played; " +
                    "pick that source yourself to watch it"
            )
        }
        val dropped = ExtensionBridge.takeDropped(source, epObj)
        val links = videos.toLinks(
            (source as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl,
            preferredType
        ).links
        if (links.isEmpty()) {
            LocalProxyServers.releaseForVideos(videos)
            return fail("No usable video links came back")
        }
        return SessionResolve(
            videos = links,
            sourceName = source.name,
            sourceId = source.id,
            dropped = dropped,
            episodeUrl = epObj.url,
            animeUrl = anime.url,
            animeTitle = anime.title,
            request = com.xanyme.app.data.PlaybackRequest(
                source = source,
                anime = anime,
                episodes = episodes,
                mediaId = sessionMediaId,
                title = req.title,
                coverUrl = req.coverUrl
            )
        )
    }

    suspend fun resolveSession(
        key: String?,
        exclude: Set<Long>,
        // Unlock retry: the door's own side (a Dub door
        // retries Dub), never the Settings Sub default
        // (reviewer P1).
        preferredTypeOverride: String? = null
    ): SessionResolve? {
        val mid = sessionMediaId
        if (mid != null) {
            val out = VideoResolver.resolveDetailed(
                mid, episodeNumber,
                key?.takeUnless { it == "auto" }, db,
                exclude = exclude,
                preferredSubType = preferredTypeOverride
                    ?: sessionIntentTypeNow(),
                preferredLanguage = preferredHosterLanguage(
                    context,
                    preferredTypeOverride
                        ?: sessionIntentTypeNow(),
                    sessionIntentNow(),
                    lastPlayedAsIntent(sessionLastPlayed)
                ),
                exclusive = key != null && key != "auto",
                recordDoor = true,
                preferredServer =
                    sessionIntentNow()?.server.orEmpty(),
                preferredServerSourceName =
                    sessionIntentNow()?.sourceName.orEmpty(),
                lastPlayed = sessionLastPlayed
            )
            if (out !is ResolveOutcome.Success) {
                // Carry the plain reason (429 stop words
                // included) instead of a generic line.
                val failure = out as ResolveOutcome.Failure
                return SessionResolve(
                    emptyList(), "", 0L, emptyList(), null,
                    failureReason = failure.reason
                )
            }
            // Carry (Patch B): the resolve success
            // already carries the serving source's anime
            // + episodes from its match — Next/Prev/
            // prefetch re-point at it on commit with NO
            // second match/episodes fetch (paired shows
            // paid that fetch on every Play).
            val pickedSource = LoadedExtensions.byId(out.sourceId)
            val carriedAnime = out.anime
            val request = if (
                carriedAnime != null &&
                out.episodes.isNotEmpty() &&
                pickedSource != null
            ) {
                com.xanyme.app.data.PlaybackRequest(
                    source = pickedSource,
                    anime = carriedAnime,
                    episodes = out.episodes,
                    mediaId = mid,
                    title = req.title,
                    coverUrl = req.coverUrl
                )
            } else {
                null
            }
            return SessionResolve(
                out.videos, out.sourceName, out.sourceId,
                out.dropped, request,
                episodeUrl = out.episodeUrl,
                animeUrl = out.anime?.url.orEmpty(),
                animeTitle = out.anime?.title.orEmpty()
            )
        }
        val candidates = VideoResolver.healthOrderedPublic(
            LoadedExtensions.enabled()
                .filter { it.id !in exclude }
                .filter {
                    key == null || key == "auto" ||
                        it.id.toString() == key
                }
        )
        // One total deadline across the candidate
        // loop (1.22.46), same manual total as the
        // AniList road; auto candidates are type-
        // gated, a manual exclusive pick is not.
        val deadlineAtMs = System.currentTimeMillis() +
            com.xanyme.app.data.StreamWalkPolicy
                .RESOLVE_TOTAL_MANUAL_MS
        val exclusivePick = key != null && key != "auto"
        var lastFailure: SessionResolve? = null
        var alternativesTried = 0
        // Source-only road is the viewer's loading
        // Play too: the matcher fan-out defers for
        // it exactly as on the AniList road
        // (reviewer P1 — it competed here).
        com.xanyme.app.data.ExtensionBridge
            .beginManualResolve()
        try {
        for ((candidateIndex, candidate) in
            candidates.withIndex()
        ) {
            if (System.currentTimeMillis() >=
                deadlineAtMs - 1_000L
            ) {
                break
            }
            val alternative = !exclusivePick &&
                (candidateIndex > 0 || exclude.isNotEmpty())
            if (alternative && alternativesTried >=
                com.xanyme.app.data.StreamWalkPolicy
                    .FAILOVER_MAX_ALTERNATIVES
            ) {
                break
            }
            val breakerWait = com.xanyme.app.data
                .ExtensionBridge
                .manualBreakerWaitSeconds(candidate)
            if (breakerWait > 0) {
                // Never a silent null (reviewer P1):
                // an exclusive pick on a breaker, or
                // every candidate on one, says the
                // plain wait instead of a generic fail.
                if (lastFailure == null) {
                    lastFailure = SessionResolve(
                        emptyList(), "", 0L,
                        emptyList(), null,
                        failureReason =
                            "${candidate.name} " +
                                "rate-limited us — " +
                                "wait about " +
                                "$breakerWait seconds, " +
                                "then try again"
                    )
                }
                continue
            }
            if (alternative) alternativesTried++
            val resolved = resolveByTitle(
                candidate,
                // One 20s attempt clock per source.
                minOf(
                    deadlineAtMs,
                    System.currentTimeMillis() +
                        if (alternative) 16_000L
                        else 20_000L
                ),
                autoTypeGate = !exclusivePick,
                probe = alternative,
                preferredTypeOverride = preferredTypeOverride,
                exclusivePick = exclusivePick
            )
            if (resolved != null &&
                resolved.videos.isNotEmpty()
            ) {
                return resolved
            }
            if (resolved?.failureReason != null) {
                lastFailure = resolved
            }
        }
        return lastFailure
        } finally {
            com.xanyme.app.data.ExtensionBridge
                .endManualResolve()
        }
    }

    fun commitSessionResolve(
        resolved: SessionResolve,
        pickKey: String?
    ) {
        sessionTriedIds = sessionTriedIds + resolved.sourceId
        if (pickKey != null) {
            sessionActiveKey = pickKey
            sessionMediaId?.let { mid ->
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    runCatching { db.source().setPick(AnimeSourcePick(mid, pickKey)) }
                }
            }
        } else {
            sessionActiveKey = resolved.sourceId.toString()
        }
        resolved.request?.let { newReq ->
            navToken = com.xanyme.app.data.PlaybackStore.put(newReq)
            activeReq = newReq
        }
    }

    val sessionSwitchLoader:
        suspend (String, String?) -> SourceSwitchOutcome =
        { key, unlockPreferredType ->
            val resolved = resolveSession(
                key, emptySet(), unlockPreferredType
            )
            if (resolved == null ||
                resolved.videos.isEmpty()
            ) {
                SourceSwitchOutcome.Failure(
                    resolved?.failureReason
                        ?: "That source couldn't play " +
                        "this episode."
                )
            } else {
                SourceSwitchOutcome.Success(
                    resolved.videos, resolved.sourceName,
                    resolved.dropped,
                    sourceId = resolved.sourceId,
                    episodeUrl = resolved.episodeUrl,
                    animeUrl = resolved.animeUrl,
                    animeTitle = resolved.animeTitle,
                    commit = { commitSessionResolve(resolved, key) }
                )
            }
        }
    // Session failover (was absent: a dead session source
    // ended on the error view even with other sources
    // installed). Excludes every source already tried.
    val sessionNextSourceLoader: suspend () -> LoadedLinks? = {
        val resolved = resolveSession(null, sessionTriedIds)
        if (resolved != null &&
            resolved.videos.isNotEmpty()
        ) {
            LoadedLinks(
                resolved.videos, resolved.dropped,
                resolved.sourceName, resolved.sourceId,
                episodeUrl = resolved.episodeUrl,
                animeUrl = resolved.animeUrl,
                animeTitle = resolved.animeTitle,
                commit = {
                    commitSessionResolve(resolved, null)
                }
            )
        } else {
            // Honest failover (1.23.30): name why
            // the other sources could not play.
            LoadedLinks(
                emptyList(),
                failureReason = resolved?.failureReason
                    ?: "No other source has this episode.",
                failureDetail =
                    resolved?.failureReason.orEmpty()
            )
        }
    }
    PlayerCore(PlayerCoreArgs(
        episodeLabel = "Episode $episodeNumber",
        title = req.title,
        sourceName = req.source.name,
        loader = {
            val stage = "Loading videos"
            // Drain yields to the tap (Patch A).
            ExtensionBridge.yieldDrainsToManualTap()
            val videos = try {
                // One 20s attempt incl. browse road.
                kotlinx.coroutines.withTimeoutOrNull(20_000L) {
                ExtensionBridge.videos(
                    req.source, ep,
                    preferredType = sessionIntentTypeNow(),
                    preferredLanguage = preferredHosterLanguage(
                        context, sessionIntentTypeNow(),
                        sessionIntentNow(),
                        lastPlayedAsIntent(sessionLastPlayed)
                    ).ifBlank { null },
                    preferredServer =
                        sessionChosenServerFor(req.source.name),
                    recordDoor = true,
                    doorMediaId = sessionMediaId
                )
                } ?: throw StageException(stage,
                    "That source took too long to answer")
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // Plain words on screen (1.1.9); the full cause
                // chain rides in the detail, which PlayerCore saves
                // to Diagnostics. (1.1.7 showed the chain itself —
                // the owner's ruling since is that raw error text
                // belongs in Diagnostics, not on the TV.)
                throw StageException(stage, t.plainUserReason(), t.fullReason())
            }
            if (videos.isEmpty()) throw StageException(stage, "No playable videos came back")
            // Dropped hosters (1.22.9, row 84): named in
            // Diagnostics here, in the Quality panel by the core.
            val dropped = ExtensionBridge.takeDropped(req.source, ep)
            val links = videos.toLinks(
                (req.source as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl,
                PlaybackSettings.preferredSubType(context)
            ).links
            if (links.isEmpty()) throw StageException(stage, "No usable video links came back")
            LoadedLinks(
                links, dropped, req.source.name, req.source.id,
                episodeUrl = ep.url,
                animeUrl = req.anime.url,
                animeTitle = req.anime.title,
                commit = {
                    if (dropped.isNotEmpty()) {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { com.xanyme.app.data.Diagnostics.record(
                            db, req.source.name, req.source.id.toString(),
                            "Loading videos",
                            "Server didn't answer: " + dropped.joinToString {
                                it.hosterName.ifBlank { "(unnamed server)" }
                            },
                            dropped.joinToString("\n\n") {
                                "${it.hosterName}\n${it.detail}"
                            }
                        ) }
                    }
                }
            )
        },
        mediaId = req.mediaId ?: pairingMediaId,
        episodeNumber = episodeNumber,
        coverUrl = req.coverUrl,
        totalEpisodes = req.episodes.maxOfOrNull { it.episode_number.toInt() },
        db = db,
        onBack = onBack,
        onNext = nextEp?.let { n -> { onPlayEpisode(nextToken, n) } },
        onPrev = prevEp?.let { p -> { onPlayEpisode(prevToken, p) } },
        onOpenSources = onOpenSources,
        onOpenDiagnostics = onOpenDiagnostics,
        sourceOptions = sessionSourceOptions,
        onSourcesPanelOpen = {
            // Session road: refine only with an
            // AniList identity; otherwise notes stay
            // honest "Tap to try".
            sessionMediaId?.takeIf { it > 0 }?.let { mid ->
                AniListApi.mediaById(mid)?.let { media ->
                    refineSourceOptionsDeferred(
                        media, db, sessionLastPlayed
                    ) { refined ->
                        sessionSourceOptions =
                            sessionSourceOptions.map {
                                if (it.key == refined.key) {
                                    refined
                                } else {
                                    it
                                }
                            }
                    }
                }
            }
        },
        activeSourceKey = sessionActiveKey,
        switchLoader = sessionSwitchLoader,
        nextSourceLoader = sessionNextSourceLoader,
        // Prefetch (1.15.0, C-B8): the next episode resolves
        // through the extension bridge, parameterised by the
        // EPISODE OBJECT, on the navigation source (the
        // session's own, or the switched-to source after a
        // 1.17.11 carry).
        nextLoader = nextEpObj?.let { nObj ->
            {
                try {
                    val videos = ExtensionBridge.videos(
                        navSource, nObj, manual = false,
                        preferredType =
                            sessionIntentTypeNow(),
                        preferredLanguage =
                            preferredHosterLanguage(
                                context,
                                sessionIntentTypeNow(),
                                sessionIntentNow(),
                                lastPlayedAsIntent(sessionLastPlayed)
                            ).ifBlank { null },
                        preferredServer =
                            sessionChosenServerFor(
                                navSource.name
                            )
                    )
                    val dropped = ExtensionBridge.takeDropped(navSource, nObj)
                    if (dropped.isNotEmpty()) {
                        com.xanyme.app.data.Diagnostics.record(
                            db, navSource.name, navSource.id.toString(),
                            "Loading videos",
                            "Server didn't answer: " +
                                dropped.joinToString {
                                    it.hosterName.ifBlank {
                                        "(unnamed server)"
                                    }
                                },
                            dropped.joinToString("\n\n") {
                                "${it.hosterName}\n${it.detail}"
                            }
                        )
                    }
                    LoadedLinks(
                        videos.toLinks(
                            (navSource as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl,
                            PlaybackSettings.preferredSubType(context)
                        ).links,
                        dropped, navSource.name, navSource.id,
                        episodeUrl = nObj.url,
                        animeUrl = activeReq.anime.url,
                        animeTitle = activeReq.anime.title
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    LoadedLinks(
                        emptyList(),
                        failureReason = t.plainUserReason(),
                        failureDetail = t.fullReason()
                    )
                }
            }
        },
        currentPrefetchKey = "ext:${req.source.id}:${ep.url}",
        nextPrefetchKey = nextEpObj?.let { "ext:${navSource.id}:${it.url}" },
        episodeNumbers = req.episodes.map { it.episode_number.toInt() },
        onSelectEpisode = { onPlayEpisode(navToken, it) },
        // Source-only fallback identity: stable for this
        // source+show even when a pairing later supplies an
        // AniList id for tracking/skip times.
        intentIdentityOverride = req.mediaId?.let { "anilist:$it" }
            ?: "source:${req.source.id}:${req.anime.url}",
        // Door identity (reviewer P1): this session's
        // own episode URL, so a source-only door is
        // adopted only for THIS episode of THIS show.
        identityEpisodeUrl = ep.url,
        episodeDurationMins = sessionEpisodeDurationMins,
        lastPlayedIdentity = sessionLastPlayed
    ))
}

/**
 * Local road (1.16.0, Downloads): play episodes already on this
 * device. The route ("playerlocal/{token}") carries no episode
 * argument — the request's startIndex says where playback opens —
 * so episode switching is INTERNAL: [currentIdx] moves and the
 * core is re-keyed onto the new episode, the same fresh-core
 * shape the other roads get from navigation. [onPlayEpisode] is
 * accepted for signature parity with the session road's wiring
 * and is deliberately NOT what drives switching (a navigation
 * round-trip to this same route could not name the episode).
 *
 * The loader never resolves anything: it hands the core one
 * [VideoLink] whose URL is the downloaded file itself (a saved
 * playlist.m3u8 keeps its .m3u8 name, so the core's Stage-2
 * typing routes it through the same HLS machinery a streamed
 * playlist uses) with the episode's subtitle files attached as
 * subtitle configurations by buildVideoMediaItem. No prefetch
 * keys, no next loader, no failover loader — PlayerCore's local
 * mode (see its localMode parameter) does the rest.
 */
@Composable
fun LocalPlayerScreen(
    token: String,
    episodeNumber: Int = -1,
    db: AppDatabase,
    onBack: () -> Unit,
    onPlayEpisode: (String, Int) -> Unit = { _, _ -> },
    onOpenSources: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {}
) {
    val req = remember(token) { LocalPlaybackStore.get(token) }
    if (req == null) {
        PlayerErrorView(
            stage = "Opening the player",
            reason = "This download session expired. Go back and pick the episode again.",
            onRetry = null,
            onBack = onBack,
            onOpenSources = onOpenSources,
            onOpenDiagnostics = onOpenDiagnostics
        )
        return
    }
    if (req.episodes.isEmpty()) {
        PlayerErrorView(
            stage = "Loading episodes",
            reason = "There are no downloaded episodes for this show on this device.",
            onRetry = null,
            onBack = onBack,
            onOpenSources = onOpenSources,
            onOpenDiagnostics = onOpenDiagnostics
        )
        return
    }
    // Where playback opens: an explicit episode number when a
    // caller named one and the downloads carry it, else the
    // request's own start index.
    var currentIdx by remember(token) {
        mutableStateOf(
            if (episodeNumber >= 0) {
                req.episodes.indexOfFirst { it.number == episodeNumber }
                    .takeIf { it >= 0 } ?: req.startIndex
            } else {
                req.startIndex
            }.coerceIn(0, req.episodes.lastIndex)
        )
    }
    val ep = req.episodes[currentIdx]
    val nextEp = req.episodes.getOrNull(currentIdx + 1)
    val prevEp = req.episodes.getOrNull(currentIdx - 1)
    key(currentIdx) {
        PlayerCore(PlayerCoreArgs(
            episodeLabel = "Episode ${ep.number}",
            title = req.title,
            sourceName = "Downloads",
            loader = {
                // The file itself is the link: a file:// URI the
                // core's local data source reads from disk. The
                // subtitle files ride as subtitle configurations
                // (buildVideoMediaItem), keyed by each file's own
                // name — the name the download saved it under is
                // the label the track list shows.
                val subs = mutableListOf<Pair<String, String>>()
                ep.subtitlePaths.forEachIndexed { i, p ->
                    val file = java.io.File(p)
                    val stem = file.nameWithoutExtension.ifBlank { "Subtitle ${i + 1}" }
                    val label = if (subs.any { it.first == stem }) {
                        "$stem ${i + 1}"
                    } else {
                        stem
                    }
                    subs += label to Uri.fromFile(file).toString()
                }
                LoadedLinks(
                    listOf(
                        VideoLink(
                            url = Uri.fromFile(java.io.File(ep.path)).toString(),
                            quality = "Downloaded",
                            headers = emptyMap(),
                            subtitleUrls = subs
                        )
                    )
                )
            },
            mediaId = req.mediaId,
            episodeNumber = ep.number,
            coverUrl = req.coverUrl,
            totalEpisodes = req.episodes.maxOfOrNull { it.number },
            db = db,
            onBack = onBack,
            onNext = nextEp?.let {
                { currentIdx += 1 }
            },
            onPrev = prevEp?.let {
                { currentIdx -= 1 }
            },
            onOpenSources = onOpenSources,
            onOpenDiagnostics = onOpenDiagnostics,
            episodeNumbers = req.episodes.map { it.number },
            onSelectEpisode = { n ->
                val idx = req.episodes.indexOfFirst { it.number == n }
                if (idx >= 0) currentIdx = idx
            },
            localMode = true
        ))
    }
}

/**
 * Direct Copy report on the error surface (1.23.25):
 * one tap copies the scrubbed Diagnostics report
 * built from THIS error — no hunting through
 * Diagnostics first. Label flips to Copied.
 */
@Composable
internal fun CopyReportButton(
    isTv: Boolean,
    sourceName: String,
    stage: String,
    summary: String,
    detail: String
) {
    val clipboard =
        androidx.compose.ui.platform.LocalClipboardManager
            .current
    var copied by remember(stage, summary, detail) {
        mutableStateOf(false)
    }
    OutlinedButton(
        onClick = {
            clipboard.setText(
                androidx.compose.ui.text.AnnotatedString(
                    com.xanyme.app.data.Diagnostics
                        .copyableReport(
                            com.xanyme.app.BuildConfig
                                .VERSION_NAME,
                            sourceName,
                            stage,
                            summary,
                            detail
                        )
                )
            )
            copied = true
        },
        modifier = Modifier.tvFocus(
            isTv,
            androidx.compose.foundation.shape
                .RoundedCornerShape(12.dp)
        )
    ) {
        Text(
            if (copied) "Copied" else "Copy report",
            color = Color.White
        )
    }
}

@Composable
internal fun PlayerErrorView(
    stage: String,
    reason: String,
    // For the direct Copy report button: the scrubbed
    // report is built from this error itself.
    sourceName: String = "",
    detail: String = "",
    onRetry: (() -> Unit)?,
    onBack: () -> Unit,
    onOpenSources: (() -> Unit)? = null,
    onOpenDiagnostics: (() -> Unit)? = null,
    // Second-domain Unlock door, when the stream
    // failure named a video-server host: the plain
    // label carries that host, and passing it retries
    // the same episode on the same source.
    unlockDoorLabel: String? = null,
    onUnlockDoor: (() -> Unit)? = null,
    // Door to the Quality/Server tab, where every
    // server lives (owner, 1.23.20: no server names
    // or per-server buttons on the loading/error
    // screen — plain couldn't-play + Retry here, the
    // servers themselves only inside the tab).
    onOpenServers: (() -> Unit)? = null,
    // In-player Change source door (1.23.29).
    onChangeSource: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val isTvLocal = remember { context.isTv() }
    // A failure that names sources (none installed, none working,
    // the source is down) gets a direct route to the Sources screen
    // with its guidance — never a dead end on a bare error.
    val sourceRelated = reason.contains("source", ignoreCase = true) ||
        stage.contains("source", ignoreCase = true)
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // TV safe margins (1.1.9): the column is a centred 78% of
        // the screen on TV — the 1.1.8 photo showed error lines
        // running off the TV's right edge, because a full-width
        // column with 32dp padding still lands text inside the
        // panel's overscan crop. Inside 78% + 48dp, every word is
        // on the visible glass.
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .then(if (isTvLocal) Modifier.fillMaxWidth(0.78f) else Modifier.fillMaxWidth())
                .padding(
                    horizontal = com.xanyme.app.ui.components.SafeMargins.margin(context, isTvLocal),
                    vertical = 32.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Couldn't play this episode.",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
            )
            // Plain words only (owner, 1.23.20): the
            // stage/reason can name servers and sources
            // ("No server answered — OkCDN: …") and none
            // of that belongs on this screen. The full
            // detail is saved in Diagnostics, one tap
            // below; servers live in the Server tab.
            Text(
                if (onOpenServers != null) {
                    "Try again, or choose a server " +
                        "from Quality."
                } else {
                    "Try again in a moment."
                },
                color = Color(0xFFCCCCCC),
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
            if (unlockDoorLabel != null && onUnlockDoor != null) {
                // The door on its own row: a long host label
                // must never squeeze Back/Retry off a phone
                // or a TV safe margin. It takes first focus
                // — it is the recovery this failure named.
                Row(modifier = Modifier.padding(top = 24.dp)) {
                    Button(
                        onClick = onUnlockDoor,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentStore.currentOnDark.color,
                            contentColor = AccentStore.onColorOnDark
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .tvClaimFocusUntilDelivered(isTvLocal)
                            .tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = AccentStore.onColorOnDark)
                    ) {
                        Text(
                            unlockDoorLabel,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            maxLines = 1, softWrap = false
                        )
                    }
                }
            }
            // Wraps instead of squeezing/overlapping on
            // a phone when every door is present.
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.padding(
                    top = if (unlockDoorLabel != null) 12.dp else 24.dp
                ),
                horizontalArrangement =
                    androidx.compose.foundation.layout
                        .Arrangement.Center
            ) {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                ) { Text("Back", color = Color.White) }
                if (onRetry != null) {
                    Spacer(modifier = Modifier.padding(8.dp))
                    Button(shape = RoundedCornerShape(12.dp), 
                        onClick = onRetry,
                        // Retry takes first focus when the accent
                        // Sources door isn't the one claiming it
                        // (1.2.0 sweep — this row previously gave a
                        // remote user no landing spot at all).
                        modifier = Modifier
                            .then(
                                if (unlockDoorLabel == null &&
                                    (onOpenSources == null || !sourceRelated)
                                ) {
                                    // 1.17.1 (Defect 5): claim
                                    // until DELIVERED — a single
                                    // shot left this screen's
                                    // buttons dead on the box.
                                    // The Unlock door above
                                    // claims first when present.
                                    Modifier.tvClaimFocusUntilDelivered(isTvLocal)
                                } else {
                                    Modifier
                                }
                            )
                            .tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = AccentStore.onColorOnDark)
                    ) { Text("Retry") }
                }
                if (onOpenServers != null) {
                    Spacer(modifier = Modifier.padding(8.dp))
                    OutlinedButton(
                        onClick = onOpenServers,
                        modifier = Modifier.tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) { Text("Servers", color = Color.White) }
                }
                if (onOpenSources != null && sourceRelated) {
                    Spacer(modifier = Modifier.padding(8.dp))
                    Button(
                        onClick = onOpenSources,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentStore.currentOnDark.color,
                            contentColor = AccentStore.onColorOnDark
                        ),
                        modifier = Modifier
                            .then(
                                if (unlockDoorLabel == null) {
                                    Modifier.tvClaimFocusUntilDelivered(isTvLocal)
                                } else {
                                    Modifier
                                }
                            )
                            .tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = AccentStore.onColorOnDark)
                    ) { Text("Open Sources list", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                }
                if (onChangeSource != null) {
                    Spacer(modifier = Modifier.padding(8.dp))
                    OutlinedButton(
                        onClick = onChangeSource,
                        modifier = Modifier.tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) { Text("Change source", color = Color.White) }
                }
                if (onOpenDiagnostics != null) {
                    Spacer(modifier = Modifier.padding(8.dp))
                    OutlinedButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) { Text("Report a problem", color = Color.White) }
                    Spacer(modifier = Modifier.padding(8.dp))
                    CopyReportButton(
                        isTv = isTvLocal,
                        sourceName = sourceName,
                        stage = stage,
                        summary = reason,
                        detail = detail
                    )
                }
            }
        }
    }
}

/** Unwraps a [Context] to its host [Activity], or null when the
 *  context chain has none (1.12.0: the phone player's full
 *  screen button needs the activity for orientation + system
 *  bars; no other screen in the app asks for it yet). */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * The ONE road that shows/hides the player's system bars.
 * Hiding is immersive with transient-by-swipe, so a swipe
 * still brings the bars back briefly and the system puts
 * them away again; showing is the plain restore the
 * non-fullscreen player and the dispose path rely on.
 */
private fun applyPlayerSystemBars(
    activity: Activity,
    view: android.view.View,
    hideBars: Boolean
) {
    val controller =
        WindowInsetsControllerCompat(activity.window, view)
    if (hideBars) {
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat
                .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}

/**
 * ONE volume, 0-200% (1.23.22), as a fraction 0f..2f
 * (1f = 100%, the default). At or below 100% the leg is
 * the player's own volume; above 100% the player stays
 * at full and a LoudnessEnhancer adds gain linearly to
 * +6 dB (600 mB) at 200%. State keeps the panel's two
 * legs (volumeLevel = player leg 0f..1f, boostMb = gain
 * leg) so the Audio/Player percent control and the
 * swipe read and write the same one volume; the stored
 * prefs keep their old keys and shapes. Pure helpers so
 * the mapping is unit-testable.
 */
internal fun unifiedVolumeGainMb(unifiedFraction: Float): Int {
    if (!unifiedFraction.isFinite()) return 0
    val above = (unifiedFraction.coerceIn(0f, 2f) - 1f)
        .coerceAtLeast(0f)
    return (above * 600f + 0.5f).toInt().coerceIn(0, 600)
}

/** The player.volume leg of the unified volume. */
internal fun unifiedVolumePlayerFraction(
    unifiedFraction: Float
): Float = if (unifiedFraction.isFinite()) {
    unifiedFraction.coerceIn(0f, 1f)
} else {
    1f
}

/**
 * The two stored legs read back as one unified fraction
 * (for the swipe's starting point): boost present means
 * the player leg is full and the percent rides the gain.
 */
internal fun unifiedVolumeFraction(
    volumeLevel: Float,
    boostMb: Int
): Float = if (boostMb > 0) {
    (1f + boostMb.coerceIn(0, 600) / 600f).coerceIn(1f, 2f)
} else if (volumeLevel.isFinite()) {
    volumeLevel.coerceIn(0f, 1f)
} else {
    1f
}

/** Bandwidth-only master row (height never stated,
 *  pin identity negative kbps): the supported video
 *  track whose stated bitrate EXACTLY equals the
 *  row's, for pinning on the MASTER stream — never a
 *  bare variant URL and never the nearest bitrate,
 *  which played a different track than tapped
 *  (review blocker). Null when no exact supported
 *  track has landed yet; the caller waits unclaimed
 *  instead of substituting. */
internal fun exactVideoTrackByBitrate(
    tracks: Tracks?,
    bitrate: Int
): Pair<Tracks.Group, Int>? {
    if (bitrate <= 0) return null
    val candidates = tracks?.groups
        ?.filter { it.type == C.TRACK_TYPE_VIDEO }
        ?.flatMap { g ->
            (0 until g.length)
                .filter { g.isTrackSupported(it) }
                .map { g to it }
        }.orEmpty()
    if (candidates.size <= 1) return null
    return candidates.firstOrNull { (g, track) ->
        g.getTrackFormat(track).bitrate == bitrate
    }
}

/** Phone seek strip: finger x -> episode fraction. */
internal fun seekFractionForX(xPx: Float, widthPx: Float): Float =
    if (widthPx <= 0f || !xPx.isFinite()) {
        0f
    } else {
        (xPx / widthPx).coerceIn(0f, 1f)
    }

/**
 * Player entry arguments (1.23.38 crash split).
 * PlayerCore used to take these 31 parameters
 * directly; with hundreds of captured locals its
 * dex method needed 466+ registers and ART
 * rejected it with VerifyError on play. The
 * arguments now ride in one holder, the state and
 * local functions live in [PlayerController], the
 * unlock effects in [PlayerUnlockEffect] and the
 * UI in [PlayerContent] — no method captures the
 * union any more.
 */
internal data class PlayerCoreArgs(
    val episodeLabel: String,
    val title: String,
    val loader: suspend () -> LoadedLinks,
    val mediaId: Int?,
    val episodeNumber: Int,
    val coverUrl: String?,
    val totalEpisodes: Int?,
    val db: AppDatabase,
    val onBack: () -> Unit,
    val onNext: (() -> Unit)?,
    val onPrev: (() -> Unit)?,
    val onOpenSources: () -> Unit = {},
    val sourceName: String? = null,
    val nextSourceLoader: (suspend () -> LoadedLinks?)? = null,
    val autoFailover: Boolean = false,
    val onOpenDiagnostics: () -> Unit = {},
    val nextLoader: (suspend () -> LoadedLinks)? = null,
    val currentPrefetchKey: String? = null,
    val nextPrefetchKey: String? = null,
    val episodeNumbers: List<Int> = emptyList(),
    val onSelectEpisode: ((Int) -> Unit)? = null,
    val localMode: Boolean = false,
    val verifiedTotalEpisodes: Int? = null,
    val sourceOptions: List<PlayerSourceOption> = emptyList(),
    val activeSourceKey: String? = null,
    val switchLoader: (suspend (String, String?) -> SourceSwitchOutcome)? = null,
    val identityEpisodeUrl: String = "",
    val intentIdentityOverride: String? = null,
    val episodeDurationMins: Int? = null,
    val lastPlayedIdentity: LastPlayedIdentity? = null,
    val onSourcesPanelOpen: (suspend () -> Unit)? = null
)

/**
 * Player state + behaviour holder (1.23.38).
 * Every former PlayerCore local is a field here
 * (snapshot state delegates keep recomposition
 * semantics) and every former local function is a
 * method, so lambdas and effects capture this one
 * object instead of hundreds of variables.
 * [args] and [context] are refreshed by PlayerCore
 * on every recomposition, so callbacks always see
 * the latest caller values.
 */
internal class PlayerController(
    var args: PlayerCoreArgs,
    var context: Context,
    val scope: kotlinx.coroutines.CoroutineScope
) {
    val prefs = 
        android.preference.PreferenceManager.getDefaultSharedPreferences(context)

    var videos by  mutableStateOf<List<VideoLink>>(emptyList())

    var currentIndex by  mutableStateOf(0)

    // Links already played from the CURRENT link set
    // (1.22.9 fresh review): the failover ladder walks the
    // untried ones — forward first, then wrapping to the
    // earlier ones a manual mid-list pick skipped — and
    // only then the next source. Reset whenever the link
    // set is replaced (Stage 2 / source failover / switch);
    // prepare() marks the link it actually plays.
    var triedLinkIndices by 
        mutableStateOf<Set<Int>>(emptySet())

    var loading by  mutableStateOf(true)

    var loadError by  mutableStateOf<StageException?>(null)

    var streamError by  mutableStateOf<String?>(null)

    // Stall watchdog state (1.17.3): the last position the
    // ticker saw, when progress last ADVANCED
    // (elapsedRealtime), and whether the watchdog already
    // fired for the current stall — it fires once per stall
    // and re-arms when progress resumes or a fresh link is
    // prepared.
    var stallLastPositionMs by  mutableLongStateOf(-1L)

    var stallLastAdvanceAtMs by  mutableLongStateOf(0L)

    var stallFired by  mutableStateOf(false)

    // Black-stream first-frame watchdog (Patch B):
    // prepare stamp + accumulated owed-picture wait +
    // rendered flag, reset by every prepare(). Audio
    // advancing never clears it — only a rendered
    // first frame does. Buffering ms accumulate beside
    // it for the Diagnostics prepare->first-frame
    // record (evidence, no invented caps).
    var firstFramePrepareAtMs by 
        mutableLongStateOf(0L)

    var firstFrameWaitedMs by 
        mutableLongStateOf(0L)

    var firstFrameRendered by 
        mutableStateOf(false)

    var firstFrameFired by  mutableStateOf(false)

    // Accumulated PLAYING ms since the first frame
    // (review fix): the details-fill time fallback's
    // clock. The position ticker adds its 500 ms
    // while the player is actually playing after a
    // rendered first frame; paused/buffering time
    // never counts. Reset by every fresh prepare.
    var detailsPlayingMs by 
        mutableLongStateOf(0L)

    var watchdogState by  mutableStateOf(PlaybackWatchdogState())

    var autoPendingFallbacks by  mutableStateOf(0)

    // Same-link sniff-retry budget is PER LINK
    // (1.23.33): keyed by resolve generation +
    // index + URL, so two retries spent on one
    // link never leave every later link in the
    // session with a dead budget. A new link (or
    // a fresh resolve) re-arms its own two.
    var sameLinkRetryCount by  mutableStateOf(0)

    var sameLinkRetryKey by 
        mutableStateOf("")

    var donorPickBusySlot by  mutableStateOf<String?>(null)

    var donorNoFilesSlot by  mutableStateOf<Pair<String, String>?>(null)

    var donorNoFilesMessage by  mutableStateOf<String?>(null)

    var manifestTick by  mutableStateOf(0)

    var bufferingAccumMs by 
        mutableLongStateOf(0L)

    var bufferingSinceMs by 
        mutableLongStateOf(0L)

    var retryTick by  mutableStateOf(0)

    var isPlaying by  mutableStateOf(false)

    var buffering by  mutableStateOf(false)

    // Play intent (exoPlayer.playWhenReady) as state:
    // buffering alone does not say the viewer wants
    // playback — pausing mid-buffer leaves STATE_
    // BUFFERING with no intent, and consumers that
    // hold the screen awake must tell the two apart.
    // Mirrored by onPlayWhenReadyChanged below; a
    // fresh player starts with no intent.
    var playIntent by  mutableStateOf(false)

    var positionMs by  mutableLongStateOf(0L)

    var durationMs by  mutableLongStateOf(0L)

    // Exact duration from saved progress (a previous watch
    // of this episode), when the live player has not
    // reported one yet — external handoff fallback.
    var savedDurationMs by  mutableLongStateOf(0L)

    var controlsVisible by  mutableStateOf(true)

    // Patch C seek scrub (phone): while scrubbing the
    // slider shows the finger's fraction + time bubble
    // and the seek commits only on release; auto-hide
    // never fires mid-scrub (effect below).
    var seekScrubbing by  mutableStateOf(false)

    var seekScrubFraction by 
        mutableStateOf<Float?>(null)

    // Patch C double-tap landing on the chrome itself:
    // the first tap shows the controls immediately, so
    // a fast second tap at the centre can land on the
    // play/skip doors instead of the gesture layer.
    // Those doors check this stamp: inside the
    // double-tap window after a tap that SHOWED the
    // chrome, they act (pause/seek) and put the chrome
    // back away — no chrome left flashing.
    var lastTapToggleMs by  mutableLongStateOf(0L)

    var preTapControlsVisible by 
        mutableStateOf(true)

    fun consumeDoubleTapChromeRestore() {
        if (!preTapControlsVisible &&
            System.currentTimeMillis() - lastTapToggleMs <=
            PLAYER_DOUBLE_TAP_WINDOW_MS + 50L
        ) {
            controlsVisible = false
            lastTapToggleMs = System.currentTimeMillis()
        }
    }
    // Show-tap disarm (1.23.22): the tap that SHOWS the
    // chrome must not arm double-tap seek — a fast second
    // tap aimed at the seek bar used to land as +10s
    // instead. While this stamp is set, the gesture
    // overlay's double-tap is disabled (the second tap is
    // a plain toggle); it clears just past the double-tap
    // window. A genuine double-tap's chrome restore does
    // NOT set it (see onSetControls), so accumulating
    // +10/+20s taps keep working.
    var doubleTapRearmAtMs by  mutableLongStateOf(0L)

    var inPip: Boolean = false
    // 1.22.2: any remote key is interaction — it restarts
    // the 5 s auto-hide clock (navigating the pills used
    // to hide the chrome mid-travel).
    var controlsTick by  mutableStateOf(0)

    // Panel activity (1.22.8): any key (root preview) or
    // touch inside an open panel restarts the 15 s panel
    // auto-close — browsing a panel must not close it
    // mid-choice on either face.
    var panelActivityTick by  mutableStateOf(0)

    val lastPanelActivityMs =  longArrayOf(0L)

    val lastPanelCloseMs =  longArrayOf(0L)

    // Throttle root-level activity ticks so D-pad scrolling never
    // recomposes the whole PlayerScreen on every keypress.
    fun reportPanelActivity() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastPanelActivityMs[0] >= 2_000L) {
            lastPanelActivityMs[0] = now
            panelActivityTick++
        }
    }
    // Per-show playback speed (Round 1): a speed chosen while
    // watching a show is remembered FOR THAT SHOW (the
    // player_sub_pref_$mediaId precedent) and restored when it
    // plays again; shows never set ride the global player_speed.
    var showSpeedKey = args.mediaId?.let { "player_speed_$it" }
    var speed by 
        mutableStateOf(
            if (showSpeedKey != null && prefs.contains(showSpeedKey)) {
                prefs.getFloat(showSpeedKey, 1f)
            } else {
                prefs.getFloat(PlayerPrefs.KEY_SPEED, 1f)
            }
        )

    var settingsOpen by  mutableStateOf(false)

    // Which panel section a quick door asked to open expanded
    // (1.5.0): "audio" / "subs" from the bottom bar's quick
    // doors; null from the gear (the panel's resting shape).
    var settingsSection by  mutableStateOf<String?>(null)

    // Phone switcher door actually showing (gate
    // P1-4): tab taps move the panel's local door
    // without touching settingsSection, so the drain
    // upgrade + pending refresh key off this too.
    var sheetDoor by  mutableStateOf<String?>(null)

    // Full screen (1.12.0, phone only): the bottom bar's button
    // flips this; the effect below it drives the activity's
    // orientation and the system bars. There was no fullscreen
    // mechanism before — rotating the phone by hand was the
    // only way, and the owner called that "very bad".
    // 1.18.2 (owner): Play goes straight to fullscreen
    // video on phone. TV unaffected (effect gates !isTv).
    // 1.18.3: keyed on the episode — every play starts
    // fullscreen again, even when this core is reused for
    // the next episode (local road) or a fresh play after
    // backing out of one the viewer had un-fullscreened.
    var fullScreen by 
        mutableStateOf(!context.isTv())

    // Player settings + tracks (1.1.6): the stream's real track
    // list, refreshed on every onTracksChanged; the separate-file
    // audio pick (-1 = the video's own audio, >= 0 = an index into
    // the current link's audioUrls); and the persisted appearance /
    // resize / subtitle choices from PlayerPrefs.
    var tracks by  mutableStateOf<Tracks?>(null)

    var audioPick by  mutableStateOf(-1)

    // Dub label = playback (fresh-review fix): picking a
    // Dub-labelled server auto-picks its dub audio track;
    // picking Soft/Hard returns to the original audio.
    // [serverAudioIntent] carries that intent into
    // onTracksChanged, where embedded tracks first exist;
    // [manualAudioThisSession]/[manualAudioLang] remember a
    // deliberate Audio-menu pick, which outranks the
    // Soft/Hard return (and names the dub language a Dub
    // pick should prefer). Auto-picks never write per-show
    // memory, so switch-back is clean.
    var serverAudioIntent by  mutableStateOf<String?>(null)

    // Typed newest-wins audio intent (1.23.25).
    var audioIntentRevision by 
        mutableLongStateOf(0L)

    var typedAudioIntent by 
        mutableStateOf<AudioIntent?>(null)

    var audioWatchdogKey by 
        mutableStateOf("")

    var manualAudioThisSession by  mutableStateOf(false)

    var manualAudioLang by  mutableStateOf<String?>(null)

    // Same session truth for subtitles: a deliberate pick
    // this session outranks the protected remembered
    // subtitle choice when a Quality pick records intent.
    var manualSubtitleThisSession by 
        mutableStateOf(false)

    // Remembered hoster+quality (1.23.18): a manual
    // pick is queued here and saved ONLY when that
    // exact link renders its first frame — a pick that
    // fails over never becomes the show's memory.
    var pendingManualIntent by 
        mutableStateOf<Pair<VideoLink, String>?>(null)

    var subSize by  mutableStateOf(prefs.getInt(PlayerPrefs.KEY_SUB_SIZE, 1))

    // Read in composition (1.22.7): a subtitle colour/preset
    // or player-background pick recomposes the core so the
    // AndroidView update re-applies the caption style and
    // the backdrop at once, even while paused (Patch D).
    var subColorName =
        com.xanyme.app.ui.theme.AppearanceStore.subtitleColorName
    var subPresetValue =
        com.xanyme.app.ui.theme.AppearanceStore.subtitlePreset
    var playerBgValue =
        com.xanyme.app.ui.theme.AppearanceStore.playerBackground
    var subPos by  mutableStateOf(prefs.getInt(PlayerPrefs.KEY_SUB_POSITION, 1))

    var resizePref by  mutableStateOf(prefs.getInt(PlayerPrefs.KEY_RESIZE, 0))

    // Per-show track memory (1.2.0, hygiene R5): a subtitle or
    // audio choice made while watching a show is remembered FOR
    // THAT SHOW and re-applied when the show plays again; the
    // global PlayerPrefs value remains the default for shows
    // without a memory. AniList plays keep the shipped id key;
    // source-only plays now key by the same stable identity as
    // the Quality intent, so an audio-only or subtitle-only
    // pick (before any Quality pick) is remembered per-show
    // instead of forgotten next episode. No safe identity
    // (blank title, no id) = no key, never a shared bucket.
    var showSubKey = perShowTrackPrefsKey(
        "sub", args.mediaId, args.intentIdentityOverride, args.title
    )
    var showAudioKey = perShowTrackPrefsKey(
        "audio", args.mediaId, args.intentIdentityOverride, args.title
    )
    var subPref by 
        mutableStateOf(
            (showSubKey?.let { prefs.getString(it, null) }
                // Patch A: subtitles were Off when this
                // show last played and no per-show manual
                // pref says otherwise — resume stays Off.
                ?: args.lastPlayedIdentity
                    ?.takeIf { it.subtitleMode == "off" }
                    ?.let { "off" }
                ?: prefs.getString(PlayerPrefs.KEY_SUB_PREF, "auto")) ?: "auto"
        )

    var appliedSubPrefKey by  mutableStateOf<String?>(null)

    // Second subtitles (simple on-demand): a stated
    // subtitle file parsed locally, second line only;
    // primary track/selection never touched. Per show.
    var secondarySubLabel by 
        mutableStateOf(
            prefs.getString(
                "secondary_sub_" + (args.mediaId ?: 0), "Off"
            ) ?: "Off"
        )

    var secondaryCues by 
        mutableStateOf<List<SecondaryCue>>(emptyList())

    var subTwinAttempt by  mutableStateOf(0)

    var subHealAttempts by  mutableStateOf(0)

    // Cue heal (1.22.15, row 128): selection is not cues. A
    // selected text track that produces ZERO cues while the
    // video actually plays for the watch window is swapped
    // for its twin / next language, capped per prepared
    // item; tried tracks never repeat. Reset in prepare()
    // and on a manual subtitle pick; Off and hard-sub
    // servers never heal (text stays disabled there).
    var cueHealAttempts by  mutableStateOf(0)

    var cueTriedTrackKeys by 
        mutableStateOf<Set<String>>(emptySet())

    var cueSeenTrackKey by  mutableStateOf<String?>(null)

    var cueWatchTrackKey by  mutableStateOf<String?>(null)

    // Accumulated PLAYING (episode) time with zero cues for
    // the watched track (reviewer P1-2), the last ticker
    // instant it was accumulated at, and the position then —
    // together they tell honest playback from a seek, which
    // restarts the accumulation. Paused/buffering ticks
    // accumulate nothing.
    var cueWatchAccumMs by  mutableLongStateOf(0L)

    var cueWatchLastTickMs by  mutableLongStateOf(0L)

    var cueWatchLastPositionMs by  mutableLongStateOf(-1L)

    // Diagnostics text-track record de-dupe (row 128): one
    // record per link + track set + selection, so a heal or
    // manual switch records its new selection as evidence.
    var textTrackDiagKey by  mutableStateOf<String?>(null)

    // No-subtitle player note (1.22.16): shown once per
    // link (episode + url + index) after the settle window
    // of actual playing with zero text tracks; the watch
    // pair is the settle clock. Off/hard never consume the
    // once-key, so turning subtitles on later on the same
    // link still earns the note. Re-preparing the same
    // link (audio pick) does not repeat it.
    var noSubNoteLinkKey by  mutableStateOf<String?>(null)

    var noSubWatchLinkKey by  mutableStateOf<String?>(null)

    var noSubWatchSinceMs by  mutableLongStateOf(0L)

    // Dead-track player note (1.22.16): once per selected
    // track key when the cue heal finds no alternate (or
    // its cap is spent) — the heal's Diagnostics line
    // alone left the viewer staring at a silent picture.
    var cueDeadNoteTrackKey by 
        mutableStateOf<String?>(null)

    // Deferred subtitle note (reviewer P1): a no-subtitle /
    // dead-track / cue-heal note earned while a panel, the
    // lock, PiP, loading, an error or the resume prompt
    // covers the picture must not fire into the cover and
    // consume its once-key unseen. It waits here (key to
    // text; the key names its kind for delivery checks)
    // and shows when the picture is clear. A fresh prepare
    // or a manual subtitle pick supersedes it.
    var pendingSubtitleNote by 
        mutableStateOf<Pair<String, String>?>(null)

    // Tracks-ready settle (reviewer P1): an early Tracks
    // update can carry NO groups at all — that is "not
    // reported yet", never "this stream has no subtitles".
    // The panel may only claim an empty list once groups
    // exist, or once the stream has PLAYED the settle
    // window with groups still empty (the no-subtitle
    // note's own evidence bar). Keyed per link; prepare()
    // resets it, so a re-prepare never inherits readiness.
    var tracksSettledLinkKey by 
        mutableStateOf<String?>(null)

    var tracksSettleWatchKey by 
        mutableStateOf<String?>(null)

    var tracksSettleSinceMs by  mutableLongStateOf(0L)

    var appliedAudioKey by  mutableStateOf<String?>(null)

    // Preferred track languages (1.3.0, C5): the Settings-level
    // defaults, consulted at episode start under the per-show
    // memory (a per-show track/off choice wins outright; under
    // Auto the subtitle preference still picks the language,
    // 1.22.13). Read once per player open.
    val prefSubLang =  prefs.getString(PlayerPrefs.KEY_SUB_LANG, "") ?: ""

    val prefAudioLang =  prefs.getString(PlayerPrefs.KEY_AUDIO_LANG, "") ?: ""

    // Autoplay next episode (Settings switch, 1.6.0): read once
    // per player open, like the language prefs above. Default
    // TRUE is the shipped behaviour — the up-next card counts
    // down and auto-advances. When off, the card is shown with
    // its countdown already stopped (see the STATE_ENDED site),
    // so it stays as a manual Play-now door and never advances
    // on its own.
    var prefAutoplayNext by  mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, true))

    // Auto-skip (Round 1): read once per player open, like the
    // autoplay switch above. Default off = manual pill only.
    // Separate OP/ED auto-skip (1.22.5); each defaults to
    // the legacy combined switch so existing viewers keep
    // their behaviour until they split it.
    var prefAutoSkipOp by  mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_AUTO_SKIP_OP, prefs.getBoolean(PlayerPrefs.KEY_AUTO_SKIP, false)))

    var prefAutoSkipEd by  mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_AUTO_SKIP_ED, prefs.getBoolean(PlayerPrefs.KEY_AUTO_SKIP, false)))

    // Skip mode (Patch F3): Button / Auto / Auto once /
    // Off. The OP/ED switches above still choose which
    // segments auto applies to; Off hides the pill too.
    var prefSkipMode by 
        mutableStateOf(PlayerPrefs.skipMode(prefs))

    // Picture in picture (1.22.5): the action itself is
    // built after exoPlayer exists (aspect from the real
    // video size); see pipAction below.
    fun autoSkipFor(type: String?): Boolean {
        if (prefSkipMode != PlayerPrefs.SKIP_MODE_AUTO &&
            prefSkipMode != PlayerPrefs.SKIP_MODE_AUTO_ONCE
        ) {
            return false
        }
        return when (type) {
            "op", "mixed-op" -> prefAutoSkipOp
            "ed", "mixed-ed" -> prefAutoSkipEd
            else -> prefAutoSkipOp && prefAutoSkipEd
        }
    }
    // Skip times (1.3.0, Part B): the episode's raw AniSkip
    // results; length-matching against the real duration happens
    // where the intervals are read (the duration is only known
    // once the stream reports it).
    var skipRaw by  mutableStateOf<List<com.xanyme.app.data.RawSkip>>(emptyList())

    // Whether the skip pill held focus when its interval ended —
    // its exit then hands focus to the seek bar explicitly
    // instead of letting it die with the pill (the focus-death
    // family the 1.2.1 anchor repair closed for the controls).
    var skipPillFocused by  mutableStateOf(false)

    // The last interval the pill showed: its exit animation
    // keeps rendering it after the play head leaves the
    // interval (the live value is already null by then).
    var lastSkip by  mutableStateOf<com.xanyme.app.data.SkipInterval?>(null)

    // 1.22.10 skip auto window (10 s from segment start).
    var skipAutoWindow by  mutableStateOf(false)

    var skipWindowKey by  mutableStateOf<String?>(null)

    val skipGate =  FocusGate()

    val seekGate =  FocusGate()

    // TV top row (1.22.9): Lock/Fit/Speed live above the
    // seek bar, reached by Up from it (Option A layout);
    // the requester is shared so seek-Up and the top row's
    // restorer name the same node.
    val topRowRequester =  FocusRequester()

    // Stream failover (1.1.7): when a merged separate-audio playback
    // dies, it gets ONE automatic retry as the plain video before
    // anything is shown as an error; when a video link itself dies,
    // the player walks to the next link the source returned. A
    // transient note over the picture says what it did.
    var mergeFallbackUsed by  mutableStateOf(false)

    // Heard-audio retry (1.22.64 AnimeX): merged
    // audio that already played is not false —
    // one same-link retry before any fallback.
    // Reset with mergeFallbackUsed on every new
    // link/server/audio pick (1.22.66): a retry
    // spent on an earlier server must not deny
    // the next server its heard-audio retry.
    var mergeHeardRetryUsed by 
        mutableStateOf(false)

    var playerNote by  mutableStateOf<String?>(null)

    // Second-domain Unlock door for THIS episode: set
    // when a stream failure's marker named a video-server
    // host (the bridge records it; an effect below adopts
    // it). Non-blocking by design — failover playback
    // continues beside it, the error views carry it as a
    // button, and ignoring it costs nothing. Cleared
    // when its unlock finishes and the same-source retry
    // starts; a fresh marker failure records a fresh
    // door, but the panel never reopens by itself.
    var unlockDoor by 
        mutableStateOf<
            com.xanyme.app.data.SourceWebUnlock.VideoServerDoor?
        >(null)

    // True when the door was adopted while its own
    // source was already playing (the Dub-drain door
    // beside working Sub playback): that door stands
    // until tapped — playing success clears a door
    // only when the source STARTS playing after the
    // failure that earned it (reviewer P1).
    var unlockDoorBesidePlayback by 
        mutableStateOf(false)

    // Unlock player release (Patch 4): opening Unlock
    // pauses AND releases Media3 (decoder claim
    // unproven, RAM/decoder pressure on low boxes is
    // real either way), so the link/place to restore
    // on a cancel is parked here. A finished unlock
    // retries the same episode/server/quality instead
    // and never restores the parked link.
    var unlockRestoreLink by 
        mutableStateOf<VideoLink?>(null)

    var unlockRestorePosMs by 
        mutableStateOf(0L)

    var unlockRetryStarted by 
        mutableStateOf(false)

    // Brief seek note (1.22.12, row 107): hidden-controls
    // Left/Right seek shows "-10s  12:34" for ~1.4 s while
    // the controls stay hidden. Tick-keyed so repeat
    // presses restart the brief window.
    var seekNote by  mutableStateOf<String?>(null)

    var seekNoteTick by  mutableStateOf(0)

    // Stream-typing recovery (1.1.9): per-link retry bookkeeping.
    // A link whose bytes defeat the extractors gets ONE retry typed
    // as HLS; a link that DECLARED a format (its URL names .m3u8 /
    // .mpd) and still fails gets ONE retry untyped — then the walk
    // moves on. Indices reset whenever the link set changes.
    var hlsRetriedIndex by  mutableStateOf(-1)

    var untypedRetriedIndex by  mutableStateOf(-1)

    // What the CURRENT prepare typed its link as, so ready
    // can learn a proved hidden-HLS shape and a format
    // failure can evict a wrong lesson. Set by prepare()
    // itself — every road (failover, switch, retry) is
    // covered, and none of them writes the viewer's
    // remembered audio/quality/subtitle intent.
    var preparedMimeOverride by 
        mutableStateOf(
            com.xanyme.app.data.StreamTyping.MimeOverride.AUTO
        )

    var preparedLinkUrl by  mutableStateOf("")

    var streamSniffRetriedIndex by  mutableStateOf(-1)

    var headerRetriedIndex by  mutableStateOf(-1)

    var cleanSubtitleUrls by  mutableStateOf<Set<String>>(emptySet())

    // Cross-source failover state (1.1.9): the source name to
    // credit in notes/diagnostics (seeded from the caller, then
    // tracked locally as failovers land), and whether the error
    // view should offer a manual switch. Repeat failovers need no
    // gate flag: the caller's loader excludes every source already
    // tried, so each attempt moves forward and the well runs dry
    // exactly when no source is left.
    var activeSourceName by  mutableStateOf(args.sourceName)

    // The serving source/episode identity of the CURRENT
    // link set (reviewer P1): late hoster arrivals merge
    // into Quality only when both match — a download or
    // another episode's background answer never lands in
    // this episode's list.
    var servingSourceId by  mutableStateOf(0L)

    var servingEpisodeUrl by  mutableStateOf("")

    // Patch A: the serving show's own URL/title beside
    // the source/episode identity — the last-played
    // record written on first frame names all of them.
    var servingAnimeUrl by  mutableStateOf("")

    var servingAnimeTitle by  mutableStateOf("")

    // Remembered quality types (1.22.11, row 98): types
    // the embedded tracks proved at play time, per
    // source+server, so a later episode's unmarked rows
    // can still say Soft/Dub honestly. Written below,
    // only from embedded evidence.
    var rememberedQualityTypes by 
        mutableStateOf(
            parseQualityTypeMemory(
                prefs.getString("player_quality_type_memory", null)
            )
        )

    // Per-show playback intent (manual Quality choice) and
    // subtitle proof memory. Intent identity is stable per
    // show (AniList id, or source+show for source-only
    // plays); a show with no intent rides the global
    // preferred type, hard-sub by default.
    var intentIdentity = playbackIntentIdentity(
        args.mediaId, args.intentIdentityOverride, args.title
    )
    var intentPrefsKey = 
        playbackIntentPrefsKey(intentIdentity)

    var playbackIntent by 
        mutableStateOf(
            parsePlaybackIntent(prefs.getString(intentPrefsKey, null))
        )

    var subtitleProofMemory by 
        mutableStateOf(
            parseSubtitleProofMemory(
                prefs.getString("player_subtitle_proof_memory", null),
                System.currentTimeMillis()
            )
        )

    // Subtitle format hardening state: sniffed MIME
    // corrections per link+subtitle index, files already
    // sniffed, formats proved by sniff/cues, alternate-parser
    // attempts, and the per-episode subtitle server-fallback
    // cap. None of this writes the viewer's intent.
    var subtitleMimeOverrides by 
        mutableStateOf<Map<String, String>>(emptyMap())

    var subtitleSniffedKeys by 
        mutableStateOf<Set<String>>(emptySet())

    var subtitleFormatProvedKeys by 
        mutableStateOf<Set<String>>(emptySet())

    var subtitleParserRetryCounts by 
        mutableStateOf<Map<String, Int>>(emptyMap())

    var subtitleServerFallbacks by  mutableStateOf(0)

    var subtitleCheckingNoteKey by 
        mutableStateOf<String?>(null)

    var showSourceOffer by  mutableStateOf(false)

    var pendingSeekMs by  mutableLongStateOf(0L)

    // The carried place (1.22.42): prepare() records
    // the start it was handed, so a server/audio/
    // subtitle change buffering toward the middle can
    // never hand External (or the next change) the
    // 0–4 s live head of the new stream.
    var carriedPlaceMs by  mutableLongStateOf(0L)

    var externalResumeAtLaunchMs by 
        mutableLongStateOf(0L)

    var watchedMarked by 
        mutableStateOf(false)

    // History write throttle (1.23.17 review): first
    // persist writes, then at most once a minute or
    // when a blank title becomes real — no 5s write
    // churn / Flow invalidation during playback.
    var lastHistoryWriteMs by 
        mutableLongStateOf(0L)

    var lastHistoryTitle by 
        mutableStateOf("")

    // External player: the Settings choice, read once when
    // this episode's core opens (each episode gets a fresh
    // core, so "ask" asks every episode and "external"
    // hands every episode over). The decision flag keeps a
    // Retry or a return from the other player from asking /
    // launching again for the SAME episode; the settings
    // panel's "Open in external player" row stays available
    // either way.
    // An external-finish auto-advance (any mode, P1
    // 1.22.40) carries the external choice into this
    // episode exactly once; otherwise the Settings
    // mode stands.
    val playerChoice = 
        if (ExternalPlayer.consumeContinueExternal(args.mediaId)) {
            ExternalPlayer.MODE_EXTERNAL
        } else {
            ExternalPlayer.mode(prefs)
        }

    // Resolution variant pick (Quality panel): 0 = Auto
    // (adaptive best, the default), else the manual height
    // (1080/720/480…), remembered across episodes/servers
    // and landed on the nearest height a new master offers
    // (nearestVariantHeight). Applied as a video
    // TrackSelectionOverride; prepare() clears the override
    // so it can never pin a dead group from the old stream,
    // and the effect beside the options re-applies it once
    // per link when the new track list lands.
    var variantManualHeight by 
        mutableStateOf(
            prefs.getInt("player_variant_height", 0)
                .coerceAtLeast(0)
        )

    var appliedVariantLinkKey by 
        mutableStateOf<String?>(null)

    // Exact bitrate of a manifest tap on THIS link
    // (review blocker): the tap pins that exact track,
    // never the nearest bitrate. Scoped to the link it
    // was tapped on; a new link rides the remembered
    // height road again.
    var variantManualBitrate by 
        mutableStateOf(0)

    var variantManualBitrateLinkKey by 
        mutableStateOf<String?>(null)

    // Height the exact bitrate was tapped at; 0 =
    // bitrate-only tap (height never stated).
    var variantManualBitrateHeight by 
        mutableStateOf(0)

    lateinit var externalDecisionMadeState: androidx.compose.runtime.MutableState<Boolean>
    var externalDecisionMade: Boolean
        get() = externalDecisionMadeState.value
        set(value) { externalDecisionMadeState.value = value }
    // Patch 2: Ask is ONE ask (the player picker, which
    // also offers Watch in Xanyme) and the dead
    // pre-launch Hard/Soft/Dub dialog is removed — it
    // was never opened. External hands over the
    // Details/Quality-selected stream directly.
    var externalReturnAskOpen by  mutableStateOf(false)

    var externalMessage by  mutableStateOf<String?>(null)

    var externalMessagePlaysInternal by 
        mutableStateOf(false)

    lateinit var externalAwaitingReturnState: androidx.compose.runtime.MutableState<Boolean>
    var externalAwaitingReturn: Boolean
        get() = externalAwaitingReturnState.value
        set(value) { externalAwaitingReturnState.value = value }
    // Set by the resolve-stage failover (which runs before
    // launchExternalPlayer is declared) when the first
    // source fails and the external choice is still owed;
    // an effect below performs the launch.
    var externalLaunchPending by  mutableStateOf(false)

    lateinit var externalLaunchedAtMsState: androidx.compose.runtime.MutableLongState
    var externalLaunchedAtMs: Long
        get() = externalLaunchedAtMsState.value
        set(value) { externalLaunchedAtMsState.value = value }
    lateinit var externalDroppedHeadersState: androidx.compose.runtime.MutableState<Boolean>
    var externalDroppedHeaders: Boolean
        get() = externalDroppedHeadersState.value
        set(value) { externalDroppedHeadersState.value = value }
    // Row 184: subtitle download for the handoff is in
    // flight (double-tap must not launch twice), and the
    // internal player was STOPPED for the handoff (pause
    // alone kept buffering/decoding behind VLC — the lag),
    // so a return/blocked road must re-prepare the link.
    var externalPreparing by  mutableStateOf(false)

    // Prepare token: a source switch (or a newer handoff)
    // invalidates an in-flight external prepare, so a stale
    // launch can never fire for a link no longer playing.
    var externalPrepareToken by  mutableStateOf(0)

    lateinit var externalStoppedInternalState: androidx.compose.runtime.MutableState<Boolean>
    var externalStoppedInternal: Boolean
        get() = externalStoppedInternalState.value
        set(value) { externalStoppedInternalState.value = value }
    // Back from the other player parks PAUSED (owner
    // 1.22.39 regression: internal continued playing).
    // While parked, no prepare() may autoplay — error /
    // stall / audio-intent retries all prepare(play=true)
    // and would resurrect playback behind the note. An
    // explicit Play (isPlaying true) clears the park.
    var externalParked by  mutableStateOf(false)

    lateinit var externalUsedThisEpisodeState: androidx.compose.runtime.MutableState<Boolean>
    var externalUsedThisEpisode: Boolean
        get() = externalUsedThisEpisodeState.value
        set(value) { externalUsedThisEpisodeState.value = value }
    // TV player picker (row 192): Xanyme's own D-pad list of
    // the other players that can take this episode, shown
    // instead of the system chooser (unreliable/absent as a
    // D-pad surface on TV boxes). The pending handoff rides
    // beside it so a pick launches exactly that app, and a
    // cancel restores internal playback with no error.
    var externalPickerChoices by 
        mutableStateOf<List<ExternalPlayer.PlayerChoice>?>(null)

    // Pick-before-prepare: the picker holds the pending
    // link/subtitle/title, and prepare runs only for the
    // CHOSEN player (proxy vs direct depends on it; no
    // proxy/subtitle download is held while picking).
    var externalPendingLink by 
        mutableStateOf<com.xanyme.app.data.VideoLink?>(null)

    var externalPendingSubLang by  mutableStateOf("")

    var externalPendingTitle by  mutableStateOf("")

    var externalPendingRememberPick by 
        mutableStateOf(false)

    var externalPendingSourceKey by 
        mutableStateOf("")

    var externalPendingResumeMs by  mutableLongStateOf(0L)

    var externalPendingPlaysInternal by 
        mutableStateOf(false)

    // Back-chain cancel request for the picker: the back
    // handler is declared before the picker functions, so
    // it asks via this tick and an effect beside those
    // functions performs the restore.
    var externalPickerCancelTick by  mutableStateOf(0)

    lateinit var externalLaunchedPackageState: androidx.compose.runtime.MutableState<String?>
    var externalLaunchedPackage: String?
        get() = externalLaunchedPackageState.value
        set(value) { externalLaunchedPackageState.value = value }
    lateinit var externalLaunchedLabelState: androidx.compose.runtime.MutableState<String?>
    var externalLaunchedLabel: String?
        get() = externalLaunchedLabelState.value
        set(value) { externalLaunchedLabelState.value = value }
    lateinit var externalLaunchedActivityState: androidx.compose.runtime.MutableState<String?>
    var externalLaunchedActivity: String?
        get() = externalLaunchedActivityState.value
        set(value) { externalLaunchedActivityState.value = value }
    lateinit var externalLaunchedRoadState: androidx.compose.runtime.MutableState<String>
    var externalLaunchedRoad: String
        get() = externalLaunchedRoadState.value
        set(value) { externalLaunchedRoadState.value = value }
    lateinit var externalLaunchedSourceKeyState: androidx.compose.runtime.MutableState<String>
    var externalLaunchedSourceKey: String
        get() = externalLaunchedSourceKeyState.value
        set(value) { externalLaunchedSourceKeyState.value = value }
    // Segments the proxy had served when the other
    // player launched (preflight included): a return
    // with no NEW segment never played, however long
    // its loading screen sat (1.22.41 bounce evidence).
    var externalSegmentBaseline by 
        mutableStateOf(0)

    var externalBounceOpen by  mutableStateOf(false)

    var externalBounceResumeMs by 
        mutableLongStateOf(0L)

    // Whether the open picker may show "Other apps" detail
    // (HLS stream: stock/gallery players may not play it).
    var externalPickerIsHls by  mutableStateOf(false)

    // Buffered-ahead position for the seek bar's middle segment
    // (1.15.0, C-B8): the ticker keeps it beside positionMs.
    var bufferedMs by  mutableLongStateOf(0L)

    // Self-healing decoder retry (1.15.0, C-B7): one software-
    // preferring retry per link set; reset whenever the link set
    // changes (Stage 2 / cross-source failover).
    var softwareRetryUsed by  mutableStateOf(false)

    // Row 334 reviewer-fixed: signed stream URL
    // 401/403 re-extracts ONCE per episode+source
    // (keyed, so a new episode or source gets its
    // own once; the old bare boolean spent it for
    // the whole player session). Signed CDN URL
    // itself is never rewritten.
    var signedReextractKey by 
        mutableStateOf("")

    // Resolve-stage failover (1.17.1, Defect 5): one automatic
    // next-source attempt when the loader itself fails, per
    // load — Stage 2 resets it beside softwareRetryUsed.
    var resolveFailoverUsed by  mutableStateOf(false)

    // Prefetch runs once per episode open (1.15.0, C-B8).
    var prefetchLaunched by  mutableStateOf(false)

    // Sleep timer (1.16.0): a duration pick stores an ABSOLUTE
    // end time; the remaining whole minutes ride along for the
    // TV chrome's "Sleep in N min" line. "End of episode" is a
    // flag the STATE_ENDED choke point reads instead of the
    // clock. All three die with the player screen — nothing is
    // persisted, by design.
    var sleepEndAtMs by  mutableStateOf<Long?>(null)

    var sleepMinutes by  mutableStateOf(0)

    var sleepRemainingMin by  mutableStateOf<Int?>(null)

    var sleepAtEpisodeEnd by  mutableStateOf(false)

    // In-player source switching (1.17.0, spec §4): the options
    // panel's open flag, and the switching flag — while a switch
    // resolves, the loading spinner shows OVER the still-playing
    // picture; the current link set is never torn down until a
    // Success replaces it.
    var sourcesOpen by  mutableStateOf(false)

    // Persistent pick outcome (1.23.29).
    var pickOutcome by  mutableStateOf("")

    // Manual pick expectation (1.23.30 gate): the
    // tapped server/quality label + its exact link.
    // "Playing" is claimed only on that link's
    // first frame; an error/stall/failover before
    // it names the plain reason in-panel — never
    // a silent revert to the previous row.
    var manualPickLabel by 
        mutableStateOf("")

    var manualPickUrl by 
        mutableStateOf("")

    // Explicit viewer pause only (watchdog).
    var explicitUserPaused by 
        mutableStateOf(false)

    var sourceSwitching by  mutableStateOf(false)

    // The switch TARGET's name, kept as internal state
    // only (Patch A clean loading): the spinner/bar/note
    // never show it — names live in Diagnostics and
    // Copy report, and in the Source picker the viewer
    // chose from.
    var switchingTargetName by  mutableStateOf<String?>(null)

    // The resolve job currently owning the screen; a newer
    // pick cancels it outright instead of letting it burn
    // the source's limit behind the generation guard.
    var resolveJob by  mutableStateOf<Job?>(null)

    var resolveJobKind by  mutableStateOf("")

    // A stream error that landed while a switch was
    // resolving: held, then walked if the switch fails —
    // never allowed to fight the switch mid-flight.
    var deferredStreamError by  mutableStateOf<String?>(null)

    var deferredStall by  mutableStateOf(false)

    // Dropped hosters of the CURRENT link set, named in the
    // Quality header (not only in a fading note).
    var currentDroppedHosters by 
        mutableStateOf<List<ExtensionBridge.DroppedHoster>>(emptyList())

    // Servers the walk skipped/left untried or
    // failed, still pending in the bridge: Quality
    // shows every one as a typed tappable row in its
    // type group (a hand pick extracts exactly that
    // slot, bypassing the walk gates). Busy slotId =
    // the pick in flight; closing the panel stops the
    // drain, never the pick.
    var pendingServerRows by 
        mutableStateOf<
            List<ExtensionBridge.PendingServerRow>
        >(emptyList())

    // Union by slotId within one source+episode
    // (1.23.25 panel truth): a shown row is replaced
    // in place with its fresh state, new rows append,
    // absent rows drop (answered/failed/stale — the
    // panel shows the truth, no ghosts). A new
    // source/episode replaces the list whole: stale
    // rows never ride into the new key.
    var pendingUnionKey by  mutableStateOf("")

    fun unionPendingRows(
        sourceId: Long, episodeUrl: String,
        fresh: List<ExtensionBridge.PendingServerRow>
    ): List<ExtensionBridge.PendingServerRow> {
        val key = "$sourceId|$episodeUrl"
        val sameKey = key == pendingUnionKey
        if (!sameKey) pendingUnionKey = key
        return unionPendingServerRows(
            pendingServerRows, fresh, sameKey
        )
    }
    var pendingPickBusy by 
        mutableStateOf<String?>(null)

    // The ONE hand-pick job: a newer tap cancels the
    // older pick outright (supersede), instead of two
    // picks racing removeByName / extracting in
    // parallel against one source while the loser's
    // result was silently discarded (1.23.20).
    var pendingPickJob by 
        mutableStateOf<Job?>(null)

    // Full identity of the in-flight hand pick
    // (source|episode|server): a repeat tap on the
    // SAME busy pending row is a no-op below, while
    // a different server (or episode) still
    // supersedes for real.
    var pendingPickIdentity by 
        mutableStateOf<String?>(null)

    // Details fill / Load all (1.23.30): fills
    // automatically after the first frame (bounded,
    // per-host 1, 429 stops all, buffering pauses
    // launches); Load all / Stop is manual
    // retry/stop. Closing the panel never stops it.
    var loadAllRunning by 
        mutableStateOf(false)

    // Identity the auto fill already started for,
    // and the identity the viewer (or a 429)
    // stopped: auto never restarts either until
    // the episode/source/server identity changes.
    var detailsAutoKey by 
        mutableStateOf<String?>(null)

    var detailsStoppedKey by 
        mutableStateOf<String?>(null)

    // Re-arm tick (gate P1-4): a failed pending /
    // stated tap cancelled the fill for its own
    // extraction; bumping this re-fires the auto
    // effect below so the fill resumes behind the
    // still-playing stream instead of staying dead
    // until an identity change. A 429 never bumps.
    var detailsAutoRearmTick by 
        mutableStateOf(0)

    // Low-buffer hysteresis hold (1.23.37): true
    // while buffering / low buffer pauses NEW detail
    // launches; the preset resume bar clears it, or
    // the time fallback (20 s playing since first
    // frame, 5 s ahead) when that bar is unreachable.
    // Pausing never cancels the fill or its queue.
    var detailsBufferPaused by 
        mutableStateOf(false)

    // The viewer's buffer preset, read once like the
    // LoadControl built from it: its minBuffer is
    // the details resume bar (Light fills at 15 s
    // ahead, never waits for a fixed 30 s).
    val detailsPresetMinBufferMs = 
        PlaybackSettings.preset(context).minBufferMs

    // Kills a CAS-retry wait (gate P1-4) when the
    // fill is stopped/left/switched meanwhile.
    var loadAllRetryToken by 
        mutableStateOf(0)

    // Stated-variant tap busy/generation (gate
    // P2): a double-tap on the same quality is a
    // no-op, a different quality supersedes, and
    // a superseded resolve never prepares.
    var statedVariantBusy by 
        mutableStateOf<String?>(null)

    var statedVariantGeneration by 
        mutableStateOf(0)

    // Honest failover record (1.23.30): every
    // same-source server / other source tried or
    // skipped, with its real reason, for the error
    // view and Diagnostics. Never a generic line.
    var failoverAttempts by 
        mutableStateOf<
            List<com.xanyme.app.data.Diagnostics
                .FailoverAttempt>
        >(emptyList())

    var loadAllJob by 
        mutableStateOf<Job?>(null)

    // Core Load-all progress (1.23.27): plain counts
    // for the panel row, plus a tick that lets the
    // frozen Quality snapshot refresh explicitly on
    // every progress note (and the final one, after
    // running flips off) without background churn.
    var loadAllProgressLabel by 
        mutableStateOf("")

    var loadAllTick by  mutableStateOf(0)

    // Generation guard: a stopped run's late
    // progress note must never clobber a fresh
    // Load all started right after it.
    var loadAllGeneration by 
        mutableStateOf(0)

    // Whose pending servers the Server tab shows
    // (1.23.20 root): serving identity only arrives
    // on a SUCCESSFUL load, so during loading and
    // after failure it is 0/blank and every pending
    // row/tap keyed on it was dead. The bridge now
    // publishes the latest manual resolve's identity
    // with its pending set; adopt it only when it
    // published while this player lives (a stale set
    // from an earlier play is never guessed at).
    val pendingPlayerOpenedAtMs = 
        System.currentTimeMillis()

    var pendingFlow: Map<String, List<com.xanyme.app.data.PendingServerRow>> = emptyMap()
    var manualPendingIdentity: com.xanyme.app.data.ManualPendingIdentity? = null
    var pendingIdentityKey: String? = null
    var pendingSourceId: Long = 0L
    var pendingEpisodeUrl: String = ""
    // Stop the details fill (leave / switch /
    // Stop row): cancel the bridge job for both
    // identities. Panel close never calls this.
    fun stopLoadAllAndDrain() {
        loadAllJob?.cancel()
        loadAllJob = null
        loadAllRunning = false
        // A CAS-retry wait dies with the stop: it
        // must never restart a fill the viewer /
        // a switch / leaving just cancelled.
        loadAllRetryToken++
        // A cancelled fill may restart after the
        // next first frame (server/source switch);
        // a viewer Stop / 429 holds via
        // detailsStoppedKey instead.
        detailsAutoKey = null
        if (servingSourceId != 0L &&
            servingEpisodeUrl.isNotBlank()
        ) {
            ExtensionBridge.cancelDrain(
                servingSourceId, servingEpisodeUrl
            )
        }
        if (pendingSourceId != 0L &&
            pendingEpisodeUrl.isNotBlank() &&
            (pendingSourceId != servingSourceId ||
                pendingEpisodeUrl != servingEpisodeUrl)
        ) {
            ExtensionBridge.cancelDrain(
                pendingSourceId, pendingEpisodeUrl
            )
        }
    }
    // A failed hand tap (pending/stated) re-arms
    // the auto fill it cancelled (gate P1-4): the
    // tick re-fires the auto effect, which still
    // honours first-frame / Stop / 429 holds.
    fun rearmDetailsAutoFill() {
        detailsAutoKey = null
        detailsAutoRearmTick++
    }
    fun stopLoadAllServers() {
        // The viewer's Stop: auto fill stays off
        // for this identity until it changes.
        detailsStoppedKey = pendingIdentityKey
            ?: "$servingSourceId|$servingEpisodeUrl"
        stopLoadAllAndDrain()
        if (pendingPickBusy != null &&
            pendingPickJob?.isActive != true
        ) {
            pendingPickBusy = null
        }
    }
    // Details fill start (1.23.30): auto after the
    // first frame, or the Load all row as manual
    // retry. Same bridge road either way; answers
    // publish live through lateArrivals and the
    // frozen Quality snapshot appends on progress
    // ticks (scroll-idle gated in the panel).
    fun startLoadAllServers(auto: Boolean = false) {
        if (loadAllRunning || args.localMode) return
        val sid = if (auto) {
            servingSourceId
        } else {
            pendingSourceId
        }
        val epUrl = if (auto) {
            servingEpisodeUrl
        } else {
            pendingEpisodeUrl
        }
        if (sid == 0L || epUrl.isBlank()) {
            if (!auto) {
                playerNote =
                    "Servers can't be checked here"
            }
            return
        }
        val identityKey = "$sid|$epUrl"
        if (auto && (detailsAutoKey == identityKey ||
                detailsStoppedKey == identityKey)
        ) {
            return
        }
        // A hand pick in flight wins; the fill
        // never runs beside it. It restarts after
        // that pick's first frame.
        if (pendingPickJob?.isActive == true) {
            if (!auto) {
                playerNote = "Trying that server\u2026"
            }
            return
        }
        loadAllRunning = true
        loadAllJob = null
        val generation = ++loadAllGeneration
        loadAllProgressLabel =
            "Checking server details\u2026"
        loadAllTick++
        val retryToken = loadAllRetryToken
        // One start attempt; ALREADY_RUNNING (the
        // previous fill still unwinding its CAS
        // after a cancel) waits and retries instead
        // of burning detailsAutoKey and never
        // filling again (gate P1-4). Bounded ~6 s;
        // a stop/switch/leave kills the wait via
        // loadAllRetryToken, a newer start via
        // generation. Auto excludes already-failed
        // servers; manual Load all includes them
        // as the retry (gate P1-3).
        fun attemptLoadAll(attempt: Int) {
            if (generation != loadAllGeneration ||
                retryToken != loadAllRetryToken
            ) {
                return
            }
            val started = ExtensionBridge.loadAllServers(
                sid, epUrl,
                onProgress = { progress ->
                // Core calls from its IO scope:
                // every UI write hops to main.
                scope.launch {
                    if (generation !=
                        loadAllGeneration
                    ) {
                        return@launch
                    }
                    loadAllTick++
                    pendingServerRows =
                        unionPendingRows(
                            sid, epUrl,
                            ExtensionBridge
                                .pendingServerRows(
                                    sid, epUrl
                                )
                        )
                    val finished = progress.stopped ||
                        (progress.total > 0 &&
                            progress.done >=
                            progress.total)
                    loadAllProgressLabel = when {
                        progress.rateLimited ->
                            "A server asked us to " +
                                "wait — stopped " +
                                "checking. Try " +
                                "again later."
                        progress.stopped &&
                            progress.done <
                            progress.total ->
                            "Stopped — " +
                                "${progress.done} " +
                                "of " +
                                "${progress.total} " +
                                "checked"
                        finished ->
                            "Checked " +
                                "${progress.total} " +
                                "servers \u00b7 " +
                                "${progress.ready} " +
                                "ready" +
                                if (progress.total >
                                    progress.ready
                                ) {
                                    " \u00b7 " +
                                        "${progress.total - progress.ready}" +
                                        " tap to try"
                                } else {
                                    ""
                                }
                        else ->
                            "Checking server " +
                                "details\u2026 " +
                                "${progress.done} " +
                                "of " +
                                "${progress.total}"
                    }
                    if (finished) {
                        loadAllRunning = false
                        loadAllJob = null
                        if (pendingPickJob
                                ?.isActive != true
                        ) {
                            pendingPickBusy = null
                        }
                        if (progress.rateLimited) {
                            // 429 hard stop: auto
                            // never restarts this
                            // identity; manual Load
                            // all is the retry.
                            detailsStoppedKey =
                                identityKey
                            if (!auto) {
                                playerNote =
                                    "A server asked " +
                                        "us to wait — " +
                                        "stopped checking"
                            }
                        }
                    }
                }
            },
                mediaId = args.mediaId,
                includeFailedServers = !auto,
                // Origin truth (review blocker): a
                // manual Load all is a viewer road, so
                // its 429 strike is manual-origin; the
                // auto details fill stays background.
                manual = !auto
            )
            when (started) {
                ExtensionBridge.LoadAllStart
                    .ALREADY_RUNNING -> {
                    if (attempt >= 30) {
                        // Still owned after the
                        // bound: settle the row,
                        // auto identity UNBURNED so
                        // a later first frame /
                        // re-arm can fill.
                        loadAllRunning = false
                        loadAllProgressLabel = ""
                        loadAllTick++
                        if (!auto) {
                            playerNote =
                                "Still checking " +
                                    "servers \u2014 tap " +
                                    "Load all again"
                        }
                    } else {
                        scope.launch {
                            delay(200L)
                            if (loadAllRunning) {
                                attemptLoadAll(
                                    attempt + 1
                                )
                            }
                        }
                    }
                }
                ExtensionBridge.LoadAllStart
                    .NOTHING_PENDING -> {
                    // Nothing left to check: never
                    // leave the row claiming work
                    // that is not ours.
                    loadAllRunning = false
                    loadAllProgressLabel = ""
                    loadAllTick++
                    pendingServerRows =
                        unionPendingRows(
                            sid, epUrl,
                            ExtensionBridge
                                .pendingServerRows(
                                    sid, epUrl
                                )
                        )
                    if (auto) {
                        detailsAutoKey = identityKey
                    } else {
                        playerNote =
                            "No servers left to check"
                    }
                }
                ExtensionBridge.LoadAllStart.STARTED -> {
                    if (auto) {
                        detailsAutoKey = identityKey
                    } else {
                        // Manual retry clears a
                        // Stop / 429 hold.
                        detailsStoppedKey = null
                        detailsAutoKey = identityKey
                    }
                }
            }
        }
        attemptLoadAll(0)
    }
    // Source generation token (row 193): EVERY resolve road
    // — Stage 2 first load, automatic cross-source failover,
    // manual Source pick — captures ++generation when it
    // starts and applies its result only while it is still
    // the current generation. A manual pick during loading
    // (or a second pick during a switch) therefore WINS:
    // the older resolve landing later is dropped (its proxy
    // claim released), never overwriting the viewer's pick,
    // its loading/switching flags, or its error state.
    var sourceGeneration by  mutableStateOf(0)

    // The generation whose resolve road is actually running
    // (0 = none). A generation bump with no road behind it —
    // re-picking the playing source to cancel a switch — or
    // a newer road that already finished must not leave
    // loading/sourceSwitching stranded true with nobody
    // left to clear them (reviewer P1).
    var currentResolveGeneration by  mutableStateOf(0)

    fun finishResolve(generation: Int) {
        if (currentResolveGeneration == generation) {
            currentResolveGeneration = 0
            switchingTargetName = null
        }
    }
    // A superseded road landing late: drop its result (the
    // caller releases its proxy claim), and settle the
    // flags ONLY when no current resolve owns them. With
    // nothing playing and no error view up, re-run the
    // first load instead of stranding a spinner.
    fun settleSupersededResolve() {
        if (currentResolveGeneration == sourceGeneration &&
            resolveJob?.isActive == true) return
        currentResolveGeneration = 0
        sourceSwitching = false
        loading = false
        if (videos.isEmpty() && !args.localMode &&
            loadError == null && streamError == null
        ) {
            retryTick++
        }
    }
    // The current road died by cancellation while this
    // screen's scope is still alive (a loader throwing
    // CancellationException of its own): same settle, but
    // this road WAS the owner, so clear unconditionally.
    fun settleCancelledResolve(generation: Int) {
        if (generation != sourceGeneration) {
            settleSupersededResolve()
            return
        }
        finishResolve(generation)
        sourceSwitching = false
        loading = false
        if (videos.isEmpty() && !args.localMode &&
            loadError == null && streamError == null
        ) {
            retryTick++
        }
    }
    // TV episodes panel + volume + the seek skip amount
    // (1.17.1: MegaSkip's replacement — see PlayerPrefs).
    var episodesOpen by  mutableStateOf(false)

    var episodeRange by  mutableStateOf(0)

    // ONE volume 0-200% (1.23.22), remembered globally
    // in the existing prefs, default 100%. Two legs,
    // matching the panel's percent control: volumeLevel
    // is the player leg (0f..1f, the whole volume at or
    // below 100%) and boostMb the LoudnessEnhancer gain
    // leg above it (see unifiedVolumeFraction). A legacy
    // boost past +6 dB caps at the 200% ceiling.
    var volumeLevel by 
        mutableStateOf(
            prefs.getFloat(PlayerPrefs.KEY_VOLUME, 1f)
                .coerceIn(0f, 1f)
        )

    var skipAmountSec by 
        mutableStateOf(PlayerPrefs.skipAmountSec(prefs))

    // Patch F3/F4/F5 steps, each its own row: phone
    // double-tap seconds, TV Left/Right seconds, and
    // the time display. Centre skip buttons keep
    // skipAmountSec above.
    var doubleTapSec by 
        mutableStateOf(PlayerPrefs.doubleTapSec(prefs))

    var tvSeekSec by 
        mutableStateOf(PlayerPrefs.tvSeekSec(prefs))

    var timeDisplay by 
        mutableStateOf(PlayerPrefs.timeDisplay(prefs))

    // 1.22.6 Option A rows' state. Each has a consumer below:
    // subDelayMs -> onCues delay; boostMb -> LoudnessEnhancer;
    // brightness -> window attribute; decoderSoftware -> player
    // rebuild; backgroundPlay -> lifecycle pause gate; locked ->
    // gesture/chrome lock overlay (phone).
    // Subtitle timing (Patch F3): resets to on-time
    // every episode unless Remember-for-series is on,
    // when this series' stored delay returns. The old
    // global delay no longer carries silently.
    var subDelayRemember by 
        mutableStateOf(
            prefs.getBoolean(
                PlayerPrefs.KEY_SUB_DELAY_REMEMBER_SERIES, false
            )
        )

    var subDelayMs by 
        mutableStateOf(
            if (prefs.getBoolean(
                    PlayerPrefs.KEY_SUB_DELAY_REMEMBER_SERIES,
                    false
                )
            ) {
                // Per series AND per donor (1.23.27):
                // borrowed cues timed for another
                // encode keep their own offset; own
                // files ride the series key. The link
                // set is usually still empty here, so
                // the donor reload effect below lands
                // the donor value when playback starts.
                PlayerPrefs.subtitleOffsetMs(
                    prefs, args.mediaId,
                    videos.getOrNull(currentIndex)
                        ?.borrowedSubtitlesFrom ?: ""
                )
            } else {
                0
            }
        )

    // Manual offset re-prepare job (1.23.37): one
    // debounced same-link rebuild, newest pick wins.
    var subOffsetReprepareJob by 
        mutableStateOf<kotlinx.coroutines.Job?>(null)

    // Offset the current item was actually prepared
    // with (stamped in prepare): returning the picker
    // to this value needs no rebuild.
    var subOffsetAppliedMs by 
        mutableStateOf(subDelayMs)

    var subOffsetDonorLabel: String = ""
    // Earlier-than-voice primary subtitles
    // (1.23.27): ExoPlayer never hands over future
    // cues, so a negative offset renders the
    // SELECTED external/borrowed file's parsed cues
    // looked up ahead of the voice
    // (subtitleCueLookupPositionMs) and suppresses
    // onCues. Embedded-only (or a file that yields
    // no cues) keeps the honest fallback: onCues
    // presents on time and the viewer is told, in
    // onSubDelay / the fetch below — never faked.
    var primaryEarlierCues by 
        mutableStateOf<List<SecondaryCue>>(emptyList())

    var primaryEarlierLoadedKey by 
        mutableStateOf("")

    var earlierLink: VideoLink? = null
    var earlierSelectedExtIdx: Int? = null
    var earlierFileEntry: Pair<String, String>? = null
    var earlierEntry: Pair<String, String>? = null
    var earlierFetchKey: String = ""
    var primaryEarlierActive: Boolean = false
    // Gain leg of the one volume: 0 at or below 100%,
    // +600 mB (+6 dB) at 200%. The panel's percent
    // control writes it through onBoost, the swipe
    // through applyUnifiedVolume — never a second ladder.
    var boostMb by 
        mutableStateOf(
            prefs.getInt(PlayerPrefs.KEY_VOLUME_BOOST_MB, 0)
                .coerceIn(0, 600)
        )

    var statsHud by 
        mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_STATS_HUD, false))

    var droppedFramesCount by  mutableStateOf(0)

    var activeVideoDecoder by  mutableStateOf<String?>(null)

    var brightness by 
        mutableStateOf(prefs.getInt(PlayerPrefs.KEY_BRIGHTNESS, -1))

    var decoderSoftware by 
        mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_DECODER_SOFTWARE, false))

    var backgroundPlay by 
        mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_BACKGROUND_PLAY, true))

    // Patch C touch gestures (phone only): swipe
    // brightness/volume on by default, seek-swipe off
    // by default (owner locked); player settings panel
    // toggles write these same keys.
    var swipeBrightness by 
        mutableStateOf(
            prefs.getBoolean(
                PlayerPrefs.KEY_SWIPE_BRIGHTNESS,
                PlayerPrefs.SWIPE_BRIGHTNESS_DEFAULT
            )
        )

    var swipeVolume by 
        mutableStateOf(
            prefs.getBoolean(
                PlayerPrefs.KEY_SWIPE_VOLUME,
                PlayerPrefs.SWIPE_VOLUME_DEFAULT
            )
        )

    var seekSwipe by 
        mutableStateOf(
            prefs.getBoolean(
                PlayerPrefs.KEY_SEEK_SWIPE,
                PlayerPrefs.SEEK_SWIPE_DEFAULT
            )
        )

    var screenLocked by  mutableStateOf(false)

    // TV pill-row focus (1.22.9): Back from either pill row
    // returns to the seek bar instead of leaving the player
    // (row 82 check); Back on the seek bar itself exits.
    var tvPillFocused by  mutableStateOf(false)

    // The source key ACTUALLY playing (1.22.6 root-cause fix):
    // the caller's activeSourceKey never updated after a switch,
    // so switching BACK to the first source compared equal and
    // silently did nothing. Local truth, updated on success.
    var activeSourceKeyState by  mutableStateOf(args.activeSourceKey)

    var lastCallerSourceKey by  mutableStateOf(args.activeSourceKey)


    // Late subtitle donor re-attach (1.23.16, row 633):
    // when a drain arrival lets the PLAYING link borrow
    // soft subtitle files it did not have, this key
    // changes and the effect after prepare() re-attaches
    // them at the same position/play state — the episode
    // never restarts and the place never moves.
    var subtitleReattachKey by 
        mutableStateOf("")

    /** This show's manual intent says subtitles Off. It
     *  outranks the global subtitle preference (which a
     *  pick on another show may have turned back on —
     *  source-only plays have no per-show subPref store):
     *  apply/sniff/heal/external all honour it, and a
     *  manual subtitle pick in this player updates the
     *  intent first, so turning subtitles on still works.
     *  Declared here, above its first uses (the donor
     *  check and the late-arrival merge): a local fun
     *  is only visible after its declaration. */
    fun subtitleIntentOff(): Boolean =
        playbackIntent?.subtitleMode == "off"
    fun provenNoTextUrls(): Set<String> {
        val link = videos.getOrNull(currentIndex)
            ?: return emptySet()
        if (link.subtitleUrls.isNotEmpty() ||
            link.hardSubbed || link.subType == "hard"
        ) {
            return emptySet()
        }
        val key = "${args.mediaId}:${args.episodeNumber}|${link.url}#$currentIndex"
        val ready = tracks?.groups?.isNotEmpty() == true ||
            tracksSettledLinkKey == key
        if (!ready) return emptySet()
        val hasText = tracks?.groups?.any { group ->
            group.type == C.TRACK_TYPE_TEXT &&
                (0 until group.length).any {
                    group.isTrackSupported(it)
                }
        } == true
        return if (hasText) emptySet() else setOf(link.url)
    }
    fun playingNeedsSubtitleDonor(): Boolean {
        val link = videos.getOrNull(currentIndex)
            ?: return false
        return link.subtitleUrls.isEmpty() &&
            !link.hardSubbed && link.subType != "hard" &&
            subPref != "off" && !subtitleIntentOff()
    }
    fun subtitleSignature(link: VideoLink?): String =
        link?.subtitleUrls.orEmpty()
            .map { it.first.lowercase() + "=" + it.second }
            .sorted().joinToString(",")

    // Live Quality merge (reviewer P1): hosters that were
    // still resolving at first success — lazy servers
    // above all, an all-lazy Dub included — are fetched
    // behind playback by the bridge and published here.
    // Matching arrivals append to the link set (current
    // index untouched, so playback never jumps), which
    // puts them in Quality AND on the failover ladder
    // without a re-resolve. Replayed arrivals from before
    // this screen opened are refused by time; duplicates
    // by URL+title+track signature.
    val playerOpenedAtMs =  System.currentTimeMillis()

    // Opening Quality loads nothing by itself:
    // details fill auto-starts after the first
    // frame (1.23.30), bounded and pausable.
    // Quality open: zero extra HTTP; stated variants + Media3 tracks only.
    // FILLER badge for the TV top scrim (spec §3.7): the verified
    // FillerGuide set for this show, when AniList identity exists.
    var isFillerEpisode by  mutableStateOf(false)

    // Resume choice (1.1.1): when this episode has a real saved
    // position, playback waits behind two big choices — Resume from
    // mm:ss / Start over — instead of silently seeking. [startAtMs]
    // stays null until the viewer has decided (or there is nothing
    // worth asking about).
    var resumePrompt by  mutableStateOf<WatchProgress?>(null)

    var startAtMs by  mutableStateOf<Long?>(null)

    val isTv =  context.isTv()


    /**
     * The ONE type truth (reviewer P1): every surface that
     * names the playing server's type — settings panel,
     * player note, Diagnostics — reads the effective type
     * from here, never the raw parsed [VideoLink.subType]
     * on one surface and the effective type on another.
     * Parsed type first, then the link's own files/audio,
     * then — only when [embeddedTracks] is passed, i.e.
     * for the link actually playing — the embedded tracks
     * it reported, then the remembered type. Embedded
     * evidence counts only while the video's OWN audio
     * plays (audioPick < 0), exactly as the Quality list
     * derives it: a merged separate dub file must not
     * "prove" Dub for a soft-sub server. Local files have
     * no server type; callers keep their "local" token.
     */
    fun effectiveTypeForLink(
        link: VideoLink,
        embeddedTracks: Tracks? = null,
        // Null = the source feeding playback now.
        memorySourceName: String? = null
    ): String {
        val embeddedText = audioPick < 0 &&
            embeddedTracks?.groups?.any { group ->
                group.type == C.TRACK_TYPE_TEXT &&
                    (0 until group.length).any {
                        group.isTrackSupported(it)
                    }
            } == true
        val embeddedAudioLangs = if (audioPick < 0) {
            embeddedTracks?.groups
                ?.filter { it.type == C.TRACK_TYPE_AUDIO }
                ?.flatMap { group ->
                    (0 until group.length).map { i ->
                        val format = group.getTrackFormat(i)
                        format.language ?: format.label ?: ""
                    }
                } ?: emptyList()
        } else {
            emptyList()
        }
        return effectiveSubType(
            link = link,
            embeddedTextTracks = embeddedText,
            embeddedAudioLangs = embeddedAudioLangs,
            remembered = rememberedQualityTypes[
                qualityTypeMemoryKey(
                    memorySourceName ?: activeSourceName,
                    link.quality, link.url
                )
            ] ?: ""
        )
    }

    /** Effective type of the link on the picture now. */
    fun currentEffectiveSubType(
        link: VideoLink,
        currentTracks: Tracks?
    ): String = effectiveTypeForLink(link, currentTracks)

    /**
     * True while the picture is covered (reviewer P1): a
     * panel (settings / sources / episodes), the lock,
     * PiP, loading (resolve or source switch), an error,
     * or the resume prompt. Subtitle notes earned under a
     * cover defer until it clears instead of firing and
     * consuming their once-key unseen.
     */
    fun subtitleNotesBlocked(): Boolean =
        settingsOpen || sourcesOpen || episodesOpen ||
            screenLocked || inPip || loading ||
            sourceSwitching || streamError != null ||
            loadError != null || resumePrompt != null

    /** Show a subtitle note now, or defer it until clear. */
    fun showSubtitleNote(key: String, text: String) {
        if (subtitleNotesBlocked()) {
            pendingSubtitleNote = key to text
        } else {
            playerNote = text
        }
    }

    /** Persist this show's manual intent. Called ONLY from a
     *  manual Quality pick and from manual audio/subtitle
     *  picks updating an existing intent — never from
     *  failover, prefetch, or the starting server. */
    fun persistPlaybackIntent(intent: PlaybackIntent) {
        playbackIntent = intent
        prefs.edit()
            .putString(intentPrefsKey, encodePlaybackIntent(intent))
            .apply()
    }

    /** Record proved/dead subtitle evidence for one server.
     *  Local downloads never write it (no server to credit). */
    fun recordSubtitleProof(
        link: VideoLink,
        type: String,
        language: String,
        state: String
    ) {
        if (args.localMode || language.isBlank()) return
        val key = subtitleProofKey(
            activeSourceName ?: args.sourceName, link, type, language
        )
        val value = "$state:${System.currentTimeMillis()}"
        if (subtitleProofMemory[key]
                ?.substringBefore(':') == state
        ) {
            return
        }
        val updated = (subtitleProofMemory + (key to value))
            .entries.toList().takeLast(200)
            .associate { it.key to it.value }
        subtitleProofMemory = updated
        prefs.edit()
            .putString(
                "player_subtitle_proof_memory",
                encodeSubtitleProofMemory(updated)
            )
            .apply()
    }

    /** This episode's links in playback order: the show's
     *  manual intent nearest-first, else the global
     *  preferred type (hard by default) + resolution. */
    fun rankedLinks(
        links: List<VideoLink>,
        servingSourceName: String?,
        // Unlock retry (reviewer P1): rank the door's
        // own side/language/quality first — a Dub door
        // must not land on a parked Sub link just
        // because the show intent says Sub.
        unlockType: String? = null,
        unlockLanguage: String = "",
        unlockResolution: Int? = null
    ): List<VideoLink> {
        if (links.size <= 1 || args.localMode) return links
        val types = links.map { link ->
            effectiveTypeForLink(
                link,
                memorySourceName =
                    servingSourceName ?: activeSourceName
            )
        }
        val doorLang = unlockLanguage.replaceFirstChar {
            it.uppercase()
        }
        return rankLinkIndices(
            links = links,
            intent = if (unlockType.isNullOrBlank()) {
                // Manual intent leads; with none, the
                // last-played shape ranks (Patch A) —
                // never persisted as an intent.
                playbackIntent
                    ?: lastPlayedAsIntent(args.lastPlayedIdentity)
            } else {
                PlaybackIntent(
                    type = unlockType,
                    resolution = unlockResolution,
                    audioLang = if (unlockType == "dub") {
                        doorLang
                    } else {
                        ""
                    },
                    subtitleLang = if (unlockType == "dub") {
                        ""
                    } else {
                        doorLang
                    }
                )
            },
            preferredSubType = unlockType
                ?: PlaybackSettings.preferredSubType(context),
            sourceName = servingSourceName ?: activeSourceName,
            types = types,
            subtitleProof = subtitleProofMemory,
            // Explicit pref only: blank means the
            // source's own default, never forced
            // English (owner correction).
            preferredSubtitleLang = if (subPref == "off") {
                ""
            } else {
                prefSubLang
            },
            preferredAudioLang = doorLang.ifBlank {
                prefAudioLang
            },
            priorityOrder = com.xanyme.app.data.StreamEngine
                .storedPriority(context),
            preferredQuality = PlaybackSettings
                .preferredQuality(context)
        ).map { links[it] }
    }

    /** Nearest-match note for a ranked list's first link. */
    fun intentDivergenceNote(
        links: List<VideoLink>,
        servingSourceName: String?
    ): String? {
        val first = links.firstOrNull() ?: return null
        return playbackIntentDivergenceNote(
            playbackIntent, first,
            effectiveTypeForLink(
                first,
                memorySourceName =
                    servingSourceName ?: activeSourceName
            )
        )
    }

    /** Nearest untried failover link in the current set.
     *  Failover reads the intent; it never writes it. */
    fun nextFailoverIndex(): Int? {
        if (videos.isEmpty()) return null
        val types = videos.map { link ->
            effectiveTypeForLink(link)
        }
        return nextFailoverLinkIndex(
            links = videos,
            tried = triedLinkIndices,
            intent = playbackIntent
                ?: lastPlayedAsIntent(args.lastPlayedIdentity),
            preferredSubType =
                PlaybackSettings.preferredSubType(context),
            sourceName = activeSourceName,
            types = types,
            subtitleProof = subtitleProofMemory,
            // Explicit pref only: blank means the
            // source's own default, never forced
            // English (owner correction).
            preferredSubtitleLang = if (subPref == "off") {
                ""
            } else {
                prefSubLang
            },
            preferredAudioLang = prefAudioLang,
            preferredQuality = PlaybackSettings
                .preferredQuality(context)
        )
    }

    /**
     * Audio + subtitle choice as it stands for [link]:
     * (audioLang, subtitleMode, subtitleLang). One truth
     * for the manual intent record AND the last-played
     * identity (Patch A) — the records stay separate,
     * the derivation must not diverge.
     */
    fun currentAudioSubtitleChoice(
        link: VideoLink, type: String
    ): Triple<String, String, String> {
        val memoryLang = showAudioKey
            ?.let { prefs.getString(it, null) }
            ?.removePrefix("ext:")?.removePrefix("lang:")
            ?.takeIf { it.isNotBlank() && it != "orig" }
            // The intent's recorded audio is the same
            // memory when the per-show key has none
            // (a Quality intent from a source-only play).
            ?: playbackIntent?.audioLang
                ?.takeIf { it.isNotBlank() && it != "orig" }
        // Languages actually being watched (embedded tracks)
        // outrank assumptions when Auto chose them.
        val selectedAudioLang = tracks?.groups
            ?.filter { it.type == C.TRACK_TYPE_AUDIO }
            ?.firstNotNullOfOrNull { group ->
                (0 until group.length).firstNotNullOfOrNull { i ->
                    if (group.isTrackSelected(i)) {
                        val fmt = group.getTrackFormat(i)
                        canonicalLanguageName(fmt.language)
                            ?: canonicalLanguageName(fmt.label)
                    } else {
                        null
                    }
                }
            }
        val selectedSubLang = playerTextTracks(tracks)
            .firstOrNull { it.selected }?.languageName
        val audioLang = when {
            manualAudioLang != null -> manualAudioLang ?: ""
            audioPick >= 0 -> link.audioUrls
                .getOrNull(audioPick)?.first ?: ""
            type == "soft" || type == "hard" || type == "sub" -> "orig"
            // The picked row's own title language wins:
            // picking "Hindi Dub" IS picking Hindi, even
            // when memory/preference say English.
            type == "dub" -> titleLanguageOf(link)
                ?: memoryLang
                ?: prefAudioLang.takeIf { it.isNotBlank() }
                ?: selectedAudioLang
                    ?.takeIf { audioTrackIsDub(it) } ?: ""
            else -> memoryLang ?: ""
        }
        val (subMode, subLang) = when {
            subPref == "off" -> "off" to ""
            subPref.startsWith("track:") -> "track" to (
                canonicalLanguageName(
                    subPref.removePrefix("track:")
                        .substringBefore("|")
                ) ?: subPref.removePrefix("track:")
                    .substringBefore("|")
                )
            type == "hard" -> "hard" to (titleLanguageOf(link) ?: "")
            else -> "auto" to (
                selectedSubLang
                    ?: titleLanguageOf(link)
                    ?: playbackIntent?.subtitleLang
                        ?.takeIf { it.isNotBlank() }
                    ?: prefSubLang
                )
        }
        return Triple(audioLang, subMode, subLang)
    }

    /**
     * A manual Quality pick becomes this show's intent:
     * type/server/resolution from the picked row, audio and
     * subtitle mode/language as they stand for that row
     * (call AFTER applyServerAudioIntent so a Dub row's dub
     * audio language is the one recorded). Off stays Off.
     */
    fun recordManualQualityIntent(link: VideoLink, type: String) {
        if (args.localMode) return
        val (audioLang, subMode, subLang) =
            currentAudioSubtitleChoice(link, type)
        // Merge over the existing intent: a Quality pick
        // whose row could only derive "original audio" /
        // default subtitles must not erase the remembered
        // audio/subtitle choice (mergeManualQualityIntent).
        persistPlaybackIntent(
            mergeManualQualityIntent(
                existing = playbackIntent,
                fresh = PlaybackIntent(
                    sourceName =
                        activeSourceName ?: args.sourceName ?: "",
                    type = type,
                    // Language preserved (P2-1): "Abyss
                    // Hindi" is the stored identity, so
                    // the next episode leads that Abyss,
                    // not the Japanese one.
                    server = intentServerName(link, type),
                    resolution = videoLinkResolution(link),
                    audioLang = audioLang,
                    subtitleMode = subMode,
                    subtitleLang = subLang
                ),
                manualAudioThisSession =
                    manualAudioThisSession,
                manualSubtitleThisSession =
                    manualSubtitleThisSession
            )
        )
    }

    /**
     * Patch A: record what ACTUALLY played, on the first
     * rendered frame of each prepared link (starting
     * server, failover winner, manual Quality pick alike).
     * Separate from the manual intent: this never writes
     * [playbackIntent], and a manual pick still records
     * its intent through its own road. Local downloads
     * record nothing (no source to resume from). A link
     * set with no serving show URL records nothing rather
     * than a half-identity Resume cannot use.
     */
    /** Queue a manual pick for after-success saving. */
    fun queueManualQualityIntent(link: VideoLink, type: String) {
        pendingManualIntent = link to type
    }

    fun recordLastPlayedOnFirstFrame() {
        // After-success remembered choice (1.23.18):
        // save the queued pick only if THIS link is the
        // one that just rendered; a failover winner
        // drops the failed pick unsaved.
        pendingManualIntent?.let { (picked, pickedType) ->
            pendingManualIntent = null
            val playing = videos.getOrNull(currentIndex)
            if (playing != null &&
                playing.url == picked.url &&
                playing.hoster.key == picked.hoster.key
            ) {
                recordManualQualityIntent(
                    playing, pickedType
                )
            }
        }
        if (args.localMode) return
        val link = videos.getOrNull(currentIndex) ?: return
        if (servingSourceId == 0L ||
            servingAnimeUrl.isBlank()
        ) {
            return
        }
        val type = effectiveTypeForLink(link)
        val (audioLang, subMode, subLang) =
            currentAudioSubtitleChoice(link, type)
        LastPlayedStore.save(
            context,
            LastPlayedIdentity(
                mediaId = args.mediaId?.takeIf { it > 0 } ?: 0,
                sourceId = servingSourceId,
                sourcePkg = LoadedExtensions
                    .pkgOf(servingSourceId).orEmpty(),
                sourceName = activeSourceName
                    ?: args.sourceName ?: "",
                animeUrl = servingAnimeUrl,
                animeTitle = servingAnimeTitle,
                episodeUrl = servingEpisodeUrl,
                episodeNumber = args.episodeNumber,
                // Language preserved ("Abyss Hindi"), the
                // same identity the intent stores.
                serverName = intentServerName(link, type),
                serverLanguage =
                    statedLanguageOf(link) ?: "",
                type = type,
                quality = link.quality,
                resolution = videoLinkResolution(link)
                    ?: variantManualHeight.takeIf { it > 0 },
                audioLang = audioLang,
                subtitleMode = subMode,
                subtitleLang = subLang,
                playedAtMs = System.currentTimeMillis()
            )
        )
    }

    /** Manual audio pick updates an existing intent's audio
     *  field only. With no intent yet, the pick upserts the
     *  per-show audio memory instead (selectAudio writes
     *  showAudioKey, now keyed for source-only shows too) —
     *  no fabricated Quality intent, no ranking distortion.
     *  A blank/unnamed track never erases the recorded
     *  language (upsertIntentAudio). */
    fun updateIntentAudio(lang: String?) {
        if (args.localMode) return
        val updated = upsertIntentAudio(playbackIntent, lang)
            ?: return
        if (updated != playbackIntent) {
            persistPlaybackIntent(updated)
        }
    }

    /** Manual subtitle pick updates an existing intent's
     *  subtitle fields only; Off is recorded as Off. */
    fun updateIntentSubtitle(mode: String) {
        val intent = playbackIntent ?: return
        if (args.localMode) return
        val (subMode, subLang) = when {
            mode == "off" -> "off" to ""
            mode.startsWith("track:") -> "track" to (
                canonicalLanguageName(
                    mode.removePrefix("track:").substringBefore("|")
                ) ?: mode.removePrefix("track:")
                    .substringBefore("|")
                )
            intent.type == "hard" && mode == "auto" ->
                "hard" to ""
            else -> "auto" to (
                intent.subtitleLang.takeIf { it.isNotBlank() }
                    ?: prefSubLang
                )
        }
        persistPlaybackIntent(
            intent.copy(
                subtitleMode = subMode, subtitleLang = subLang
            )
        )
    }

    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(context, isTv)
    var view: android.view.View? = null
    val fullscreenToken =  Any()

    // Settings-panel focus discipline (1.2.0, hygiene item 1):
    // closing the panel returns focus to the gear that opened it.
    val gearGate =  FocusGate()

    // The root anchor's requester (1.2.1 player-focus fix): the
    // player root is always composed and focusable, and focus is
    // parked on it whenever the controls hide, so the remote
    // always has a live node to start from. See PlayerRootBox.
    val controlsAnchorGate =  FocusGate()

    // 1.22.6: Back from the panel returns focus to the player
    // controls (the seek-bar claim effect below is the ONE
    // claimant on panel close; the old gear claim raced it).
    // Next-episode card (1.2.0, hygiene R1): when an episode ends
    // and a next one exists, the card counts down from 10 and then
    // PLAYS it on its own (the owner's settled answer); any
    // keypress stops the countdown (the card stays as a plain
    // offer), Back dismisses the card, and Cancel is the first
    // focus stop while it counts. With autoplay off in Settings
    // (prefAutoplayNext) the card is born stopped: no countdown,
    // the same plain offer from the first frame.
    var nextCardVisible by  mutableStateOf(false)

    var nextCardStopped by  mutableStateOf(false)

    var nextCountdown by  mutableStateOf(10)

    val nextPlayGate =  FocusGate()

    val nextCancelGate =  FocusGate()

    var nextFired by  mutableStateOf(false)

    var nextCardEffective: Boolean = false
    // Back discipline (1.2.0, hygiene item 1; handler made
    // unconditional in the 1.2.1 repair round): EVERY Back press
    // in the player routes through PlayerBackDiscipline — an open
    // overlay eats the press, and only with nothing open does
    // Back leave the player. (Pre-1.2.0 there was no handler
    // anywhere in the app, so Back over the settings panel closed
    // the whole player.)
    //
    // 1.2.1 repair-round conviction (owner: exiting took two
    // Back presses): until now this handler was enabled only
    // while an overlay was open, so the nothing-open press fell
    // through to NavController's dispatcher callback — an
    // enablement driven by back-stack state, outside the
    // discipline and outside its contract tests. Every other
    // suspect in the chain was traced and cleared against the
    // shipped bytecode: the restored root anchor and every
    // clickable consume only native keycodes 23/66/160
    // (AbstractClickableNode.isPress/isClick), never Back (4);
    // FocusOwnerImpl.dispatchKeyEvent has no Back branch and
    // never clears focus; AndroidComposeView forwards an
    // unconsumed event to the activity; media3 PlayerView with
    // useController=false passes Back through (Back is not one
    // of its dpad keys 19–23/268–271). What remained was the
    // split path itself: the discipline now owns every press in
    // one place, so each state has exactly one catcher and the
    // modelled outcome — panel → close, card → dismiss, nothing
    // open → exit — is the only outcome a press can produce.
    // Lock/unlock (1.22.9): declared ABOVE the BackHandler
    // that calls unlockScreen — a local fun is not visible
    // before its declaration, so the handler below could not
    // compile against the later definition.
    fun lockScreen() {
        settingsOpen = false
        sourcesOpen = false
        episodesOpen = false
        screenLocked = true
        controlsVisible = false
    }

    fun unlockScreen() {
        screenLocked = false
        controlsVisible = true
        controlsTick++
    }

    fun closePanelToControls() {
        // Details keep filling while playing with
        // the panel closed (1.23.30).
        lastPanelCloseMs[0] = android.os.SystemClock.uptimeMillis()
        settingsOpen = false
        sourcesOpen = false
        episodesOpen = false
        controlsVisible = true
        controlsTick++
        // Row 193: while loading/switching there is no seek
        // bar to claim — the loading Back/Source bar below
        // reclaims focus itself when the panel closes.
        if (!loading && !sourceSwitching) {
            scope.launch { seekGate.claim() }
        }
    }

    fun handlePlayerBack() {
        if (screenLocked) {
            unlockScreen()
            return
        }
        if (sourcesOpen || episodesOpen || settingsOpen) {
            closePanelToControls()
            return
        }
        if (android.os.SystemClock.uptimeMillis() - lastPanelCloseMs[0] < 220L) {
            return
        }
        if (resumePrompt != null) {
            // Explicit branch (was fall-through to EXIT):
            // same as the prompt's own visible Back door.
            args.onBack()
            return
        }
        // External-player dialogs carry their own BackHandlers
        // (registered later, so they win); these branches are
        // the same answers if focus/back routing lands here.
        if (externalReturnAskOpen) {
            externalReturnAskOpen = false
            controlsVisible = true
            return
        }
        if (externalBounceOpen) {
            externalBounceOpen = false
            controlsVisible = true
            return
        }
        if (externalMessage != null) {
            externalMessage = null
            controlsVisible = true
            return
        }
        if (externalPickerChoices != null) {
            externalPickerCancelTick++
            return
        }
        if (nextCardVisible) {
            nextCardStopped = true
            nextCardVisible = false
            controlsVisible = true
            controlsTick++
            scope.launch { seekGate.claim() }
            return
        }
        if (isTv && skipPillFocused) {
            skipPillFocused = false
            scope.launch {
                if (controlsVisible) seekGate.claim()
                else controlsAnchorGate.claim()
            }
            return
        }
        if (isTv && tvPillFocused && controlsVisible) {
            tvPillFocused = false
            controlsTick++
            scope.launch { seekGate.claim() }
            return
        }
        when (PlayerBackDiscipline.onBack(
            panelOpen = false,
            nextCardVisible = false,
            controlsVisible = controlsVisible &&
                !loading && streamError == null
        )) {
            PlayerBackAction.HIDE_CONTROLS -> {
                controlsVisible = false
                if (isTv) {
                    scope.launch { controlsAnchorGate.claim() }
                }
            }
            else -> args.onBack()
        }
    }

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
    // renderer, so video still uses the platform path. Volume
    // starts at the unified volume's player leg (below), so a
    // rebuilt player never inherits a stale level. The audio
    // attributes give playback proper media focus (pre-1.1.6 there
    // was no focus handling at all).
    // Player factory (1.15.0): first attempts always build with
    // the existing hardware factory above; the C-B7 self-healing
    // retry builds a SECOND instance through the same factory
    // shape plus a software-preferring codec selector (a built
    // ExoPlayer cannot swap codec selectors at runtime — spec
    // C-B8's builder note). The LoadControl comes from the
    // viewer's buffer preset (PlaybackSettings, C-B8).
    fun buildPlayer(softwareDecoders: Boolean): ExoPlayer {
        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)
        if (softwareDecoders) {
            renderersFactory.setMediaCodecSelector(MediaCodecSelector.PREFER_SOFTWARE)
        }
        return ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(PlaybackSettings.loadControl(context))
            // Patch B: ONE shared bandwidth meter across
            // episodes and player rebuilds (Media3's
            // singleton) — ABR starts from the measured
            // rate instead of restarting cold every
            // episode/switch.
            .setBandwidthMeter(
                androidx.media3.exoplayer.upstream
                    .DefaultBandwidthMeter
                    .getSingletonInstance(
                        context.applicationContext
                    )
            )
            .build().apply {
                // Unified volume's player leg only (<=100%);
                // the boost leg rides the LoudnessEnhancer
                // effect below, re-attached per session.
                volume = volumeLevelForPercent(volumePercent(volumeLevel, boostMb)).coerceIn(0f, 1f)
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

    var exoPlayer by  mutableStateOf(buildPlayer(softwareDecoders = decoderSoftware))

    // The one player listener, kept so a decoder swap can move
    // it to the rebuilt instance (1.22.6).
    var playerListenerRef by 
        mutableStateOf<Player.Listener?>(null)

    // The PlayerView's subtitle view, captured for the subtitle
    // timing consumer (1.22.6).
    var subtitleViewRef by 
        mutableStateOf<androidx.media3.ui.SubtitleView?>(null)

    var pipAction: (() -> Unit)? = null
    // Unified volume consumer (1.23.22): ONE volume
    // 0-200%. At or below 100% only player.volume moves;
    // above 100% the player stays full and a
    // LoudnessEnhancer on the player's audio session adds
    // up to +6 dB. The old consumer built the enhancer at
    // first composition, when Media3's audioSessionId is
    // still unset (0), without MODIFY_AUDIO_SETTINGS, and
    // swallowed the failure — boost was dead. Now the
    // enhancer attaches (and re-attaches) when the session
    // id actually arrives/changes, gain changes update
    // the live effect instead of recreating it (a swipe
    // fires many), and a refusal is told to the viewer
    // once instead of failing silently.
    val volumeEnhancerRef = 
        arrayOfNulls<android.media.audiofx.LoudnessEnhancer>(1)

    val volumeEnhancerSession =  intArrayOf(0)

    var volumeBoostFailed by  mutableStateOf(false)

    fun surfaceVolumeBoostFailure(error: Throwable) {
        Log.w("XanymePlayer", "Volume boost unavailable", error)
        if (!volumeBoostFailed) {
            volumeBoostFailed = true
            playerNote = "Volume boost isn't available on " +
                "this device — volume stays at 100%."
        }
    }
    fun releaseVolumeEnhancer() {
        val old = volumeEnhancerRef[0]
        volumeEnhancerRef[0] = null
        volumeEnhancerSession[0] = 0
        if (old != null) {
            runCatching { old.enabled = false }
            runCatching { old.release() }
        }
    }
    // Attach to [sessionId] if boost is wanted, or update
    // the live effect's gain. Session 0 = not ready yet;
    // onAudioSessionIdChanged calls back when it is.
    fun attachVolumeBoost(sessionId: Int) {
        if (sessionId == 0) return
        val gainMb = boostMb.coerceIn(0, 600)
        val live = volumeEnhancerRef[0]
        if (live != null &&
            volumeEnhancerSession[0] == sessionId
        ) {
            runCatching {
                live.setTargetGain(gainMb)
                live.enabled = gainMb > 0
            }.onFailure { surfaceVolumeBoostFailure(it) }
            return
        }
        releaseVolumeEnhancer()
        if (gainMb <= 0) return
        runCatching {
            android.media.audiofx.LoudnessEnhancer(sessionId).apply {
                setTargetGain(gainMb)
                enabled = true
            }
        }.onSuccess { created ->
            volumeEnhancerRef[0] = created
            volumeEnhancerSession[0] = sessionId
        }.onFailure { surfaceVolumeBoostFailure(it) }
    }
    // The roads every volume change takes, so state,
    // player leg, gain leg and the remembered prefs can
    // never drift apart. The panel percent control calls
    // onVolume(player leg) then onBoost(gain leg); the
    // swipe calls applyUnifiedVolume with percent/100.
    fun isFixedVolumeDevice(): Boolean = runCatching {
        val am = context.getSystemService(
            android.content.Context.AUDIO_SERVICE
        ) as android.media.AudioManager
        am.isVolumeFixed
    }.getOrDefault(false)
    fun applyVolumeLegs(
        playerLeg: Float,
        gainMb: Int,
        persist: Boolean
    ) {
        val leg = if (playerLeg.isFinite()) {
            playerLeg.coerceIn(0f, 1f)
        } else {
            1f
        }
        val gain = gainMb.coerceIn(0, 600)
        volumeLevel = leg
        boostMb = gain
        // Fixed-volume TV: setStreamVolume silently
        // no-ops, so player leg owns 0-100, boost 101-200.
        if (isFixedVolumeDevice()) {
            exoPlayer.volume = if (gain > 0) 1f else leg
        } else {
        exoPlayer.volume = 1f
        runCatching {
            val am = context.getSystemService(
                android.content.Context.AUDIO_SERVICE
            ) as android.media.AudioManager
            val max = am.getStreamMaxVolume(
                android.media.AudioManager.STREAM_MUSIC
            ).coerceAtLeast(1)
            val target = if (gain > 0) max else
                kotlin.math.round(leg * max).toInt()
                    .coerceIn(0, max)
            if (am.getStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC
                ) != target
            ) {
                am.setStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC,
                    target, 0
                )
            }
            if (gain == 0) {
                volumeLevel = target.toFloat() / max
            } else {
                volumeLevel = 1f
            }
        }.onFailure {
            exoPlayer.volume = if (gain > 0) 1f else leg
        }
        }
        val live = volumeEnhancerRef[0]
        if (live != null &&
            volumeEnhancerSession[0] == exoPlayer.audioSessionId &&
            volumeEnhancerSession[0] != 0
        ) {
            runCatching {
                live.setTargetGain(gain)
                live.enabled = gain > 0
            }.onFailure { surfaceVolumeBoostFailure(it) }
        } else if (gain > 0) {
            attachVolumeBoost(exoPlayer.audioSessionId)
        }
        if (persist) {
            prefs.edit()
                .putFloat(PlayerPrefs.KEY_VOLUME, volumeLevel)
                .putInt(PlayerPrefs.KEY_VOLUME_BOOST_MB, gain)
                .apply()
        }
    }
    fun applyUnifiedVolume(fraction: Float, persist: Boolean) {
        applyVolumeLegs(
            unifiedVolumePlayerFraction(fraction),
            unifiedVolumeGainMb(fraction),
            persist
        )
    }
    // Truth on open + hardware keys: display follows
    // phone media volume; boost only while phone is
    // at max (lowering phone volume clears boost, so
    // screen and sound can never disagree).
    fun syncVolumeFromPhone(healZero: Boolean = false) {
        if (isFixedVolumeDevice()) return // never wipe leg/boost
        runCatching {
            val am = context.getSystemService(
                android.content.Context.AUDIO_SERVICE
            ) as android.media.AudioManager
            val max = am.getStreamMaxVolume(
                android.media.AudioManager.STREAM_MUSIC
            ).coerceAtLeast(1)
            var cur = am.getStreamVolume(
                android.media.AudioManager.STREAM_MUSIC
            )
            // Zero heal (1.23.31): phone stream 0
            // with a saved nonzero level restores
            // the saved level (min one step) instead
            // of opening silent at 0%.
            if (healZero && cur == 0) {
                val saved = prefs.getFloat(
                    PlayerPrefs.KEY_VOLUME, 1f
                )
                if (saved > 0f) {
                    cur = kotlin.math.round(saved * max)
                        .toInt().coerceIn(1, max)
                    am.setStreamVolume(
                        android.media.AudioManager
                            .STREAM_MUSIC, cur, 0
                    )
                }
            }
            volumeLevel = cur.toFloat() / max
            if (cur < max && boostMb > 0) {
                boostMb = 0
                volumeEnhancerRef[0]?.let { live ->
                    runCatching {
                        live.setTargetGain(0)
                        live.enabled = false
                    }
                }
            }
            exoPlayer.volume = 1f
        }
    }

    // One speed-choice write path (Round 1): the global default
    // AND this show's own memory move together, so the next
    // episode of THIS show restores the choice while a show
    // never set still rides the global.
    fun setSpeedChoice(newSpeed: Float) {
        speed = newSpeed
        exoPlayer.setPlaybackSpeed(newSpeed)
        // Per-show memory only (1.22.7): the global KEY_SPEED is
        // the Settings "Default playback speed" — a speed picked
        // for one show must not rewrite every show's default.
        // Source-only plays (no show key) write the global.
        if (showSpeedKey != null) {
            prefs.edit().putFloat(showSpeedKey, newSpeed).apply()
        } else {
            prefs.edit().putFloat(PlayerPrefs.KEY_SPEED, newSpeed).apply()
        }
    }

    // Player essentials (1.22.9, rows 81-82): the visible
    // controls' actions, each reusing the existing consumer —
    // speed rides setSpeedChoice (per-show memory included),
    // fit rides resizePref + its persisted key; lock/unlock
    // live above the BackHandler (their first caller).
    fun cycleSpeed() {
        setSpeedChoice(nextSpeedChoice(speed))
        controlsTick++
    }

    fun cycleFit() {
        val next = (resizePref + 1) % 3
        resizePref = next
        prefs.edit().putInt(PlayerPrefs.KEY_RESIZE, next).apply()
        playerNote = "Screen fit: ${fitChipLabel(next)}"
        controlsTick++
    }

    /**
     * A server the viewer picked becomes current (quality
     * pick, source pick): set the audio intent from its
     * label and the separate-file pick that goes with it.
     * Dub -> its dub audio file (preferred languages first);
     * Soft/Hard -> original (-1), unless the viewer picked
     * audio manually this session, whose dub file rides by
     * language; unknown type -> the shipped preserve-by-
     * language. Per-show memory / preferred language still
     * re-apply in onTracksChanged and win over the
     * Soft/Hard return there. Embedded-track intent is
     * finished in onTracksChanged (tracks don't exist yet).
     */
    fun applyServerAudioIntent(
        link: VideoLink,
        prevDubLang: String?,
        explicitPick: Boolean = false
    ) {
        // Label = playback reads the effective type too:
        // a server the panel calls Dub (files/remembered
        // proof) plays its dub audio, Soft/Hard original.
        serverAudioIntent =
            serverAudioIntentFor(effectiveTypeForLink(link))
        // Per-user default wins on multi-audio links: hard/soft
        // default means original audio + subtitles, never forced
        // dub just because dub tracks exist (AniHub verdict).
        val userDefault = com.xanyme.app.data.PlaybackSettings
            .preferredSubType(context)
        // An explicit Dub server tap beats the global
        // hard/soft default (owner Zoro Dub silence):
        // label = playback for a hand pick; only auto /
        // failover picks ride the default.
        val explicitDub = explicitPick &&
            effectiveTypeForLink(link) == "dub"
        audioIntentRevision++
        typedAudioIntent = audioIntentForServerPick(
            explicitPick = explicitPick,
            effectiveType = effectiveTypeForLink(link),
            revision = audioIntentRevision,
            languageHint = prevDubLang,
            preferDubDefault = userDefault == "dub"
        )
        val explicitSub = explicitPick &&
            effectiveTypeForLink(link) in setOf("sub", "soft", "hard")
        if (explicitSub && manualAudioLang != null &&
            manualAudioLang != "orig") {
            manualAudioLang = null
            manualAudioThisSession = false
        }
        if (explicitDub) {
            // Newest hand pick wins: old Sub/original
            // memory must not silently re-apply in
            // onTracksChanged over this Dub tap.
            serverAudioIntent = "dub"
            if (manualAudioLang == "orig") {
                manualAudioLang = null
                manualAudioThisSession = false
            }
        }
        mergeFallbackUsed = false
        mergeHeardRetryUsed = false
        if ((userDefault == "hard" || userDefault == "soft") &&
            manualAudioLang == null && !explicitDub
        ) {
            serverAudioIntent = "original"
        }
        // A remembered "original audio" for THIS show
        // outranks the global Dub default: failover and
        // server switches must not resurrect a dub the
        // viewer already turned away from on this show.
        val rememberedOrig = showAudioKey?.let {
            prefs.getString(it, null)
        } == "orig" ||
            playbackIntent?.audioLang == "orig"
        val intentAudioOrig = rememberedOriginalApplies(
            intent = typedAudioIntent
                ?: AudioIntent.EpisodeDefault(
                    false, null, audioIntentRevision
                ),
            rememberedOriginal = rememberedOrig,
            manualAudioLanguage = manualAudioLang
        ) && !explicitDub
        if (userDefault == "dub" && manualAudioLang == null &&
            !intentAudioOrig &&
            link.audioUrls.isNotEmpty()
        ) {
            serverAudioIntent = "dub"
        }
        val memoryLang = showAudioKey
            ?.let { prefs.getString(it, null) }
            ?.removePrefix("ext:")?.removePrefix("lang:")
            ?.takeIf { it.isNotBlank() && it != "orig" }
            ?: playbackIntent?.audioLang
                ?.takeIf { it.isNotBlank() && it != "orig" }
        audioPick = separateAudioPickIndex(
            link.audioUrls.map { it.first },
            if (intentAudioOrig ||
                ((userDefault == "hard" ||
                    userDefault == "soft") &&
                    manualAudioLang == null &&
                    memoryLang == null && !explicitDub)
            ) {
                listOf("orig")
            } else {
                listOfNotNull(
                    manualAudioLang,
                    if (manualAudioThisSession) prevDubLang else null,
                    memoryLang,
                    prefAudioLang.takeIf { it.isNotBlank() }
                )
            },
            serverAudioIntent
        )
        if (audioPick >= 0) mergeFallbackUsed = false; mergeHeardRetryUsed = false
    }

    fun prepare(
        link: VideoLink,
        startAtMsArg: Long,
        play: Boolean,
        mimeOverride: com.xanyme.app.data.StreamTyping.MimeOverride =
            com.xanyme.app.data.StreamTyping.MimeOverride.AUTO,
        useFallbackHeaders: Boolean = false,
        headerOverride: Map<String, String>? = null,
        // Late subtitle re-attach (same link, rebuilt
        // item): stale track-group overrides are
        // cleared and the viewer's manual audio
        // language + remembered height re-apply by
        // name on the new groups, exactly like a
        // fresh prepare — the flag names the road
        // for the call site/Diagnostics.
        reattachSubtitles: Boolean = false
    ) {
        // Record how this prepare typed its link (ready
        // learns a proved hidden-HLS shape; a format
        // failure evicts a wrong lesson) and put the
        // loading spinner up NOW: the gap before
        // STATE_BUFFERING — a silent FORCE_HLS retry, a
        // failover, a server switch — must never read as
        // a frozen frame. STATE_READY clears it.
        preparedMimeOverride = mimeOverride
        preparedLinkUrl = link.url
        subOffsetAppliedMs = subDelayMs
        buffering = true
        // Carried place truth (1.22.42): every prepare
        // records where this stream is meant to start.
        // First load hands 0 with the resume place in
        // pendingSeekMs — that place is the carried
        // one. A deliberate restart hands 0 with no
        // pending place and clears it.
        carriedPlaceMs = when {
            startAtMsArg > 0L -> startAtMsArg
            pendingSeekMs > 0L -> pendingSeekMs
            else -> 0L
        }
        if (carriedPlaceMs > 0L) {
            positionMs = carriedPlaceMs
        }
        // Mark this link tried for the failover ladder
        // (1.22.9): every caller sets currentIndex to the
        // link it prepares, retries of the same link included.
        if (videos.getOrNull(currentIndex) == link) {
            triedLinkIndices = triedLinkIndices + currentIndex
        }
        // Remembered-hard exclusion (reviewer fix): a
        // server whose type memory proves Hard sub
        // never plays borrowed subtitle files over its
        // burned-in text, whatever borrowing attached
        // before the memory was read.
        // Classification never drops provided files:
        // own files always stay selectable. Exact
        // borrowed-file identity (1.23.37, review
        // fix): only the stamped borrowedSubtitleUrls
        // come off — a legacy unstamped link keeps its
        // files, because borrowedFrom alone cannot
        // prove which of them are the donor's and
        // stripping all could drop its own.
        val playLink = if (
            effectiveTypeForLink(link) == "hard"
        ) {
            hardStripBorrowedSubtitles(link)
        } else {
            link
        }
        // Borrowed subtitle files fetch with the DONOR
        // server's Referer/Origin/User-Agent (the
        // subtitle host may refuse the recipient's) —
        // subtitle files ONLY (1.22.67). The stream
        // itself always keeps this link's OWN stated
        // headers byte-exact: stream hosts are
        // referer-strict (Anistream Nero wants
        // animex.one; the old whole-stream donor merge
        // sent Yuki's megaplay.buzz and playback died).
        // Routing is per request URI in
        // SubtitleHeaderRoutingFactory; segments,
        // variants, separate audio and embedded
        // renditions all ride the stream factory.
        // Donor-header routing covers exactly the
        // stamped borrowed files still present
        // (1.23.37, review fix), never this server's
        // own files beside them: a stamped set
        // disjoint from the current files routes
        // nothing, and a legacy unstamped set routes
        // nothing — no all-files donor routing.
        val borrowedSubtitleUrls =
            borrowedSubtitleRouteUrls(playLink)
        // Streams ride the shared OkHttp client (1.1.4) — the same
        // client the sources resolve with, including its
        // DNS-over-HTTPS resolver — instead of a separate HTTP stack
        // on the system resolver, which is exactly the resolver that
        // sinkholes source domains on the owner's network. The
        // link's own headers (UA included) ride as default request
        // properties; OkHttp follows redirects itself.
        // Local mode (1.16.0): the file is already on this device,
        // so it reads through the plain local data source — no
        // HTTP stack, no playback cache — while the MediaSource
        // built below is the very same one a streamed link gets,
        // so a downloaded playlist.m3u8 plays through the HLS
        // machinery exactly like a streamed one.
        val sourceFactory = if (args.localMode) {
            DefaultMediaSourceFactory(context)
                .setSubtitleParserFactory(OffsetSubtitleParserFactory { subDelayMs })
                .setDataSourceFactory(DefaultDataSource.Factory(context))
        } else {
            val sharedClient =
                eu.kanade.tachiyomi.network.NetworkHelper.get().client
            // Sanitise at prepare (1.23.33): stated
            // Host/Range/Content-Length/Connection/
            // Accept-Encoding and invalid entries
            // never reach OkHttp (it throws on
            // invalid values and a stated Range
            // breaks segment reads); repeated
            // Cookie entries merge into one.
            val baseStreamHeaders = sanitiseStreamHeaders(
                headerOverride ?: if (useFallbackHeaders) {
                    fallbackStreamHeadersFor(
                        streamHeadersFor(playLink)
                    )
                } else {
                    streamHeadersFor(playLink)
                }
            )
            // App-road marker (stripped by the shared
            // interceptor): playback HTTP is never
            // deadline-cancelled by a resolving
            // candidate (1.22.54).
            val streamHttpFactory = OkHttpDataSource.Factory(
                sharedClient
            ).setDefaultRequestProperties(
                baseStreamHeaders +
                    ("X-Xanyme-App-Road" to "1")
            )
            val linkCleanSubs = if (borrowedSubtitleUrls.isEmpty()) {
                playLink.subtitleUrls.map { it.second }.filter { it in cleanSubtitleUrls }.toSet()
            } else {
                emptySet()
            }
            // Subtitle-road headers when routing is
            // active (donor identity for borrowed
            // files, clean set for proved-clean own
            // files); empty = subtitles ride the
            // stream factory. Named once so the
            // routing factory and the cache identity
            // below hash the same set.
            val subtitleRouteHeaders = when {
                borrowedSubtitleUrls.isNotEmpty() ->
                    sanitiseStreamHeaders(
                        subtitleHeadersFor(playLink)
                    )
                linkCleanSubs.isNotEmpty() ->
                    sanitiseStreamHeaders(
                        cleanSubtitleHeadersFor(
                            streamHeadersFor(playLink)
                        )
                    )
                else -> emptyMap()
            }
            val subtitleRouteUrls = when {
                borrowedSubtitleUrls.isNotEmpty() ->
                    borrowedSubtitleUrls
                else -> linkCleanSubs
            }
            val httpFactory: androidx.media3.datasource
                .DataSource.Factory =
                if (subtitleRouteUrls.isNotEmpty()) {
                    SubtitleHeaderRoutingFactory(
                        streamFactory = streamHttpFactory,
                        subtitleFactory =
                            OkHttpDataSource.Factory(sharedClient)
                                .setDefaultRequestProperties(
                                    subtitleRouteHeaders +
                                        ("X-Xanyme-App-Road" to "1")
                                ),
                        subtitleUrls = subtitleRouteUrls
                    )
                } else {
                    streamHttpFactory
                }
            // Playback cache (1.15.0, C-B8): the factory above is
            // wrapped at the DataSource.Factory level in a
            // CacheDataSource over the shared SimpleCache, so the
            // link's per-source headers/cookies ride the upstream
            // factory untouched and only the bytes are cached.
            // The hashed header identity combines the
            // stream base set with the subtitle/donor
            // set (review fix): the same subtitle URL
            // fetched under a donor identity must never
            // serve another identity's cached bytes.
            DefaultMediaSourceFactory(context)
                .setSubtitleParserFactory(OffsetSubtitleParserFactory { subDelayMs })
                .setDataSourceFactory(
                    PlaybackCache.factory(
                        context,
                        DefaultDataSource.Factory(context, httpFactory),
                        playbackCacheHeaderIdentity(
                            baseStreamHeaders,
                            subtitleRouteHeaders
                        )
                    )
                )
        }
        // The item is built by buildVideoMediaItem: explicit MIME
        // typing from the URL (1.1.9) + the subtitle configurations
        // (only the FIRST soft sub flagged default — flagging them
        // all, the pre-1.1.6 behaviour, left which one plays to the
        // track selector's tie-breaking).
        // Sniffed subtitle formats ride along: a file whose
        // content proved SRT/ASS/TTML is never re-guessed as
        // WebVTT from its extension-less URL on a re-prepare.
        // The link's headers ride the same data-source
        // factory for subtitle files as for the video.
        val item = buildVideoMediaItem(
            playLink, mimeOverride,
            subtitleMimeOverrides = playLink.subtitleUrls.indices
                .mapNotNull { idx ->
                    subtitleMimeOverrides["${link.url}|$idx"]
                        ?.let { idx to it }
                }.toMap(),
            preferredSubLang = when {
                subPref == "off" || subtitleIntentOff() ||
                    (effectiveTypeForLink(playLink) == "hard" &&
                        playLink.subtitleUrls.isEmpty()) ->
                    "off"
                subPref.startsWith("track:") -> subPref
                    .removePrefix("track:")
                    .substringBefore("|")
                playbackIntent?.subtitleLang
                    ?.takeIf { it.isNotBlank() } != null ->
                    playbackIntent?.subtitleLang ?: ""
                // Explicit user pref only. No pref:
                // source default wins — blank and
                // "source-default" both flag the
                // source's first file in source
                // order in buildVideoMediaItem,
                // never a forced English.
                else -> prefSubLang.ifBlank {
                    "source-default"
                }
            }
        )
        val mainSource = sourceFactory.createMediaSource(item)
        // Separate-file audio (the source's dub): merged with the
        // video as a parallel source — the way the extension model
        // intends audioTracks to be heard. audioPick < 0 plays the
        // video's own audio untouched.
        val rawAudioEntry = if (audioPick >= 0) {
            playLink.audioUrls.getOrNull(audioPick)
        } else {
            null
        }
        // Master-only guard (AniHub, verified 1.22.40):
        // a separate-audio entry that is the handed
        // master's own EXT-X-MEDIA rendition was already
        // stripped in the loader by exact rendition
        // match (ExtensionLoader
        // .stripVerifiedInStreamAudio) — it plays
        // in-stream and embedded selection owns it.
        // Whatever separate audio reaches here is
        // genuinely separate (a dub playlist in the
        // same directory included) and merges; no
        // directory guess may kill it.
        val audioEntry = rawAudioEntry
        val playSource = if (audioEntry != null) {
            val audioItem = buildAudioMediaItem(
                audioEntry.second, mimeOverride,
                languageLabel = audioEntry.first,
                externalIndex = audioPick
            )
            MergingMediaSource(
                true, false, mainSource,
                sourceFactory.createMediaSource(audioItem)
            )
        } else {
            mainSource
        }
        tracks = null
        appliedSubPrefKey = null
        // Reattach included (second-review P2): the
        // rebuilt item's track groups are NEW objects,
        // so the audio choice must re-apply by
        // language on them — keeping the applied key
        // claimed left the selector's auto pick (a
        // dub could replace the hand-picked audio).
        appliedAudioKey = null
        // Fresh item, fresh cue watch (row 128): the new
        // stream's selected track must prove its cues again,
        // and its text tracks get their own Diagnostics
        // record. Switching back re-prepares, so the
        // subtitle choice re-applies clean there too.
        cueHealAttempts = 0
        cueTriedTrackKeys = emptySet()
        cueSeenTrackKey = null
        cueWatchTrackKey = null
        cueWatchAccumMs = 0L
        cueWatchLastTickMs = 0L
        cueWatchLastPositionMs = -1L
        textTrackDiagKey = null
        // Fresh item, fresh no-subtitle settle clock; the
        // once-per-link key itself survives a same-link
        // re-prepare (audio pick) so the note never repeats.
        noSubWatchLinkKey = null
        noSubWatchSinceMs = 0L
        cueDeadNoteTrackKey = null
        // A deferred subtitle note belonged to the old
        // item; the new stream earns its own. Tracks
        // readiness likewise never rides across a prepare.
        pendingSubtitleNote = null
        tracksSettledLinkKey = null
        tracksSettleWatchKey = null
        tracksSettleSinceMs = 0L
        // 1.22.6 (owner: source1 soft subs -> source2 hard subs
        // showed stale subtitle options; changing subtitles
        // stopped playing): track overrides from the OLD stream
        // must never ride into the new one. Clear audio+text
        // overrides and re-enable both types here; the persisted
        // subtitle choice + per-show audio memory re-apply from
        // the NEW stream's real track list in onTracksChanged.
        val subOffNow = subPref == "off" ||
            subtitleIntentOff() ||
            (effectiveTypeForLink(playLink) == "hard" &&
                playLink.subtitleUrls.isEmpty())
        exoPlayer.trackSelectionParameters =
            exoPlayer.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(
                    C.TRACK_TYPE_TEXT, subOffNow
                )
                // Preferred text language on the
                // selector itself: explicit user/intent
                // language only. Blank = no preference,
                // so the source's DEFAULT rendition /
                // source order stands — never forced
                // English. Off/hard: text disabled.
                .setPreferredTextLanguage(
                    if (subOffNow) {
                        null
                    } else {
                        subtitleLanguageCode(
                            when {
                                subPref.startsWith("track:") ->
                                    subPref
                                        .removePrefix("track:")
                                        .substringBefore("|")
                                else ->
                                    playbackIntent
                                        ?.subtitleLang
                                        ?.takeIf {
                                            it.isNotBlank()
                                        }
                                        ?: prefSubLang
                            }
                        )
                    }
                )
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                // Merged dub language on the selector
                // itself (1.23.25): blank-format merged
                // track still wins over embedded
                // original; cleared when no merge.
                .setPreferredAudioLanguage(
                    audioEntry?.first?.let {
                        subtitleLanguageCode(it)
                    }
                )
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                // Audio/video overrides name the OLD
                // item's track groups — on a reattach
                // they match nothing in the rebuilt
                // item and only block re-apply. Clear
                // always; the manual language and the
                // remembered height re-apply by name
                // on the new groups (second-review
                // P2), Auto needs nothing.
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                .build()
        appliedVariantLinkKey = null
        // 1.22.6: start position rides setMediaSource atomically.
        // The old prepare()+seekTo() pair could land the seek
        // before the item was ready on a fresh source/quality/
        // audio switch and restart from zero (owner: source and
        // sub/dub switches lose the place / cut the video).
        exoPlayer.setMediaSource(playSource, startAtMsArg.coerceAtLeast(0L))
        exoPlayer.setPlaybackSpeed(speed)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = play && !externalParked
        streamError = null
        nextFired = false
        // A fresh link restarts the stall watchdog's grace
        // window (1.17.3).
        stallLastPositionMs = -1L
        stallFired = false
        // Patch B: a fresh prepare owes a first frame
        // again; buffering evidence restarts with it.
        watchdogState = if (reattachSubtitles &&
            watchdogState.phase == WatchdogPhase.PLAYING) {
            watchdogState.copy(actionInFlight = false)
        } else {
            watchdogState.onPrepare(
                android.os.SystemClock.elapsedRealtime(),
                playLink.url + "|" + playLink.hoster.key +
                    "|pin:" + (playLink.masterPinHeight ?: 0) +
                    "|h:" + (videoLinkResolution(playLink) ?: 0) +
                    "|bw:" + (playLink.bitrate ?: 0),
                hasMaster = playLink.hasMasterPin
            )
        }
        firstFramePrepareAtMs =
            android.os.SystemClock.elapsedRealtime()
        firstFrameWaitedMs = 0L
        if (!reattachSubtitles) {
            firstFrameRendered = false
            detailsPlayingMs = 0L
        }
        firstFrameFired = false
        bufferingAccumMs = 0L
        bufferingSinceMs = 0L
        // Play-attempt record (1.23.22): the prepare
        // leg, naming the server + height actually
        // handed to the player — labels only, never
        // a URL. First mark of the stage wins, so a
        // retry/re-attach never rewrites the leg.
        if (!args.localMode) {
            com.xanyme.app.data.Diagnostics
                .noteAttemptStage(
                    "prepare",
                    serverLabel = videoLinkServerName(
                        playLink
                    ).ifBlank {
                        playLink.hoster.name
                    },
                    height = playLink.masterPinHeight
                        ?: videoLinkResolution(playLink),
                    fromDrain = playLink.fromDrain
                )
        }
    }

    /**
     * Link list per play (1.22.9, row 84): every play records
     * the ranked server list (labels + types) and any dropped
     * hosters in Diagnostics, so a phone-vs-TV divergence is
     * comparable from one screenshot each instead of guessed.
     */
    fun recordLinkList(
        links: List<VideoLink>,
        dropped: List<ExtensionBridge.DroppedHoster>,
        servingSource: String?
    ) {
        if (links.isEmpty()) return
        // Effective types (the one type truth): parsed, the
        // link's own files/audio, remembered — embedded
        // evidence belongs to the playing link's own
        // text-track record, not this pre-play list.
        val types = links.map { link ->
            effectiveTypeForLink(
                link,
                memorySourceName =
                    servingSource ?: activeSourceName
            )
        }
        scope.launch {
            com.xanyme.app.data.Diagnostics.record(
                args.db, servingSource ?: activeSourceName ?: "Unknown source",
                "", "Playing the stream",
                "Link list (${links.size}) — playing " +
                    videoLinkLabel(links[0], types[0]) +
                    " (1 of ${links.size})",
                buildString {
                    links.forEachIndexed { i, link ->
                        append(
                            "${i + 1}. " +
                                videoLinkLabel(link, types[i])
                        )
                        append(
                            " [type=${types[i].ifBlank { "?" }}]"
                        )
                        // Universal per-link track evidence
                        // (1.22.37): counts + labels + host +
                        // redacted path shape for EVERY link
                        // and source — never a signed URL.
                        append(
                            " audio=${link.audioUrls.size}" +
                                link.audioUrls.map { it.first }
                                    .takeIf { it.isNotEmpty() }
                                    ?.joinToString(",", " [", "]")
                                    .orEmpty() +
                                " subs=${link.subtitleUrls.size}" +
                                if (link.borrowedSubtitlesFrom
                                        .isNotBlank()
                                ) {
                                    " borrowedFrom=" +
                                        link.borrowedSubtitlesFrom
                                } else {
                                    ""
                                } +
                                link.subtitleUrls.map { it.first }
                                    .takeIf { it.isNotEmpty() }
                                    ?.joinToString(",", " [", "]")
                                    .orEmpty() +
                                " " + com.xanyme.app.data
                                    .TrackRecovery
                                    .redactedShape(link.url)
                        )
                        append("\n")
                    }
                    val recoveryNotes = com.xanyme.app.data
                        .ExtensionBridge.drainTrackRecoveryNotes()
                    if (recoveryNotes.isNotEmpty()) {
                        append("Track recovery:\n")
                        recoveryNotes.forEach { append("- $it\n") }
                    }
                    if (dropped.isNotEmpty()) {
                        append("Dropped hosters:\n")
                        dropped.forEach {
                            append("- ${it.hosterName.ifBlank { "(unnamed server)" }}\n")
                        }
                    }
                }
            )
        }
    }

    /**
     * Cross-source failover (1.1.9): ask the caller's loader for
     * the same episode from the next untried source and swap the
     * link set over, keeping the viewer's place. The note
     * announces the switch in plain words, no source names
     * (Patch A clean loading). When no source
     * is left, the error view says so in plain words.
     */
    fun tryNextSource() {
        val loaderFn = args.nextSourceLoader ?: return
        // Row 193: a manual pick in flight outranks automatic
        // failover — the old stream erroring/stalling while
        // the viewer's chosen source resolves must not bump
        // the generation and drop their pick.
        if (sourceSwitching) return
        // A hand pick in flight outranks automatic
        // failover too: never bump its generation away.
        if (pendingPickBusy != null) return
        // Row 193: automatic failover is a generation too —
        // a manual pick made while it resolves supersedes it.
        val generation = ++sourceGeneration
        currentResolveGeneration = generation
        // Cancel a superseded failover/switch job (never the
        // Stage-2 load that may be calling us from its catch).
        if (resolveJobKind != "load") resolveJob?.cancel()
        resolveJobKind = "failover"
        // Details fill stops for failover; it
        // restarts after the next first frame.
        stopLoadAllAndDrain()
        watchdogState = watchdogState.onResolveStart(
            android.os.SystemClock.elapsedRealtime(), false)
        loading = true
        resolveJob = scope.launch {
            // Honest failover (1.23.30): before other
            // sources, untried SAME-source servers
            // are tried serially, bounded
            // (SAME_SOURCE_FAILOVER_MAX), a 429 stops
            // the same-source walk at once. Every
            // tried/skipped server and source is
            // recorded with its real reason.
            val attempts = mutableListOf<
                com.xanyme.app.data.Diagnostics
                    .FailoverAttempt>()
            val sameSid = servingSourceId
                .takeIf { it != 0L } ?: pendingSourceId
            val sameEp = servingEpisodeUrl
                .ifBlank { pendingEpisodeUrl }
            val attemptElapsedMs =
                android.os.SystemClock.elapsedRealtime() -
                    watchdogState.attemptStartedAtMs
            if (!args.localMode && sameSid != 0L &&
                sameEp.isNotBlank() &&
                (firstFrameRendered ||
                    com.xanyme.app.data.StreamWalkPolicy
                        .sameSourcePendingDue(
                            attemptElapsedMs))
            ) {
                val rows = ExtensionBridge
                    .pendingServerRows(sameSid, sameEp)
                rows.filter { it.failed }.forEach { row ->
                    attempts += com.xanyme.app.data
                        .Diagnostics.FailoverAttempt(
                            row.name, tried = false,
                            row.verdict.shortReason
                                .ifBlank {
                                    "already failed"
                                }
                        )
                }
                val untried = rows.filter { row ->
                    !row.failed && !row.loading &&
                        row.slotState !in setOf(
                            "ready", "playing"
                        ) &&
                        row.deferredVariantCount == 0
                }
                var triedCount = 0
                var rateStopped = false
                for (row in untried) {
                    if (generation != sourceGeneration) {
                        return@launch
                    }
                    if (rateStopped) {
                        attempts += com.xanyme.app.data
                            .Diagnostics
                            .FailoverAttempt(
                                row.name, tried = false,
                                "rate-limited — stopped"
                            )
                        continue
                    }
                    if (triedCount >= 1) {
                        attempts += com.xanyme.app.data
                            .Diagnostics
                            .FailoverAttempt(
                                row.name, tried = false,
                                "not tried — same-source " +
                                    "limit reached"
                            )
                        continue
                    }
                    triedCount++
                    autoPendingFallbacks++
                    val result = try {
                        ExtensionBridge
                            .fetchPendingManual(
                                sameSid, sameEp,
                                row.slotId
                                    .ifBlank { row.name },
                                args.mediaId
                            )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        attempts += com.xanyme.app.data
                            .Diagnostics
                            .FailoverAttempt(
                                row.name, tried = true,
                                t.plainUserReason()
                            )
                        if (com.xanyme.app.data
                                .SourceRateGate
                                .isRateLimited(t)
                        ) {
                            rateStopped = true
                        }
                        continue
                    }
                    if (generation != sourceGeneration) {
                        return@launch
                    }
                    if (result.state ==
                        com.xanyme.app.data
                            .ManualPickState.PLAYABLE &&
                        result.videos.isNotEmpty()
                    ) {
                        val baseUrl = (LoadedExtensions
                            .byId(sameSid) as?
                            eu.kanade.tachiyomi
                                .animesource.online
                                .AnimeHttpSource)
                            ?.baseUrl
                        val incoming = result.videos
                            .toLinks(
                                baseUrl,
                                PlaybackSettings
                                    .preferredSubType(
                                        context
                                    )
                            ).links
                        val (merged, fresh) =
                            mergeIncomingLinks(
                                videos, incoming
                            )
                        val target =
                            manualPendingTargetIndex(
                                merged, incoming, fresh,
                                playbackIntent
                                    ?.resolution
                                    ?: PlaybackSettings
                                        .preferredQuality(
                                            context
                                        )
                            )
                        if (target < 0) {
                            attempts += com.xanyme.app
                                .data.Diagnostics
                                .FailoverAttempt(
                                    row.name,
                                    tried = true,
                                    "gave no playable video"
                                )
                            continue
                        }
                        attempts += com.xanyme.app.data
                            .Diagnostics
                            .FailoverAttempt(
                                row.name, tried = true,
                                "playing"
                            )
                        failoverAttempts = attempts
                        finishResolve(generation)
                        deferredStreamError = null
                        val prevDubLang = videos
                            .getOrNull(currentIndex)
                            ?.audioUrls
                            ?.map { it.first }
                            ?.elementAtOrNull(audioPick)
                        videos = borrowSiblingSubtitles(
                            merged,
                            provenNoTextUrls()
                        )
                        currentIndex = target
                        triedLinkIndices = emptySet()
                        softwareRetryUsed = false
                        hlsRetriedIndex = -1
                        untypedRetriedIndex = -1
                        streamSniffRetriedIndex = -1
                        headerRetriedIndex = -1
                        mergeFallbackUsed = false
                        mergeHeardRetryUsed = false
                        applyServerAudioIntent(
                            videos[target], prevDubLang
                        )
                        streamError = null
                        showSourceOffer = false
                        loading = false
                        playerNote =
                            "Trying another server"
                        prepare(
                            videos[target],
                            positionMs, true
                        )
                        return@launch
                    }
                    attempts += com.xanyme.app.data
                        .Diagnostics.FailoverAttempt(
                            row.name, tried = true,
                            result.reason.ifBlank {
                                when (result.state) {
                                    com.xanyme.app.data
                                        .ManualPickState
                                        .RATE_LIMITED ->
                                        "rate-limited — " +
                                            "wait"
                                    com.xanyme.app.data
                                        .ManualPickState
                                        .DEADLINE_DEFERRED ->
                                        "wasn't tried " +
                                            "in time"
                                    com.xanyme.app.data
                                        .ManualPickState
                                        .NOT_TRIED ->
                                        "wasn't tried yet"
                                    com.xanyme.app.data
                                        .ManualPickState
                                        .STALE ->
                                        "server list changed"
                                    else ->
                                        "didn't answer"
                                }
                            }
                        )
                    if (result.state ==
                        com.xanyme.app.data
                            .ManualPickState
                            .RATE_LIMITED
                    ) {
                        rateStopped = true
                    }
                }
            }
            failoverAttempts = attempts
            val next = try {
                loaderFn()
            } catch (e: CancellationException) {
                // Scope itself cancelled = leaving the
                // player; nothing to settle. A loader-side
                // cancellation must not strand loading.
                if (isActive) settleCancelledResolve(generation)
                throw e
            } catch (t: Throwable) {
                // Real reason preserved (1.23.30),
                // never collapsed to a generic line.
                LoadedLinks(
                    emptyList(),
                    failureReason = t.plainUserReason(),
                    failureDetail = t.fullReason()
                )
            }
            if (generation != sourceGeneration) {
                // Superseded by a manual pick: drop quietly,
                // release this set's proxy claim, and settle
                // the flags only if no current resolve owns
                // them (a cancel bump owns nothing).
                next?.videos?.let {
                    LocalProxyServers.releaseForLinks(it)
                }
                settleSupersededResolve()
            } else if (next != null && next.videos.isNotEmpty()) {
                attempts += com.xanyme.app.data
                    .Diagnostics.FailoverAttempt(
                        next.sourceName
                            ?: "Another source",
                        tried = true, "playing"
                    )
                failoverAttempts = attempts
                finishResolve(generation)
                // Commit AFTER prepare succeeds (below), not
                // on resolve success alone (reviewer P2).
                currentDroppedHosters = next.dropped
                deferredStreamError = null
                val from = activeSourceName
                val nextName = next.sourceName ?: "the next source"
                // Failover ranks by the show's manual intent
                // (nearest first) and never overwrites it.
                val ranked = rankedLinks(next.videos, next.sourceName)
                activeSourceName = next.sourceName
                activeSourceKeyState = next.sourceId.toString()
                // Simple words only (owner, 1.22.27): a
                // dropped server is named in the Quality
                // panel, never toasted. Failover announced,
                // never silent — plain words, no names
                // (Patch A), before any external handoff.
                val externalOwed =
                    (playerChoice !=
                        ExternalPlayer.MODE_INTERNAL &&
                        !externalDecisionMade) ||
                        externalUsedThisEpisode
                // Clean loading/switching (Patch A): no
                // source/server names in trying/opening
                // notes — the failover is still announced
                // in plain words, never silent, and the
                // names stay in Diagnostics / Quality /
                // the Source picker. playingNote (what is
                // now playing) is a confirmation, kept.
                playerNote = if (externalOwed) {
                    "Opening in the other player"
                } else if (
                    next.dropped.isNotEmpty() ||
                    intentDivergenceNote(ranked, next.sourceName) != null
                ) {
                    playingNote(ranked[0])
                        ?: "Trying another source"
                } else if (from != null && from != nextName) {
                    "That source couldn't play — " +
                        "trying another source"
                } else {
                    "Trying another source"
                }
                val prevDubLang = videos
                    .getOrNull(currentIndex)
                    ?.audioUrls?.map { it.first }
                    ?.elementAtOrNull(audioPick)
                val replacedLinks = videos
                videos = ranked
                servingSourceId = next.sourceId
                servingEpisodeUrl = next.episodeUrl
                servingAnimeUrl = next.animeUrl
                servingAnimeTitle = next.animeTitle
                currentIndex = 0
                triedLinkIndices = emptySet()
                softwareRetryUsed = false
                hlsRetriedIndex = -1
                untypedRetriedIndex = -1
                streamSniffRetriedIndex = -1
                headerRetriedIndex = -1
                mergeFallbackUsed = false; mergeHeardRetryUsed = false
                applyServerAudioIntent(ranked[0], prevDubLang)
                streamError = null
                showSourceOffer = false
                loading = false
                recordLinkList(ranked, next.dropped, next.sourceName)
                // External player choice still owed (the first
                // source failed at resolve, before any link
                // existed to hand over): hold paused and owe
                // the ask/launch, exactly as Stage 2 does.
                // Owed first handoff, OR failover after the
                // external decision (Patch 2): this episode
                // is on the external road, so the failover
                // source is handed over too — announced in
                // the note above, never a silent swap.
                val holdForExternal =
                    (playerChoice !=
                        ExternalPlayer.MODE_INTERNAL &&
                        !externalDecisionMade) ||
                        (externalUsedThisEpisode &&
                            !externalAwaitingReturn)
                prepare(ranked[0], positionMs, !holdForExternal)
                next.commit?.invoke()
                LocalProxyServers.releaseForLinks(replacedLinks)
                if (holdForExternal) {
                    externalDecisionMade = true
                    externalLaunchPending = true
                }
            } else {
                finishResolve(generation)
                loading = false
                // Honest failover (1.23.30): name
                // every tried/skipped server and
                // source with its real reason —
                // never a generic line.
                val otherReason = next
                    ?.failureReason?.trim()
                    .orEmpty()
                    .ifBlank {
                        "no other source answered " +
                            "for this episode"
                    }
                attempts += com.xanyme.app.data
                    .Diagnostics.FailoverAttempt(
                        "Other sources",
                        tried = true, otherReason
                    )
                failoverAttempts = attempts
                val headline = com.xanyme.app.data
                    .Diagnostics
                    .failoverHeadline(attempts)
                streamError = headline
                showSourceOffer = false
                scope.launch {
                    com.xanyme.app.data.Diagnostics
                        .record(
                            args.db,
                            activeSourceName
                                ?: "Resolver",
                            "",
                            "Playing the stream",
                            headline,
                            (com.xanyme.app.data
                                .Diagnostics
                                .failoverLines(attempts) +
                                listOfNotNull(
                                    next?.failureDetail
                                        ?.takeIf {
                                            it.isNotBlank()
                                        }
                                )).joinToString("\n")
                        )
                }
            }
        }
    }

    /**
     * Stall watchdog (1.17.3): playback should be playing
     * but the position has not moved for
     * [STALL_THRESHOLD_MS]. A stall delivers no player
     * error — the picture just stops (the owner's frozen
     * frame with the skip pills sitting on it) — so the
     * error listener can never walk the ladder for it; the
     * watchdog (fed by the position ticker) does, along the
     * SAME rungs onPlayerError uses: next link, then next
     * source, then the error view. The stall is announced
     * in plain words and saved to Diagnostics. Fires once
     * per stall; re-arms when progress resumes.
     */
    fun handleStall(blackStream: Boolean = false) {
        // A stall of the OLD stream while a switch/load is
        // resolving must not walk the ladder against the
        // incoming source; re-arm and let the switch land.
        if (sourceSwitching || loading) {
            // Preserve stall: walks immediately if
            // the switch fails (1.23.35).
            deferredStall = true
            watchdogState = watchdogState.copy(actionInFlight = false)
            stallFired = false
            return
        }
        if (servingSourceId != 0L) {
            ExtensionBridge.noteStallStrike(servingSourceId)
        }
        watchdogState = watchdogState.copy(actionInFlight = true)
        if (manualPickLabel.isNotBlank() &&
            !firstFrameRendered
        ) {
            pickOutcome = tapFailureOutcome(
                manualPickLabel,
                if (blackStream) {
                    "timeout — no picture"
                } else {
                    "timeout — stopped loading"
                }
            )
        }
        scope.launch {
            com.xanyme.app.data.Diagnostics.record(
                args.db, activeSourceName ?: "Unknown source", "",
                "Playing the stream",
                if (blackStream) {
                    "Black stream — no first frame"
                } else {
                    "Playback stalled"
                },
                if (blackStream) {
                    "No rendered first frame within " +
                        "${STALL_THRESHOLD_MS / 1000} seconds " +
                        "of prepare (audio/position may " +
                        "have advanced); buffering " +
                        "${bufferingAccumMs}ms. Walking " +
                        "the failover ladder."
                } else {
                    "No progress for ${STALL_THRESHOLD_MS / 1000} seconds " +
                        "at ${positionMs}ms into the episode."
                }
            )
        }
        // Nearest untried link to the show's intent first
        // (global order with no intent), before the next
        // source. Failover never overwrites the intent.
        val nextIdx = nextFailoverIndex()
        when {
            nextIdx != null -> {
                val fromLink = videos[currentIndex]
                val prevDubLang = fromLink.audioUrls
                    .map { it.first }.elementAtOrNull(audioPick)
                currentIndex = nextIdx
                mergeFallbackUsed = false; mergeHeardRetryUsed = false
                applyServerAudioIntent(videos[currentIndex], prevDubLang)
                val baseNote = failoverNote(
                    fromLink, videos[currentIndex], stall = true,
                    fromType = effectiveTypeForLink(fromLink),
                    toType = effectiveTypeForLink(videos[currentIndex])
                )
                playerNote = baseNote
                prepare(videos[currentIndex], positionMs, true)
            }
            args.nextSourceLoader != null -> {
                // tryNextSource announces the switch itself
                // in plain words and lands on
                // the error view when no source is left.
                tryNextSource()
            }
            else -> {
                streamError = if (blackStream) {
                    "The video never showed a picture, and there is nothing else to try."
                } else {
                    "The video stopped loading, and there is nothing else to try."
                }
                showSourceOffer = false
            }
        }
    }

    /** Walk a stream error that was deferred during a
     *  switch, once the switch has failed and the old
     *  (dead) stream is what remains: next link, then next
     *  source, then the error view. */
    fun walkDeferredStreamError() {
        val chain = deferredStreamError
        if (chain == null) {
            if (deferredStall) {
                deferredStall = false
                playerNote =
                    "That stream stopped loading — trying another"
                handleStall()
            } else if (buffering &&
                watchdogState.accumulatedStallMs >= 6_000L) {
                handleStall()
            }
            return
        }
        deferredStreamError = null
        deferredStall = false
        val nextIdx = nextFailoverIndex()
        when {
            nextIdx != null && videos.isNotEmpty() -> {
                val fromLink = videos[currentIndex]
                val prevDubLang = fromLink.audioUrls
                    .map { it.first }.elementAtOrNull(audioPick)
                currentIndex = nextIdx
                mergeFallbackUsed = false; mergeHeardRetryUsed = false
                applyServerAudioIntent(videos[currentIndex], prevDubLang)
                playerNote = failoverNote(
                    fromLink, videos[currentIndex],
                    fromType = effectiveTypeForLink(fromLink),
                    toType = effectiveTypeForLink(videos[currentIndex])
                )
                prepare(videos[currentIndex], positionMs, true)
            }
            args.nextSourceLoader != null -> tryNextSource()
            else -> {
                streamError =
                    com.xanyme.app.data.plainStreamHeadline(chain)
                showSourceOffer = false
            }
        }
    }

    /**
     * In-player source switch (1.17.0, spec §4): the viewer
     * picked [key] in the Source panel. The panel closes, the
     * current position is captured, and the switch loader runs
     * WITHOUT tearing down the playing link set — the picture
     * keeps playing under the switching spinner. On Success the
     * new link set is applied EXACTLY the way [tryNextSource]
     * applies its loader's result (the cross-source failover
     * path): same state resets — videos, currentIndex, the
     * stream-typing retry bookkeeping, the software-decoder
     * retry flag, the merge fallback, the separate-audio pick,
     * streamError / the source offer, and activeSourceName —
     * plus the prefetch flag, so the next episode can prefetch
     * through the new source. The captured position rides the
     * resume path's pendingSeekMs mechanism (STATE_READY seeks
     * there) and is also handed to prepare() directly, and
     * playback autoplays iff it was playing. On Failure the
     * plain reason becomes the note and playback is untouched.
     */
    // Quality-tap variant resolve (1.23.29): a kept
    // unresolved variant resolves ONLY on its tap,
    // serially; outcome stays in-panel. Returns true
    // when handled here (caller must not prepare the
    // stated placeholder). 429 = plain wait, no retry.
    fun pickQualityVariantIfKept(idx: Int): Boolean {
        val link = videos.getOrNull(idx) ?: return false
        if (idx == currentIndex || args.localMode ||
            servingSourceId == 0L ||
            servingEpisodeUrl.isBlank()
        ) {
            return false
        }
        val slotId = link.hoster.slotId
            .ifBlank { link.hoster.key }
        if (slotId.isBlank()) return false
        val height = videoLinkResolution(link)
        val keptVariants = ExtensionBridge
            .pendingVariants(
                servingSourceId, servingEpisodeUrl,
                slotId
            )
        val matchingVariants = keptVariants.filter {
            variant ->
            (height != null && height > 0 &&
                (variant.video.resolution == height ||
                    variant.video.videoTitle.contains(
                        "${height}p",
                        ignoreCase = true
                    ))) ||
                variant.video.videoTitle.equals(
                    link.quality, ignoreCase = true
                )
        }
        // Fresh-resolve gate (review fix): an
        // initialized signed or placeholder variant /
        // link enters the bridge's fresh resolve too
        // — initialized alone no longer sends an aged
        // signed address or a placeholder straight to
        // prepare. The kept-placeholder mirror
        // (1.23.37) stands inside the decision: an
        // uninitialized link with any kept variant
        // enters even on a height/title mismatch.
        // No kept variants at all = nothing to
        // resolve against, the stated link plays
        // as-is, fast as before.
        val kept = keptQualityResolveDue(
            linkInitialized = link.initialized,
            linkUrl = link.url,
            matchingVariants = matchingVariants.map {
                it.video.initialized to it.video.videoUrl
            },
            hasAnyKeptVariant = keptVariants.isNotEmpty()
        )
        if (!kept) return false
        stopLoadAllAndDrain()
        watchdogState = watchdogState.onResolveStart(
            android.os.SystemClock.elapsedRealtime(), true
        )
        val label = height?.let { "${it}p" }
            ?: link.quality
        pickOutcome = "Loading $label\u2026"
        val pickedType = effectiveTypeForLink(link)
        // Generation guard (review fix): share the
        // stated-variant token, so a newer variant
        // tap (either door) or a direct quality pick
        // supersedes this resolve, and the source
        // generation drops it across a source
        // switch — a superseded resolve never
        // prepares over the newer pick, clobbers its
        // outcome, or re-arms/holds the fill.
        val generation = ++statedVariantGeneration
        val sourceGen = sourceGeneration
        scope.launch {
            var played = false
            var rateLimited = false
            try {
                val resolved = ExtensionBridge
                    .resolvePendingVariantForQuality(
                        servingSourceId,
                        servingEpisodeUrl,
                        slotId, height, link.quality
                    )
                if (generation !=
                    statedVariantGeneration ||
                    sourceGen != sourceGeneration
                ) {
                    return@launch
                }
                val resolvedLink = resolved?.toLink(
                    null, hoster = link.hoster
                )
                if (resolvedLink == null) {
                    pickOutcome = tapFailureOutcome(
                        label, "unusable link shape"
                    )
                    return@launch
                }
                // Exact slot first: a same-title twin
                // of another slot is not this pick.
                val at = videos.indexOfFirst {
                    link.hoster.slotId.isNotBlank() &&
                        it.hoster.slotId.trim().equals(
                            link.hoster.slotId.trim(),
                            ignoreCase = true
                        ) &&
                        it.quality == link.quality
                }.takeIf { it >= 0 }
                    ?: videos.indexOfFirst {
                        it.hoster.key == link.hoster.key &&
                            it.quality == link.quality &&
                            it.url == link.url
                    }
                if (at < 0) {
                    pickOutcome = tapFailureOutcome(
                        label, "list changed"
                    )
                    return@launch
                }
                videos = videos.toMutableList().also {
                    it[at] = resolvedLink
                }
                currentIndex = at
                queueManualQualityIntent(
                    resolvedLink, pickedType
                )
                manualPickLabel = label
                manualPickUrl = resolvedLink.url
                pickOutcome = "Loading $label\u2026"
                prepare(
                    resolvedLink,
                    exoPlayer.currentPosition
                        .coerceAtLeast(0L),
                    exoPlayer.playWhenReady
                )
                played = true
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines
                        .CancellationException
                ) {
                    throw t
                }
                rateLimited = com.xanyme.app.data
                    .SourceRateGate.isRateLimited(t)
                if (generation ==
                    statedVariantGeneration &&
                    sourceGen == sourceGeneration
                ) {
                    pickOutcome = tapFailureOutcome(
                        label,
                        if (rateLimited) {
                            "429"
                        } else {
                            t.plainUserReason()
                        }
                    )
                }
            } finally {
                // Failure re-arms the fill this tap
                // cancelled (gate P1-4); 429 holds.
                // A superseded resolve does neither —
                // the newer pick owns the fill state.
                if (!played &&
                    generation ==
                    statedVariantGeneration &&
                    sourceGen == sourceGeneration
                ) {
                    if (rateLimited) {
                        detailsStoppedKey =
                            "$servingSourceId|" +
                                servingEpisodeUrl
                    } else {
                        rearmDetailsAutoFill()
                    }
                }
            }
        }
        return true
    }

    // Stated-variant quality tap (1.23.30): a
    // details-filled server's stated quality that
    // was kept unresolved resolves exactly now,
    // serially; outcome stays in-panel on failure.
    // Busy/generation (gate P2): a double-tap on
    // the SAME quality is a no-op (one resolve,
    // one prepare), a different quality
    // supersedes, and a superseded resolve never
    // prepares over the newer pick. A failure
    // re-arms the auto fill it cancelled (P1-4);
    // a 429 holds it instead.
    fun pickStatedVariant(
        slotId: String, height: Int, title: String,
        bitrate: Int = 0
    ) {
        val label = height.takeIf { it > 0 }
            ?.let { "${it}p" }
            ?: plainBitrateLabel(bitrate)
            ?: title.ifBlank { "That quality" }
        if (args.localMode || servingSourceId == 0L ||
            servingEpisodeUrl.isBlank() ||
            slotId.isBlank()
        ) {
            // Never a silent tap (1.23.30).
            pickOutcome = tapFailureOutcome(
                label, "list changed"
            )
            return
        }
        val busyIdentity =
            "$slotId|$height|$title|$bitrate"
        if (statedVariantBusy == busyIdentity) {
            pickOutcome = "Loading $label\u2026"
            return
        }
        val generation = ++statedVariantGeneration
        statedVariantBusy = busyIdentity
        stopLoadAllAndDrain()
        watchdogState = watchdogState.onResolveStart(
            android.os.SystemClock.elapsedRealtime(),
            true
        )
        pickOutcome = "Loading $label\u2026"
        val sourceGen = sourceGeneration
        scope.launch {
            var played = false
            var rateLimited = false
            try {
                val resolved = ExtensionBridge
                    .resolvePendingVariantForQuality(
                        servingSourceId,
                        servingEpisodeUrl,
                        slotId,
                        height.takeIf { it > 0 },
                        args.title,
                        bitrate
                    )
                if (generation !=
                    statedVariantGeneration ||
                    sourceGen != sourceGeneration
                ) {
                    return@launch
                }
                val baseUrl = (LoadedExtensions
                    .byId(servingSourceId) as?
                    eu.kanade.tachiyomi.animesource
                        .online.AnimeHttpSource)
                    ?.baseUrl
                // Post-resolve slot (review blocker):
                // conversion can lose the tapped slot,
                // so stamp it (and the existing row's
                // stated identity) onto every resolved
                // link before merging/targeting.
                val existingHoster = videos
                    .firstOrNull {
                        it.hoster.slotId.trim()
                            .equals(
                                slotId.trim(),
                                ignoreCase = true
                            )
                    }?.hoster
                val incoming = listOfNotNull(resolved)
                    .toLinks(
                        baseUrl,
                        PlaybackSettings
                            .preferredSubType(context)
                    ).links.map {
                        stampStatedSlot(
                            it, slotId, existingHoster
                        )
                    }
                if (incoming.isEmpty()) {
                    pickOutcome = tapFailureOutcome(
                        label, "unusable link shape"
                    )
                    return@launch
                }
                val (merged, fresh) =
                    mergeIncomingLinks(videos, incoming)
                val target = manualPendingTargetIndex(
                    merged, incoming, fresh,
                    height.takeIf { it > 0 }
                )
                if (target < 0) {
                    pickOutcome = tapFailureOutcome(
                        label, "list changed"
                    )
                    return@launch
                }
                val prevDubLang = videos
                    .getOrNull(currentIndex)
                    ?.audioUrls?.map { it.first }
                    ?.elementAtOrNull(audioPick)
                videos = borrowSiblingSubtitles(
                    merged, provenNoTextUrls()
                )
                currentIndex = target
                applyServerAudioIntent(
                    videos[target], prevDubLang,
                    explicitPick = true
                )
                queueManualQualityIntent(
                    videos[target],
                    effectiveTypeForLink(
                        videos[target]
                    )
                )
                manualPickLabel = label
                manualPickUrl = videos[target].url
                pickOutcome = "Loading $label\u2026"
                prepare(
                    videos[target],
                    exoPlayer.currentPosition
                        .coerceAtLeast(0L),
                    exoPlayer.playWhenReady
                )
                played = true
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines
                        .CancellationException
                ) {
                    throw t
                }
                if (generation !=
                    statedVariantGeneration
                ) {
                    return@launch
                }
                rateLimited = com.xanyme.app.data
                    .SourceRateGate.isRateLimited(t)
                pickOutcome = tapFailureOutcome(
                    label,
                    if (rateLimited) {
                        "429"
                    } else {
                        t.plainUserReason()
                    }
                )
            } finally {
                if (generation ==
                    statedVariantGeneration
                ) {
                    statedVariantBusy = null
                    if (!played &&
                        sourceGen == sourceGeneration
                    ) {
                        if (rateLimited) {
                            detailsStoppedKey =
                                "$servingSourceId|" +
                                    servingEpisodeUrl
                        } else {
                            rearmDetailsAutoFill()
                        }
                    }
                }
            }
        }
    }

    fun switchSource(
        key: String,
        // Force: re-resolve even the source already
        // playing (the Unlock video server retry — a
        // dropped server on the playing source, or the
        // failover source now playing, must not make the
        // retry a no-op).
        force: Boolean = false,
        // The one automatic retry after a video-server
        // unlock: its failure lands on the plain error
        // view (door re-offered if the marker returns)
        // instead of re-running the whole first load,
        // which would extract the same road again and
        // could loop the viewer through failover.
        fromUnlockRetry: Boolean = false,
        // The door's stated side/language/quality on
        // the unlock retry (reviewer P1): resolution
        // and ranking ask for that same Dub/quality,
        // never the Settings Sub default.
        unlockPreferredType: String? = null,
        unlockLanguage: String = "",
        unlockResolution: Int? = null
    ) {
        val loaderFn = args.switchLoader ?: return
        // 1.22.6: a manual source change NEVER opens settings
        // and never leaves the player. The old panel row
        // ("Open Sources") navigated away to the Sources screen
        // (video cut off, owner proof); the Source row now opens
        // this in-player switcher on both faces.
        sourcesOpen = false
        settingsOpen = false
        // Row 193: a pick during loading / during another
        // switch is honoured, not swallowed. The old
        // `if (sourceSwitching) return` (plus chrome hidden
        // while loading) made the Source door unreachable
        // exactly when the viewer wanted it. Each pick is
        // a new generation; only the latest applies.
        if (!force && key == activeSourceKeyState &&
            !sourceSwitching && !loading
        ) {
            return
        }
        if (!force && key == activeSourceKeyState &&
            sourceSwitching
        ) {
            // Re-picking the playing source cancels the
            // switch in flight: bump the generation so its
            // result is dropped, keep playing here. The
            // bump starts no road of its own, so it must
            // settle loading itself: clear it when the old
            // stream is playing, or re-run the first load
            // when the cancelled pick had superseded it
            // and nothing is playing yet (reviewer P1 —
            // the old code stranded the spinner forever).
            sourceGeneration++
            currentResolveGeneration = 0
            pendingPickJob?.cancel()
            resolveJob?.cancel()
            resolveJob = null
            resolveJobKind = ""
            switchingTargetName = null
            sourceSwitching = false
            controlsVisible = true
            if (videos.isEmpty() && !args.localMode) {
                playerNote =
                    "Staying here. Trying again."
                retryTick++
            } else {
                loading = false
                playerNote = "Staying here"
            }
            return
        }
        val generation = ++sourceGeneration
        // During first loading there is no play head yet:
        // the resume place rides pendingSeekMs/startAtMs.
        val capturedPositionMs = maxOf(
            exoPlayer.currentPosition.coerceAtLeast(0L),
            positionMs,
            pendingSeekMs,
            startAtMs ?: 0L
        )
        sourceSwitching = true
        loadError = null
        // Details fill cancels on source switch
        // (1.23.30); it restarts after the new
        // source's first frame.
        stopLoadAllAndDrain()
        // Preserve stall clock across the tap: a
        // buffering old stream keeps its accumulated
        // budget; failure walks it at once.
        if (!buffering &&
            watchdogState.accumulatedStallMs == 0L) {
            watchdogState = watchdogState.onResolveStart(
                android.os.SystemClock.elapsedRealtime(), false
            )
        }
        switchingTargetName = args.sourceOptions
            .firstOrNull { it.key == key }?.name
            ?: if (key == "auto") "Auto" else key
        // Clean switching (Patch A): spinner only, no
        // target name in any note/bar/overlay.
        playerNote = null
        // The old link's external handoff, if preparing, is
        // stale the moment the viewer picks another source.
        externalPrepareToken++
        externalPreparing = false
        // This switch supersedes any external handoff:
        // its proxy is ours to stop here (the stale
        // prepare itself must not, see prepareAndLaunch).
        ExternalPlayer.stopStreamProxy(context)
        // Cancel the superseded resolve outright (first load,
        // failover or an earlier pick) — generation guard is
        // the backstop, not the mechanism.
        pendingPickJob?.cancel()
        resolveJob?.cancel()
        resolveJobKind = "switch"
        currentResolveGeneration = generation
        controlsVisible = true
        resolveJob = scope.launch {
            val outcome = try {
                loaderFn(key, unlockPreferredType)
            } catch (e: CancellationException) {
                if (isActive) settleCancelledResolve(generation)
                throw e
            } catch (t: Throwable) {
                SourceSwitchOutcome.Failure(t.plainUserReason())
            }
            if (generation != sourceGeneration) {
                // A newer pick (or failover/retry) won while
                // this resolved: drop it, release its proxy
                // claim, and settle the flags only if no
                // current resolve owns them (a cancel bump
                // owns nothing — reviewer P1).
                (outcome as? SourceSwitchOutcome.Success)
                    ?.videos?.let {
                        LocalProxyServers.releaseForLinks(it)
                    }
                settleSupersededResolve()
                return@launch
            }
            finishResolve(generation)
            when (outcome) {
                is SourceSwitchOutcome.Success -> {
                    if (outcome.videos.isEmpty()) {
                        sourceSwitching = false
                        // Failure settles loading too: the
                        // pick may have superseded a failover
                        // that set it, with the old stream
                        // still playing underneath.
                        loading = false
                        controlsVisible = true
                        if (videos.isEmpty() && !args.localMode &&
                            fromUnlockRetry
                        ) {
                            // The unlock retry is spent: say
                            // so plainly, door re-offered
                            // above if the marker returned.
                            loadError = StageException(
                                "Loading videos",
                                "No playable videos came " +
                                    "back from that source " +
                                    "after unlocking the " +
                                    "video server."
                            )
                        } else if (videos.isEmpty() && !args.localMode) {
                            playerNote = "No playable videos " +
                                "came back from that source. " +
                                "Trying the first source again."
                            retryTick++
                        } else {
                            playerNote = "No playable videos " +
                                "came back from that source. " +
                                "Still playing the old source."
                            walkDeferredStreamError()
                        }
                    } else {
                        // Keep the place the viewer is at NOW (the
                        // old stream kept playing while resolving),
                        // never rewind to the tap-time position.
                        val resumeMs = maxOf(
                            capturedPositionMs,
                            exoPlayer.currentPosition.coerceAtLeast(0L)
                        )
                        // Capture the dub language from the OLD
                        // link set BEFORE overwriting it — reading
                        // it after the swap named the new source's
                        // slot (doubt review).
                        val oldDubLang = videos
                            .getOrNull(currentIndex)
                            ?.audioUrls?.map { it.first }
                            ?.elementAtOrNull(audioPick)
                        val replacedLinks = videos
                        // A manual source switch still ranks
                        // by the show's Quality intent (nearest
                        // first); it does not rewrite it. The
                        // unlock retry ranks the door's own
                        // side/language/quality first.
                        val ranked = rankedLinks(
                            outcome.videos, outcome.sourceName,
                            unlockType = unlockPreferredType,
                            unlockLanguage = unlockLanguage,
                            unlockResolution = unlockResolution
                        )
                        // Commit after prepare succeeds
                        // (below): a pick whose prepare
                        // throws must not persist as if it
                        // had played (reviewer P2).
                        currentDroppedHosters = outcome.dropped
                        deferredStreamError = null
                        activeSourceName = outcome.sourceName
                        // Label = serving source: Auto names
                        // its winner; an exclusive pick is
                        // itself (sourceId proves it).
                        activeSourceKeyState = if (key == "auto") {
                            key
                        } else {
                            outcome.sourceId.takeIf { it != 0L }
                                ?.toString() ?: key
                        }
                        videos = ranked
                        servingSourceId = outcome.sourceId
                        servingEpisodeUrl = outcome.episodeUrl
                        servingAnimeUrl = outcome.animeUrl
                        servingAnimeTitle = outcome.animeTitle
                        currentIndex = 0
                        triedLinkIndices = emptySet()
                        softwareRetryUsed = false
                        hlsRetriedIndex = -1
                        untypedRetriedIndex = -1
                        streamSniffRetriedIndex = -1
                        headerRetriedIndex = -1
                        mergeFallbackUsed = false; mergeHeardRetryUsed = false
                        // Label = playback (fresh-review fix):
                        // the picked source's first server sets
                        // the audio intent — Dub plays its dub
                        // track, Soft/Hard returns to original
                        // unless a manual pick this session /
                        // memory / preferred language wins in
                        // onTracksChanged. Unknown type keeps
                        // the dub by language name, never slot.
                        applyServerAudioIntent(
                            ranked[0], oldDubLang
                        )
                        streamError = null
                        showSourceOffer = false
                        prefetchLaunched = false
                        pendingSeekMs = resumeMs
                        sourceSwitching = false
                        // A manual pick that beat the first
                        // load ends loading too — the spinner
                        // it replaces must not outlive it.
                        loading = false
                        // Dropped servers: Quality panel
                        // only, no toast (owner, 1.22.27).
                        playerNote = "Switched source"
                        recordLinkList(
                            ranked, outcome.dropped,
                            outcome.sourceName
                        )
                        // Resume playing automatically (owner
                        // rule): a deliberate switch is a watch
                        // intent, even if buffering had flipped
                        // isPlaying false at tap time. The one
                        // exception mirrors Stage 2 / failover:
                        // an external-player choice still owed
                        // (pick beat the first load) holds
                        // paused and hands over instead.
                        val holdForExternal =
                            playerChoice !=
                                ExternalPlayer.MODE_INTERNAL &&
                                !externalDecisionMade
                        prepare(ranked[0], resumeMs, !holdForExternal)
                        outcome.commit?.invoke()
                        if (holdForExternal) {
                            externalDecisionMade = true
                            externalLaunchPending = true
                        }
                        // The old source kept playing through
                        // the resolve; its proxy claim ends
                        // only now that the new set is prepared.
                        LocalProxyServers.releaseForLinks(replacedLinks)
                    }
                }
                is SourceSwitchOutcome.Failure -> {
                    sourceSwitching = false
                    loading = false
                    controlsVisible = true
                    if (videos.isEmpty() && !args.localMode &&
                        fromUnlockRetry
                    ) {
                        // Unlock retry spent, nothing
                        // playing: the plain reason on the
                        // error view, with the door again
                        // if this failure carried the
                        // marker — never an auto-reopen,
                        // never a first-load loop.
                        loadError = StageException(
                            "Loading videos",
                            outcome.plainReason
                        )
                    } else if (videos.isEmpty() && !args.localMode) {
                        // The pick beat the first load and
                        // failed, and the stale first load
                        // was dropped by generation: nothing
                        // is playing to fall back to, so
                        // re-run the first load instead of
                        // stranding the viewer on a spinner.
                        playerNote = outcome.plainReason +
                            " Trying the first source again."
                        retryTick++
                    } else {
                        playerNote = outcome.plainReason +
                            " Still playing the old source."
                        walkDeferredStreamError()
                    }
                }
            }
        }
    }

    /**
     * Open the second-domain Unlock panel for the door
     * this episode earned. Playback pauses and Media3
     * is RELEASED first (Patch 4) — the verification
     * can take a minute, the failover picture must not
     * play on unseen, and no decoder/renderer stays
     * alive under the WebView on a low-RAM box (the
     * decoder-starvation claim itself is unproven;
     * releasing is cheap and honest either way). A
     * fresh empty player stands in its place, so every
     * consumer keeps a live instance; the parked
     * link/place restores paused on a cancel, and a
     * finished unlock retries the same episode on the
     * same source (the completion effect below), ranked
     * by the viewer's Quality intent exactly as a manual
     * source pick is — same hoster/quality selection,
     * never a restart from the catalog.
     */
    fun openUnlockDoor() {
        val door = unlockDoor ?: return
        val source = LoadedExtensions.byId(door.sourceId)
        if (source == null) {
            playerNote = "That source is not available " +
                "right now."
            return
        }
        // Panels close first: nothing of the player's
        // own UI stands over the Unlock surface.
        settingsOpen = false
        sourcesOpen = false
        episodesOpen = false
        runCatching { exoPlayer.pause() }
        unlockRestoreLink =
            videos.getOrNull(currentIndex)
        unlockRestorePosMs = runCatching {
            exoPlayer.currentPosition
        }.getOrDefault(0L).coerceAtLeast(0L)
        unlockRetryStarted = false
        // Pause-release: swap in a fresh empty player
        // (listener moved, exactly as the decoder swap
        // does), then release the old instance BEFORE
        // the WebView is asked to open.
        val oldPlayer = exoPlayer
        val newPlayer = buildPlayer(
            softwareDecoders = decoderSoftware
        )
        playerListenerRef?.let { listener ->
            oldPlayer.removeListener(listener)
            newPlayer.addListener(listener)
        }
        exoPlayer = newPlayer
        isPlaying = false
        buffering = false
        // Fresh instance carries no play intent.
        playIntent = false
        runCatching { oldPlayer.release() }
        controlsVisible = true
        if (!com.xanyme.app.data.SourceWebUnlock
                .requestVideoServer(
                    source, door.host, door.nonce,
                    sessionDoor = door.sessionDoor,
                    // Exact failing embed/file page when
                    // the door carries one — the check is
                    // met where it stands, not on the
                    // video host's homepage.
                    targetUrl = door.targetUrl
                )
        ) {
            // The door could not open: put the parked
            // link back paused at once, place kept.
            val link = unlockRestoreLink
            unlockRestoreLink = null
            if (link != null) {
                prepare(link, unlockRestorePosMs, false)
            }
            playerNote = "That video server can't be " +
                "unlocked from here."
        }
    }

    /**
     * Identity of one subtitle application (1.22.13): the
     * link PLUS the text tracks the stream actually carries
     * right now. The old key was the link alone, consumed on
     * the FIRST onTracksChanged — when a dub stream's text
     * rendition arrived in a later Tracks update, the
     * persisted choice was never applied to it. Selection
     * state is deliberately NOT in the signature, so the
     * onTracksChanged our own override triggers does not
     * re-apply (no loop); a changed text-track set does.
     */
    fun subtitleApplyKey(
        link: VideoLink?,
        index: Int,
        current: Tracks?
    ): String? {
        link ?: return null
        val textSig = current?.groups
            ?.filter { it.type == C.TRACK_TYPE_TEXT }
            ?.joinToString(";") { group ->
                (0 until group.length).joinToString(",") { i ->
                    val fmt = group.getTrackFormat(i)
                    "${fmt.id}|${fmt.language}|${fmt.label}|" +
                        "${fmt.selectionFlags}|${fmt.roleFlags}|" +
                        group.isTrackSupported(i)
                }
            } ?: ""
        return "${link.url}#$index|$textSig"
    }

    /**
     * Apply the persisted subtitle choice (1.22.13 rework,
     * dub subs not showing):
     * - Off (a manual choice, global or per-show) disables
     *   text tracks — respected on every server, dub included,
     *   until the viewer turns subtitles back on.
     * - A hard-sub server disables text too: its subtitles are
     *   burned in, an embedded rendition pinned by a choice
     *   made on another server would double-subtitle it.
     *   Switching back re-prepares and re-applies, so the
     *   dub/soft choice returns untouched.
     * - Auto PINS a track ([subtitleAutoPickIndex]: preferred
     *   language, else the stream default, else the first
     *   full track) instead of clearing overrides and hoping
     *   the selector picks one — embedded dub renditions
     *   carry no default flag, so it picked none. The
     *   preferred language applies under Auto even when the
     *   per-show memory is itself "auto" (that memory names
     *   no language; a per-show "track:"/"off" still wins
     *   outright in its own branch).
     * - A stored track key pins exactly that track when this
     *   stream carries it (supported); when it does not — a
     *   pick made on the soft server, now playing the dub —
     *   the Auto pick stands in instead of leaving nothing
     *   selected. Switching back finds the pinned track
     *   again and re-pins it.
     */
    fun applySubtitlePref(current: Tracks?) {
        val t = current ?: return
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        // Hard suppression reads the effective type (the
        // one type truth): a server proved hard on an
        // earlier play suppresses text exactly like a
        // parsed hard server — unless this stream's own
        // tracks/files prove soft first, which the
        // effective derivation already outranks.
        val playingLink = videos.getOrNull(currentIndex)
        val hardSubbed = playingLink != null &&
            currentEffectiveSubType(playingLink, t) == "hard"
        if (subPref == "off" || subtitleIntentOff() ||
            hardSubbed
        ) {
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            exoPlayer.trackSelectionParameters = builder.build()
            return
        }
        // Every supported text track, in stream order, with
        // the address an override needs.
        val textTracks = mutableListOf<Triple<Tracks.Group, Int, Format>>()
        for (group in t.groups) {
            if (group.type != C.TRACK_TYPE_TEXT) continue
            for (i in 0 until group.length) {
                if (group.isTrackSupported(i)) {
                    textTracks += Triple(group, i, group.getTrackFormat(i))
                }
            }
        }
        // One representative per language (1.22.14): the
        // same dedupe the menu shows, embedded full track
        // ahead of an external file, so Auto can never pin
        // a dead external twin and hide the working one.
        fun repRank(fmt: Format): Int {
            val external = fmt.id?.startsWith("external:") == true
            val forced = fmt.selectionFlags and
                C.SELECTION_FLAG_FORCED != 0
            val sdh = fmt.roleFlags and
                C.ROLE_FLAG_DESCRIBES_VIDEO != 0
            val isDefault = fmt.selectionFlags and
                C.SELECTION_FLAG_DEFAULT != 0
            // The source's DEFAULT-flagged track is
            // its stated default: it represents its
            // language ahead of an unflagged twin
            // (REA §8 dead-twin fix), then full
            // embedded, then external file.
            return when {
                forced -> 5
                sdh && external -> 4
                sdh -> 3
                isDefault -> 0
                external -> 2
                else -> 1
            }
        }
        val representatives = textTracks
            .groupBy { (group, i, fmt) ->
                (canonicalLanguageName(fmt.language)
                    ?: canonicalLanguageName(fmt.label))
                    ?.lowercase()
                    ?: "unknown:${group.mediaTrackGroup.hashCode()}:$i"
            }
            .values.map { twins ->
                val sorted = twins.sortedBy { repRank(it.third) }
                // Re-tapping the selected language cycles
                // twins, so a dead external file never hides
                // its working alternate (fresh review).
                sorted[subTwinAttempt % sorted.size]
            }
        var override: TrackSelectionOverride? = null
        if (subPref.startsWith("track:")) {
            val rawKey = subPref.removePrefix("track:")
            val key = canonicalLanguageName(
                rawKey.substringBefore("|")
            ) ?: rawKey.substringBefore("|")
            // Exact tapped track first (1.23.38):
            // full key incl. region/roles against
            // EVERY text track, never only the
            // language representative. Language
            // fallback only when exact is absent.
            override = textTracks
                .firstOrNull {
                    trackKey(it.third).equals(
                        rawKey, ignoreCase = true
                    )
                }
                ?.let {
                    TrackSelectionOverride(it.first.mediaTrackGroup, listOf(it.second))
                }
                ?: representatives
                    .firstOrNull {
                        trackKey(it.third).equals(key, ignoreCase = true)
                    }
                    ?.let {
                        TrackSelectionOverride(it.first.mediaTrackGroup, listOf(it.second))
                    }
        }
        if (override == null) {
            // Auto, an unknown stored value, or a pinned track
            // this stream does not carry.
            val pick = subtitleAutoPickIndex(
                representatives.map { (_, _, fmt) ->
                    SubtitleCandidate(
                        fmt.language, fmt.label,
                        fmt.selectionFlags, fmt.roleFlags,
                        supported = true
                    )
                },
                // Owner correction: Auto respects the
                // source default (DEFAULT flag, then
                // source order). Only an explicitly set
                // user/intent language outranks it;
                // blank never means English.
                playbackIntent?.subtitleLang
                    ?.takeIf {
                        it.isNotBlank() &&
                            playbackIntent?.subtitleMode != "off"
                    }
                    ?: prefSubLang
            )
            if (pick >= 0) {
                val (group, i, _) = representatives[pick]
                override = TrackSelectionOverride(
                    group.mediaTrackGroup, listOf(i)
                )
            }
        }
        builder
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setPreferredTextLanguage(
                subtitleLanguageCode(
                    playbackIntent?.subtitleLang
                        ?.takeIf { it.isNotBlank() }
                        ?: prefSubLang
                )
            )
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        override?.let { builder.setOverrideForType(it) }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    /**
     * Diagnostics text-track record per play (1.22.15,
     * row 128): every text track the stream reported —
     * language, embedded/external, selected, supported —
     * so the next proof convicts from evidence (selected-
     * but-dead vs nothing carried) instead of guessing.
     * De-duped per link + track set + selection; a heal or
     * manual switch changes the selection and records again.
     * The record itself lives in data/Diagnostics.kt; this
     * only calls it, like every other player record.
     */
    fun recordTextTracks(current: Tracks, link: VideoLink?) {
        // No link yet / no track groups at all is not
        // evidence of "no subtitles" — wait for the stream.
        if (link == null || current.groups.isEmpty()) return
        val entries = playerTextTracks(current)
        val selected = entries.firstOrNull { it.selected }
        // The effective type (the one type truth the panel
        // and the player note also read) — never the raw
        // parsed type, which called a remembered-Dub
        // server generic while the panel said Dub. It rides
        // the de-dupe key so a type proved by a later
        // Tracks update records a fresh verdict.
        val effectiveType = currentEffectiveSubType(link, current)
        val diagKey = "${link?.url}#$currentIndex|" +
            entries.joinToString(";") {
                "${it.key}:${it.selected}:${it.supported}"
            } + "|$subPref|$effectiveType"
        if (textTrackDiagKey == diagKey) return
        textTrackDiagKey = diagKey
        // Plain verdict first (1.22.16): the summary itself
        // answers source-vs-app — source carries none,
        // files given but not loaded, present but
        // unsupported/unselected, or selected (the cue
        // heal's record then proves or convicts its cues).
        val verdict = textTrackVerdict(
            hardSubbed = effectiveType == "hard",
            subPref = subPref,
            trackCount = entries.size,
            supportedCount = entries.count { it.supported },
            selectedName = selected?.let {
                it.languageName ?: it.format.label
                    ?: "unnamed track"
            },
            subType = effectiveType,
            hasSubtitleFiles = link.subtitleUrls.isNotEmpty()
        )
        scope.launch {
            com.xanyme.app.data.Diagnostics.record(
                args.db, activeSourceName ?: "Unknown source", "",
                "Playing the stream",
                verdict,
                buildString {
                    append(verdict + "\n")
                    append(
                        "Link: " +
                            videoLinkLabel(link, effectiveType) +
                            " · type=" +
                            effectiveType.ifBlank { "?" } +
                            " · subtitle files stated: " +
                            "${link.subtitleUrls.size}" +
                            " · subtitle choice: $subPref" +
                            " · cue heals so far: $cueHealAttempts\n"
                    )
                    if (entries.isEmpty()) {
                        append(
                            "No text tracks in this stream — " +
                                "nothing to select or heal. " +
                                "Recorded at this track update; " +
                                "a later text-track record for " +
                                "this link supersedes this one.\n"
                        )
                    }
                    entries.forEach { e ->
                        append(
                            "- " +
                                (e.languageName ?: e.format.language
                                    ?: e.format.label ?: "unnamed") +
                                " · " +
                                if (e.external) "external" else "embedded" +
                                " · " +
                                if (e.selected) "selected" else "not selected" +
                                " · " +
                                if (e.supported) "supported" else "unsupported" +
                                if (e.format.selectionFlags and
                                    C.SELECTION_FLAG_FORCED != 0
                                ) {
                                    " · forced"
                                } else {
                                    ""
                                } +
                                if (e.format.roleFlags and
                                    C.ROLE_FLAG_DESCRIBES_VIDEO != 0
                                ) {
                                    " · SDH"
                                } else {
                                    ""
                                } +
                                " · id=${e.format.id}\n"
                        )
                    }
                }
            )
        }
    }

    /**
     * Tracks-ready settle (reviewer P1), checked by the
     * position ticker: groups reported = ready at once
     * (the panel reads that directly); groups still EMPTY
     * after the stream has PLAYED the settle window =
     * settled-empty, so the panel may finally claim an
     * empty list instead of loading forever. Buffering /
     * paused time never counts — a gap restarts the
     * window, so a late first report still gets its
     * chance, exactly the no-subtitle note's bar. Runs
     * regardless of Off/hard: readiness is about the
     * track list, not the subtitle choice.
     */
    /**
     * Proof-of-no-text donor re-trigger (1.23.27):
     * the playing link just proved it carries no
     * text track, so search the LOADED set again
     * ([borrowAfterNoTextProof] — no unselected
     * server is ever opened here). Gained files ride
     * the existing late-donor re-attach at the same
     * place; the once-per-episode note is consumed
     * with the borrowing said plainly. Returns true
     * when the playing link gained subtitle files.
     */
    fun retriggerBorrowAfterNoTextProof(): Boolean {
        if (args.localMode || subPref == "off" ||
            subtitleIntentOff()
        ) {
            return false
        }
        val playing = videos.getOrNull(currentIndex)
            ?: return false
        if (playing.subtitleUrls.isNotEmpty() ||
            playing.hardSubbed ||
            playing.subType == "hard"
        ) {
            return false
        }
        val before = subtitleSignature(playing)
        val after = borrowAfterNoTextProof(
            videos, playing.url, prefSubLang
        )
        val playingAfter =
            after.getOrNull(currentIndex) ?: return false
        if (playingAfter.url != playing.url ||
            playingAfter.subtitleUrls.isEmpty() ||
            subtitleSignature(playingAfter) == before
        ) {
            return false
        }
        videos = after
        subtitleReattachKey = playingAfter.url + "|" +
            subtitleSignature(playingAfter)
        noSubNoteLinkKey = "${args.mediaId}:${args.episodeNumber}"
        showSubtitleNote(
            "nosub:${args.mediaId}:${args.episodeNumber}",
            "No subtitles on this server — borrowing " +
                "them from " +
                playingAfter.borrowedSubtitlesFrom
                    .ifBlank { "a loaded server" } + "."
        )
        return true
    }

    fun loadSubtitleDonor(slotId: String, donorLabel: String) {
        if (args.localMode || servingSourceId == 0L ||
            servingEpisodeUrl.isBlank() || donorPickBusySlot != null) return
        if (videos.getOrNull(currentIndex) == null) return
        donorPickBusySlot = slotId; donorNoFilesMessage = null
        ExtensionBridge.cancelDrain(servingSourceId, servingEpisodeUrl)
        val generation = sourceGeneration
        scope.launch {
            try {
                val result = ExtensionBridge.fetchSubtitleDonorManual(
                    servingSourceId, servingEpisodeUrl, slotId, args.mediaId)
                if (generation != sourceGeneration) return@launch
                if (result.state != com.xanyme.app.data.ManualPickState.PLAYABLE ||
                    result.videos.isEmpty()) {
                    donorNoFilesMessage = result.reason.ifBlank {
                        "$donorLabel didn't answer." }
                    return@launch
                }
                val baseUrl = (LoadedExtensions.byId(servingSourceId)
                    as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl
                val incoming = result.videos.toLinks(baseUrl,
                    PlaybackSettings.preferredSubType(context)).links
                val (merged, _) = mergeIncomingLinks(videos, incoming)
                val donorWithFiles = incoming.firstOrNull { it.subtitleUrls.isNotEmpty() }
                if (donorWithFiles == null) {
                    videos = merged
                    donorNoFilesSlot = slotId to donorLabel
                    donorNoFilesMessage = "$donorLabel has no separate subtitle file."
                    return@launch
                }
                val updated = borrowSubtitlesFromExplicitDonor(merged, currentIndex, donorWithFiles)
                videos = updated
                val playingAfter = updated.getOrNull(currentIndex) ?: return@launch
                subDelayMs = PlayerPrefs.subtitleOffsetMs(
                    prefs, args.mediaId, playingAfter.borrowedSubtitlesFrom)
                // Stamp with the donor value (review
                // fix), same as the donor reload: the
                // re-attach prepare stamps it again,
                // but a re-attach that stands down
                // must not leave the old stamp behind.
                subOffsetAppliedMs = subDelayMs
                subtitleReattachKey = playingAfter.url + "|" + subtitleSignature(playingAfter)
                noSubNoteLinkKey = "${args.mediaId}:${args.episodeNumber}"
            } finally { donorPickBusySlot = null }
        }
    }

    fun checkTracksSettle() {
        val link = videos.getOrNull(currentIndex)
        val current = tracks
        if (link == null || current == null ||
            current.groups.isNotEmpty()
        ) {
            tracksSettleWatchKey = null
            tracksSettleSinceMs = 0L
            return
        }
        val key = "${args.mediaId}:${args.episodeNumber}|${link.url}#$currentIndex"
        if (tracksSettledLinkKey == key) return
        if (!exoPlayer.isPlaying) {
            tracksSettleSinceMs = 0L
            return
        }
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (tracksSettleWatchKey != key ||
            tracksSettleSinceMs == 0L
        ) {
            tracksSettleWatchKey = key
            tracksSettleSinceMs = nowMs
            return
        }
        if (nowMs - tracksSettleSinceMs >= NO_SUB_NOTE_SETTLE_MS) {
            tracksSettledLinkKey = key
            tracksSettleWatchKey = null
            tracksSettleSinceMs = 0L
            // Settled-empty is proof of no text:
            // re-trigger the loaded-set donor search
            // now, not only when a later arrival or
            // the note's own settle happens by.
            retriggerBorrowAfterNoTextProof()
        }
    }

    /**
     * No-subtitle player note (1.22.16), checked by the
     * position ticker beside the cue heal: the stream has
     * PLAYED for [NO_SUB_NOTE_SETTLE_MS] with zero text
     * tracks reported → say so once per link, naming the
     * fault (source carries none vs files stated but not
     * loaded, [noSubtitlePlayerNote]). The settle window
     * is the false-claim guard: a text rendition landing
     * in a later Tracks update cancels the watch before
     * anything is said, and buffering/paused time never
     * counts. Off and hard servers (effective type — the
     * one truth panel/Diagnostics read, so a type proved
     * hard on an earlier play is built-in, not absent)
     * return before anything and never consume the
     * once-key — turning subtitles on later on this link
     * still earns the note. Earned under a cover (panel /
     * lock / PiP / loading / error / resume prompt) the
     * note defers until the picture is clear instead of
     * firing unseen. Unsupported tracks are NOT zero
     * tracks: no note here, the panel's playable wording
     * covers them.
     */
    fun checkNoSubtitleNote() {
        fun clearWatch() {
            noSubWatchLinkKey = null
            noSubWatchSinceMs = 0L
        }
        val link = videos.getOrNull(currentIndex)
        val current = tracks
        val effectiveType = link?.let {
            currentEffectiveSubType(it, current)
        } ?: ""
        if (link == null || subPref == "off" ||
            subtitleIntentOff() || effectiveType == "hard"
        ) {
            clearWatch()
            return
        }
        if (current == null || current.groups.isEmpty() ||
            playerTextTracks(current).isNotEmpty()
        ) {
            clearWatch()
            return
        }
        if (!exoPlayer.isPlaying) {
            // Only actual playing settles the claim; a
            // buffering/paused gap restarts the window so
            // a late rendition still gets its chance.
            noSubWatchSinceMs = 0L
            return
        }
        val key = "${args.mediaId}:${args.episodeNumber}"
        if (noSubNoteLinkKey == key) return
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (noSubWatchLinkKey != key || noSubWatchSinceMs == 0L) {
            noSubWatchLinkKey = key
            noSubWatchSinceMs = nowMs
            return
        }
        if (nowMs - noSubWatchSinceMs < NO_SUB_NOTE_SETTLE_MS) {
            return
        }
        // Proof landed: one loaded-set donor search
        // before saying anything (1.23.27). Gained
        // files re-attach and the borrowing is said
        // inside the re-trigger; no donor, the note
        // names the best loaded donor if one exists
        // (files stated but not loaded), else
        // Quality is the door — never a dead end.
        if (retriggerBorrowAfterNoTextProof()) {
            clearWatch()
            return
        }
        noSubNoteLinkKey = key
        clearWatch()
        showSubtitleNote(
            "nosub:$key",
            noSubtitlePlayerNote(
                subType = effectiveType,
                localMode = args.localMode,
                hasSubtitleFiles =
                    link.subtitleUrls.isNotEmpty() ||
                        link.borrowedSubtitlesFrom
                            .isNotBlank(),
                donorLabel = subtitleDonorChoices(
                    videos, link, prefSubLang
                ).firstOrNull()?.second ?: "",
                pendingDonorLabel =
                    rankedPendingSubtitleDonors(pendingServerRows, link)
                        .firstOrNull()?.name ?: ""
            )
        )
    }

    /**
     * Subtitle server fallback: the stated subtitle file on
     * this server is proved dead and no alternate track here
     * can take over, so move to the nearest untried server
     * (intent order) at the same place, capped per episode.
     * This is failover — the manual intent is kept, never
     * overwritten by the server that rescued playback.
     */
    fun subtitleServerFallback(
        deadLang: String,
        requireSubtitleEvidence: Boolean = false
    ): Boolean {
        if (args.localMode || subtitleServerFallbacks >= 2) return false
        val types = videos.map { effectiveTypeForLink(it) }
        val ranked = rankLinkIndices(
            links = videos,
            intent = playbackIntent,
            preferredSubType =
                PlaybackSettings.preferredSubType(context),
            sourceName = activeSourceName,
            types = types,
            subtitleProof = subtitleProofMemory,
            // Explicit pref only: blank means the
            // source's own default, never forced
            // English (owner correction).
            preferredSubtitleLang = if (subPref == "off") {
                ""
            } else {
                prefSubLang
            },
            preferredAudioLang = prefAudioLang,
            priorityOrder = com.xanyme.app.data.StreamEngine.storedPriority(context),
            preferredQuality = PlaybackSettings
                .preferredQuality(context)
        ).filter { it !in triedLinkIndices }
        val nextIdx = if (requireSubtitleEvidence) {
            ranked.firstOrNull { idx ->
                val candidate = videos[idx]
                types[idx] == "hard" ||
                    candidate.subtitleUrls.any {
                        languageMatches(deadLang, it.first)
                    } ||
                    subtitleProofStateForLink(
                        subtitleProofMemory, activeSourceName,
                        candidate, types[idx], deadLang
                    ) == "proven"
            } ?: return false
        } else {
            ranked.firstOrNull() ?: return false
        }
        val fromLink = videos.getOrNull(currentIndex) ?: return false
        val prevDubLang = fromLink.audioUrls
            .map { it.first }.elementAtOrNull(audioPick)
        subtitleServerFallbacks++
        currentIndex = nextIdx
        mergeFallbackUsed = false; mergeHeardRetryUsed = false
        applyServerAudioIntent(videos[currentIndex], prevDubLang)
        val toType = effectiveTypeForLink(videos[currentIndex])
        showSubtitleNote(
            "subfallback:${videos[currentIndex].url}",
            "$deadLang subtitles didn't load on this " +
                "server — trying " +
                videoLinkLabel(videos[currentIndex], toType) +
                ". Your choice is kept."
        )
        prepare(
            videos[currentIndex],
            exoPlayer.currentPosition.coerceAtLeast(0L),
            exoPlayer.playWhenReady
        )
        return true
    }

    /**
     * Fast subtitle-file check: read the head of the stated
     * subtitle file the viewer is (or would be) watching,
     * with the link's own headers carried, and let the
     * CONTENT name the format. A mismatch reloads the same
     * link with the correct parser in seconds instead of a
     * silent selected track until the 45 s cue heal; a dead
     * file (HTTP error / HTML / empty) records dead proof
     * and falls back to an alternate track or the nearest
     * server. Off and hard-sub servers never check. A fetch
     * failure proves nothing and changes nothing.
     */
    fun maybeSniffSubtitleFile(link: VideoLink, current: Tracks?) {
        if (subPref == "off" || subtitleIntentOff() ||
            link.subtitleUrls.isEmpty()
        ) return
        if (currentEffectiveSubType(link, current) == "hard") return
        if (externalAwaitingReturn) return
        val entries = playerTextTracks(current)
        val selected = entries.firstOrNull { it.selected }
        val wantedLang = when {
            subPref.startsWith("track:") -> subPref
                .removePrefix("track:").substringBefore("|")
            (playbackIntent?.subtitleMode == "auto" ||
                playbackIntent?.subtitleMode == "track") ->
                playbackIntent?.subtitleLang ?: ""
            else -> prefSubLang
        }
        val selectedIdx = selected
            ?.takeIf { it.external }
            ?.format?.id?.removePrefix("external:")
            ?.toIntOrNull()
        val idx = selectedIdx
            ?: link.subtitleUrls.indexOfFirst {
                languageMatches(wantedLang, it.first)
            }.takeIf { it >= 0 }
            ?: 0
        // A different selected track (embedded twin) is the
        // one being watched: an unused stated file's health
        // must never switch playback away from it.
        if (selected != null && selectedIdx != idx) return
        val (lang, subUrl) = link.subtitleUrls.getOrNull(idx)
            ?: return
        val sniffKey = "${link.url}|$idx|$subUrl"
        if (sniffKey in subtitleSniffedKeys) return
        subtitleSniffedKeys = subtitleSniffedKeys + sniffKey
        val formatKey = "${link.url}|$idx"
        val linkUrl = link.url
        // Borrowed files sniff with the donor identity
        // headers too (subtitle road only, 1.22.67) —
        // the recipient's headers can false-prove a
        // good borrowed file dead.
        val headers = subtitleHeadersFor(link)
        scope.launch {
            var usedCleanHeaders = false
            val fetched = withContext(Dispatchers.IO) {
                runCatching {
                    fetchSubtitleHead(subUrl, headers) {
                        usedCleanHeaders = true
                    }
                }.getOrNull()
            }
            if (fetched == null) {
                // A fetch failure proves nothing: unmark so
                // a later track update may check again
                // instead of this file being exempt for the
                // whole session on one transient failure.
                subtitleSniffedKeys =
                    subtitleSniffedKeys - sniffKey
                return@launch
            }
            // The other player took over while fetching:
            // no prepare/server switch under it. Unmark so
            // the return rechecks this file.
            if (externalAwaitingReturn) {
                subtitleSniffedKeys =
                    subtitleSniffedKeys - sniffKey
                return@launch
            }
            // The viewer moved on while fetching: a stale
            // verdict must never touch the new stream.
            val nowLink = videos.getOrNull(currentIndex)
                ?: return@launch
            if (nowLink.url != linkUrl || subPref == "off" ||
                subtitleIntentOff()
            ) {
                return@launch
            }
            if (currentEffectiveSubType(nowLink, tracks) == "hard") {
                return@launch
            }
            // An embedded rendition landed while fetching and
            // is now selected: this file is unused, so its
            // verdict changes nothing (and may be rechecked
            // if the viewer selects it later).
            val selectedNow = playerTextTracks(tracks)
                .firstOrNull { it.selected }
            val selectedNowIdx = selectedNow
                ?.takeIf { it.external }
                ?.format?.id?.removePrefix("external:")
                ?.toIntOrNull()
            if (selectedNow != null && selectedNowIdx != idx) {
                subtitleSniffedKeys =
                    subtitleSniffedKeys - sniffKey
                return@launch
            }
            if (cueSeenTrackKey != null &&
                playerTextTracks(tracks)
                    .firstOrNull { it.selected }
                    ?.key == cueSeenTrackKey
            ) {
                // Cues already proved this file works.
                subtitleFormatProvedKeys =
                    subtitleFormatProvedKeys + formatKey
                return@launch
            }
            val (head, httpCode, contentType) = fetched
            val displayLang = canonicalLanguageName(lang)
                ?: cleanSubtitleLabel(lang)
            val type = effectiveTypeForLink(nowLink)
            if (subtitleContentLooksDead(head, httpCode)) {
                recordSubtitleProof(nowLink, type, lang, "dead")
                scope.launch {
                    com.xanyme.app.data.Diagnostics.record(
                        args.db, activeSourceName ?: "Unknown source",
                        "", "Playing the stream",
                        "Verdict: stated subtitle file is dead " +
                            "($displayLang, HTTP $httpCode)",
                        "Subtitle file for $displayLang on " +
                            "${videoLinkLabel(nowLink, type)} " +
                            "answered HTTP $httpCode with " +
                            "non-subtitle content. Headers were " +
                            "carried; marked as not working."
                    )
                }
                // Alternate track on this server first, then
                // the nearest server, then an honest note.
                val nowEntries = playerTextTracks(tracks)
                    .filter { it.supported }
                val nowSelected = nowEntries
                    .firstOrNull { it.selected }
                val alternateKey = nowSelected?.let { sel ->
                    cueHealNextKey(
                        candidates = nowEntries.map { e ->
                            CueHealCandidate(
                                key = e.key,
                                languageName = e.languageName,
                                external = e.external,
                                forced = e.format.selectionFlags and
                                    C.SELECTION_FLAG_FORCED != 0,
                                sdh = e.format.roleFlags and
                                    C.ROLE_FLAG_DESCRIBES_VIDEO != 0,
                                supported = e.supported
                            )
                        },
                        currentKey = sel.key,
                        currentLanguage = sel.languageName,
                        triedKeys = cueTriedTrackKeys,
                        preferredLang = wantedLang
                    )
                }
                val alternate = nowEntries
                    .firstOrNull { it.key == alternateKey }
                when {
                    alternate != null && nowSelected != null -> {
                        cueTriedTrackKeys =
                            cueTriedTrackKeys + nowSelected.key
                        exoPlayer.trackSelectionParameters =
                            exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(
                                    C.TRACK_TYPE_TEXT, false
                                )
                                .clearOverridesOfType(
                                    C.TRACK_TYPE_TEXT
                                )
                                .setOverrideForType(
                                    TrackSelectionOverride(
                                        alternate.group.mediaTrackGroup,
                                        listOf(alternate.index)
                                    )
                                )
                                .build()
                        appliedSubPrefKey = subtitleApplyKey(
                            nowLink, currentIndex, tracks
                        )
                        showSubtitleNote(
                            "deadfile:${nowSelected.key}",
                            "$displayLang subtitle file didn't " +
                                "load — switched to " +
                                (alternate.languageName
                                    ?: "another") + " subtitles"
                        )
                    }
                    subtitleServerFallback(displayLang) -> Unit
                    else -> showSubtitleNote(
                        "deadfile:$sniffKey",
                        "$displayLang subtitles didn't load " +
                            "on this server — try Soft sub " +
                            "or Hard sub in Quality."
                    )
                }
                return@launch
            }
            val needsCleanPrepare = usedCleanHeaders && subUrl !in cleanSubtitleUrls
            if (needsCleanPrepare) {
                cleanSubtitleUrls = cleanSubtitleUrls + subUrl
            }
            val sniffed = sniffSubtitleMime(head, contentType)
            if (sniffed == null) {
                if (needsCleanPrepare) {
                    prepare(
                        nowLink,
                        exoPlayer.currentPosition.coerceAtLeast(0L),
                        exoPlayer.playWhenReady
                    )
                }
                return@launch
            }
            subtitleFormatProvedKeys =
                subtitleFormatProvedKeys + formatKey
            val currentMime = subtitleMimeOverrides[formatKey]
                ?: subtitleMime(subUrl)
            if (sniffed != currentMime || needsCleanPrepare) {
                if (sniffed != currentMime) {
                    subtitleMimeOverrides =
                        subtitleMimeOverrides + (formatKey to sniffed)
                    showSubtitleNote(
                        "subformat:$formatKey",
                        "Subtitles: $displayLang file was " +
                            "actually ${subtitleFormatName(sniffed)}" +
                            " — reloading it"
                    )
                }
                prepare(
                    nowLink,
                    exoPlayer.currentPosition.coerceAtLeast(0L),
                    exoPlayer.playWhenReady
                )
            }
        }
    }


    /**
     * Cue heal (1.22.15, row 128; reviewer P1-2), checked
     * by the position ticker: the selected text track has
     * produced ZERO cues (none seen since it was selected,
     * none current) over 45 s of accumulated PLAYING
     * (episode) time → swap to its twin / next language
     * ([cueHealNextKey]), capped at 3 heals per prepared
     * item, every heal named in Diagnostics. Once a track
     * shows any cue it is never healed — a dialogue gap is
     * not a dead track. Off and hard-sub servers return
     * before anything: text stays disabled there, and
     * switching back re-prepares and re-applies the choice.
     * The stored subtitle preference is NOT rewritten, so
     * the next episode / switch-back starts from the
     * viewer's own choice again.
     *
     * False-heal guards: only playing time accumulates
     * (paused/buffering ticks add nothing, at playback
     * speed, so 0.5x needs 90 s of wall time); any seek —
     * a position jump the ticker cannot explain by honest
     * playback, including a seek made while paused and the
     * resume jump — restarts the accumulation, so landing
     * in a quiet scene starts a fresh 45 s, never inherits
     * the pre-seek silence; and no heal fires inside the
     * first 45 s of the episode itself, where a silent
     * OP/opening is normal. A silent stretch longer than
     * 45 s of continuous playback can still false-heal —
     * that is the accepted cost of fixing a dead track,
     * bounded by the cap and the tried set.
     */
    fun checkSubtitleCueHeal() {
        val link = videos.getOrNull(currentIndex) ?: return
        // Off / hard suppression reads the effective type
        // (the one type truth), exactly as applySubtitlePref
        // disables text there — the heal never fights it.
        // The heal itself still runs under a cover; only
        // its notes defer (showSubtitleNote).
        val effectiveType = currentEffectiveSubType(link, tracks)
        if (subPref == "off" || subtitleIntentOff() ||
            effectiveType == "hard"
        ) {
            cueWatchTrackKey = null
            cueWatchAccumMs = 0L
            cueWatchLastTickMs = 0L
            cueWatchLastPositionMs = -1L
            return
        }
        if (!exoPlayer.isPlaying) {
            // Paused/buffering time never counts. The
            // accumulation is kept, but the tick anchor is
            // dropped and the last position is deliberately
            // NOT updated: a seek made while paused then
            // reads as a jump on the first playing tick and
            // restarts the watch there.
            cueWatchLastTickMs = 0L
            return
        }
        val entries = playerTextTracks(tracks)
            .filter { it.supported }
        val selected = entries.firstOrNull { it.selected }
            ?: return // no-selection heal lives in onTracksChanged
        // A heal override is in flight and the track list
        // still names the dead track: do not reset the watch.
        if (selected.key in cueTriedTrackKeys &&
            cueWatchTrackKey != selected.key
        ) {
            return
        }
        if (cueSeenTrackKey == selected.key) return
        if (exoPlayer.currentCues.cues.isNotEmpty()) {
            cueSeenTrackKey = selected.key
            return
        }
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val positionMsNow = exoPlayer.currentPosition
            .coerceAtLeast(0L)
        if (cueWatchTrackKey != selected.key) {
            // New watched track: fresh accumulation.
            cueWatchTrackKey = selected.key
            cueWatchAccumMs = 0L
            cueWatchLastTickMs = nowMs
            cueWatchLastPositionMs = positionMsNow
            return
        }
        if (cueWatchLastTickMs == 0L) {
            // First playing tick after pause/buffering (or
            // after a reset that kept the track): a position
            // far from the last playing one means a seek
            // happened meanwhile — restart, do not inherit.
            if (cueWatchLastPositionMs >= 0L &&
                kotlin.math.abs(
                    positionMsNow - cueWatchLastPositionMs
                ) > CUE_HEAL_SEEK_JUMP_MS
            ) {
                cueWatchAccumMs = 0L
            }
            cueWatchLastTickMs = nowMs
            cueWatchLastPositionMs = positionMsNow
            return
        }
        val tickDeltaMs = nowMs - cueWatchLastTickMs
        val speed = exoPlayer.playbackParameters.speed
            .takeIf { it > 0f } ?: 1f
        val expectedAdvanceMs = (tickDeltaMs * speed).toLong()
        val actualAdvanceMs =
            positionMsNow - cueWatchLastPositionMs
        cueWatchLastTickMs = nowMs
        cueWatchLastPositionMs = positionMsNow
        if (kotlin.math.abs(
                actualAdvanceMs - expectedAdvanceMs
            ) > CUE_HEAL_SEEK_JUMP_MS
        ) {
            // Seek while playing: the silence before it says
            // nothing about the scene landed in. Restart.
            cueWatchAccumMs = 0L
            return
        }
        // Episode time actually played with zero cues.
        cueWatchAccumMs += expectedAdvanceMs
        // Early honest note: past the opening window, 15 s
        // of playing with zero cues is worth saying out loud
        // once instead of silence until the heal.
        if (cueWatchAccumMs >= SUBTITLE_CHECKING_NOTE_MS &&
            positionMsNow >= CUE_HEAL_WINDOW_MS &&
            subtitleCheckingNoteKey != selected.key
        ) {
            subtitleCheckingNoteKey = selected.key
            showSubtitleNote(
                "checking:${selected.key}",
                "Subtitles haven't appeared yet — checking " +
                    "the subtitle track"
            )
        }
        if (cueWatchAccumMs < CUE_HEAL_WINDOW_MS) return
        // Silent OP/opening guard: never heal inside the
        // episode's first window, however the accumulation
        // got there (rewind loops, slow speed). The
        // accumulation is kept, so a track still dead past
        // 45 s heals then without a second wait.
        if (positionMsNow < CUE_HEAL_WINDOW_MS) return
        // Alternate-parser retry: an external file whose
        // format was never proved by content/cues gets ONE
        // reload through the next parser before the track
        // itself is abandoned — a mislabelled SRT read as
        // WebVTT is exactly a selected track with no cues.
        if (selected.external) {
            val extIdx = selected.format.id
                ?.removePrefix("external:")?.toIntOrNull()
            val subUrl = extIdx?.let {
                link.subtitleUrls.getOrNull(it)?.second
            }
            if (extIdx != null && subUrl != null) {
                val formatKey = "${link.url}|$extIdx"
                if (formatKey !in subtitleFormatProvedKeys &&
                    (subtitleParserRetryCounts[formatKey] ?: 0) < 1
                ) {
                    val currentMime =
                        subtitleMimeOverrides[formatKey]
                            ?: subtitleMime(subUrl)
                    val fallback =
                        subtitleParserFallbacks(currentMime).first()
                    subtitleParserRetryCounts =
                        subtitleParserRetryCounts +
                            (formatKey to 1)
                    subtitleMimeOverrides =
                        subtitleMimeOverrides +
                            (formatKey to fallback)
                    showSubtitleNote(
                        "subparser:$formatKey",
                        "Subtitles gave none — trying the " +
                            "file as ${subtitleFormatName(fallback)}"
                    )
                    prepare(
                        link,
                        exoPlayer.currentPosition
                            .coerceAtLeast(0L),
                        exoPlayer.playWhenReady
                    )
                    return
                }
            }
        }
        val nextKey = if (cueHealAttempts < 3) {
            cueHealNextKey(
                candidates = entries.map { e ->
                    CueHealCandidate(
                        key = e.key,
                        languageName = e.languageName,
                        external = e.external,
                        forced = e.format.selectionFlags and
                            C.SELECTION_FLAG_FORCED != 0,
                        sdh = e.format.roleFlags and
                            C.ROLE_FLAG_DESCRIBES_VIDEO != 0,
                        supported = e.supported
                    )
                },
                currentKey = selected.key,
                currentLanguage = selected.languageName,
                triedKeys = cueTriedTrackKeys,
                preferredLang = prefSubLang.ifBlank {
                    selected.languageName ?: ""
                }
            )
        } else {
            null
        }
        val next = entries.firstOrNull { it.key == nextKey }
        if (next == null) {
            // Cap reached or no alternate: stop watching this
            // track (no retry loop). The viewer is told once
            // per dead track (1.22.16) — Diagnostics alone
            // left a silent picture unexplained — and the
            // record's summary is the plain selected-but-
            // no-cues verdict. Cap wording never claims no
            // alternate exists when the cap is what stopped
            // the heal.
            val capReached = cueHealAttempts >= 3
            val deadName = selected.languageName
                ?: "selected track"
            // Dead proof: Quality/ranking remember this
            // server's language gave no cues (expires).
            recordSubtitleProof(
                link, effectiveType,
                selected.languageName ?: "", "dead"
            )
            // No alternate track here: the nearest server
            // with subtitle evidence rescues playback at
            // the same place; the intent is kept.
            if (subtitleServerFallback(
                    deadName,
                    requireSubtitleEvidence = true
                )
            ) {
                return
            }
            if (cueDeadNoteTrackKey != selected.key) {
                cueDeadNoteTrackKey = selected.key
                // Deferred under a cover, never consumed
                // unseen; Diagnostics below records now.
                showSubtitleNote(
                    "dead:${selected.key}",
                    when {
                        args.localMode && capReached ->
                            "Subtitles: $deadName gave none " +
                                "in this file."
                        args.localMode ->
                            "Subtitles: $deadName gave none, " +
                                "no other track in this file."
                        capReached ->
                            "Subtitles: $deadName gave none — " +
                                "try Soft sub or Hard sub " +
                                "in Quality."
                        else ->
                            "Subtitles: $deadName gave none, " +
                                "no other track to try — " +
                                "try Soft sub or Hard sub " +
                                "in Quality."
                    }
                )
                val attemptsBefore = cueHealAttempts
                scope.launch {
                    com.xanyme.app.data.Diagnostics.record(
                        args.db, activeSourceName ?: "Unknown source", "",
                        "Playing the stream",
                        if (capReached) {
                            "Verdict: selected subtitle track " +
                                "gave no cues — heal limit " +
                                "reached ($deadName)"
                        } else {
                            "Verdict: selected subtitle track " +
                                "gave no cues and no alternate " +
                                "to try ($deadName)"
                        },
                        "Selected text track $deadName " +
                            "(${if (selected.external) "external" else "embedded"}, " +
                            "id=${selected.format.id}) produced " +
                            "zero cues while playing for " +
                            "${CUE_HEAL_WINDOW_MS / 1000} seconds " +
                            "on ${videoLinkLabel(link, effectiveType)}; " +
                            if (capReached) {
                                "cue-heal cap already spent " +
                                    "($attemptsBefore/3), so no " +
                                    "further swap was tried."
                            } else {
                                "no untried alternate exists " +
                                    "on this server."
                            } +
                            " Stored subtitle choice " +
                            "unchanged ($subPref)."
                    )
                }
            }
            if (cueHealAttempts < 3) {
                cueHealAttempts = 3
            }
            cueWatchAccumMs = 0L
            cueWatchLastTickMs = nowMs
            cueWatchLastPositionMs = positionMsNow
            return
        }
        recordSubtitleProof(
            link, effectiveType,
            selected.languageName ?: "", "dead"
        )
        cueTriedTrackKeys = cueTriedTrackKeys + selected.key
        cueHealAttempts++
        cueWatchTrackKey = next.key
        cueWatchAccumMs = 0L
        cueWatchLastTickMs = nowMs
        cueWatchLastPositionMs = positionMsNow
        cueSeenTrackKey = null
        exoPlayer.trackSelectionParameters =
            exoPlayer.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setOverrideForType(
                    TrackSelectionOverride(
                        next.group.mediaTrackGroup, listOf(next.index)
                    )
                )
                .build()
        // The heal IS the applied choice for this item: the
        // onTracksChanged it triggers must not re-apply the
        // preference and land back on the dead track.
        appliedSubPrefKey =
            subtitleApplyKey(link, currentIndex, tracks)
        val fromName = selected.languageName ?: "selected track"
        val toName = next.languageName ?: "another track"
        showSubtitleNote(
            "heal:${next.key}",
            "Subtitles: switched to $toName — $fromName gave none"
        )
        scope.launch {
            com.xanyme.app.data.Diagnostics.record(
                args.db, activeSourceName ?: "Unknown source", "",
                "Playing the stream",
                "Verdict: selected subtitle track gave " +
                    "no cues — switched $fromName → $toName " +
                    "(cue heal $cueHealAttempts/3)",
                "Selected text track $fromName " +
                    "(${if (selected.external) "external" else "embedded"}, " +
                    "id=${selected.format.id}) produced zero cues " +
                    "while playing for " +
                    "${CUE_HEAL_WINDOW_MS / 1000} seconds on " +
                    "${videoLinkLabel(link, effectiveType)}; " +
                    "switched to $toName " +
                    "(${if (next.external) "external" else "embedded"}, " +
                    "id=${next.format.id}). Stored subtitle " +
                    "choice unchanged ($subPref)."
            )
        }
    }

    suspend fun markWatched() {
        val mid = args.mediaId ?: return
        if (watchedMarked) return
        watchedMarked = true
        val now = System.currentTimeMillis()
        val existing = args.db.library().get(mid)
        // Preserve REPEATING while episodes remain: marking
        // an episode watched must not flatten a rewatch to
        // WATCHING (sync then pushes the flattening to both
        // trackers). Finishing the last episode completes it.
        val newWatched = maxOf(existing?.watchedEpisode ?: 0, args.episodeNumber)
        val status = when {
            args.verifiedTotalEpisodes != null &&
                newWatched >= args.verifiedTotalEpisodes -> "COMPLETED"
            existing?.status == "REPEATING" -> "REPEATING"
            // Partial COMPLETED heals to Watching.
            existing?.status == "COMPLETED" &&
                (existing.totalEpisodes ?: args.verifiedTotalEpisodes ?: 0) >
                newWatched -> "WATCHING"
            existing?.status == "COMPLETED" -> "COMPLETED"
            else -> "WATCHING"
        }
        if (existing != null) {
            LibraryStore(args.db).upsert(
                existing.copy(
                    watchedEpisode = newWatched,
                    status = status,
                    lastWatched = now
                )
            )
            // Flush push now (1.23.16, row 639): both
            // trackers, debounced/coalesced, deferred
            // under backoff — never waiting for a later
            // screen open that may not come.
            com.xanyme.app.data.AniListSync
                .requestPush(context)
            com.xanyme.app.data.MalSync.requestPush(context)
        } else {
            // Honest gate (1.23.16, row 643): not in
            // My List, so nothing can sync — say so
            // plainly once, never auto-add.
            playerNote = "Watched — not in My List, so " +
                "this won't sync. Add it there to sync " +
                "between devices."
        }
        // Library explicit only: watching never adds.
    }

    suspend fun persist(pos: Long, dur: Long) {
        val mid = args.mediaId ?: return
        if (pos <= 0) return
        args.db.progress().upsert(
            WatchProgress(
                key = "$mid:${args.episodeNumber}",
                mediaId = mid,
                episode = args.episodeNumber,
                positionMs = pos,
                durationMs = dur
            )
        )
        // History upserts its ONE row per episode on
        // every persist (1.23.17): the old session-flag
        // gate could skip the row for a whole episode
        // while progress saved (owner: Demon Slayer E19
        // "Left at 18:28" but no History), and duplicates
        // piled up per session. A blank title/cover from
        // a title-less road heals from the Library here,
        // and the DAO never lets blank erase real.
        val nowMs = System.currentTimeMillis()
        val titleBecameReal = lastHistoryTitle.isBlank() &&
            args.title.isNotBlank()
        if (lastHistoryWriteMs == 0L || titleBecameReal ||
            nowMs - lastHistoryWriteMs >= 60_000L
        ) {
            val libraryHeal = if (args.title.isBlank() || args.coverUrl.isNullOrBlank()) {
                args.db.library().get(mid)
            } else {
                null
            }
            args.db.history().insert(
                HistoryEntry(
                    mediaId = mid,
                    title = args.title.ifBlank { libraryHeal?.title.orEmpty() },
                    coverUrl = args.coverUrl?.takeIf { it.isNotBlank() }
                        ?: libraryHeal?.coverUrl,
                    episode = args.episodeNumber
                )
            )
            lastHistoryWriteMs = nowMs
            lastHistoryTitle = args.title
        }
        // Mark watched at (Patch F3): the viewer's
        // 70/80/90/100 pick, 90 default (was fixed 92).
        if (dur > 0 && pos.toDouble() / dur.toDouble() >=
            PlayerPrefs.markWatchedFraction(prefs)
        ) {
            markWatched()
        }
    }

    // ---- External player ----
    // Hand this episode to another player app and take the
    // result back. The intent building (headers filtered,
    // subtitles, resume place, FileProvider grants for
    // downloads, HLS refusal) lives in ExternalPlayer; here
    // is only the wiring: launch, return, progress/watched
    // through the SAME persist()/markWatched() the internal
    // player uses, so the mark-watched threshold and the
    // history/library writes are identical on both roads.

    /** Duration as best known right now, for threshold math. */
    fun externalKnownDurationMs(): Long =
        durationMs.takeIf { it > 0L }
            ?: exoPlayer.duration
                .takeIf { it != C.TIME_UNSET && it > 0L }
            ?: savedDurationMs.takeIf { it > 0L }
            ?: 0L

    /**
     * Duration metadata handed to the other player. Exact
     * sources first (live player, saved progress); AniList's
     * per-episode minutes are the last fallback — a handoff
     * made before the internal player ever reported a
     * duration (external-from-start, the usual TV road)
     * previously passed NO duration at all, and a live-
     * shaped HLS playlist left VLC showing only the few
     * buffered minutes of a ~23-minute episode. The proxy
     * now closes VOD playlists with ENDLIST so VLC can
     * compute the true total itself; this metadata covers
     * the direct/local roads and players that read it.
     * Approximate by design — never used for watched
     * thresholds (externalKnownDurationMs stays exact).
     */
    fun externalHandoffDurationMs(): Long =
        externalKnownDurationMs().takeIf { it > 0L }
            ?: args.episodeDurationMins
                ?.takeIf { it > 0 }
                ?.let { it.toLong() * 60_000L }
            ?: 0L

    /**
     * Park the internal player paused at [ms] after an
     * external handoff. The internal player was STOPPED for
     * the handoff (row 184: pause kept it buffering behind
     * VLC), and a stopped player ignores seek/play — so the
     * current link is re-prepared at the place, paused.
     * Without a stop this is the plain seek it always was.
     */
    fun parkInternalAt(ms: Long) {
        positionMs = ms
        externalParked = true
        exoPlayer.pause()
        if (externalStoppedInternal) {
            externalStoppedInternal = false
            val link = videos.getOrNull(currentIndex)
            if (link != null) {
                prepare(link, ms.coerceAtLeast(0L), play = false)
                exoPlayer.pause()
                return
            }
        }
        exoPlayer.seekTo(ms)
        exoPlayer.pause()
    }

    /**
     * Mark watched from an external finish. With a known
     * duration the place is saved at the end through
     * persist() (which marks watched at its threshold and
     * logs history); without one, markWatched() plus the
     * history row persist() would have written.
     */
    suspend fun markWatchedFromExternal() {
        val dur = externalKnownDurationMs()
        if (dur > 0L) {
            persist(dur, dur)
        } else {
            markWatched()
            val mid = args.mediaId
            if (mid != null) {
                args.db.history().insert(
                    HistoryEntry(
                        mediaId = mid, title = args.title,
                        coverUrl = args.coverUrl, episode = args.episodeNumber
                    )
                )
            }
        }
        // Park the internal play head at the end (paused) so
        // leaving now does not save the old place back over
        // the finish, and Play does not replay mid-episode.
        if (dur > 1_000L) {
            parkInternalAt(dur - 1_000L)
        } else if (externalStoppedInternal) {
            parkInternalAt(positionMs.coerceAtLeast(0L))
        }
    }

    /**
     * External-handoff Diagnostics (owner research round):
     * road (proxy/direct/local), player package/activity
     * and status — NEVER a stream/proxy URL or token, so a
     * Diagnostics screenshot leaks nothing.
     */
    fun recordExternalDiag(summary: String, detail: String) {
        scope.launch {
            com.xanyme.app.data.Diagnostics.record(
                args.db,
                activeSourceName ?: "External player",
                "",
                "External player",
                summary,
                detail
            )
        }
    }

    /**
     * The other player came back. A reported place is saved
     * through persist() (92%+ marks watched, exactly like
     * watching here) and the internal player is parked
     * there, paused. A reported finish marks watched. No
     * usable report after a real watch asks the viewer;
     * a quick bounce back (chooser cancelled, wrong app)
     * just says so and keeps the saved place.
     */
    fun handleExternalReturn(data: android.content.Intent?) {
        if (!externalAwaitingReturn) return
        externalAwaitingReturn = false
        // Sanitized proxy diagnostics BEFORE stopping it:
        // request count + last status/kind, no URL/token.
        val proxyDiag = ExternalPlayer.proxyDiagnostics()
        val newSegments =
            com.xanyme.app.data.ExternalStreamProxy
                .segmentRequestCount() -
                externalSegmentBaseline
        // The other player is done with the stream: the
        // loopback proxy (row 191) stops here, not later.
        ExternalPlayer.stopStreamProxy(context)
        // The external place supersedes the resume seek
        // still pending on the internal player (launched
        // before STATE_READY): without this, ready would
        // seek back to the old resume point over the
        // returned place, and dispose would save it back.
        pendingSeekMs = 0L
        controlsVisible = true
        // Portrait-return fix: re-assert THIS player's
        // orientation on return. The other player ran
        // landscape on its own terms (either side, its own
        // rotation lock) and nothing re-ran the fullscreen
        // effect while Xanyme was behind it, so the return
        // could land on the wrong landscape side — and
        // backing out then stranded the app sideways under
        // the old UNSPECIFIED restore. Fullscreen returns to
        // sensor landscape (the sensor picks the right side,
        // press play continues where it left off);
        // non-fullscreen returns to natural portrait. TV:
        // playerOrientation is null, nothing is touched.
        if (!isTv) {
            val activity = context.findActivity()
            if (activity != null) {
                playerOrientation(isTv, fullScreen)?.let {
                    activity.requestedOrientation = it
                }
                view?.let { applyPlayerSystemBars(
                    activity, it,
                    hideBars = shouldHidePlayerSystemBars(
                        isTv, fullScreen, inPip
                    )
                ) }
            }
        }
        val elapsedMs = android.os.SystemClock.elapsedRealtime() -
            externalLaunchedAtMs
        val returned = ExternalPlayer.parseReturned(
            data, externalLaunchedPackage
        )
        recordExternalDiag(
            "External return: " + when {
                returned?.completed == true -> "finished"
                (returned?.positionMs ?: 0L) > 0L ->
                    "place reported"
                (elapsedMs < 30_000L &&
                    (returned?.positionMs ?: 0L) <= 0L) ->
                    "bounce"
                returned != null -> "start reported"
                else -> "no report"
            },
            "road=${externalLaunchedRoad.ifBlank { "?" }} " +
                "player=${externalLaunchedPackage ?: "?"} " +
                "activity=${externalLaunchedActivity ?: "?"} " +
                "elapsedMs=$elapsedMs " +
                "positionMs=${returned?.positionMs ?: -1} " +
                "completed=${returned?.completed == true} " +
                proxyDiag
        )
        // Return verdict (1.22.42): segment count no
        // longer acquits a bounce — VLC fetched
        // segments, loaded, and came back at 0:04.
        val extDur = returned?.durationMs
            ?: externalKnownDurationMs()
        val extPos = returned?.positionMs ?: 0L
        // Finished is judged inside returnVerdict at the
        // viewer's mark-watched pick (Patch F3)
        // with elapsed sanity (reviewer P1) — a bounce
        // reporting near the end seconds after a
        // mid-episode handoff is not a finish.
        val verdict = ExternalPlayer.returnVerdict(
            elapsedMs = elapsedMs,
            returnedPosMs = returned?.positionMs,
            resumeMs = externalResumeAtLaunchMs,
            completed = returned?.completed == true,
            durationMs = extDur,
            finishedFraction =
                PlayerPrefs.markWatchedFraction(prefs)
        )
        val bounced =
            verdict == ExternalPlayer.ReturnVerdict.BOUNCE
        if (!bounced &&
            (elapsedMs >= 5_000L || newSegments > 0)
        ) {
            externalLaunchedPackage?.let { pkg ->
                ExternalPlayer.clearPlayerFailure(
                    prefs, pkg, externalLaunchedSourceKey
                )
            }
        }
        // Place kept on bounce/ask: the resume place
        // handed over, never a bounce's 0:04 report.
        val keptPlaceMs = externalResumeAtLaunchMs
            .takeIf { it > 0L }
            ?: carriedPlaceMs.takeIf { it > 0L }
            ?: positionMs.coerceAtLeast(0L)
        when (verdict) {
            ExternalPlayer.ReturnVerdict.FINISHED -> {
                val autoNext = prefAutoplayNext && args.onNext != null &&
                    (playerChoice ==
                        ExternalPlayer.MODE_EXTERNAL ||
                        externalUsedThisEpisode)
                playerNote = if (autoNext) {
                    "Finished — next episode opening."
                } else {
                    "Finished — marked watched."
                }
                scope.launch {
                    kotlinx.coroutines.withContext(
                        kotlinx.coroutines.NonCancellable
                    ) { markWatchedFromExternal() }
                    if (autoNext) {
                        // Ask asks every time: no carry-over
                        // into the next episode's core.
                        if (ExternalPlayer
                                .continueExternalOnAutoNext(
                                    playerChoice
                                )
                        ) {
                            ExternalPlayer
                                .continueExternalNext(args.mediaId)
                        }
                        args.onNext?.invoke()
                    }
                }
            }
            ExternalPlayer.ReturnVerdict.PLACE -> {
                val pos = extPos
                val parkMs = ExternalPlayer.returnParkMs(
                    verdict, returned?.positionMs,
                    keptPlaceMs, extDur
                )
                // Back paused at the reported place.
                parkInternalAt(parkMs)
                carriedPlaceMs = parkMs
                scope.launch { persist(pos, extDur) }
                playerNote =
                    "Back at ${ExternalPlayer.clock(pos)}" +
                        " — press play."
            }
            ExternalPlayer.ReturnVerdict.BOUNCE -> {
                // Plain fallback dialog, never a silent
                // note. Failure scoped to this player +
                // source; remembered player kept.
                parkInternalAt(keptPlaceMs)
                carriedPlaceMs = keptPlaceMs
                externalLaunchedPackage?.let { pkg ->
                    ExternalPlayer.recordPlayerFailure(
                        prefs, pkg, externalLaunchedSourceKey
                    )
                }
                externalBounceResumeMs = keptPlaceMs
                externalBounceOpen = true
            }
            ExternalPlayer.ReturnVerdict.ASK -> {
                parkInternalAt(keptPlaceMs)
                carriedPlaceMs = keptPlaceMs
                externalReturnAskOpen = true
            }
        }
        // TV: focus back on the player controls when no
        // dialog claimed it (bounce/ask dialogs claim
        // their own primary button).
        if (isTv && !externalBounceOpen &&
            !externalReturnAskOpen
        ) {
            scope.launch { seekGate.claim(1_500L) }
        }
    }
    lateinit var externalLauncher: androidx.activity.result.ActivityResultLauncher<android.content.Intent>

    /**
     * A handoff really cannot happen: plain message, proxy
     * stopped, internal re-prepared paused at the place so
     * "Play in Xanyme" works. Only real failures land here
     * (no handler on any rung, launch refused twice, stream
     * refused its check) — never a picker cancel.
     */
    fun externalBlocked(
        message: String,
        resumeMs: Long,
        playsInternal: Boolean
    ) {
        ExternalPlayer.stopStreamProxy(context)
        externalPreparing = false
        externalPickerChoices = null
        externalPendingLink = null
        // Parked paused (P1, 1.22.40): a blocked
        // handoff must not let a retry/stall effect
        // prepare(play = true) resurrect playback
        // behind the message. Explicit Play clears
        // the park.
        externalParked = true
        val link = videos.getOrNull(currentIndex)
        if (externalStoppedInternal && link != null) {
            externalStoppedInternal = false
            prepare(link, resumeMs, play = false)
        }
        exoPlayer.pause()
        settingsOpen = false
        externalMessage = message
        externalMessagePlaysInternal = playsInternal
    }

    /**
     * Actually open the other player. The proxy guard
     * starts here — at the real launch, not while the TV
     * picker is still open. If an explicit TV launch is
     * refused (app disabled/removed between lookup and
     * pick), one implicit retry rides before any error:
     * internal fallback is only after that real failure.
     */
    fun performExternalLaunch(
        intent: android.content.Intent,
        proxied: Boolean,
        droppedHeaders: Boolean,
        resumeMs: Long,
        playsInternal: Boolean,
        implicitFallback: android.content.Intent?,
        choice: ExternalPlayer.PlayerChoice? = null,
        localFile: Boolean = false,
        sourceKey: String = "",
        diagNote: String = ""
    ) {
        externalDroppedHeaders = droppedHeaders
        externalPreparing = false
        externalResumeAtLaunchMs = resumeMs
        externalAwaitingReturn = true
        externalLaunchedPackage = choice?.packageName
            ?: intent.component?.packageName
        externalLaunchedLabel = choice?.label
        externalLaunchedActivity = choice?.activityName
            ?: intent.component?.className
        externalLaunchedSourceKey = sourceKey
        externalSegmentBaseline =
            com.xanyme.app.data.ExternalStreamProxy
                .segmentRequestCount()
        externalLaunchedRoad = when {
            localFile -> "local"
            proxied -> "proxy"
            else -> "direct"
        }
        recordExternalDiag(
            "External launch: ${externalLaunchedRoad}",
            "road=$externalLaunchedRoad " +
                "player=${externalLaunchedPackage ?: "?"} " +
                "activity=${externalLaunchedActivity ?: "?"} " +
                "type=${intent.type ?: "?"} " +
                "resumeMs=$resumeMs" +
                // Patch 5 sweep: droppedHeaders was
                // stored and never read anywhere.
                if (droppedHeaders) {
                    " droppedHeaders=true"
                } else {
                    ""
                } +
                if (diagNote.isNotBlank()) {
                    " $diagNote"
                } else {
                    ""
                }
        )
        fun doLaunch() {
            externalLaunchedAtMs =
                android.os.SystemClock.elapsedRealtime()
            try {
                externalLauncher.launch(intent)
            } catch (t: Throwable) {
                val fallback = implicitFallback
                    ?.takeIf { intent.component != null }
                if (fallback != null) {
                    try {
                        externalLaunchedAtMs =
                            android.os.SystemClock
                                .elapsedRealtime()
                        externalLauncher.launch(fallback)
                        return
                    } catch (t2: Throwable) {
                        // Fall through to the plain message.
                    }
                }
                externalAwaitingReturn = false
                externalBlocked(
                    "That player wouldn't open this episode. " +
                        "It will play here in Xanyme instead.",
                    resumeMs,
                    playsInternal
                )
            }
        }
        if (proxied) {
            // Foreground guard BEFORE the other player
            // opens, and WAIT briefly for promotion: the
            // old fire-and-forget raced the launch, and on
            // a 2 GB box Xanyme could background (and be
            // reaped) before the guard settled. Bounded
            // ~1.2 s; refusal/timeout still launches.
            scope.launch {
                withContext(Dispatchers.IO) {
                    ExternalPlayer
                        .startStreamProxyGuardAndAwait(context)
                }
                if (externalAwaitingReturn) doLaunch()
            }
        } else {
            doLaunch()
        }
    }

    /** Picker cancelled: not a failure — no error dialog,
     *  no auto-play. Proxy stops, internal is re-prepared
     *  paused at the place, one plain note. */
    fun cancelExternalPicker() {
        if (externalPickerChoices == null) return
        externalPickerChoices = null
        externalPendingLink = null
        ExternalPlayer.stopStreamProxy(context)
        // Parked paused (P1, 1.22.40): cancel means
        // "press play to watch here" — no retry effect
        // may autoplay behind that note.
        externalParked = true
        val link = videos.getOrNull(currentIndex)
        if (externalStoppedInternal && link != null) {
            externalStoppedInternal = false
            prepare(
                link,
                externalPendingResumeMs.coerceAtLeast(0L),
                play = false
            )
        }
        exoPlayer.pause()
        controlsVisible = true
        playerNote =
            "No player picked — press play to watch here."
    }

    /**
     * Prepare for the CHOSEN player and launch it. Proxy
     * vs direct, headers, subtitle road and position extra
     * shape all depend on which player was picked, so
     * prepare runs here — never before the pick, and no
     * proxy is held while the picker is open.
     */
    fun prepareAndLaunchExternal(
        choice: ExternalPlayer.PlayerChoice,
        rememberPick: Boolean,
        link: com.xanyme.app.data.VideoLink,
        displayTitle: String,
        subLang: String,
        resumeMs: Long,
        playsInternal: Boolean,
        sourceKey: String
    ) {
        externalPreparing = true
        playerNote = "Opening in the other player…"
        controlsVisible = true
        val prepareToken = ++externalPrepareToken
        scope.launch {
            val launch = try {
                if (args.localMode) {
                    ExternalPlayer.localIntent(
                        context, link, displayTitle,
                        resumeMs, subLang,
                        targetPackage = choice.packageName,
                        durationMs = externalHandoffDurationMs()
                    )
                } else {
                    ExternalPlayer.prepareStreamIntent(
                        context, link, displayTitle,
                        resumeMs, subLang,
                        targetPackage = choice.packageName,
                        durationMs = externalHandoffDurationMs(),
                        // Dub pick must not play original
                        // audio in VLC (1.22.34): the dub
                        // language rides so the proxied
                        // master promotes that audio
                        // rendition to DEFAULT.
                        // Changed audio language rides
                        // for EVERY type (owner: changed-
                        // language audio in VLC): manual
                        // pick first, else the Settings
                        // preference; the proxied master
                        // promotes that rendition.
                        // Exact chosen audio (1.22.42):
                        // the separate-audio pick itself,
                        // else the manual embedded
                        // language, else the preference.
                        chosenAudioIndex = audioPick,
                        preferredAudioLang =
                            link.audioUrls
                                .getOrNull(audioPick)?.first
                                ?: manualAudioLang
                                    ?.takeIf { it != "orig" }
                                ?: prefAudioLang,
                        // Remembered Off must not promote
                        // an embedded rendition in VLC.
                        subtitlesOff =
                            subLang.equals("off", true) ||
                                subPref == "off" ||
                                subtitleIntentOff()
                    )
                }
            } catch (e: CancellationException) {
                if (prepareToken == externalPrepareToken) {
                    externalPreparing = false
                }
                throw e
            } catch (t: Throwable) {
                ExternalPlayer.Launch.Blocked(
                    "This episode can't be opened in another " +
                        "player. It will play here in Xanyme."
                )
            }
            if (prepareToken != externalPrepareToken) {
                // Stale prepare (1.22.34): a NEWER prepare
                // (or a source switch) owns the proxy now.
                // Stopping it here killed the newer
                // handoff's stream. Ownership: only the
                // current token may stop the proxy; the
                // superseding road stops/replaces it itself.
                return@launch
            }
            externalPreparing = false
            try {
            when (launch) {
                is ExternalPlayer.Launch.Blocked ->
                    externalBlocked(
                        launch.message, resumeMs, playsInternal
                    )
                is ExternalPlayer.Launch.Ready -> {
                    // Remember ONLY a first pick (or a pick
                    // replacing a remembered player that is
                    // gone): Ask-every-time picks and bounce
                    // "another player" picks never overwrite
                    // the remembered player.
                    if (rememberPick) {
                        ExternalPlayer.rememberPlayer(
                            prefs, choice
                        )
                    }
                    val explicit = android.content.Intent(
                        launch.intent
                    ).apply {
                        setClassName(
                            choice.packageName,
                            choice.activityName
                        )
                        addFlags(
                            android.content.Intent
                                .FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    performExternalLaunch(
                        intent = explicit,
                        proxied = launch.proxied,
                        droppedHeaders = launch
                            .droppedSensitiveHeaders,
                        resumeMs = resumeMs,
                        playsInternal = playsInternal,
                        implicitFallback = ExternalPlayer
                            .launchableIntent(
                                context, launch.intent, isTv
                            ),
                        choice = choice,
                        localFile = args.localMode,
                        sourceKey = sourceKey,
                        diagNote = launch.diagNote
                    )
                }
            }
            } catch (t: Throwable) {
                // Launch-completion throw must not strand
                // awaiting/preparing (reviewer fix).
                externalPreparing = false
                externalAwaitingReturn = false
                externalBlocked(
                    "That player wouldn't open this " +
                        "episode. It will play here in " +
                        "Xanyme instead.",
                    resumeMs, playsInternal
                )
            }
        }
    }

    /**
     * Launch the other player for the current link.
     * Modes, exactly (owner): External player = remembered
     * player opens directly, never asks (first pick asks
     * once, then remembers; Forget/change in Settings
     * only). Ask every time = picker on every play, picks
     * never overwrite the remembered player. Our player =
     * internal, never asks (the panel row is the explicit
     * exception). A scoped bounce failure for the
     * remembered player on THIS source shows the picker
     * for this source without forgetting it globally.
     */
    fun launchExternalPlayerInner(
        fromStart: Boolean,
        forcePicker: Boolean = false,
        resumeOverrideMs: Long? = null
    ) {
        if (externalPreparing || externalPickerChoices != null) {
            // One tap = one launch (1.22.41): duplicate
            // taps while a handoff is resolving/launching
            // are ignored VISIBLY, never silently — the
            // changed-server road takes seconds (proxy
            // preflight on an uncached server) and the
            // owner tapped again because nothing showed.
            playerNote = "Opening in the other player…"
            controlsVisible = true
            return
        }
        // Visible loading from the first tap: the External
        // button spins and this note stands until the
        // picker or the other player opens.
        externalPreparing = true
        playerNote = "Opening in the other player…"
        controlsVisible = true
        // Opening must be VISIBLE from the first tap
        // (1.22.42): the settings panel covered it, so
        // a changed-server handoff read as a dead tap
        // and earned repeat taps.
        settingsOpen = false
        sourcesOpen = false
        externalUsedThisEpisode = true
        externalParked = false
        // Owner: external must let him select Hard/Soft/Dub
        // first. When this episode carries more than one
        // type, ask before any player opens.
        // 1.22.36 owner: no messy double options. Full
        // stream goes to VLC; audio/subtitle/quality are
        // selected inside VLC. One clean player confirm.
        val link = videos.getOrNull(currentIndex)
        val wasPlaying = exoPlayer.playWhenReady
        val resumeMs = resumeOverrideMs ?: if (fromStart) {
            maxOf(
                pendingSeekMs, carriedPlaceMs,
                startAtMs ?: 0L
            )
        } else {
            externalResumeMs(
                liveMs = exoPlayer.currentPosition
                    .coerceAtLeast(0L),
                carriedMs = carriedPlaceMs,
                pendingMs = pendingSeekMs,
                tickerMs = positionMs,
                startAtMs = startAtMs ?: 0L
            )
        }
        fun blocked(message: String) =
            externalBlocked(message, resumeMs, fromStart || wasPlaying)
        if (link == null) {
            blocked("This episode can't be opened in another player.")
            return
        }
        // Separate audio rides the proxy master as audio
        // renditions (1.22.36) — never refused, never silent.
        if (!ExternalPlayer.hasAnyVideoPlayer(context)) {
            blocked(
                "No other video player app found on this " +
                    "device. Install one like VLC or MX " +
                    "Player, or watch here in Xanyme."
            )
            return
        }
        val displayTitle = if (args.title.isNotBlank()) {
            "${args.title} — ${args.episodeLabel}"
        } else {
            args.episodeLabel
        }
        val externalLink = if (subPref == "off" ||
            subtitleIntentOff()
        ) {
            link.copy(
                subtitleUrls = emptyList(),
                borrowedSubtitlesFrom = "",
                borrowedSubtitleHeaders = emptyMap(),
                borrowedSubtitleUrls = emptyList()
            )
        } else if (
            effectiveTypeForLink(link) == "hard"
        ) {
            // Exact stamped only (review fix): the
            // hard server's own files still ride to
            // the other player; a legacy unstamped
            // set is not stripped whole.
            hardStripBorrowedSubtitles(link)
        } else {
            link
        }
        val externalSubLang = when {
            subPref == "off" || subtitleIntentOff() -> "off"
            subPref.startsWith("track:") -> subPref
                .removePrefix("track:").substringBefore("|")
            playbackIntent?.subtitleMode == "auto" ||
                playbackIntent?.subtitleMode == "track" ->
                playbackIntent?.subtitleLang
                    ?.takeIf { it.isNotBlank() }
                    ?: prefSubLang.ifBlank {
                        link.subtitleUrls
                            .firstOrNull()?.first ?: ""
                    }
            else -> prefSubLang.ifBlank {
                link.subtitleUrls.firstOrNull()?.first
                    ?: ""
            }
        }
        val sourceKey = activeSourceName ?: args.sourceName
            ?: com.xanyme.app.data.ExternalStreamProxy
                .hostOf(externalLink.url)
            ?: "unknown"
        // Handoff shape evidence (1.22.41): resume place
        // + track counts only — never a URL or token.
        recordExternalDiag(
            "External handoff: resumeMs=$resumeMs",
            "resumeMs=$resumeMs fromStart=$fromStart " +
                "servers=${videos.size} " +
                "audio=${externalLink.audioUrls.size} " +
                "subs=${externalLink.subtitleUrls.size} " +
                "borrowedSubs=" +
                (externalLink.borrowedSubtitlesFrom
                    .isNotBlank()) +
                " type=${effectiveTypeForLink(externalLink)
                    .ifBlank { "?" }}"
        )
        // Probe shape only: choices are resolved before
        // prepare so the road fits the chosen player.
        val probe = if (args.localMode) {
            ExternalPlayer.localIntent(
                context, externalLink, displayTitle,
                resumeMs, externalSubLang
            )
        } else {
            ExternalPlayer.probeStreamIntent(
                externalLink, displayTitle, resumeMs
            )
        }
        if (probe is ExternalPlayer.Launch.Blocked) {
            blocked(probe.message)
            return
        }
        val probeIntent =
            (probe as ExternalPlayer.Launch.Ready).intent
        val isHls = !args.localMode &&
            ExternalPlayer.isHlsStream(externalLink)
        val choices = ExternalPlayer.playerChoices(
            context, probeIntent, isHls = isHls
        )
        if (choices.isEmpty()) {
            blocked(
                "No other video player app on this " +
                    "device can open this episode. " +
                    "Install one like VLC or MX " +
                    "Player, or watch here in Xanyme."
            )
            return
        }
        // STOP the internal player before handoff (row
        // 184): no decoder/buffer held behind the other
        // player on a low-end box. Return/blocked/cancel
        // roads re-prepare paused at the place.
        positionMs = resumeMs
        exoPlayer.stop()
        externalStoppedInternal = true
        settingsOpen = false
        controlsVisible = true
        val playsInternal = fromStart || wasPlaying
        val remembered = ExternalPlayer.rememberedChoice(
            prefs, choices
        )
        val rememberedFailed = remembered != null &&
            ExternalPlayer.hasPlayerFailure(
                prefs, remembered.packageName, sourceKey
            )
        val mustPick = ExternalPlayer.mustPickPlayer(
            mode = playerChoice,
            forcePicker = forcePicker,
            hasRemembered = remembered != null,
            rememberedFailed = rememberedFailed
        )
        // A pick is remembered only when there is no live
        // remembered player to overwrite, and never in
        // Ask mode.
        val rememberPick =
            playerChoice != ExternalPlayer.MODE_ASK &&
                remembered == null
        if (mustPick) {
            externalPendingLink = externalLink
            externalPendingSubLang = externalSubLang
            externalPendingTitle = displayTitle
            externalPendingRememberPick = rememberPick
            externalPendingSourceKey = sourceKey
            externalPendingResumeMs = resumeMs
            externalPendingPlaysInternal = playsInternal
            externalPickerIsHls = isHls
            playerNote = null
            externalPreparing = false
            externalPickerChoices = choices
        } else {
            playerNote = "Opening in the other player…"
            prepareAndLaunchExternal(
                choice = remembered!!,
                rememberPick = false,
                link = externalLink,
                displayTitle = displayTitle,
                subLang = externalSubLang,
                resumeMs = resumeMs,
                playsInternal = playsInternal,
                sourceKey = sourceKey
            )
        }
    }

    /**
     * Duplicate-guard wrapper (reviewer fix): the
     * inner road sets externalPreparing=true, then
     * probes/choices/stop run synchronously — any
     * throw there stranded the guard true forever
     * and every later tap read "Opening…". The
     * wrapper clears the guard on a synchronous
     * failure; an async prepare already launched
     * owns the guard itself.
     */
    fun launchExternalPlayer(
        fromStart: Boolean,
        forcePicker: Boolean = false,
        resumeOverrideMs: Long? = null
    ) {
        try {
            launchExternalPlayerInner(
                fromStart, forcePicker,
                resumeOverrideMs
            )
        } catch (t: Throwable) {
            if (externalPickerChoices == null) {
                externalPreparing = false
            }
            externalAwaitingReturn = false
            controlsVisible = true
            playerNote =
                "That player wouldn't open this episode. " +
                    "Press play to watch here in Xanyme."
        }
    }

    // Skip times (1.3.0, Part B; REWORKED 1.5.0 — the player
    // audit convicted the shipped wiring on three breaks):
    //
    //  1. THE FETCH SENT NO DURATION. It fired at episode open
    //     with durationSec = 0.0, so `episodeLength` was never
    //     appended — and AniSkip answers that exact request
    //     shape with HTTP 400 (reproduced live at audit time),
    //     so no interval ever arrived, on either road. The fetch
    //     now waits until the stream's real duration is known
    //     and always sends it (the request builder is pure and
    //     contract-tested; the API also picks the release
    //     variant server-side from the length sent).
    //  2. THE SOURCE ROAD HAD NO IDENTITY. mediaId is null for
    //     an unpaired source-road play, so the fetch never even
    //     fired. Identity now resolves in order: the AniList id
    //     the caller carried (SessionPlayerScreen already
    //     prefers the manual pairing's id), else the exact-title
    //     resolution Add-to-Library uses — an AniList search
    //     whose english/romaji/native title EQUALS this show's
    //     title. The loose first-result fallback Add-to-Library
    //     tolerates is NOT used here: a wrong MAL id would fetch
    //     another show's timestamps, and the length gate is a
    //     second line of defence, not a licence to guess. No
    //     confident identity → no fetch → no pill, ever.
    //  3. The pill composed only inside the awake chrome — see
    //     its own layer at the controls, below.
    //
    // Every absence stays silent: no button, no error, playback
    // untouched. One line per episode lands in Diagnostics so
    // coverage is reportable in plain words.
    var skipMalId by  mutableStateOf<Int?>(null)

    var skipFetchedKey by  mutableStateOf<String?>(null)

    var subtitleCoverUp: Boolean = false

    fun fmt(ms: Long): String {
        if (ms <= 0) return "0:00"
        val s = (ms / 1000).toInt()
        val m = s / 60
        val sec = s % 60
        return "%d:%02d".format(m, sec)
    }
    var sleepSelection: Int = 0
    fun applySleep(sel: Int) {
        when {
            sel < 0 -> {
                sleepAtEpisodeEnd = true
                sleepEndAtMs = null
                sleepRemainingMin = null
            }
            sel == 0 -> {
                sleepAtEpisodeEnd = false
                sleepEndAtMs = null
                sleepRemainingMin = null
            }
            else -> {
                sleepAtEpisodeEnd = false
                sleepMinutes = sel
                sleepRemainingMin = sel
                sleepEndAtMs = System.currentTimeMillis() + sel * 60_000L
            }
        }
    }
    var sleepLabel: String? = null
    var currentLink: VideoLink? = null
    var currentEffectiveType: String = ""
    var currentTracksKey: String? = null
    var tracksReady: Boolean = false
    var rawSubtitleOptions: List<TrackOption> = emptyList()
    var subtitleOptions: List<TrackOption> = emptyList()
    var embeddedAudioOptions: List<TrackOption> = emptyList()
    var externalAudioOptions: List<TrackOption> = emptyList()
    var streamInfoSummary: String = ""
    var unsupportedAudioNote: String = ""
    var unsupportedSubtitleNote: String = ""
    var effectiveVariantHeight: Int = 0
    var playingManifestHeights: List<Int> = emptyList()
    var variantOptions: List<VideoVariantOption> = emptyList()
    var effectiveVariantBitrate: Int = 0
    var effectiveVariantBitrateHeight: Int = 0
    var bandwidthPin: Int = 0
    var audioOptions: List<TrackOption> = emptyList()
    var currentAudioLabel: String = ""
    var currentSubLabel: String = ""
    var embeddedAudioLangs: List<String> = emptyList()
    var qualityTypes: List<String> = emptyList()
    var currentQualityType: String? = null

    /**
     * Resolution pick from the Quality panel: [height] 0 =
     * Auto (clear the video override; adaptive best, the
     * default), else pin that variant of the playing
     * stream. Audio/text overrides are untouched
     * (setOverrideForType replaces only the video type),
     * so hard/soft/dub and Dub intent ride through. The
     * height is remembered for later episodes/servers.
     */
    fun selectVariant(
        height: Int, bitrate: Int = 0,
        persist: Boolean = true
    ) {
        variantManualHeight = height.coerceAtLeast(0)
        // Exact bitrate of this tap, scoped to this
        // link; Auto / height-only clears it.
        variantManualBitrate = if (height > 0) {
            bitrate.coerceAtLeast(0)
        } else {
            0
        }
        variantManualBitrateLinkKey = currentTracksKey
        variantManualBitrateHeight =
            height.coerceAtLeast(0)
        if (persist) prefs.edit()
            .putInt(
                "player_variant_height", variantManualHeight
            )
            .apply()
        if (height <= 0) {
            exoPlayer.trackSelectionParameters =
                exoPlayer.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .setMaxVideoSize(
                        Int.MAX_VALUE, Int.MAX_VALUE
                    )
                    .build()
            playerNote = "Quality: Auto (best for connection)"
            pickOutcome = playerNote.orEmpty()
            return
        }
        val options = manifestVariantOptions(
            tracks, height, playingManifestHeights
        ).filter { it.height == height }
        // Exact bitrate/track when track data is
        // available; no exact row falls to the
        // size-pin below, never the nearest bitrate.
        val target = exactVariantOption(
            options, height, bitrate
        )
        val group = target?.group
        if (target == null || group == null) {
            // Manifest-only height (track row not
            // landed): pin by max video size now;
            // remembered height also applies later.
            exoPlayer.trackSelectionParameters =
                exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setMaxVideoSize(
                        height * 16 / 9, height
                    )
                    .build()
            playerNote =
                "Quality: ${variantLabel(height, 0)}"
            pickOutcome = playerNote.orEmpty()
            return
        }
        appliedVariantLinkKey = currentTracksKey
        exoPlayer.trackSelectionParameters =
            exoPlayer.trackSelectionParameters.buildUpon()
                .setMaxVideoSize(
                    Int.MAX_VALUE, Int.MAX_VALUE
                )
                .setOverrideForType(
                    TrackSelectionOverride(
                        group.mediaTrackGroup,
                        listOf(target.trackIndex)
                    )
                )
                .build()
        playerNote = "Quality: ${target.label}"
        pickOutcome = playerNote.orEmpty()
    }

    /** Bandwidth-only quality pick: pin the EXACT
     *  bitrate track on the master (height was never
     *  stated, so no height is invented or remembered;
     *  no nearest-bitrate substitution). */
    fun selectVariantByBitrate(bitrate: Int?) {
        val label = plainBitrateLabel(bitrate)
            ?: "Quality not stated"
        // Remember the exact bitrate for this link so
        // the pin effect lands it when its track does.
        variantManualBitrate = bitrate
            ?.coerceAtLeast(0) ?: 0
        variantManualBitrateLinkKey = currentTracksKey
        variantManualBitrateHeight = 0
        val target = bitrate?.let {
            exactVideoTrackByBitrate(tracks, it)
        }
        if (target == null) {
            // Exact track not landed yet: stay
            // unclaimed; the pin effect above lands
            // the exact bitrate when it appears.
            playerNote = "Quality: $label"
            pickOutcome = playerNote.orEmpty()
            return
        }
        appliedVariantLinkKey = currentTracksKey
        exoPlayer.trackSelectionParameters =
            exoPlayer.trackSelectionParameters.buildUpon()
                .setOverrideForType(
                    TrackSelectionOverride(
                        target.first.mediaTrackGroup,
                        listOf(target.second)
                    )
                )
                .build()
        playerNote = "Quality: $label"
        pickOutcome = playerNote.orEmpty()
    }

    fun selectAudio(option: TrackOption) {
        // A deliberate Audio-menu pick outranks server-label
        // intent for the rest of this session (fresh-review
        // fix): Soft/Hard switch-back keeps it, a Dub pick
        // prefers its language. Any pending intent is done.
        manualAudioThisSession = true
        serverAudioIntent = null
        audioIntentRevision++
        typedAudioIntent = AudioIntent.ExplicitTrack(
            trackId = option.key,
            language = option.format?.language,
            revision = audioIntentRevision
        )
        manualAudioLang = when {
            option.externalAudioIndex >= 0 -> currentLink
                ?.audioUrls?.map { it.first }
                ?.elementAtOrNull(option.externalAudioIndex)
            option.externalAudioIndex == -1 -> "orig"
            else -> option.format?.language ?: option.format?.label
        }
        // Existing manual Quality intent follows the audio
        // pick; an audio-only pick upserts the per-show
        // audio memory below (rememberAudio), keyed for
        // source-only shows as well as AniList ones.
        updateIntentAudio(manualAudioLang)
        // Per-show memory (1.2.0, R5) is written BEFORE any
        // re-prepare, so the once-per-item application that the
        // prepare triggers re-applies THIS choice, never a stale
        // one. Separate-file audio is remembered by language (its
        // index can shift between episodes); embedded audio by its
        // track language; the video's own audio as "orig".
        fun rememberAudio(value: String) {
            showAudioKey?.let { prefs.edit().putString(it, value).apply() }
        }
        when {
            option.externalAudioIndex >= 0 -> {
                if (audioPick == option.externalAudioIndex) {
                    // Re-tapping the playing dub must not
                    // re-prepare (buffering restart).
                    playerNote = "Audio: ${option.label}"
                    return
                }
                currentLink?.audioUrls?.map { it.first }?.elementAtOrNull(option.externalAudioIndex)
                    ?.let { rememberAudio("ext:$it") }
                audioPick = option.externalAudioIndex
                // A fresh deliberate pick gets its own fall-back
                // chance if the merged item fails.
                mergeFallbackUsed = false; mergeHeardRetryUsed = false
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
                // 1.22.6 root cause (owner: sub/dub switch does
                // nothing / video stuck): this used the ticker's
                // positionMs + isPlaying. isPlaying is FALSE
                // while buffering even when the viewer wants
                // playback, so the re-prepare landed paused on a
                // black frame. The player's own position +
                // playWhenReady are the truth.
                playerNote = "Audio: ${option.label}"
                currentLink?.let {
                    prepare(
                        it,
                        exoPlayer.currentPosition.coerceAtLeast(0L),
                        exoPlayer.playWhenReady
                    )
                }
            }
            option.externalAudioIndex == -1 -> {
                rememberAudio("orig")
                if (audioPick == -1) {
                    playerNote = "Audio: ${option.label}"
                }
                if (audioPick != -1) {
                    audioPick = -1
                    playerNote = "Audio: ${option.label}"
                    currentLink?.let {
                        prepare(
                            it,
                            exoPlayer.currentPosition.coerceAtLeast(0L),
                            exoPlayer.playWhenReady
                        )
                    }
                }
            }
            else -> {
                // No declared language: still overwrite any
                // stale separate-dub memory, or the next
                // source/quality prepare would re-merge the dub
                // over this embedded pick (doubt review).
                rememberAudio(
                    option.format?.language?.let { "lang:$it" }
                        ?: "embedded"
                )
                val group = option.group ?: run {
                    playerNote =
                        "That audio track isn't available"
                    return
                }
                // Embedded track: override in place, position
                // untouched, no re-prepare (no restart-to-zero).
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setOverrideForType(
                        TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
                    )
                    .build()
                playerNote = "Audio: ${option.label}"
            }
        }
    }

    fun selectSubtitleMode(mode: String) {
        // Changing subtitles must NEVER stop playback or move
        // the position (owner proof): capture play intent and
        // restore it after the track parameters land.
        val wasPlayWhenReady = exoPlayer.playWhenReady
        // A deliberate pick gets a fresh cue watch (row 128):
        // yesterday's dead twin must not block today's choice.
        cueHealAttempts = 0
        cueTriedTrackKeys = emptySet()
        cueSeenTrackKey = null
        cueWatchTrackKey = null
        cueWatchAccumMs = 0L
        cueWatchLastTickMs = 0L
        cueWatchLastPositionMs = -1L
        cueDeadNoteTrackKey = null
        // A deliberate pick supersedes any deferred
        // subtitle note about the old choice.
        pendingSubtitleNote = null
        subPref = mode
        manualSubtitleThisSession = true
        // Existing manual Quality intent follows the
        // subtitle pick (Off included); with no intent,
        // the per-show subtitle memory below carries it.
        updateIntentSubtitle(mode)
        prefs.edit().putString(PlayerPrefs.KEY_SUB_PREF, mode).apply()
        // The same choice is this show's memory (1.2.0, R5).
        showSubKey?.let { prefs.edit().putString(it, mode).apply() }
        // The once-per-item guard must not swallow the viewer's own
        // tap: mark this item + text-track set applied, then apply
        // right now (1.22.13 key shape — see subtitleApplyKey).
        appliedSubPrefKey = subtitleApplyKey(currentLink, currentIndex, tracks)
        applySubtitlePref(tracks)
        if (wasPlayWhenReady && !exoPlayer.playWhenReady) {
            exoPlayer.play()
        }
        playerNote = when (mode) {
            "off" -> "Subtitles off"
            "auto" -> "Subtitles: Auto"
            else -> "Subtitles changed"
        }
    }

    fun selectSubtitle(option: TrackOption) {
        val format = option.format ?: return
        if (option.selected) subTwinAttempt++
        selectSubtitleMode("track:" + trackKey(format))
    }

    // ---- 1.22.6 Option A row consumers ----
    // Decoder: rebuild the player instance with the other codec
    // selector (a built ExoPlayer cannot swap selectors), same
    // link/position/play intent — the C-B7 retry's mechanism,
    // now viewer-chosen. Listener moves with the instance.
    fun applyDecoder(software: Boolean) {
        if (software == decoderSoftware && videos.isNotEmpty()) return
        decoderSoftware = software
        prefs.edit().putBoolean(PlayerPrefs.KEY_DECODER_SOFTWARE, software).apply()
        val link = videos.getOrNull(currentIndex)
        val oldPlayer = exoPlayer
        val resumePos = oldPlayer.currentPosition.coerceAtLeast(0L)
        val resumePlay = oldPlayer.playWhenReady
        val newPlayer = buildPlayer(softwareDecoders = software)
        playerListenerRef?.let { listener ->
            oldPlayer.removeListener(listener)
            newPlayer.addListener(listener)
        }
        exoPlayer = newPlayer
        softwareRetryUsed = software
        // Even before the first link lands the instance swaps,
        // so the row never claims a decoder the player is not
        // actually built with (doubt review).
        if (link != null) prepare(link, resumePos, resumePlay)
        oldPlayer.release()
        playerNote = if (software) {
            "Software decoder — use this if the video stutters"
        } else {
            "Hardware decoder"
        }
    }

    // External player (settings panel row): hand the current
    // episode to another app at the live play head — stream
    // with filtered headers/subtitles, or a direct download
    // through FileProvider; an HLS download gets the plain
    // cannot-open message. Same launch/return wiring as the
    // Settings player choice (launchExternalPlayer above).
    fun openExternalPlayer() {
        launchExternalPlayer(fromStart = false)
    }

    // Download this episode through the real engine (AniList
    // road). No AniList identity = no honest download row.
    fun downloadThisEpisode() {
        val mid = args.mediaId
        if (mid == null || mid <= 0 || args.localMode) {
            playerNote = "Download this episode from its show page."
            return
        }
        com.xanyme.app.data.DownloadEngine.enqueueAniList(
            context = context,
            mediaId = mid,
            title = args.title,
            coverUrl = args.coverUrl,
            episodeNumber = args.episodeNumber,
            episodeTitle = args.episodeLabel,
            preferredSourceId = activeSourceKeyState
        )
        playerNote = "Downloading ${args.episodeLabel} — see Downloads"
        settingsOpen = false
    }
    var skipMatched: List<com.xanyme.app.data.SkipInterval> = emptyList()
    var activeSkip: com.xanyme.app.data.SkipInterval? = null
    // Auto window: starts once per segment, exactly
    // 10 s of PLAYING time (fresh review: the old clock
    // ran while paused, and the awaited focus claim
    // stretched it to ~11.5 s), then the pill only rides
    // the controls. Focus guarantee is the separate
    // effect below; window end hands focus back to the
    // anchor so it never dies with the pill.
    val isPlayingNow get() = isPlaying
    val controlsVisibleNow get() = controlsVisible
    // Auto-skip (Round 1): with the Settings switch on, entering
    // a matched opening/ending segment seeks straight to its end
    // — once per segment per episode open, only while actually
    // playing (a pause inside the segment is the viewer's), and
    // never touching focus: no pill is composed in this mode
    // (see the pill layer's visibility), so nothing can steal
    // or strand the remote. Off (the default), the manual pill
    // behaves exactly as shipped.
    var autoSkippedKeys by  mutableStateOf<Set<String>>(emptySet())


    // Lights-down (Crunchyroll study A7, 1.1.9): the player comes
    // up FROM black — a 250 ms fade that runs concurrently with
    // buffering and never delays the first frame; it only covers
    // the surface while the stream spins up.
    var lightsUp by  mutableStateOf(false)

    var lightsAlpha: Float = 1f
    var chromeWanted: Boolean = false
    // 1.22.2: chrome visible + no overlay => focus lives
    // on the seek bar (counted gate), never stranded on
    // the full-screen anchor. Overlay close re-runs this
    // and lands back on the seek bar; navigating pills
    // does not re-run it (keys unchanged while open).
    // Live reads for the verified claim's stillWanted
    // guard (1.22.11, row 97): the retry must stand down
    // the moment a panel reopens, the chrome hides, or
    // the viewer lands somewhere deliberate (pill rows /
    // Skip) — and must NOT stand down for a key that was
    // lost inside the exiting panel.
    val chromeWantedNow get() = chromeWanted
    val settingsOpenNow get() = settingsOpen
    val sourcesOpenNow get() = sourcesOpen
    val episodesOpenNow get() = episodesOpen
    val nextCardNow get() = nextCardVisible
    val skipWindowNow get() = skipAutoWindow
    val skipFocusedNow get() = skipPillFocused
    val pillFocusedNow get() = tvPillFocused
    var chromeMounted by  mutableStateOf(false)

    var playerNoteAlpha: Float = 0f
    var chromeProgress: Float = 0f
    // The settings panel gets the same treatment: mounted for
    // its exit, sliding in from the end edge as it fades.
    var panelMounted by  mutableStateOf(false)

    var panelProgress: Float = 0f
}

/**
 * Unlock doors + finished/cancelled unlock retry
 * (1.23.38 split from PlayerCore). Collects the
 * recorded door, the finished unlock and the
 * pending panel state itself; everything else
 * rides on [c].
 */
@Composable
internal fun PlayerUnlockEffect(c: PlayerController) {

    // Second-domain Unlock door adoption: the bridge
    // records a door when a player stream failure carries
    // a valid marker host. Only a door recorded while
    // THIS core lives, for THIS show and episode, is
    // adopted — identity is the media id / episode URL
    // the door carries, never episode number alone, so
    // a stale door from an earlier play, a download tap
    // or a source test never surfaces here (reviewer
    // P1; downloads/self-test record no door at all).
    // Adoption only shows the door and says why;
    // failover playback (or the error view) carries on
    // exactly as before.
    val recordedDoor by com.xanyme.app.data.SourceWebUnlock
        .videoServerDoor.collectAsState()
    var handledDoorNonce by remember {
        mutableStateOf(recordedDoor?.nonce ?: 0L)
    }
    LaunchedEffect(recordedDoor) {
        val door = recordedDoor ?: return@LaunchedEffect
        if (door.nonce == handledDoorNonce) {
            return@LaunchedEffect
        }
        handledDoorNonce = door.nonce
        if (c.args.localMode ||
            !com.xanyme.app.data.UnlockHostMarker.doorBelongs(
                doorMediaId = door.mediaId,
                doorEpisodeUrl = door.episodeUrl,
                doorEpisodeNumber = door.episodeNumber,
                mediaId = c.args.mediaId,
                episodeNumber = c.args.episodeNumber,
                knownEpisodeUrls = setOf(
                    c.args.identityEpisodeUrl, c.servingEpisodeUrl
                ).filter { it.isNotBlank() }.toSet()
            )
        ) {
            return@LaunchedEffect
        }
        // Adopted beside its own source already playing
        // (Dub drain beside Sub): the door stands until
        // tapped; playing success must not clear it.
        c.unlockDoorBesidePlayback = c.isPlaying &&
            c.servingSourceId == door.sourceId
        c.unlockDoor = door
        c.playerNote = if (door.sessionDoor) {
            door.sourceName + " needs its site session " +
                "— tap " +
                com.xanyme.app.data.UnlockHostMarker
                    .sessionDoorLabel(door.sourceName)
        } else {
            "The video server needs " +
                "verification — tap " +
                com.xanyme.app.data.UnlockHostMarker
                    .doorLabel(door.host)
        }
    }

    // Unlock finished: when it was THIS door's
    // video-server unlock, retry the same episode on the
    // same source automatically ONCE (forced switch, so
    // it runs even beside failover playback; Quality
    // intent ranks the links, so the same hoster/quality
    // selection leads). A catalog Unlock site finish, or
    // another source's, never touches playback. If the
    // retry fails with the marker again a fresh door is
    // recorded and shown — the panel is never reopened
    // by itself, so there is no loop to hammer with.
    val unlockDone by com.xanyme.app.data.SourceWebUnlock
        .completed.collectAsState()
    var handledUnlockNonce by remember {
        mutableStateOf(unlockDone?.nonce ?: 0L)
    }
    LaunchedEffect(unlockDone) {
        val done = unlockDone ?: return@LaunchedEffect
        val door = c.unlockDoor
        val retry = door != null &&
            com.xanyme.app.data.UnlockHostMarker
                .shouldRetrySameSource(
                    doorSourceId = door.sourceId,
                    doorHost = door.host,
                    doneSourceId = done.sourceId,
                    doneVideoServerHost = done.videoServerHost,
                    doneNonce = done.nonce,
                    handledNonce = handledUnlockNonce
                )
        handledUnlockNonce = done.nonce
        if (!retry || door == null) return@LaunchedEffect
        // The retry owns the player now: the parked
        // pre-Unlock link must never restore over it.
        c.unlockRetryStarted = true
        c.unlockRestoreLink = null
        c.unlockDoor = null
        c.unlockDoorBesidePlayback = false
        c.loadError = null
        c.streamError = null
        c.showSourceOffer = false
        c.playerNote = "Retrying…"
        if (c.args.switchLoader != null) {
            c.switchSource(
                door.sourceId.toString(),
                force = true,
                fromUnlockRetry = true,
                unlockPreferredType = door.hosterType
                    .takeIf { it.isNotBlank() },
                unlockLanguage = door.hosterLanguage,
                unlockResolution = door.resolution
            )
        } else {
            c.retryTick++
        }
    }

    // Unlock cancelled (Back/Close, no finish): the
    // parked link restores paused at the same place
    // on the fresh player (Media3 was released before
    // the WebView opened). Declared AFTER the
    // completion effect above so a finished unlock's
    // retry is decided first in the same frame; a
    // retry-started session restores nothing. The
    // door stays standing, exactly as before.
    val unlockPending by com.xanyme.app.data
        .SourceWebUnlock.pending.collectAsState()
    LaunchedEffect(unlockPending) {
        if (unlockPending != null) return@LaunchedEffect
        val link = c.unlockRestoreLink
            ?: return@LaunchedEffect
        c.unlockRestoreLink = null
        if (c.unlockRetryStarted) return@LaunchedEffect
        c.prepare(link, c.unlockRestorePosMs, false)
        c.controlsVisible = true
    }
}

/**
 * Player UI (1.23.38 split from PlayerCore):
 * error surface + root box parts, reading all
 * state from [c].
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class, UnstableApi::class)
@Composable
internal fun PlayerContent(c: PlayerController) {

    // Error surface: plain couldn't-play + Retry +
    // a Servers door into the Quality/Server tab
    // (owner, 1.23.20 — no server names/buttons here).
    // While that tab is open the root (and its panel)
    // composes instead; closing it returns here. The
    // ONE hand-pick road lives with the panel below
    // and serves loading / error / playing alike.
    if (c.loadError != null && !c.settingsOpen && !c.sourcesOpen) {
        PlayerErrorView(
            stage = c.loadError!!.stage,
            reason = c.loadError!!.reason,
            sourceName = c.activeSourceName ?: "",
            detail = c.loadError!!.detail,
            onRetry = {
                c.pendingPickJob?.cancel()
                c.retryTick++
            },
            onBack = c.args.onBack,
            onOpenSources = c.args.onOpenSources,
            onOpenDiagnostics = c.args.onOpenDiagnostics,
            unlockDoorLabel = c.unlockDoor?.let { door ->
                if (door.sessionDoor) {
                    com.xanyme.app.data.UnlockHostMarker
                        .sessionDoorLabel(door.sourceName)
                } else {
                    com.xanyme.app.data.UnlockHostMarker
                        .doorLabel(door.host)
                }
            },
            onUnlockDoor = if (c.unlockDoor != null) {
                { c.openUnlockDoor() }
            } else {
                null
            },
            onOpenServers = if (c.args.localMode) {
                null
            } else {
                {
                    c.settingsSection = "quality"
                    c.settingsOpen = true
                }
            },
            onChangeSource = if (c.args.switchLoader != null) {
                { c.sourcesOpen = true }
            } else {
                null
            }
        )
        return
    }

    PlayerRootBoxParts(
        anchorGate = c.controlsAnchorGate,
        // Park focus on the anchor whenever nothing else should
        // hold it: the controls are hidden (the 5 s auto-hide has
        // disposed the focused seek bar) and no overlay is up.
        // 1.22.8 (row 78): no skip-interval term here any more.
        // The pill used to stay visible/focusable with controls
        // hidden, so the anchor yielded during a manual skip
        // interval; the pill now hides WITH the controls, so
        // the anchor parks (and takes focus off the exiting
        // pill) even inside an intro/outro.
        anchorParked = !c.controlsVisible && !c.skipAutoWindow && !c.screenLocked && !c.settingsOpen && !c.sourcesOpen && !c.episodesOpen &&
            !c.nextCardVisible &&
            // Buffering: the Back/Source door bar owns TV
            // focus (see claimDoor) — the anchor parking
            // here fought it and stranded the doors.
            !c.buffering &&
            // Loading excluded: the Back/Source/Servers
            // door bar claims TV focus then; the parked
            // full-screen anchor's D-pad search finds
            // nothing and OK only toggled/paused.
            !c.loading &&
            c.resumePrompt == null && c.streamError == null,
        // 1.17.9 (owner: "I can't pause the video"): on TV the
        // anchor's click IS the pause gesture — the TV chrome
        // has never carried a play/pause button (TvChromeBottomBar's
        // own KDoc: "No play/pause button: OK toggles") — but
        // the click only flipped the controls' VISIBILITY and
        // never touched the player, so the one press the owner
        // had did nothing to the video. On TV the toggle now
        // pauses/plays AND shows the bar in the same press;
        // the phone keeps the plain visibility toggle (its
        // chrome has real transport buttons). Remote media
        // keys land beside it, wired through PlayerRootBox.
        onToggleControls = {
            if (c.screenLocked) {
                // TV locked: OK is one of the two unlock keys
                // (Back is the other); it never pauses.
                c.unlockScreen()
            } else if (c.isTv) {
                if (c.exoPlayer.isPlaying) c.exoPlayer.pause() else c.exoPlayer.play()
                c.controlsVisible = true
            } else {
                c.controlsVisible = !c.controlsVisible
            }
        },
        onMediaPlayPause = {
            if (!c.screenLocked) {
                if (c.exoPlayer.isPlaying) c.exoPlayer.pause() else c.exoPlayer.play()
            }
        },
        onMediaPlay = { if (!c.screenLocked) c.exoPlayer.play() },
        onMediaPause = { if (!c.screenLocked) c.exoPlayer.pause() },
        onBackKey = { c.handlePlayerBack() },
        onDirectionKey = { key ->
            // TV remote model (1.22.12, row 107), controls
            // HIDDEN only: Left/Right seek immediately
            // (repeat presses keep seeking, brief note,
            // controls stay hidden); Up/Down open controls
            // onto the seek bar. Panel open / card / resume
            // / locked / loading: NOT consumed here, so
            // Left/Right navigates the panel and never
            // seeks behind it.
            val hiddenSeekState = c.isTv && !c.controlsVisible &&
                !c.screenLocked && !c.settingsOpen && !c.sourcesOpen &&
                !c.episodesOpen && !c.nextCardVisible &&
                c.resumePrompt == null && !c.loading &&
                c.streamError == null &&
                !(c.skipAutoWindow && c.skipPillFocused)
            if (!hiddenSeekState) {
                false
            } else when (key) {
                Key.DirectionLeft, Key.DirectionRight -> {
                    // TV seek seconds (Patch F5) — its own
                    // row; centre buttons keep skip amount.
                    val delta = c.tvSeekSec * 1000L *
                        if (key == Key.DirectionRight) 1 else -1
                    val target = (c.exoPlayer.currentPosition + delta)
                        .coerceIn(
                            0L,
                            if (c.durationMs > 0) c.durationMs
                            else Long.MAX_VALUE
                        )
                    c.exoPlayer.seekTo(target)
                    c.positionMs = target
                    c.seekNote = (if (delta > 0) "+" else "-") +
                        "${c.tvSeekSec}s  ${c.fmt(target)}"
                    c.seekNoteTick++
                    true
                }
                Key.DirectionUp, Key.DirectionDown -> {
                    c.controlsVisible = true
                    c.controlsTick++
                    c.scope.launch { c.seekGate.claim() }
                    true
                }
                else -> false
            }
        },
        onAnyKeyDown = {
            // Locked (1.22.9): every key but OK/Back does
            // nothing — no chrome wake, no countdown stop,
            // no auto-hide clock to restart.
            if (c.screenLocked) return@PlayerRootBoxParts
            // Up Next card owns D-pad selection; keys do not
            // stop its countdown or wake the chrome under it.
            if (c.nextCardVisible) return@PlayerRootBoxParts
            val anyPanelOpen = c.settingsOpen || c.sourcesOpen || c.episodesOpen
            if (anyPanelOpen) {
                c.reportPanelActivity()
            }
            if (c.isTv) {
                if (!anyPanelOpen) {
                    c.controlsTick++
                }
                // 1.22.2 CRITICAL focus fix: an arrow press
                // while the chrome is hidden wakes it. Focus
                // was parked on the full-screen root anchor,
                // whose bounds contain every control — D-pad
                // geometric search from it finds nothing in
                // any direction, so arrows did nothing and
                // only OK (pause) worked. Waking + the seek
                // claim below puts focus on a real control.
                if (!c.controlsVisible && !anyPanelOpen) {
                    c.controlsVisible = true
                }
            }
        },
        // 1.23.17 crash fix: content in part lambdas
        // built here, each capturing only its slice.
        // One lambda capturing 254 vars made dex invoke
        // outs=257 (>255 byte limit) -> VerifyError on
        // every play. No outer union lambda.
        parts = listOf(
        {
        // Player background (Patch D): Black (default) /
        // Ambient / Poster, one layer under BOTH the
        // loading screen and the playing picture, so the
        // sides and the loading backdrop always agree.
        // Black composes nothing over the root's black —
        // clean sides, zero cost, and the fallback when
        // there is no poster art in every mode. Ambient
        // is a static poster colour wash: one tiny
        // 48x27 decode (its own cache key, never the
        // veil-measurement bitmap) upscaled by the GPU
        // under a dark veil — no per-frame sampling, no
        // extra decode load on the 2GB TV or the
        // Android 9 phone. Poster is the shipped 1.5.0
        // artwork backdrop exactly: 1280x720 art under
        // the heavy scrim veil. The video surface draws
        // over this layer; where the video doesn't
        // reach, the chosen background does.
        if (!c.args.coverUrl.isNullOrBlank() &&
            c.playerBgValue !=
            com.xanyme.app.ui.theme.AppearanceStore
                .PLAYER_BG_BLACK
        ) {
            val ambient = c.playerBgValue ==
                com.xanyme.app.ui.theme.AppearanceStore
                    .PLAYER_BG_AMBIENT
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current)
                    .data(c.args.coverUrl)
                    .size(
                        if (ambient) 48 else 1280,
                        if (ambient) 27 else 720
                    )
                    .precision(coil.size.Precision.EXACT)
                    .memoryCacheKey(
                        if (ambient) {
                            "${c.args.coverUrl}@ambient48x27"
                        } else {
                            "${c.args.coverUrl}@1280x720"
                        }
                    )
                    .crossfade(false)
                    .build(),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                filterQuality =
                    androidx.compose.ui.graphics.FilterQuality.Low,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (ambient) {
                            Color.Black.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.scrim
                                .copy(alpha = 0.80f)
                        }
                    )
            )
        }
        if (c.loading) {
            // Clean loading (1.23.27, owner): spinner
            // ONLY plus the Back bar — no Finding
            // servers, no title, no Source/Servers
            // text anywhere on this screen.
            Box(
                modifier = Modifier.align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                if (c.isTv) {
                    com.xanyme.app.ui.theme
                        .MotionProgressIndicator(
                            color = AccentStore
                                .currentOnDark.color,
                            modifier = Modifier.size(du(52f))
                        )
                } else {
                    com.xanyme.app.ui.theme
                        .MotionProgressIndicator(
                            color = AccentStore
                                .currentOnDark.color
                        )
                }
            }
        } else if (c.streamError != null) {
            // Plain words inside TV safe margins (1.1.9): the
            // headline says what happened in one sentence; the full
            // error text is saved in Diagnostics (Settings), which
            // the button below opens. The column is a centred 78%
            // of the screen on TV so no line ever reaches the
            // panel's overscan crop (the 1.1.8 photo's run-off
            // right edge).
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .then(if (c.isTv) Modifier.fillMaxWidth(0.78f) else Modifier.fillMaxWidth())
                    .padding(horizontal = c.sidePad, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Couldn't play this episode.",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                )
                // Plain words only (owner, 1.23.20): no
                // server/source names on the error
                // screen; detail lives in Diagnostics,
                // servers in the Server tab.
                Text(
                    "Try again, or choose a server " +
                        "from the Servers tab.",
                    color = Color(0xFFCCCCCC),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 12.dp)
                )
                c.unlockDoor?.let { door ->
                    // Same door, own row, first focus —
                    // as on the load-error playerView.
                    Row(modifier = Modifier.padding(top = 24.dp)) {
                        Button(
                            onClick = { c.openUnlockDoor() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentStore.currentOnDark.color,
                                contentColor = AccentStore.onColorOnDark
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .tvClaimFocusUntilDelivered(c.isTv)
                                .tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = AccentStore.onColorOnDark)
                        ) {
                            Text(
                                if (door.sessionDoor) {
                                    com.xanyme.app.data
                                        .UnlockHostMarker
                                        .sessionDoorLabel(
                                            door.sourceName
                                        )
                                } else {
                                    com.xanyme.app.data
                                        .UnlockHostMarker
                                        .doorLabel(door.host)
                                },
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                maxLines = 1, softWrap = false
                            )
                        }
                    }
                }
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.padding(
                        top = if (c.unlockDoor != null) 12.dp else 24.dp
                    ),
                    horizontalArrangement =
                        androidx.compose.foundation.layout
                            .Arrangement.Center
                ) {
                    TextButton(
                        onClick = c.args.onBack,
                        modifier = Modifier.tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) { Text("Back", color = Color.White) }
                    Spacer(modifier = Modifier.padding(8.dp))
                    Button(
                        onClick = {
                            val link = c.videos.getOrNull(c.currentIndex)
                            if (link != null) {
                                c.hlsRetriedIndex = -1
                                c.untypedRetriedIndex = -1
                                c.streamSniffRetriedIndex = -1
                                c.headerRetriedIndex = -1
                                c.streamError = null
                                c.prepare(link, c.positionMs, true)
                            } else {
                                c.retryTick++
                            }
                        },
                        // When no source switch is on offer, Retry
                        // is where a remote user lands (1.2.0 sweep:
                        // this playerView previously composed with NO
                        // initial focus at all).
                        modifier = Modifier
                            .then(
                                if (!c.showSourceOffer &&
                                    c.unlockDoor == null
                                ) {
                                    // 1.17.1 (Defect 5): claim until
                                    // delivered, as in PlayerErrorView.
                                    // The Unlock door claims
                                    // first when present.
                                    Modifier.tvClaimFocusUntilDelivered(c.isTv)
                                } else {
                                    Modifier
                                }
                            )
                            .tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) { Text("Retry") }
                    if (c.showSourceOffer) {
                        Spacer(modifier = Modifier.padding(8.dp))
                        Button(
                            onClick = { c.tryNextSource() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentStore.currentOnDark.color,
                                contentColor = AccentStore.onColorOnDark
                            ),
                            modifier = Modifier
                                .then(
                                    if (c.unlockDoor == null) {
                                        Modifier.tvClaimFocusUntilDelivered(c.isTv)
                                    } else {
                                        Modifier
                                    }
                                )
                                .tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = AccentStore.onColorOnDark)
                        ) { Text("Try another source", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                    }
                    if (!c.args.localMode) {
                        Spacer(modifier = Modifier.padding(8.dp))
                        OutlinedButton(
                            onClick = {
                                c.settingsSection = "quality"
                                c.settingsOpen = true
                            },
                            modifier = Modifier.tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        ) { Text("Servers", color = Color.White) }
                    }
                    if (c.args.switchLoader != null) {
                        Spacer(modifier = Modifier.padding(8.dp))
                        OutlinedButton(
                            onClick = { c.sourcesOpen = true },
                            modifier = Modifier.tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        ) { Text("Change source", color = Color.White) }
                    }
                    Spacer(modifier = Modifier.padding(8.dp))
                    OutlinedButton(
                        onClick = c.args.onOpenDiagnostics,
                        modifier = Modifier.tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) { Text("Report a problem", color = Color.White) }
                    Spacer(modifier = Modifier.padding(8.dp))
                    CopyReportButton(
                        isTv = c.isTv,
                        sourceName = c.activeSourceName ?: "",
                        stage = "Playback",
                        summary = c.streamError ?: "",
                        detail = c.streamError ?: ""
                    )
                }
            }
        } else {
            // ONE bottom-offset budget, Patch D heights:
            // the animated TOTAL fraction of playerView height,
            // controls up or down — Normal 5.5% phone /
            // 7% TV, lifting only a little with controls
            // (capped 11.5% phone / 10% TV). Patch C's
            // 112dp chrome-clearance floor is retired:
            // it put cues a quarter up a landscape phone,
            // the owner's "very high" photo. The cap is
            // the rule now; no dp floor stacks under it.
            val subBottomFraction by androidx.compose.animation.core
                .animateFloatAsState(
                    targetValue = PlayerPrefs
                        .subtitleBottomBudgetFraction(
                            c.subPos, c.chromeWanted, c.isTv
                        ),
                    animationSpec = com.xanyme.app.ui.theme.XMotion
                        .move(220),
                    label = "subBottomBudget"
                )
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = c.exoPlayer
                        useController = false
                        // Never a touch/focus target: PlayerView
                        // installs its own click handling for
                        // its (disabled) controller, which made
                        // the full-screen surface swallow every
                        // phone tap/hold before Compose saw it.
                        // Gestures belong to PlayerGestureOverlay
                        // above it; TV focus to the root anchor.
                        isClickable = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        resizeMode = PlayerPrefs.resizeMode(c.resizePref)
                        // The shutter (what the surface shows
                        // before the first frame and between
                        // items) is the theme's black explicitly,
                        // never a library-default grey flash
                        // (1.5.0 background fix).
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { playerView ->
                    // The C-B7 decoder retry swaps the player
                    // instance; the playerView must follow the swap or it
                    // keeps showing the released first instance.
                    if (playerView.player !== c.exoPlayer) playerView.player = c.exoPlayer
                    // The viewer's resize + caption choices apply
                    // live, at the persisted text size and the
                    // one bottom-offset budget (row 127).
                    playerView.resizeMode = PlayerPrefs.resizeMode(c.resizePref)
                    c.subtitleViewRef = playerView.subtitleView
                    if (c.exoPlayer.currentCues.cues.isNotEmpty()) {
                        playerView.subtitleView?.setCues(
                            cappedSubtitleCues(
                                c.exoPlayer.currentCues.cues,
                                playerView.subtitleView?.width ?: 0,
                                playerView.subtitleView?.height ?: 0,
                                playerView.subtitleView?.paddingBottom ?: 0,
                                PlayerPrefs.subtitleTextSizeFraction(c.subSize)
                            )
                        )
                    }
                    playerView.subtitleView?.apply {
                        // Patch D uniform look: embedded
                        // styles AND embedded font sizes stay
                        // off, so no ASS cue can pin itself
                        // to the edge, restyle itself, or
                        // outgrow the viewer's size ladder.
                        // The preset is the whole style:
                        // bold in the chosen colour (colour
                        // stays across presets), Hard =
                        // black outline + no box, Boxed =
                        // 70% black box + no outline,
                        // Shadow = drop shadow + no box.
                        // The bold typeface is the real cue
                        // matching the preview at last —
                        // the preview promised Bold while
                        // this style passed a null typeface
                        // and rendered regular.
                        setApplyEmbeddedStyles(false)
                        setApplyEmbeddedFontSizes(false)
                        val subStore =
                            com.xanyme.app.ui.theme.AppearanceStore
                        setStyle(
                            androidx.media3.ui.CaptionStyleCompat(
                                android.graphics.Color.argb(
                                    255,
                                    (subStore.subtitleColor().red * 255).toInt(),
                                    (subStore.subtitleColor().green * 255).toInt(),
                                    (subStore.subtitleColor().blue * 255).toInt()
                                ),
                                android.graphics.Color.argb(
                                    subStore.subtitlePresetBgAlpha(
                                        c.subPresetValue
                                    ), 0, 0, 0
                                ),
                                android.graphics.Color.TRANSPARENT,
                                when (c.subPresetValue) {
                                    com.xanyme.app.ui.theme
                                        .AppearanceStore
                                        .SUBTITLE_PRESET_BOXED ->
                                        androidx.media3.ui
                                            .CaptionStyleCompat
                                            .EDGE_TYPE_NONE
                                    com.xanyme.app.ui.theme
                                        .AppearanceStore
                                        .SUBTITLE_PRESET_SHADOW ->
                                        androidx.media3.ui
                                            .CaptionStyleCompat
                                            .EDGE_TYPE_DROP_SHADOW
                                    else -> androidx.media3.ui
                                        .CaptionStyleCompat
                                        .EDGE_TYPE_OUTLINE
                                },
                                android.graphics.Color.BLACK,
                                android.graphics.Typeface.DEFAULT_BOLD
                            )
                        )
                        // Inset the whole SubtitleView:
                        // bottom by the one budget (Patch D
                        // low distance, small capped lift),
                        // sides by 10% each so lines wrap
                        // at ~80% width. Padding — not
                        // bottomPaddingFraction, which only
                        // applies to unpositioned cues —
                        // so positioned and plain cues both
                        // land inside the same frame. The
                        // two-line cap rides the cue
                        // presentation consumer above.
                        setBottomPaddingFraction(0f)
                        val bottomFrac = subBottomFraction
                        post {
                            val sidePx = (width *
                                PlayerPrefs
                                    .SUBTITLE_SIDE_INSET_FRACTION)
                                .toInt()
                            setPadding(
                                sidePx, 0, sidePx,
                                (height * bottomFrac).toInt()
                            )
                        }
                        setFractionalTextSize(PlayerPrefs.subtitleTextSizeFraction(c.subSize))
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            if (c.buffering) {
                if (c.isTv) {
                    com.xanyme.app.ui.theme.MotionProgressIndicator(
                        color = AccentStore.currentOnDark.color,
                        strokeWidth = du(3f),
                        modifier = Modifier.align(Alignment.Center).size(du(48f))
                    )
                } else {
                    com.xanyme.app.ui.theme.MotionProgressIndicator(
                        color = AccentStore.currentOnDark.color,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }

        // Second-subtitle line: above the primary
        // subtitle area, opaque backing, never
        // overlapping chrome rows.
        val secondaryCueText = if (
            c.secondarySubLabel != "Off" && c.subPref != "off"
        ) {
            // Same sign rule as the primary road
            // (1.23.27): positive = later, so look
            // up behind the voice; negative = earlier,
            // look ahead. positionMs + delay was the
            // opposite direction.
            secondaryCueAtOffset(
                c.secondaryCues, c.positionMs, c.subDelayMs
            )
        } else {
            null
        }
        if (secondaryCueText != null && !c.inPip) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = if (c.isTv) 120.dp else 116.dp,
                        start = 32.dp, end = 32.dp
                    )
                    .background(
                        Color.Black.copy(alpha = 0.72f),
                        androidx.compose.foundation.shape
                            .RoundedCornerShape(8.dp)
                    )
                    .padding(
                        horizontal = 12.dp, vertical = 6.dp
                    )
            ) {
                Text(
                    secondaryCueText,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = if (c.isTv) 18.sp else 15.sp,
                    textAlign = androidx.compose.ui.text
                        .style.TextAlign.Center,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text
                        .style.TextOverflow.Ellipsis
                )
            }
        }

        // Phone gesture layer: ABOVE the AndroidView surface,
        // BELOW resume / chrome / panels / skip / next-card
        // (all later siblings, so their buttons win the hit
        // test and empty picture falls through to here).
        // It must not live on the root Box: the root's
        // clickable + an inner detectTapGestures fought over
        // the same up-event (the detector consumed it, the
        // clickable cancelled — tap never toggled), and the
        // full-screen PlayerView child sat over the root
        // modifier eating touches before either saw them
        // (hold never boosted). One detector here owns tap /
        // double-tap / hold, so nothing can swallow them.
        // Loading excluded: during loading there is
        // nothing to toggle, seek or boost — the
        // Back/Source/Servers door bar owns the touch,
        // and a full-screen gesture layer here would
        // eat its taps.
        if (!c.isTv && !c.loading && c.streamError == null &&
            !c.screenLocked &&
            !c.settingsOpen && !c.sourcesOpen && !c.episodesOpen &&
            !c.nextCardVisible && c.resumePrompt == null
        ) {
            // Patch C gestures: immediate single tap,
            // double-tap thirds (centre play/pause),
            // hold-2x, swipe brightness/volume, optional
            // seek-swipe. Double-tap never forces the
            // chrome up — the overlay restores the
            // pre-tap chrome state, ripple only.
            val brightnessStartPercent = remember(c.brightness) {
                if (c.brightness >= 0) {
                    c.brightness
                } else {
                    // System brightness is the swipe's
                    // starting point when no window
                    // override is set yet.
                    val sys = runCatching {
                        android.provider.Settings.System.getInt(
                            c.context.contentResolver,
                            android.provider.Settings.System
                                .SCREEN_BRIGHTNESS
                        )
                    }.getOrDefault(128)
                    (sys * 100 / 255).coerceIn(1, 100)
                }
            }
            PlayerGestureOverlay(
                controlsVisible = c.controlsVisible,
                onSetControls = { visible ->
                    if (visible != c.controlsVisible) {
                        // Show-tap disarm (1.23.22): a tap
                        // that shows hidden chrome must not
                        // arm double-tap seek for the next
                        // tap. A genuine double-tap's
                        // restore also shows chrome, but it
                        // follows a hide inside the window
                        // (preTapControlsVisible true) —
                        // that one keeps double-tap armed
                        // so +10/+20s accumulation works.
                        val nowMs = System.currentTimeMillis()
                        val isDoubleTapRestore = visible &&
                            c.preTapControlsVisible &&
                            nowMs - c.lastTapToggleMs <=
                            PLAYER_DOUBLE_TAP_WINDOW_MS + 50L
                        if (visible && !isDoubleTapRestore) {
                            c.doubleTapRearmAtMs = nowMs
                        }
                        c.preTapControlsVisible =
                            c.controlsVisible
                        c.lastTapToggleMs = nowMs
                    }
                    c.controlsVisible = visible
                    if (visible) c.controlsTick++
                },
                doubleTapEnabled = !c.loading &&
                    c.doubleTapRearmAtMs == 0L,
                // Double-tap seconds (Patch F4): 0 = side
                // double-tap off, centre play/pause stays.
                skipAmountSec = c.doubleTapSec,
                isPlaying = c.isPlaying,
                onDoubleTapSeek = { forward ->
                    val delta = c.doubleTapSec * 1000L *
                        if (forward) 1 else -1
                    val target = (c.positionMs + delta)
                        .coerceIn(
                            0L,
                            if (c.durationMs > 0) c.durationMs
                            else Long.MAX_VALUE
                        )
                    c.exoPlayer.seekTo(target)
                    c.positionMs = target
                },
                onDoubleTapCentre = {
                    if (c.exoPlayer.isPlaying) {
                        c.exoPlayer.pause()
                    } else {
                        c.exoPlayer.play()
                    }
                },
                onHoldBoost = { boosting ->
                    c.exoPlayer.setPlaybackSpeed(
                        if (boosting) 2f else c.speed
                    )
                },
                swipeBrightnessEnabled = c.swipeBrightness,
                swipeVolumeEnabled = c.swipeVolume,
                seekSwipeEnabled = c.seekSwipe,
                brightnessStartPercent =
                    brightnessStartPercent,
                // Swipe starts from the one volume as
                // percent/100 (up to 2f into boost).
                volumeStartFraction = unifiedVolumeFraction(
                    c.volumeLevel, c.boostMb
                ),
                positionMs = c.positionMs,
                durationMs = c.durationMs,
                onBrightnessSwipe = { percent, commit ->
                    c.brightness = percent
                    if (commit) {
                        c.prefs.edit()
                            .putInt(
                                PlayerPrefs.KEY_BRIGHTNESS,
                                percent
                            )
                            .apply()
                    }
                },
                onVolumeSwipe = { fraction, commit ->
                    // Unified 0-200%: the overlay swipe
                    // ceiling is 2f, so swiping up past
                    // 100% enters boost and swiping back
                    // down through 100% leaves it — one
                    // ladder, no snap guard.
                    c.applyUnifiedVolume(fraction, commit)
                },
                onSeekSwipeCommit = { target ->
                    c.exoPlayer.seekTo(target)
                    c.positionMs = target
                }
            )
        }

        // Source-switch spinner (1.17.0): the existing loading
        // affordance over the STILL-PLAYING picture — the switch
        // never tears the current stream down while it resolves.
        if (c.sourceSwitching && !c.loading) {
            // Clean switching (Patch A): spinner only over
            // the still-playing picture, no target name;
            // after ~9s one plain "Still loading…" pill.
            var switchStillLoading by remember {
                mutableStateOf(false)
            }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(
                    com.xanyme.app.data.StreamWalkPolicy
                        .CLEARANCE_FAST_BAIL_MS
                )
                switchStillLoading = true
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.Center)
            ) {
                if (c.isTv) {
                    com.xanyme.app.ui.theme.MotionProgressIndicator(
                        color = AccentStore.currentOnDark.color,
                        strokeWidth = du(3f),
                        modifier = Modifier.size(du(48f))
                    )
                } else {
                    com.xanyme.app.ui.theme.MotionProgressIndicator(
                        color = AccentStore.currentOnDark.color
                    )
                }
            }
        }

        },
        {
        // Resume choice — shown before playback starts when this
        // episode has a saved position. Two big focusable choices;
        // Resume takes first focus on TV.
        c.resumePrompt?.let { saved ->
            BackHandler { c.args.onBack() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(32.dp)
                ) {
                    Text(
                        if (c.args.title.isNotBlank()) "${c.args.title} — ${c.args.episodeLabel}" else c.args.episodeLabel,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                    )
                    Text(
                        "You left this episode at ${c.fmt(saved.positionMs)}.",
                        color = Color(0xFFCCCCCC),
                        fontSize = 16.sp,
                        modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
                    )
                    Button(
                        onClick = {
                            c.startAtMs = saved.positionMs
                            c.resumePrompt = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentStore.currentOnDark.color, contentColor = AccentStore.onColorOnDark),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(56.dp)
                            // 1.17.1 (Item 8): retrying claim —
                            // this prompt is the first thing the
                            // player shows; a lost single-shot
                            // race left the remote nowhere.
                            .then(if (c.isTv) Modifier.tvClaimFocusUntilDelivered(true) else Modifier)
                            .tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), focusedScale = 1.05f, ringColor = AccentStore.onColorOnDark)
                    ) {
                        Text("Resume from ${c.fmt(saved.positionMs)}", fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            c.startAtMs = 0L
                            c.resumePrompt = null
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        modifier = Modifier.height(56.dp).tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), focusedScale = 1.05f)
                    ) {
                        Text("Start over", fontSize = 18.sp, color = Color.White)
                    }
                    TextButton(shape = RoundedCornerShape(12.dp), onClick = c.args.onBack) {
                        Text("Back", color = AccentStore.currentOnDark.color, fontSize = 16.sp)
                    }
                }
            }
        }

        // External player: came back with no reported place
        // after a real watch. Ask — never guess watched.
        if (c.externalReturnAskOpen) {
            ExternalPlayerDialog(
                isTv = c.isTv,
                title = if (c.args.title.isNotBlank()) {
                    "${c.args.title} — ${c.args.episodeLabel}"
                } else {
                    c.args.episodeLabel
                },
                message = "The other player didn't tell " +
                    "Xanyme where you stopped. Did you finish " +
                    "this episode?",
                primaryLabel = "Yes — mark watched",
                onPrimary = {
                    c.externalReturnAskOpen = false
                    c.scope.launch { c.markWatchedFromExternal() }
                    c.playerNote = "Marked watched."
                    c.controlsVisible = true
                },
                secondaryLabel = "Not yet",
                onSecondary = {
                    c.externalReturnAskOpen = false
                    c.playerNote = "Your saved place was kept. " +
                        "Press play to continue here."
                    c.controlsVisible = true
                },
                onBack = {
                    c.externalReturnAskOpen = false
                    c.controlsVisible = true
                }
            )
        }

        // External player: the handoff cannot happen (HLS
        // download, no player app, unshareable file). Plain
        // message, then play here — never a dead screen.
        c.externalMessage?.let { message ->
            ExternalPlayerDialog(
                isTv = c.isTv,
                title = if (c.args.title.isNotBlank()) {
                    "${c.args.title} — ${c.args.episodeLabel}"
                } else {
                    c.args.episodeLabel
                },
                message = message,
                primaryLabel = if (c.externalMessagePlaysInternal) {
                    "Play in Xanyme"
                } else {
                    "OK"
                },
                onPrimary = {
                    c.externalMessage = null
                    c.controlsVisible = true
                    if (c.externalMessagePlaysInternal) {
                        c.exoPlayer.play()
                    }
                },
                secondaryLabel = null,
                onSecondary = null,
                onBack = {
                    c.externalMessage = null
                    c.controlsVisible = true
                    if (c.externalMessagePlaysInternal) {
                        c.exoPlayer.play()
                    }
                }
            )
        }

        // TV player picker (row 192): Xanyme's own D-pad
        // list instead of the system chooser. A pick opens
        // exactly that player; Back / "Watch in Xanyme"
        // cancels with no error and no auto-play.
        c.externalPickerChoices?.let { choices ->
            ExternalPlayerPickerDialog(
                choices = choices,
                isTv = c.isTv,
                isHls = c.externalPickerIsHls,
                onPick = { choice ->
                    c.externalPickerChoices = null
                    val pendingLink = c.externalPendingLink
                    c.externalPendingLink = null
                    if (pendingLink != null) {
                        c.playerNote =
                            "Preparing for the other player…"
                        // Prepare for THIS player; remembering
                        // follows the mode rules decided at
                        // picker open (Ask/bounce picks never
                        // overwrite the remembered player).
                        c.prepareAndLaunchExternal(
                            choice = choice,
                            rememberPick =
                                c.externalPendingRememberPick,
                            link = pendingLink,
                            displayTitle = c.externalPendingTitle,
                            subLang = c.externalPendingSubLang,
                            resumeMs = c.externalPendingResumeMs,
                            playsInternal =
                                c.externalPendingPlaysInternal,
                            sourceKey = c.externalPendingSourceKey
                        )
                    }
                },
                onCancel = { c.cancelExternalPicker() }
            )
        }

        // Quick bounce: the other player came back in under
        // 5 s with no place — it did not play. Plain
        // fallback: play here in Xanyme, or choose another
        // player for this source (remembered player kept).
        if (c.externalBounceOpen) {
            ExternalPlayerDialog(
                isTv = c.isTv,
                title = if (c.args.title.isNotBlank()) {
                    "${c.args.title} — ${c.args.episodeLabel}"
                } else {
                    c.args.episodeLabel
                },
                message = (c.externalLaunchedLabel
                    ?.let { "$it came back without playing. " }
                    ?: "The other player came back without " +
                    "playing. ") +
                    "Your place is kept. Play here in Xanyme, " +
                    "or choose another player for this " +
                    "source. Your remembered player is kept.",
                primaryLabel = "Play in Xanyme",
                onPrimary = {
                    c.externalBounceOpen = false
                    c.controlsVisible = true
                    c.exoPlayer.play()
                },
                secondaryLabel = "Choose another player",
                onSecondary = {
                    c.externalBounceOpen = false
                    c.launchExternalPlayer(
                        fromStart = false,
                        forcePicker = true,
                        resumeOverrideMs =
                            c.externalBounceResumeMs
                    )
                },
                onBack = {
                    c.externalBounceOpen = false
                    c.controlsVisible = true
                }
            )
        }

        // Prev/Next live IN the phone bottom bar now
        // (1.22.11): no floating corner row to overlap
        // Skip or the note.

        },
        {
        // Controls overlay — gradient scrims only, never solid
        // bars. Material 3 frame (1.5.0): topControls /
        // centerControls / bottomControls slots on scrim-role
        // gradients, riding the chrome motion above. On TV the
        // show/hide itself rides the transitions pack's
        // TvPlayerChrome (1.16.0): the scrim fades, the top bar
        // drops, the bottom bar rises, and a key press
        // mid-animation reverses from the current values. The
        // chrome's contents, auto-hide timers, focus behaviour
        // and Back chain are unchanged — only the visibility
        // animation moved; the phone keeps its 1.5.0 motion.
        if (c.isTv) {
            TvPlayerChrome(
                visible = c.chromeWanted,
                scrim = {
                    // The paused centre mark rides the scrim
                    // slot: it is the TV chrome's play glyph, and
                    // its swap as play state flips goes through
                    // TvSwap (scale-and-fade) instead of snapping.
                    TvSwap(state = !c.isPlaying && !c.buffering) { paused ->
                        if (paused) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(du(86f))
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(Color.Black.copy(alpha = 0.55f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.PlayArrow,
                                        contentDescription = "Paused",
                                        tint = Color.White,
                                        modifier = Modifier.size(du(48f))
                                    )
                                }
                            }
                        }
                    }
                },
                top = {
                    TvChromeTopBar(
                        title = c.args.title,
                        episodeLabel = c.args.episodeLabel,
                        isFillerEpisode = c.isFillerEpisode,
                        sleepLabel = c.sleepLabel,
                        seekGate = c.seekGate,
                        topRowRequester = c.topRowRequester,
                        speedLabel = speedChipLabel(c.speed),
                        fitLabel = fitChipLabel(c.resizePref),
                        onLock = { c.lockScreen() },
                        onCycleFit = { c.cycleFit() },
                        onCycleSpeed = { c.cycleSpeed() },
                        // 1.22.10 consolidation: Settings /
                        // Source / Previous live in the top
                        // row; bottom keeps Play, Episodes,
                        // Audio, Subs, Quality, Next only.
                        onSettings = {
                            c.settingsSection = null
                            c.settingsOpen = true
                        },
                        // Optional buttons (Patch F3):
                        // Settings/Source may hide; Lock,
                        // Fit, Speed, Prev never do.
                        showSettingsButton = com.xanyme.app
                            .ui.theme.AppearanceStore
                            .showSettingsButton,
                        showSourceButton = com.xanyme.app
                            .ui.theme.AppearanceStore
                            .showSourceButton,
                        // Source changer always visible in
                        // the TV player when a switcher exists
                        // (1.22.11) — even with one source,
                        // where the panel says so plainly.
                        // Labelled "Source: name" so the door
                        // reads as a changer, not a title.
                        sourceLabel = if (c.args.switchLoader != null &&
                            c.args.sourceOptions.isNotEmpty()
                        ) {
                            // Auto names its WINNER (reviewer
                            // P2): "Source: Auto · AnimeX",
                            // never a bare "Source" that hides
                            // who is actually serving.
                            when {
                                c.activeSourceKeyState == "auto" ->
                                    if (c.activeSourceName.isNullOrBlank()) {
                                        "Source: Auto"
                                    } else {
                                        "Source: Auto · ${c.activeSourceName}"
                                    }
                                else -> {
                                    val activeName =
                                        c.args.sourceOptions.firstOrNull {
                                            it.key == c.activeSourceKeyState
                                        }?.name ?: c.activeSourceName
                                    if (activeName.isNullOrBlank()) {
                                        "Source"
                                    } else {
                                        "Source: $activeName"
                                    }
                                }
                            }
                        } else {
                            null
                        },
                        onSource = if (c.args.switchLoader != null &&
                            c.args.sourceOptions.isNotEmpty()
                        ) {
                            { c.sourcesOpen = true }
                        } else {
                            null
                        },
                        // 1.22.13 (TV Next intermittent): Prev/
                        // Next are NEVER suppressed. The old
                        // gate nulled both while a Skip interval
                        // was active (the whole OP/ED, ~90 s
                        // each) or a panel/card was open, so the
                        // pill row lost Next and re-gained it
                        // later — read by the owner as gone
                        // until exit/replay. The Skip pill and
                        // Up Next card sit above the bar, panels
                        // trap focus: nothing overlaps the row.
                        onPrevEpisode = c.args.onPrev,
                        onPillRowFocusChanged = { c.tvPillFocused = it }
                    )
                },
                bottom = {
                    TvChromeBottomBar(
                        positionMs = c.positionMs,
                        durationMs = c.durationMs,
                        bufferedMs = c.bufferedMs,
                        seekGate = c.seekGate,
                        topRowRequester = c.topRowRequester,
                        onPillRowFocusChanged = { c.tvPillFocused = it },
                        // 1.17.9: transport wiring — the
                        // Pause/Play pill and the seek bar's
                        // setting-driven step.
                        isPlaying = c.isPlaying,
                        // TV seek seconds (Patch F5) drive
                        // the seek bar step too.
                        skipAmountSec = c.tvSeekSec,
                        timeRemaining = c.timeDisplay ==
                            PlayerPrefs.TIME_REMAINING,
                        showEpisodesButton = com.xanyme.app
                            .ui.theme.AppearanceStore
                            .showEpisodesButton,
                        onTogglePlayPause = {
                            if (c.exoPlayer.isPlaying) c.exoPlayer.pause() else c.exoPlayer.play()
                        },
                        onSeekBy = { delta ->
                            val target = (c.positionMs + delta)
                                .coerceIn(0L, if (c.durationMs > 0) c.durationMs else Long.MAX_VALUE)
                            c.exoPlayer.seekTo(target)
                            c.positionMs = target
                        },
                        onEpisodes = { c.episodesOpen = true },
                        // 1.22.6: separate direct doors — Audio
                        // opens Audio only, Subtitles only,
                        // Quality only; Settings gear = full list.
                        onAudio = { c.settingsSection = "audio"; c.settingsOpen = true },
                        onSubtitles = { c.settingsSection = "subs"; c.settingsOpen = true },
                        onQuality = { c.settingsSection = "quality"; c.settingsOpen = true },
                        onSettings = if (com.xanyme.app.ui.theme.AppearanceStore.showSettingsButton) {
                            { c.settingsSection = null; c.settingsOpen = true }
                        } else {
                            null
                        },
                        onExternal = { c.openExternalPlayer() },
                        externalPreparing = c.externalPreparing,
                        // Skip reach (1.22.11, row 99): seek
                        // Up lands on Skip while its interval
                        // is active — controls-up and after
                        // the 10 s window alike.
                        skipGate = c.skipGate,
                        skipActive = c.activeSkip != null &&
                            !c.autoSkipFor(c.activeSkip?.type) &&
                            c.prefSkipMode !=
                            PlayerPrefs.SKIP_MODE_OFF,
                        // Next is always composed when a next
                        // episode exists (1.22.13, see the Prev
                        // note in the top bar): a constant row
                        // also keeps the pill-row focus restorer
                        // pointing at a node that still exists.
                        onNextEpisode = c.args.onNext
                    )
                }
            )
            // The plain note on TV (1.16.0): playerNote's pill
            // composed only inside the phone chrome before, so a
            // TV recovery — and the sleep timer's pause — happened
            // with nothing on screen. Same pill as the phone's,
            // parked above where the bottom chrome sits.
            // Locked (1.22.9 fresh review): suppressed — the
            // Unlock pill is the only thing on a locked screen.
            if (!c.screenLocked && !c.loading &&
                !c.externalReturnAskOpen && !c.externalBounceOpen && c.externalMessage == null &&
                c.externalPickerChoices == null
            ) c.seekNote?.let { note ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = du(120f))
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(du(20f)))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = du(20f), vertical = du(10f))
                ) {
                    Text(
                        note, color = Color.White, fontSize = su(16f),
                        fontWeight = androidx.compose.ui.text
                            .font.FontWeight.SemiBold
                    )
                }
            }
            if (!c.screenLocked && !c.loading &&
                !c.externalReturnAskOpen && !c.externalBounceOpen && c.externalMessage == null &&
                c.externalPickerChoices == null
            ) c.playerNote?.let { note ->
                // Top, never over subtitles (1.22.42).
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = du(72f))
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(du(20f)))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = du(20f), vertical = du(10f))
                ) {
                    Text(note, color = Color.White, fontSize = su(15f))
                }
            }
        } else if (c.chromeMounted) {
            // Method-size split (1.22.68): the phone chrome
            // is a local composable so its bytecode leaves
            // PlayerCore's content lambda (JVM 64k method
            // limit, hit when patches C/D/F grew the chrome).
            // Same composition, same captures, same order —
            // only the method boundary is new.
            @Composable
            fun androidx.compose.foundation.layout.BoxScope.PhoneChrome() {
            // Phone chrome (1.22.13, owner pick A — YouTube
            // style, icons only; mock
            // proactivity/youtube-player-options/options.png):
            // top-left back + episode, top-right small
            // Lock / PiP / Settings; centre -skip · play in a
            // dark circle · +skip; bottom a thin seek bar,
            // then ONE row: time left, Episodes / Audio / CC /
            // quality / Next icons right. No labelled chips,
            // no second row — Source/Speed/Fit/Prev live in
            // the Settings panel (Source switch row there),
            // exactly as the mock's shape implies. Subtitles
            // ride the bottom-offset budget above this bar
            // (row 127) and the
            // Skip pill / note / Up Next card park above it.
            // Patch C: every door is a 48x48dp hit area
            // with the icon at its old visual size and a
            // small (20dp radius) ripple, so nothing
            // looks bigger — fingers just land easier.
            // Narrow portrait (fresh-review P2-2): the
            // bottom row's full shape overflowed a
            // 360dp portrait phone and pushed essential
            // doors off the edge. The narrow rule (pure
            // helpers in PlayerLogic) compacts the time,
            // drops the optional Episodes door under
            // 400dp (Settings panel keeps it), and
            // tightens text doors — essentials stay
            // visible at 48dp. Landscape is never
            // narrow, so its bar is unchanged.
            // Player-controls size (Aperture adapt):
            // phone doors scale, layout law unchanged.
            val controlsScale = com.xanyme.app.ui.theme
                .AppearanceStore.controlsScale(isTv = false)
            val chromeConfig = androidx.compose.ui
                .platform.LocalConfiguration.current
            val narrowPortrait = phoneChromeNarrowPortrait(
                chromeConfig.screenWidthDp,
                chromeConfig.screenHeightDp
            )
            val iconDoor: @Composable (
                androidx.compose.ui.graphics.vector.ImageVector,
                String, Modifier, () -> Unit
            ) -> Unit = { icon, desc, doorModifier, onClick ->
                val interaction = remember {
                    androidx.compose.foundation.interaction
                        .MutableInteractionSource()
                }
                Box(
                    modifier = doorModifier.then(
                        if (controlsScale == 1f) {
                            Modifier.size(48.dp)
                        } else {
                            Modifier.size(
                                (48f * controlsScale).dp
                            )
                        }
                    )
                        .clickable(
                            interactionSource = interaction,
                            indication =
                                androidx.compose.material3
                                    .ripple(
                                        bounded = false,
                                        radius = 20.dp
                                    ),
                            role = androidx.compose.ui
                                .semantics.Role.Button,
                            onClickLabel = desc
                        ) { onClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon, contentDescription = desc,
                        tint = Color.White,
                        modifier = if (controlsScale == 1f) {
                            Modifier.size(23.dp)
                        } else {
                            Modifier.size(
                                (23f * controlsScale).dp
                            )
                        }
                    )
                }
            }
            // Text doors in the same row language: CC and the
            // playing quality ("1080p") read as words in
            // YouTube's bar, so they stay words here.
            val textDoor: @Composable (String, String, () -> Unit) -> Unit =
                { label, desc, onClick ->
                    val interaction = remember {
                        androidx.compose.foundation.interaction
                            .MutableInteractionSource()
                    }
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .widthIn(min = 48.dp)
                            .clickable(
                                interactionSource = interaction,
                                indication =
                                    androidx.compose.material3
                                        .ripple(
                                            bounded = false,
                                            radius = 20.dp
                                        ),
                                role = androidx.compose.ui
                                    .semantics.Role.Button,
                                onClickLabel = desc
                            ) { onClick() }
                            .padding(
                                horizontal = if (narrowPortrait) {
                                    4.dp
                                } else {
                                    8.dp
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label, color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = androidx.compose.ui.text
                                .font.FontWeight.SemiBold,
                            maxLines = 1, softWrap = false
                        )
                    }
                }
            if (c.statsHud && !c.inPip) {
                val activeHost = c.currentLink?.url?.let {
                    runCatching { java.net.URI(it).host }.getOrNull()
                }
                val hudText = formatStatsHudText(
                    streamInfo = c.streamInfoSummary,
                    bufferedAheadMs = (c.exoPlayer.bufferedPosition - c.exoPlayer.currentPosition)
                        .coerceAtLeast(0L),
                    droppedFrames = c.droppedFramesCount,
                    decoderSoftware = c.decoderSoftware,
                    decoderName = c.activeVideoDecoder,
                    host = activeHost
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = c.sidePad + 8.dp, top = 58.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = hudText,
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = if (c.isTv) 12.sp else 11.sp,
                        lineHeight = if (c.isTv) 16.sp else 15.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    )
                }
            }
            // Top bar — on a top gradient scrim.
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = c.chromeProgress
                        translationY = if (com.xanyme.app.ui.theme.XMotion.isOn) -16.dp.toPx() * (1f - c.chromeProgress) else 0f
                    }
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f),
                                Color.Transparent
                            )
                        )
                    )
                    // 2dp pad + 48dp doors = the old
                    // 52dp bar; icon centres unchanged.
                    .padding(horizontal = c.sidePad, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val backInteraction = remember {
                    androidx.compose.foundation.interaction
                        .MutableInteractionSource()
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(
                            interactionSource = backInteraction,
                            indication =
                                androidx.compose.material3
                                    .ripple(
                                        bounded = false,
                                        radius = 20.dp
                                    ),
                            role = androidx.compose.ui
                                .semantics.Role.Button,
                            onClickLabel = "Back"
                        ) { c.args.onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    c.args.episodeLabel, color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = androidx.compose.ui.text
                        .font.FontWeight.Medium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style
                        .TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                iconDoor(Icons.Filled.Lock, "Lock", Modifier) {
                    c.lockScreen()
                }
                if (c.pipAction != null) {
                    iconDoor(
                        Icons.Filled.PictureInPictureAlt, "PiP",
                        Modifier
                    ) { c.pipAction?.invoke() }
                }
                // Optional button (Patch F3): Settings
                // may hide; Lock/PiP never do. gearGate
                // only ever attaches while shown.
                if (com.xanyme.app.ui.theme.AppearanceStore
                        .showSettingsButton
                ) {
                    iconDoor(
                        Icons.Filled.Settings, "Settings",
                        Modifier.focusGate(c.gearGate)
                    ) {
                        c.settingsSection = null; c.settingsOpen = true
                    }
                }
            }
            // Bottom bar: thin seek, then time left + icon
            // doors right, on a bottom gradient scrim.
            val qualityDoorLabel = c.currentLink?.resolution
                ?.let { "${it}p" }
                ?: c.currentLink?.quality?.let { q ->
                    Regex("""(\d{3,4})\s?p\b""", RegexOption.IGNORE_CASE)
                        .find(q)?.groupValues?.get(1)?.let { "${it}p" }
                }
                ?: "Auto"
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = c.chromeProgress
                        translationY = if (com.xanyme.app.ui.theme.XMotion.isOn) 16.dp.toPx() * (1f - c.chromeProgress) else 0f
                    }
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f)
                            )
                        )
                    )
                    // Bottom band owns its touches while
                    // the chrome is visible (1.23.22): a
                    // missed seek tap or a tap in the gaps
                    // between doors must never fall through
                    // to the picture's double-tap seek.
                    // Children (doors, seek strip) handle
                    // the Main pass first; this consumes
                    // what is left, so the gesture overlay
                    // below sees a consumed down and waits
                    // the press out. Chrome hidden = this
                    // column is not composed, so the whole
                    // picture keeps double-tap as before.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { change ->
                                    if (change.pressed) {
                                        change.consume()
                                    }
                                }
                            }
                        }
                    }
                    // 2dp pad + 60dp seek strip (hit area
                    // centred on the track) + 48dp door
                    // row. Door icon centres stay 26dp
                    // from the bottom as before.
                    .padding(horizontal = c.sidePad, vertical = 2.dp)
            ) {
                val seekFraction = c.seekScrubFraction ?: if (
                    c.durationMs > 0
                ) {
                    (c.positionMs.toFloat() / c.durationMs)
                        .coerceIn(0f, 1f)
                } else {
                    0f
                }
                // Custom seek strip (1.23.22, phone only;
                // TV D-pad seek is the TV chrome's, untouched).
                // The old M3 Slider sat offset inside a 48dp
                // strip with ~10dp of live area below the
                // track, committed only on release, and a
                // miss fell through to double-tap seek. Now:
                // 60dp hit area centred on the track (scaled
                // with the controls size, floored at 56dp),
                // 5dp track, 19dp white thumb (24dp + halo
                // while pressed), the strip consumes the
                // down, a tap seeks immediately on finger
                // down, a drag previews with the time bubble
                // and seeks on release. seekScrubbing is set
                // on finger down, so auto-hide pauses for
                // the whole press; release restarts its clock.
                val seekHitDp = (60f * controlsScale)
                    .coerceIn(56f, 64f).dp
                val seekThumbDp = if (c.seekScrubbing) {
                    24.dp
                } else {
                    (19f * controlsScale)
                        .coerceIn(18f, 22f).dp
                }
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(seekHitDp)
                        .focusGate(c.seekGate)
                        .focusable()
                        .semantics {
                            contentDescription = "Seek"
                            progressBarRangeInfo =
                                ProgressBarRangeInfo(
                                    seekFraction, 0f..1f
                                )
                            setProgress { frac ->
                                if (c.durationMs > 0) {
                                    val target = (frac
                                        .coerceIn(0f, 1f) *
                                        c.durationMs).toLong()
                                    c.exoPlayer.seekTo(target)
                                    c.positionMs = target
                                    true
                                } else {
                                    false
                                }
                            }
                        }
                        .pointerInput(c.exoPlayer, c.durationMs) {
                            val touchSlop =
                                viewConfiguration.touchSlop
                            fun seekToFraction(frac: Float) {
                                if (c.durationMs > 0) {
                                    val target =
                                        (frac * c.durationMs)
                                            .toLong()
                                    c.exoPlayer.seekTo(target)
                                    c.positionMs = target
                                }
                            }
                            awaitPointerEventScope {
                                while (true) {
                                    val downEvent =
                                        awaitPointerEvent()
                                    val down = downEvent.changes
                                        .firstOrNull {
                                            it.pressed
                                        } ?: continue
                                    down.consume()
                                    c.seekScrubbing = true
                                    c.controlsVisible = true
                                    var frac = seekFractionForX(
                                        down.position.x,
                                        size.width.toFloat()
                                    )
                                    c.seekScrubFraction = frac
                                    // Tap seeks immediately,
                                    // on finger down.
                                    seekToFraction(frac)
                                    var moved = false
                                    try {
                                        while (true) {
                                            val event =
                                                awaitPointerEvent()
                                            val change = event
                                                .changes
                                                .firstOrNull {
                                                    it.id == down.id
                                                } ?: break
                                            change.consume()
                                            if (!change.pressed) {
                                                if (moved) {
                                                    frac =
                                                        seekFractionForX(
                                                            change
                                                                .position
                                                                .x,
                                                            size.width
                                                                .toFloat()
                                                        )
                                                    seekToFraction(
                                                        frac
                                                    )
                                                }
                                                break
                                            }
                                            if (kotlin.math.abs(
                                                    change.position.x -
                                                        down.position.x
                                                ) > touchSlop
                                            ) {
                                                moved = true
                                            }
                                            if (moved) {
                                                frac =
                                                    seekFractionForX(
                                                        change
                                                            .position.x,
                                                        size.width
                                                            .toFloat()
                                                    )
                                                c.seekScrubFraction =
                                                    frac
                                            }
                                        }
                                    } finally {
                                        // Release or cancel:
                                        // drop the preview,
                                        // free auto-hide and
                                        // restart its clock.
                                        c.seekScrubbing = false
                                        c.seekScrubFraction = null
                                        c.controlsTick++
                                    }
                                }
                            }
                        }
                ) {
                    // Track, centred in the hit area.
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(
                                androidx.compose.foundation.shape
                                    .RoundedCornerShape(3.dp)
                            )
                            .background(
                                Color.White.copy(alpha = 0.30f)
                            )
                    ) {
                        // Buffered-ahead (white 45%),
                        // playhead -> bufferedPosition,
                        // the TV bar's segment on phone:
                        // drawn under the played segment,
                        // so only the ahead part shows.
                        val bufferedFraction = if (
                            c.durationMs > 0
                        ) {
                            (c.bufferedMs.toFloat() /
                                c.durationMs).coerceIn(
                                    seekFraction, 1f
                                )
                        } else {
                            seekFraction
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(bufferedFraction)
                                .fillMaxHeight()
                                .background(
                                    Color.White.copy(
                                        alpha = 0.45f
                                    )
                                )
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(seekFraction)
                                .fillMaxHeight()
                                .background(Color.White)
                        )
                    }
                    // Press halo + thumb, centred on the
                    // track; white by default, no accent.
                    if (c.seekScrubbing) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .offset(
                                    x = (maxWidth * seekFraction -
                                        18.dp).coerceIn(
                                        0.dp,
                                        (maxWidth - 36.dp)
                                            .coerceAtLeast(0.dp)
                                    )
                                )
                                .size(36.dp)
                                .clip(
                                    androidx.compose.foundation
                                        .shape.CircleShape
                                )
                                .background(
                                    Color.White.copy(
                                        alpha = 0.18f
                                    )
                                )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .offset(
                                x = (maxWidth * seekFraction -
                                    seekThumbDp / 2).coerceIn(
                                    0.dp,
                                    (maxWidth - seekThumbDp)
                                        .coerceAtLeast(0.dp)
                                )
                            )
                            .size(seekThumbDp)
                            .clip(
                                androidx.compose.foundation.shape
                                    .CircleShape
                            )
                            .background(Color.White)
                    )
                    // Seek-bar markers: length-matched skip
                    // intervals as thin ticks at their
                    // start/end over the bar — reduced
                    // height and alpha, so a marker can
                    // never read as played/buffered
                    // progress (the full-height ED segment
                    // at the end read as played at 0:01).
                    if (com.xanyme.app.ui.theme.AppearanceStore.seekbarMarkers &&
                        c.skipMatched.isNotEmpty() && c.durationMs > 0
                    ) {
                        androidx.compose.foundation.Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .align(Alignment.Center)
                        ) {
                            val durSec = c.durationMs / 1000.0
                            val tickH = size.height * 0.45f
                            val tickY =
                                (size.height - tickH) / 2f
                            val tickW = 2.dp.toPx()
                            for (iv in c.skipMatched) {
                                val markerColor = when (iv.type) {
                                    "op", "mixed-op" ->
                                        com.xanyme.app.ui.theme.SemanticColors.Warning.copy(alpha = 0.60f)
                                    "ed", "mixed-ed" ->
                                        com.xanyme.app.ui.theme.SemanticColors.Info.copy(alpha = 0.60f)
                                    else -> Color.White.copy(alpha = 0.45f)
                                }
                                for (sec in listOf(
                                    iv.startSec, iv.endSec
                                )) {
                                    val x = ((sec / durSec)
                                        .toFloat() * size.width)
                                        .coerceIn(
                                            0f,
                                            (size.width - tickW)
                                                .coerceAtLeast(0f)
                                        )
                                    drawRoundRect(
                                        color = markerColor,
                                        topLeft = androidx.compose.ui.geometry.Offset(x, tickY),
                                        size = androidx.compose.ui.geometry.Size(
                                            tickW, tickH
                                        ),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(1f, 1f)
                                    )
                                }
                            }
                        }
                    }
                    // Scrub time bubble above the thumb.
                    if (c.seekScrubbing && c.durationMs > 0) {
                        val bubbleX = (
                            maxWidth * seekFraction - 32.dp
                            ).coerceIn(
                                0.dp,
                                (maxWidth - 64.dp)
                                    .coerceAtLeast(0.dp)
                            )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(x = bubbleX, y = (-6).dp)
                                .clip(
                                    androidx.compose.foundation
                                        .shape.RoundedCornerShape(
                                            14.dp
                                        )
                                )
                                .background(
                                    Color.Black.copy(
                                        alpha = 0.65f
                                    )
                                )
                                .padding(
                                    horizontal = 10.dp,
                                    vertical = 4.dp
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                c.fmt(
                                    (seekFraction * c.durationMs)
                                        .toLong()
                                ),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = androidx.compose.ui
                                    .text.font.FontWeight.Bold,
                                maxLines = 1, softWrap = false
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val shownPositionMs = if (c.seekScrubbing) {
                        (seekFraction * c.durationMs).toLong()
                    } else {
                        c.positionMs
                    }
                    Text(
                        // Time display (Patch F3): elapsed +
                        // total, or remaining. Narrow
                        // portrait (P2-2) reads compact —
                        // elapsed (or remaining) alone —
                        // and ellipsizes inside its weight
                        // before any essential door is
                        // pushed off the row.
                        if (narrowPortrait) {
                            if (c.timeDisplay ==
                                PlayerPrefs.TIME_REMAINING &&
                                c.durationMs > 0
                            ) {
                                "-" + playerTimeLabel(
                                    (c.durationMs -
                                        shownPositionMs)
                                        .coerceAtLeast(0L)
                                )
                            } else {
                                playerTimeLabel(shownPositionMs)
                            }
                        } else {
                            playerTimeDisplayLabel(
                                shownPositionMs,
                                c.durationMs,
                                c.timeDisplay ==
                                    PlayerPrefs.TIME_REMAINING
                            )
                        },
                        color = Color.White, fontSize = 13.sp,
                        maxLines = 1, softWrap = false,
                        overflow = androidx.compose.ui.text
                            .style.TextOverflow.Ellipsis,
                        modifier = if (narrowPortrait) {
                            Modifier.weight(1f)
                        } else {
                            Modifier
                        }
                    )
                    if (!narrowPortrait) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    if (c.args.episodeNumbers.isNotEmpty() &&
                        c.args.onSelectEpisode != null &&
                        // Optional button (Patch F3); on
                        // narrow portrait under 400dp it
                        // leaves the bottom row (P2-2) —
                        // the Settings panel's episode
                        // list row keeps the door.
                        phoneChromeShowEpisodesDoor(
                            chromeConfig.screenWidthDp,
                            chromeConfig.screenHeightDp
                        ) &&
                        com.xanyme.app.ui.theme.AppearanceStore
                            .showEpisodesButton
                    ) {
                        iconDoor(Icons.Filled.List, "Episodes", Modifier) {
                            c.episodesOpen = true
                        }
                    }
                    iconDoor(Icons.Filled.Audiotrack, "Audio", Modifier) {
                        c.settingsSection = "audio"; c.settingsOpen = true
                    }
                    textDoor("CC", "Subtitles") {
                        c.settingsSection = "subs"; c.settingsOpen = true
                    }
                    textDoor(qualityDoorLabel, "Quality") {
                        c.settingsSection = "quality"; c.settingsOpen = true
                    }
                    // External beside Quality/Audio/CC
                    // (owner 1.22.39: no External option in
                    // the player). Plays the SELECTED
                    // server/audio/subtitles full stream
                    // at the current place. Visible
                    // "External" label when the row has
                    // room (landscape / wide phone, P1
                    // 1.22.40); the icon alone on a narrow
                    // portrait row.
                    if (c.externalPreparing) {
                        // One tap = one launch, visibly
                        // (1.22.41): spinner + plain words
                        // while the handoff resolves; taps
                        // here are ignored by the guard.
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(
                                    androidx.compose.foundation
                                        .shape.RoundedCornerShape(
                                            12.dp
                                        )
                                )
                                .background(
                                    Color.Black.copy(
                                        alpha = 0.45f
                                    )
                                )
                                .padding(horizontal = 10.dp),
                            verticalAlignment =
                                Alignment.CenterVertically
                        ) {
                            com.xanyme.app.ui.theme.MotionProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            // Narrow portrait (P2-2):
                            // spinner alone in the door's
                            // slot — the words would push
                            // Next off the row.
                            if (!narrowPortrait) {
                            Spacer(
                                modifier = Modifier.width(6.dp)
                            )
                            Text(
                                "Opening…",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = androidx.compose.ui
                                    .text.font.FontWeight
                                    .SemiBold,
                                maxLines = 1, softWrap = false
                            )
                            }
                        }
                    } else if (androidx.compose.ui.platform
                            .LocalConfiguration.current
                            .screenWidthDp >= 600
                    ) {
                        textDoor(
                            "External", "External player"
                        ) {
                            c.openExternalPlayer()
                        }
                    } else {
                        iconDoor(
                            Icons.Filled.OpenInNew,
                            "External player", Modifier
                        ) {
                            c.openExternalPlayer()
                        }
                    }
                    if (c.args.onNext != null) {
                        iconDoor(Icons.Filled.SkipNext, "Next", Modifier) {
                            c.args.onNext()
                        }
                    }
                }
            }
            // Centre cluster (mock A): -skip · play/pause in a
            // dark circle · +skip, numbers from the viewer's
            // Skip amount setting, no text labels under them.
            // While buffering the play slot is the spinner.
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        alpha = c.chromeProgress
                        val s = if (com.xanyme.app.ui.theme.XMotion.isOn) 0.96f + 0.04f * c.chromeProgress else 1f
                        scaleX = s
                        scaleY = s
                    },
                verticalAlignment = Alignment.CenterVertically,
                // 32dp spacing keeps the skip centres
                // where they were now their hit areas
                // are 60dp wide (Patch C).
                horizontalArrangement =
                    androidx.compose.foundation.layout.Arrangement
                        .spacedBy(32.dp)
            ) {
                val backSkipInteraction = remember {
                    androidx.compose.foundation.interaction
                        .MutableInteractionSource()
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement =
                        androidx.compose.foundation.layout
                            .Arrangement.Center,
                    modifier = Modifier
                        .size(width = 60.dp, height = 56.dp)
                        .clickable(
                            interactionSource =
                                backSkipInteraction,
                            indication =
                                androidx.compose.material3
                                    .ripple(
                                        bounded = false,
                                        radius = 24.dp
                                    ),
                            role = androidx.compose.ui
                                .semantics.Role.Button,
                            onClickLabel = "Back ${c.skipAmountSec} seconds"
                        ) {
                            val target = (c.positionMs - c.skipAmountSec * 1000L)
                                .coerceIn(0L, if (c.durationMs > 0) c.durationMs else Long.MAX_VALUE)
                            c.exoPlayer.seekTo(target)
                            c.positionMs = target
                            c.consumeDoubleTapChromeRestore()
                        }
                ) {
                    Icon(
                        Icons.Filled.FastRewind,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        "${c.skipAmountSec}", color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = androidx.compose.ui.text
                            .font.FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(
                            onClickLabel = if (c.isPlaying) "Pause" else "Play"
                        ) {
                            if (c.exoPlayer.isPlaying) {
                                c.exoPlayer.pause()
                            } else {
                                c.exoPlayer.play()
                            }
                            c.consumeDoubleTapChromeRestore()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (c.buffering) {
                        com.xanyme.app.ui.theme.MotionProgressIndicator(
                            color = AccentStore.currentOnDark.color,
                            modifier = Modifier.size(36.dp)
                        )
                    } else {
                        AnimatedContent(
                            targetState = c.isPlaying,
                            transitionSpec =
                                com.xanyme.app.ui.tv.TvMotion.swap(),
                            label = "playPauseIcon"
                        ) { playing ->
                            Icon(
                                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                }
                val fwdSkipInteraction = remember {
                    androidx.compose.foundation.interaction
                        .MutableInteractionSource()
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement =
                        androidx.compose.foundation.layout
                            .Arrangement.Center,
                    modifier = Modifier
                        .size(width = 60.dp, height = 56.dp)
                        .clickable(
                            interactionSource =
                                fwdSkipInteraction,
                            indication =
                                androidx.compose.material3
                                    .ripple(
                                        bounded = false,
                                        radius = 24.dp
                                    ),
                            role = androidx.compose.ui
                                .semantics.Role.Button,
                            onClickLabel = "Forward ${c.skipAmountSec} seconds"
                        ) {
                            val target = (c.positionMs + c.skipAmountSec * 1000L)
                                .coerceIn(0L, if (c.durationMs > 0) c.durationMs else Long.MAX_VALUE)
                            c.exoPlayer.seekTo(target)
                            c.positionMs = target
                            c.consumeDoubleTapChromeRestore()
                        }
                ) {
                    Text(
                        "${c.skipAmountSec}", color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = androidx.compose.ui.text
                            .font.FontWeight.SemiBold
                    )
                    Icon(
                        Icons.Filled.FastForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
        // Failover / playing note (1.1.7; own layer
        // 1.22.9 fresh review): a quiet pill low on the
        // picture when the player recovered on its own.
        // Servers that didn't answer are named ONLY in the
        // Quality panel, never here (owner, 1.22.27). It
        // rides playerNoteAlpha, NOT the chrome: hiding the
        // controls (tap-off, 5 s auto-hide) must not take
        // the news with them. Locked/PiP suppress it (only
        // Unlock shows locked); while Prev/Next is up it
        // lifts above that row instead of overlapping it,
        // and with the controls hidden it settles lower.
        // Never over the select-player dialog (owner,
        // 1.22.27): Another player / Back stay uncovered.
        if (!c.isTv && !c.screenLocked && !c.inPip && !c.loading &&
            c.streamError == null && c.resumePrompt == null &&
            !c.externalReturnAskOpen && !c.externalBounceOpen &&
            c.externalMessage == null &&
            c.externalPickerChoices == null
        ) {
            c.playerNote?.let { note ->
                // Top, never over subtitles (1.22.42):
                // the return note sat on the caption
                // line at the bottom.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer { alpha = c.playerNoteAlpha }
                        .padding(
                            start = 20.dp, end = 20.dp,
                            top = 72.dp
                        )
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(note, color = Color.White, fontSize = 15.sp)
                }
            }
            }
            PhoneChrome()
        }
        // Second-domain Unlock door beside playback: when
        // the first source died on its video server's
        // check and failover is playing (or still
        // resolving), the door stands as one plain button
        // under the note line — reachable by touch and by
        // D-pad (tvFocus) whenever the controls are up,
        // gone with them when they hide, never stealing
        // focus from the playing picture and never
        // covering subtitles at the bottom. Panels and
        // external dialogs suppress it like the note;
        // the error views carry their own door button.
        c.unlockDoor?.let { door ->
            if (!c.screenLocked && !c.inPip &&
                c.streamError == null && c.resumePrompt == null &&
                !c.settingsOpen && !c.sourcesOpen && !c.episodesOpen &&
                !c.externalReturnAskOpen &&
                !c.externalBounceOpen && c.externalMessage == null &&
                c.externalPickerChoices == null &&
                (c.controlsVisible || c.loading || c.sourceSwitching)
            ) {
                Button(
                    onClick = { c.openUnlockDoor() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentStore.currentOnDark.color,
                        contentColor = AccentStore.onColorOnDark
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(
                            start = 20.dp, end = 20.dp,
                            top = if (c.isTv) du(124f) else 120.dp
                        )
                        .tvFocus(
                            c.isTv,
                            RoundedCornerShape(20.dp),
                            ringColor = AccentStore.onColorOnDark
                        )
                ) {
                    Text(
                        if (door.sessionDoor) {
                            com.xanyme.app.data
                                .UnlockHostMarker
                                .sessionDoorLabel(
                                    door.sourceName
                                )
                        } else {
                            com.xanyme.app.data
                                .UnlockHostMarker
                                .doorLabel(door.host)
                        },
                        fontWeight = androidx.compose.ui.text
                            .font.FontWeight.Bold,
                        fontSize = if (c.isTv) su(15f) else 15.sp,
                        maxLines = 1, softWrap = false
                    )
                }
            }
        }
        // External handoff in flight (1.22.41): a standing
        // plain note that does NOT fade like playerNote —
        // a changed-server preflight can take seconds and
        // silence read as a dead tap. Clears the moment
        // the picker/other player opens or it blocks.
        if (c.externalPreparing && !c.screenLocked && !c.inPip) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        top = if (c.isTv) du(72f) else 72.dp
                    )
                    .clip(
                        androidx.compose.foundation.shape
                            .RoundedCornerShape(12.dp)
                    )
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                com.xanyme.app.ui.theme.MotionProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Opening in the other player…",
                    color = Color.White,
                    fontSize = if (c.isTv) su(15f) else 15.sp
                )
            }
        }
        },
        {
        // The ONE hand-pick road (1.23.20): a pending/
        // failed server tapped in the Quality/Server
        // tab, in EVERY state — playing, loading, or
        // failed with nothing playing. Extract exactly
        // that server (one total budget in the bridge,
        // walk gates bypassed) and play it at the
        // carried place. Runs in the core scope, not
        // the drain job — closing the panel stops the
        // drain, never this pick. Identity is the
        // PENDING identity: serving identity only
        // arrives on success, so keying the tap on it
        // made every loading/error tap dead.
        fun pickPendingServer(
            row: ExtensionBridge.PendingServerRow
        ) {
            val slotId = pendingRowIdentity(row)
            // What the bridge is asked for: the exact
            // slot when known, else the row's exact
            // name (its name peek finds the failed
            // queue entry). The synthesised busy
            // identity ("name:...") matches neither
            // and always answered STALE — a dead
            // Retry on dropped-only rows.
            val fetchSlotId = row.slotId.ifBlank { row.name }
            val sid = c.pendingSourceId
            val epUrl = c.pendingEpisodeUrl
            if (sid == 0L || epUrl.isBlank()) {
                c.playerNote =
                    "That server can't be tried here"
                c.pickOutcome = row.name +
                    " — can't be tried here"
                return
            }
            // Repeat tap on the SAME busy pending
            // row: no-op. Cancelling and re-picking
            // restarted the whole budget clock on
            // every impatient tap; the in-flight
            // pick keeps its original clock instead.
            // A different server still supersedes.
            if (c.pendingPickBusy == slotId &&
                c.pendingPickIdentity ==
                    "$sid|$epUrl|$slotId" &&
                c.pendingPickJob?.isActive == true
            ) {
                return
            }
            val wasEmpty = c.videos.isEmpty()
            // Supersede for real: a newer tap cancels
            // the older pick job AND the resolve it
            // replaced (generation bump), instead of
            // two picks racing extraction against one
            // source. Visible feedback on every tap,
            // busy on that row only, plain words (no
            // server name outside the tab).
            c.pendingPickJob?.cancel()
            val pickGeneration = ++c.sourceGeneration
            c.currentResolveGeneration = pickGeneration
            c.resolveJob?.cancel()
            c.resolveJob = null
            c.resolveJobKind = ""
            c.externalPrepareToken++
            c.externalPreparing = false
            c.pendingPickBusy = slotId
            c.pickOutcome = "Loading ${row.name}\u2026"
            c.pendingPickIdentity = "$sid|$epUrl|$slotId"
            c.stopLoadAllAndDrain()
            c.autoPendingFallbacks = 0
            c.watchdogState = c.watchdogState.onResolveStart(android.os.SystemClock.elapsedRealtime(), true)
            if (wasEmpty) {
                c.loading = true
            }
            c.pendingPickJob = c.scope.launch {
                val thisPickJob = coroutineContext[Job]
                var played = false
                var pickRateLimited = false
                // The plain reason, shown as-is: the
                // bridge's ManualPickResult reason (or
                // plainUserReason for a throw) — never
                // a generic shrug, never a server name
                // outside Quality.
                fun pickFailed(
                    reason: String = "",
                    rateLimited: Boolean = false
                ) {
                    if (pickGeneration !=
                        c.sourceGeneration
                    ) {
                        return
                    }
                    pickRateLimited = rateLimited
                    c.finishResolve(pickGeneration)
                    c.sourceSwitching = false
                    val plain = reason.trim().ifBlank {
                        "That server didn't answer"
                    }
                    // Named plain reason in-panel
                    // (1.23.30): 429 wait / blocked /
                    // our link handling / timeout
                    // stay distinct, never silent.
                    c.pickOutcome = tapFailureOutcome(
                        row.name, plain
                    )
                    c.manualPickLabel = ""
                    c.manualPickUrl = ""
                    if (c.videos.isEmpty()) {
                        c.loading = false
                        c.loadError = StageException(
                            "Loading videos",
                            "Couldn't play this episode.",
                            plain
                        )
                        c.playerNote = plain +
                            " — try another in Quality"
                    } else {
                        c.playerNote = plain +
                            " — the servers here still play"
                    }
                }
                try {
                    val result = kotlinx.coroutines
                        .withTimeoutOrNull(
                            com.xanyme.app.data
                                .StreamWalkPolicy
                                .MANUAL_PENDING_TOTAL_MS
                        ) {
                            ExtensionBridge
                                .fetchPendingManual(
                                    sid, epUrl,
                                    fetchSlotId,
                                    c.args.mediaId
                                )
                        }
                    if (pickGeneration !=
                        c.sourceGeneration
                    ) {
                        // Superseded by a newer tap:
                        // its row is the busy one now,
                        // this result never plays.
                        return@launch
                    }
                    val fetched = result?.videos
                    when {
                        result == null -> pickFailed(
                            "That server took too long " +
                                "to answer"
                        )
                        result.state !=
                            com.xanyme.app.data.ManualPickState.PLAYABLE ->
                            pickFailed(
                                result.reason.ifBlank {
                                    when (result.state) {
                                        com.xanyme.app.data.ManualPickState
                                            .RATE_LIMITED ->
                                            "Server asked us " +
                                                "to wait"
                                        com.xanyme.app.data.ManualPickState
                                            .DEADLINE_DEFERRED ->
                                            "That server " +
                                                "wasn't tried " +
                                                "in time"
                                        com.xanyme.app.data.ManualPickState
                                            .NOT_TRIED ->
                                            "That server " +
                                                "wasn't tried yet"
                                        com.xanyme.app.data.ManualPickState
                                            .STALE ->
                                            "That server list " +
                                                "changed — " +
                                                "open Quality " +
                                                "again"
                                        else ->
                                            "That server " +
                                                "didn't answer"
                                    }
                                },
                                rateLimited =
                                    result.state ==
                                    com.xanyme.app.data
                                        .ManualPickState
                                        .RATE_LIMITED
                            )
                        fetched.isNullOrEmpty() ->
                            pickFailed(
                                result.reason.ifBlank {
                                    "That server gave no " +
                                        "playable video"
                                }
                            )
                        else -> {
                            val baseUrl = (LoadedExtensions
                                .byId(sid) as?
                                eu.kanade.tachiyomi.animesource
                                    .online.AnimeHttpSource)
                                ?.baseUrl
                            val incoming = fetched.toLinks(
                                baseUrl,
                                PlaybackSettings
                                    .preferredSubType(c.context)
                            ).links
                            if (incoming.isEmpty()) {
                                // Videos arrived but none
                                // converted to a playable
                                // link: mark that exact
                                // slot unusable in the
                                // bridge and say so plainly.
                                val unusableReason =
                                    result.reason.ifBlank {
                                        // Videos arrived,
                                        // none converted:
                                        // our link
                                        // handling, said
                                        // plainly.
                                        "unusable link shape"
                                    }
                                ExtensionBridge
                                    .noteManualPickUnusable(
                                        sid, epUrl,
                                        result.slotId
                                            .ifBlank {
                                                fetchSlotId
                                            },
                                        unusableReason
                                    )
                                pickFailed(unusableReason)
                            } else {
                                val playingBeforePick =
                                    c.currentIndex
                                val beforePickSignature =
                                    c.subtitleSignature(
                                        c.videos.getOrNull(
                                            c.currentIndex
                                        )
                                    )
                                val (mergedPick, freshPick) =
                                    mergeIncomingLinks(
                                        c.videos, incoming
                                    )
                                c.videos = borrowSiblingSubtitles(
                                    mergedPick,
                                    c.provenNoTextUrls()
                                )
                                // Identity + intent target
                                // (gate P1-10): never
                                // URL-only (wrong language
                                // at a shared URL), never
                                // merely ranked-first.
                                val target =
                                    manualPendingTargetIndex(
                                        c.videos, incoming,
                                        freshPick,
                                        c.playbackIntent
                                            ?.resolution
                                            ?: PlaybackSettings
                                                .preferredQuality(
                                                    c.context
                                                )
                                    )
                                if (target >= 0) {
                                    val link = c.videos[target]
                                    val dubLang = c.videos
                                        .getOrNull(c.currentIndex)
                                        ?.audioUrls
                                        ?.map { it.first }
                                        ?.elementAtOrNull(
                                            c.audioPick
                                        )
                                    c.currentIndex = target
                                    c.hlsRetriedIndex = -1
                                    c.untypedRetriedIndex = -1
                                    c.streamSniffRetriedIndex = -1
                                    c.headerRetriedIndex = -1
                                    c.applyServerAudioIntent(
                                        link, dubLang,
                                        explicitPick = true
                                    )
                                    c.queueManualQualityIntent(
                                        link,
                                        c.effectiveTypeForLink(link)
                                    )
                                    val pickResumeMs = maxOf(
                                        c.exoPlayer
                                            .currentPosition
                                            .coerceAtLeast(0L),
                                        if (c.pendingSeekMs >
                                            c.exoPlayer
                                                .currentPosition +
                                            2_000L
                                        ) {
                                            c.pendingSeekMs
                                        } else {
                                            0L
                                        }
                                    )
                                    // Manual pending pick
                                    // straight external on
                                    // the external road
                                    // (Patch 2): prepare
                                    // paused, then hand THIS
                                    // picked server over —
                                    // never play it here
                                    // first or fail over
                                    // silently. Our-player
                                    // mode plays it here.
                                    val goesExternal =
                                        ExternalPlayer
                                            .pendingPickGoesExternal(
                                                c.playerChoice,
                                                c.externalUsedThisEpisode
                                            )
                                    if (!goesExternal &&
                                        target ==
                                        playingBeforePick &&
                                        c.subtitleSignature(link) !=
                                        beforePickSignature &&
                                        link.subtitleUrls
                                            .isNotEmpty() &&
                                        c.subPref != "off" &&
                                        !c.subtitleIntentOff()
                                    ) {
                                        // Hand pick landed on
                                        // the playing server
                                        // with new subtitles:
                                        // re-attach in place,
                                        // manual overrides kept.
                                        c.subtitleReattachKey =
                                            link.url + "|" +
                                                c.subtitleSignature(
                                                    link
                                                )
                                    } else {
                                        c.prepare(
                                            link,
                                            pickResumeMs,
                                            when {
                                                goesExternal ->
                                                    false
                                                // Nothing was
                                                // playing: a
                                                // hand pick is
                                                // a play intent,
                                                // never a
                                                // paused prepare
                                                // behind a
                                                // spinner.
                                                wasEmpty || c.streamError != null || !c.firstFrameRendered -> true
                                                else -> c.exoPlayer
                                                    .playWhenReady
                                            }
                                        )
                                    }
                                    played = true
                                    // Success in every
                                    // state: this pick IS
                                    // the serving road now,
                                    // spinner/error/switch
                                    // flags all settle.
                                    c.servingSourceId = sid
                                    c.servingEpisodeUrl = epUrl
                                    c.loading = false
                                    c.loadError = null
                                    c.streamError = null
                                    c.sourceSwitching = false
                                    c.finishResolve(
                                        pickGeneration
                                    )
                                    if (goesExternal) {
                                        c.settingsOpen = false
                                        c.manualPickLabel = ""
                                        c.manualPickUrl = ""
                                        c.playerNote =
                                            "Opening in the other player"
                                        c.launchExternalPlayer(
                                            fromStart = false,
                                            resumeOverrideMs =
                                                pickResumeMs
                                        )
                                    } else {
                                        c.playerNote = null // no premature Playing toast; first frame confirms
                                        if (c.firstFrameRendered) {
                                            // Re-attached in
                                            // place on the
                                            // playing link:
                                            // already playing,
                                            // say so now.
                                            c.manualPickLabel = ""
                                            c.manualPickUrl = ""
                                            c.pickOutcome =
                                                "Playing " +
                                                    row.name
                                        } else {
                                            c.manualPickLabel =
                                                row.name
                                            c.manualPickUrl =
                                                link.url
                                            c.pickOutcome =
                                                "Loading " +
                                                    row.name +
                                                    "\u2026"
                                        }
                                    }
                                } else {
                                    pickFailed(
                                        result.reason
                                    )
                                }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (pickGeneration ==
                        c.sourceGeneration
                    ) {
                        // Plain words from the throw
                        // itself; the detail is in
                        // Diagnostics. Nothing-playing
                        // lands on the plain error
                        // surface, playing keeps playing.
                        pickFailed(
                            t.plainUserReason(),
                            rateLimited =
                                com.xanyme.app.data
                                    .SourceRateGate
                                    .isRateLimited(t)
                        )
                    }
                } finally {
                    // Busy clears unless a NEWER pick
                    // owns the row now — a switch/retry
                    // superseding this pick must not
                    // strand the busy row forever.
                    if (c.pendingPickJob === thisPickJob) {
                        c.pendingPickJob = null
                        c.pendingPickIdentity = null
                        if (c.pendingPickBusy == slotId) {
                            c.pendingPickBusy = null
                        }
                    }
                    if (pickGeneration ==
                        c.sourceGeneration
                    ) {
                        c.pendingServerRows =
                            c.unionPendingRows(
                                sid, epUrl,
                                ExtensionBridge
                                    .pendingServerRows(
                                        sid, epUrl
                                    )
                            )
                    }
                    // A failed tap re-arms the auto
                    // fill it cancelled (gate P1-4):
                    // details keep filling behind the
                    // still-playing stream, already-
                    // failed servers excluded. A 429
                    // holds auto instead; success
                    // restarts via the next first
                    // frame. Superseded picks do
                    // neither — the newer road owns it.
                    if (!played &&
                        pickGeneration ==
                        c.sourceGeneration
                    ) {
                        if (pickRateLimited) {
                            c.detailsStoppedKey =
                                "$sid|$epUrl"
                        } else {
                            c.rearmDetailsAutoFill()
                        }
                    }
                }
            }
        }
        // 1.22.6: settings / sources / episodes panels are their
        // OWN layer on BOTH faces, outside the chrome. Before,
        // the phone panel composed only inside chromeMounted, so
        // a chrome auto-hide could unmount an open panel (and the
        // source switcher) mid-choice. One panel call, one wiring
        // — phone and TV can never drift apart.
        if (c.panelMounted) {
            Box(
                modifier = Modifier.graphicsLayer {
                    // Anchored sheet, calm motion: On
                    // travels from its edge (phone 24dp,
                    // TV 12dp), Reduced fades with a
                    // small travel, Off snaps. Alpha
                    // never drops on On — no ghost text
                    // through the sheet, no overlap.
                    translationX = when (
                        com.xanyme.app.ui.theme.XMotion.mode
                    ) {
                        com.xanyme.app.ui.theme.MotionMode.On ->
                            (if (c.isTv) 12.dp else 24.dp)
                                .toPx() * (1f - c.panelProgress)
                        com.xanyme.app.ui.theme.MotionMode
                            .Reduced ->
                            6.dp.toPx() * (1f - c.panelProgress)
                        com.xanyme.app.ui.theme.MotionMode.Off ->
                            0f
                    }
                    alpha = 1f
                }
            ) {
                val qualityRowIdx = remember(c.videos, c.qualityTypes, c.currentIndex) {
                    qualityRowIndices(
                        c.videos, c.qualityTypes, c.currentIndex
                    )
                }
                val memoQualityRows = remember(
                    qualityRowIdx,
                    c.videos,
                    c.qualityTypes,
                    c.currentIndex,
                    c.subtitleProofMemory,
                    c.activeSourceName,
                    c.playbackIntent,
                    c.prefSubLang,
                    c.tracksReady,
                    c.tracks
                ) {
                    qualityRowIdx.map { idx ->
                        val rowTypeForRow =
                            c.qualityTypes.getOrNull(idx)
                                ?: effectiveSubType(c.videos[idx])
                        // Bandwidth-only master row: height
                        // was never stated (pin identity is
                        // negative kbps) — label by bitrate,
                        // resolution unstated, never "-2500p"
                        // or an invented height.
                        val bandwidthOnly =
                            c.videos[idx].hasMasterPin &&
                                (c.videos[idx]
                                    .masterPinHeight ?: 0) < 0
                        val bandwidthLabel =
                            plainBitrateLabel(
                                c.videos[idx].bitrate
                            )
                        // One clean server name for label,
                        // server and grouping base alike:
                        // a bandwidth row's stated title
                        // carries its pin identity, which
                        // must never split its server block
                        // from the height rows beside it.
                        // Blank server keeps its stated
                        // title/type/language so twins
                        // stay tellable apart, never a
                        // row of identical "Server"s.
                        val cleanServerName =
                            videoLinkServerDisplayName(
                                c.videos[idx], rowTypeForRow
                            ).trim()
                                .trimEnd('-', '·', ' ')
                                .ifBlank { "Server" }
                        com.xanyme.app.data.StreamEngine
                            .QualityPanelRow(
                                label = if (bandwidthOnly) {
                                    listOfNotNull(
                                        cleanServerName,
                                        bandwidthLabel
                                    ).joinToString(" · ")
                                } else {
                                    videoLinkRowLabel(
                                        c.videos[idx], rowTypeForRow
                                    )
                                },
                                group = qualityGroupLabel(
                                    c.videos[idx], rowTypeForRow
                                ),
                                server = cleanServerName,
                                language = qualityRowLanguage(
                                    c.videos[idx], rowTypeForRow
                                ),
                                resolution = if (bandwidthOnly) {
                                    null
                                } else {
                                    videoLinkResolution(
                                        c.videos[idx]
                                    )
                                },
                                linkIndex = idx,
                                slotId = c.videos[idx].hoster.slotId,
                                stableKey = qualityRowStableKey(
                                    c.videos[idx], rowTypeForRow
                                ) + if (bandwidthOnly) {
                                    "|bw:" +
                                        (c.videos[idx].bitrate ?: 0)
                                } else {
                                    ""
                                },
                                serverBase = run {
                                    val serverName =
                                        cleanServerName
                                    val rowLanguage =
                                        qualityRowLanguage(
                                            c.videos[idx],
                                            rowTypeForRow
                                        )
                                    if (rowLanguage.isBlank()) {
                                        serverName
                                    } else {
                                        qualityServerWithoutLanguage(
                                            serverName, rowLanguage
                                        ).ifBlank { serverName }
                                    }
                                },
                                isMasterAuto =
                                    c.videos[idx].hasMasterPin &&
                                        c.videos[idx]
                                            .masterPinHeight ==
                                        null,
                                detail = run {
                                    // Current row only: the languages its
                                    // own embedded tracks reported (row
                                    // 128 evidence); other rows state only
                                    // what the source stated for them, plus
                                    // proved/dead proof memory — stated is
                                    // never dressed up as working.
                                    val isCurrent = idx == c.currentIndex
                                    val rowType = c.qualityTypes.getOrNull(idx)
                                        ?: effectiveSubType(c.videos[idx])
                                    val proofState = subtitleProofStateForLink(
                                        c.subtitleProofMemory,
                                        c.activeSourceName,
                                        c.videos[idx], rowType,
                                        c.playbackIntent?.subtitleLang
                                            ?.takeIf { it.isNotBlank() }
                                            ?: c.prefSubLang.ifBlank {
                                                c.videos[idx]
                                                    .subtitleUrls
                                                    .firstOrNull()
                                                    ?.first ?: ""
                                            }
                                    )
                                    val detail = videoLinkDetail(
                                        c.videos[idx],
                                        rowType,
                                        embeddedSubtitleLangs = if (isCurrent) {
                                            playerTextTracks(c.tracks).mapNotNull {
                                                it.languageName
                                            }
                                        } else {
                                            emptyList()
                                        },
                                        embeddedAudioLangs = if (isCurrent) {
                                            c.tracks?.groups
                                                ?.filter {
                                                    it.type == C.TRACK_TYPE_AUDIO
                                                }
                                                ?.flatMap { g ->
                                                    (0 until g.length).map { i ->
                                                        val fmt =
                                                            g.getTrackFormat(i)
                                                        fmt.language ?: fmt.label
                                                            ?: ""
                                                    }
                                                } ?: emptyList()
                                        } else {
                                            emptyList()
                                        },
                                        subtitleProofState = proofState,
                                        knownNoSubtitles =
                                            rowType == "dub" &&
                                            c.videos.any {
                                                effectiveSubType(it) ==
                                                    "hard"
                                            } &&
                                            c.videos.none {
                                                it.subtitleUrls
                                                    .isNotEmpty() &&
                                                    it.borrowedSubtitlesFrom
                                                        .isBlank() &&
                                                    effectiveSubType(it) !=
                                                    "dub" &&
                                                    effectiveSubType(it) !=
                                                    "hard"
                                            }
                                    )
                                    // Mark the show's saved manual choice
                                    // on its exact row.
                                    val intent = c.playbackIntent
                                    val isIntentRow = intent != null &&
                                        intent.type == rowType &&
                                        (intent.audioLang.isBlank() ||
                                            intent.audioLang == "orig" ||
                                            rowType != "dub" ||
                                            linkStatesLanguage(
                                                c.videos[idx], rowType,
                                                intent.audioLang,
                                                forAudio = true
                                            )) &&
                                        intent.server.equals(
                                            intentServerName(
                                                c.videos[idx], rowType
                                            ),
                                            ignoreCase = true
                                        ) &&
                                        intent.resolution ==
                                            videoLinkResolution(c.videos[idx])
                                    val plainDetail =
                                        if (isIntentRow) {
                                            "$detail · Your choice for this show"
                                        } else {
                                            detail
                                        }
                                    if (bandwidthOnly) {
                                        listOfNotNull(
                                            bandwidthLabel,
                                            "Height not stated",
                                            plainDetail
                                                .ifBlank { null }
                                        ).joinToString(" · ")
                                    } else {
                                        plainDetail
                                    }
                                }
                            )
                    }
                }
                // Dropped servers, one row each: two
                // servers can share one plain label, and
                // distinct()/associate-by-label collapsed
                // them into one row with one reason. A
                // repeated label gains a stable suffix
                // here, so every dropped server keeps
                // its own row and its own reason.
                val qualityDroppedPairs = run {
                    val seen = mutableMapOf<String, Int>()
                    val used = mutableSetOf<String>()
                    c.currentDroppedHosters.map { dropped ->
                        var n = (seen[dropped.label] ?: 0) + 1
                        var label = if (n == 1) {
                            dropped.label
                        } else {
                            dropped.label + " (" + n + ")"
                        }
                        while (!used.add(label)) {
                            n++
                            label = dropped.label +
                                " (" + n + ")"
                        }
                        seen[dropped.label] = n
                        // Label + reason + exact slot:
                        // the slot rides to the panel so
                        // Retry extracts this server,
                        // same-named twins distinct.
                        Triple(
                            label,
                            dropped.shortReason
                                .ifBlank { dropped.reason },
                            dropped.slotId
                        )
                    }
                }
                PlayerSettingsPanel(
                    onActivity = { c.reportPanelActivity() },
                    initialExpanded = c.settingsSection,
                    onDoorChanged = { c.sheetDoor = it },
                    isTv = c.isTv,
                    episodeLabel = c.args.episodeLabel,
                    currentAudioLabel = c.currentAudioLabel,
                    currentSubLabel = c.currentSubLabel,
                    // Auto = source default (owner
                    // correction): name the playing
                    // track, else say source default —
                    // never promise English.
                    autoSubLabel = c.subtitleOptions
                        .firstOrNull { it.selected }?.label
                        ?.takeIf { c.subPref == "auto" }
                        ?.let { "Playing $it" }
                        ?: if (c.prefSubLang.isNotBlank()) {
                            "${c.prefSubLang} first"
                        } else {
                            "Source default"
                        },
                    tracksReady = c.tracksReady,
                    hasPrev = c.args.onPrev != null,
                    onPrevEpisode = { c.settingsOpen = false; c.args.onPrev?.invoke() },
                    // Quality sections (1.22.15, row 126):
                    // exact duplicates collapsed to one row
                    // (current link represents its set), row =
                    // server + resolution, type stated once
                    // in the section header. qualityIndices
                    // maps each row back to its link, so
                    // picking/switching back keeps position
                    // through the same onQuality path.
                    qualityRows = memoQualityRows,
                    // Intent type/server lead the Quality
                    // sections for this show; a show with no
                    // intent rides the global preference.
                    qualityPreferredType = c.playbackIntent?.type
                        ?.takeIf { it.isNotEmpty() }
                        ?: PlaybackSettings.preferredSubType(c.context),
                    qualityPreferredServer =
                        c.playbackIntent?.server ?: "",
                    // Remembered audio language leads its
                    // section ("orig" states no language);
                    // otherwise the viewer's preferred
                    // hoster language for the intent type,
                    // else the global preferred type.
                    qualityPreferredResolution =
                        c.playbackIntent?.resolution
                            ?: PlaybackSettings
                                .preferredQuality(c.context),
                    qualityPreferredLanguage =
                        c.playbackIntent?.audioLang
                            ?.takeIf {
                                it.isNotBlank() &&
                                    !it.equals(
                                        "orig",
                                        ignoreCase = true
                                    )
                            }
                            ?: preferredHosterLanguage(
                                c.context,
                                c.playbackIntent?.type
                                    ?.takeIf { it.isNotBlank() }
                                    ?: PlaybackSettings
                                        .preferredSubType(c.context)
                            ),
                    // Plain label + reason per dropped
                    // server (label/reason fall back to
                    // "Server" / "Didn't answer" inside
                    // DroppedHoster, so no blank filter
                    // may silently drop a server here).
                    // No dropped paragraph (REA §5):
                    // failed servers are rows inside
                    // their type section, counted once
                    // in the status pill.
                    qualityDroppedServers =
                        qualityDroppedPairs.map { it.first },
                    qualityDroppedSlotIds =
                        qualityDroppedPairs.map { it.third },
                    qualityDroppedReasons =
                        qualityDroppedPairs.associate {
                            it.first to it.second
                        },
                    // Fresh Quality union per serving
                    // source + episode: a source switch
                    // never carries the old source's rows.
                    qualityUnionKey = c.pendingIdentityKey
                        ?: "${c.servingSourceId}|${c.servingEpisodeUrl}",
                    qualityPendingRows = c.pendingServerRows,
                    qualityPendingBusy = c.pendingPickBusy,
                    onPendingServer = { pickPendingServer(it) },
                    loadAllRunning = c.loadAllRunning,
                    loadAllProgressLabel =
                        c.loadAllProgressLabel,
                    loadAllTick = c.loadAllTick,
                    onLoadAllServers = {
                        c.startLoadAllServers()
                    },
                    onStopLoadAllServers = {
                        c.stopLoadAllServers()
                    },
                    onQualityPick = {
                        // Details keep filling across a
                        // quality pick (1.23.30); server
                        // switch roads cancel + restart.
                    },
                    pickOutcomeLabel = c.pickOutcome,
                    onPickOutcome = { c.pickOutcome = it },
                    // No coerce fallback: -1 ticks
                    // nothing rather than a wrong row.
                    currentQuality = qualityRowIdx
                        .indexOf(c.currentIndex),
                    onQuality = { idx ->
                        if (idx !in c.videos.indices) {
                            // Stale row: say so, never
                            // a silent tap (1.23.30).
                            c.pickOutcome =
                                tapFailureOutcome(
                                    "That quality",
                                    "list changed"
                                )
                        } else {
                            val link = c.videos[idx]
                            // Label = playback (fresh-review
                            // fix): Dub auto-picks its dub
                            // audio track, Soft/Hard returns
                            // to original (manual pick this
                            // session / memory / preferred
                            // language win in onTracksChanged);
                            // unknown type preserves the dub
                            // by language name, never by slot.
                            val dubLang = c.videos
                                .getOrNull(c.currentIndex)
                                ?.audioUrls?.map { it.first }
                                ?.elementAtOrNull(c.audioPick)
                            val pickedType =
                                c.qualityTypes.getOrNull(idx)
                                    ?: c.effectiveTypeForLink(link)
                            if (idx == c.currentIndex) {
                                // Tapping the playing row is
                                // still a manual choice: save
                                // it as this show's intent
                                // without re-preparing.
                                c.recordManualQualityIntent(
                                    link, pickedType
                                )
                                // Master+pin row tapped
                                // while playing: pin (or
                                // Auto-clear) in place,
                                // no re-prepare.
                                if (link.hasMasterPin) {
                                    if ((link.masterPinHeight
                                            ?: 0) < 0
                                    ) {
                                        c.selectVariantByBitrate(
                                            link.bitrate
                                        )
                                    } else {
                                        c.selectVariant(
                                            link.masterPinHeight
                                                ?: 0,
                                            link.bitrate ?: 0,
                                            persist = false
                                        )
                                    }
                                }
                                c.playerNote = "Saved for this show"
                                c.pickOutcome = "Playing " +
                                    videoLinkServerName(link)
                                        .ifBlank {
                                            link.quality
                                        }
                            } else if (
                                c.pickQualityVariantIfKept(idx)
                            ) {
                                // Kept variant resolving
                                // on this tap only;
                                // outcome row reports.
                            } else {
                            // Direct pick supersedes any
                            // variant resolve still in
                            // flight (generation guard).
                            c.statedVariantGeneration++
                            val pickLabel = listOf(
                                videoLinkServerName(link),
                                videoLinkResolution(link)
                                    ?.let { "${it}p" }
                                    ?: link.quality
                            ).filter { it.isNotBlank() }
                                .distinct()
                                .joinToString(" ")
                            c.manualPickLabel = pickLabel
                            c.manualPickUrl = link.url
                            c.pickOutcome =
                                "Loading $pickLabel\u2026"
                            c.currentIndex = idx
                            c.applyServerAudioIntent(
                                link, dubLang,
                                explicitPick = true
                            )
                            // The manual pick becomes this
                            // show's playback intent AFTER
                            // it actually plays (1.23.18,
                            // first frame) — failover never
                            // writes it, a failed pick is
                            // never remembered.
                            c.queueManualQualityIntent(
                                link, pickedType
                            )
                            // Sub/dub often rides as separate
                            // quality links: same truth rule as
                            // audio — player's position +
                            // playWhenReady, never the ticker's
                            // isPlaying (false while buffering).
                            c.prepare(
                                link,
                                // Carried place wins while
                                // the previous change is
                                // still buffering toward it
                                // (1.22.41, same truth as
                                // the external handoff).
                                maxOf(
                                    c.exoPlayer.currentPosition
                                        .coerceAtLeast(0L),
                                    if (c.pendingSeekMs >
                                        c.exoPlayer.currentPosition +
                                        2_000L
                                    ) {
                                        c.pendingSeekMs
                                    } else {
                                        0L
                                    }
                                ),
                                c.exoPlayer.playWhenReady
                            )
                            // Master+pin pick (1.23.22):
                            // remember + apply the pin
                            // height through the same
                            // variant road (Auto clears
                            // it); prepare cleared the
                            // old override and the
                            // effective-height effect
                            // lands it on the new tracks.
                            if (link.hasMasterPin) {
                                if ((link.masterPinHeight
                                        ?: 0) < 0
                                ) {
                                    c.selectVariantByBitrate(
                                        link.bitrate
                                    )
                                } else {
                                    c.selectVariant(
                                        link.masterPinHeight ?: 0,
                                        link.bitrate ?: 0,
                                        persist = false
                                    )
                                }
                            }
                            }
                        }
                    },
                    variantOptions = c.variantOptions,
                    variantManualHeight = c.effectiveVariantHeight,
                    onVariant = { h, br ->
                        if (h <= 0 && br > 0) {
                            c.selectVariantByBitrate(br)
                        } else {
                            c.selectVariant(h, br)
                        }
                    },
                    // Stated qualities of every
                    // details-filled server (1.23.30),
                    // refreshed on fill progress ticks;
                    // tap resolves that variant.
                    statedVariantsBySlot = remember(
                        c.loadAllTick, c.pendingServerRows,
                        c.servingSourceId,
                        c.servingEpisodeUrl
                    ) {
                        if (c.servingSourceId == 0L ||
                            c.servingEpisodeUrl.isBlank()
                        ) {
                            emptyMap()
                        } else {
                            ExtensionBridge
                                .statedVariantsBySlot(
                                    c.servingSourceId,
                                    c.servingEpisodeUrl
                                ).mapValues { (_, list) ->
                                    list.map { variant ->
                                        ServerVariantQuality(
                                            height = variant
                                                .height ?: 0,
                                            selected = false,
                                            playingNow = false,
                                            detail = listOfNotNull(
                                                plainBitrateLabel(
                                                    variant
                                                        .bitrate
                                                ),
                                                variant
                                                    .audioLanguages
                                                    .joinToString(
                                                        ", "
                                                    ).takeIf {
                                                        it.isNotBlank()
                                                    }?.let {
                                                        "$it audio"
                                                    },
                                                variant
                                                    .subtitleLanguages
                                                    .joinToString(
                                                        ", "
                                                    ).takeIf {
                                                        it.isNotBlank()
                                                    }?.let {
                                                        "$it subs"
                                                    }
                                            ).joinToString(
                                                " \u00b7 "
                                            ).ifBlank { null },
                                            slotId = variant
                                                .slotId,
                                            title = variant
                                                .title,
                                            // Bandwidth-only
                                            // stated variant
                                            // (gate P2): kept
                                            // by bitrate.
                                            bitrate = variant
                                                .bitrate ?: 0,
                                            audioLanguage =
                                                variant
                                                    .audioLanguages
                                                    .joinToString(
                                                        ", "
                                                    ),
                                            subtitleLanguage =
                                                variant
                                                    .subtitleLanguages
                                                    .joinToString(
                                                        ", "
                                                    ),
                                            identity =
                                                variant.slotId +
                                                    "|" +
                                                    variant.title +
                                                    "|" +
                                                    (variant.height
                                                        ?: 0) +
                                                    "|" +
                                                    (variant.bitrate
                                                        ?: 0)
                                        )
                                    }
                                    // Show all it gives
                                    // (1.23.32): title-only
                                    // stated variants show
                                    // too, never filtered.
                                }
                        }
                    },
                    onStatedVariant = {
                        slotId, height, title, bitrate ->
                        c.pickStatedVariant(
                            slotId, height, title,
                            bitrate
                        )
                    },
                    audioOptions = c.audioOptions,
                    onAudio = { c.selectAudio(it) },
                    // Every real track shows, hard
                    // servers included (show-fully);
                    // the note still says subs are
                    // built in when none exist.
                    subtitleOptions = c.subtitleOptions,
                    // Server identity for the empty-subtitle
                    // note (1.22.16; reviewer P1): the
                    // effective type — the one truth the
                    // player note and Diagnostics read — so
                    // a Dub server with no tracks is never
                    // labelled hard subs, plus whether
                    // subtitle files were stated, so files
                    // given but not loaded are never
                    // reported as carries-none. Local files
                    // keep their token and the same files
                    // input.
                    hardSubbed =
                        c.currentEffectiveType == "hard",
                    currentSubType = if (c.args.localMode) {
                        "local"
                    } else {
                        c.currentEffectiveType
                    },
                    hasSubtitleFiles =
                        c.currentLink?.subtitleUrls
                            ?.isNotEmpty() == true,
                    borrowedSubtitlesFrom =
                        c.currentLink?.borrowedSubtitlesFrom
                            ?: "",
                    // Best loaded donor by name for
                    // the no-subtitle note (1.23.27),
                    // loaded set only — computed only
                    // when the note can show.
                    subtitleDonorLabel =
                        if (c.subtitleOptions.isEmpty() &&
                            c.tracksReady
                        ) {
                            c.currentLink?.let { link ->
                                subtitleDonorChoices(
                                    c.videos, link,
                                    c.prefSubLang
                                ).firstOrNull()?.second
                            } ?: ""
                        } else {
                            ""
                        },
                    pendingSubtitleDonor = c.currentLink?.let { link ->
                        rankedPendingSubtitleDonors(c.pendingServerRows, link)
                            .firstOrNull()?.name
                    } ?: "",
                    donorNoFilesNote = c.donorNoFilesMessage ?: "",
                    onLoadSubtitlesFromDonor = {
                        c.currentLink?.let { link ->
                            rankedPendingSubtitleDonors(c.pendingServerRows, link)
                                .firstOrNull()?.let { donor ->
                                    c.loadSubtitleDonor(donor.slotId, donor.name)
                                }
                        }
                    },
                    onLoadSubtitlesFromAnotherServer = {
                        c.currentLink?.let { link ->
                            rankedPendingSubtitleDonors(c.pendingServerRows, link)
                                .firstOrNull()?.let { donor ->
                                    c.loadSubtitleDonor(donor.slotId, donor.name)
                                }
                        }
                    },
                    onLoadSubtitlesFromServer = { donor ->
                        c.loadSubtitleDonor(donor.slotId, donor.name)
                    },
                    onSwitchServerForSubtitles = {
                        c.settingsSection = "quality"
                    },
                    streamInfoSummary = c.streamInfoSummary,
                    unsupportedAudioNote = c.unsupportedAudioNote,
                    unsupportedSubtitleNote = c.unsupportedSubtitleNote,
                    statsHud = c.statsHud,
                    onStatsHud = { enabled ->
                        c.statsHud = enabled
                        if (enabled) {
                            c.droppedFramesCount = 0
                        }
                        c.prefs.edit().putBoolean(PlayerPrefs.KEY_STATS_HUD, enabled).apply()
                    },
                    subtitleMode = c.subPref,
                    onSubtitleMode = { c.selectSubtitleMode(it) },
                    secondarySubtitleLabel = c.secondarySubLabel,
                    onCycleSecondarySubtitle = {
                        val langs = c.videos
                            .getOrNull(c.currentIndex)
                            ?.subtitleUrls.orEmpty()
                            .map { it.first }
                            .distinctBy { it.lowercase() }
                        val choices = listOf("Off") + langs
                        val next = choices[
                            (choices.indexOfFirst {
                                it.equals(
                                    c.secondarySubLabel,
                                    ignoreCase = true
                                )
                            } + 1).mod(choices.size)
                        ]
                        c.secondarySubLabel = next
                        c.prefs.edit().putString(
                            "secondary_sub_" +
                                (c.args.mediaId ?: 0), next
                        ).apply()
                    },
                    onSubtitle = { c.selectSubtitle(it) },
                    subSize = c.subSize,
                    onSubSize = {
                        c.subSize = it
                        c.prefs.edit().putInt(PlayerPrefs.KEY_SUB_SIZE, it).apply()
                    },
                    subPos = c.subPos,
                    onSubPos = {
                        c.subPos = it
                        c.prefs.edit().putInt(PlayerPrefs.KEY_SUB_POSITION, it).apply()
                    },
                    speed = c.speed,
                    onSpeed = { s -> c.setSpeedChoice(s) },
                    resizePref = c.resizePref,
                    onResize = {
                        c.resizePref = it
                        c.prefs.edit().putInt(PlayerPrefs.KEY_RESIZE, it).apply()
                    },
                    onDismiss = { c.closePanelToControls() },
                    exiting = !c.settingsOpen,
                    sourceName = if (
                        c.activeSourceKeyState == "auto" &&
                        !c.activeSourceName.isNullOrBlank()
                    ) {
                        "Auto · ${c.activeSourceName}"
                    } else {
                        c.activeSourceName
                    },
                    canSwitchSource = c.args.switchLoader != null && c.args.sourceOptions.isNotEmpty(),
                    onSwitchSource = {
                        c.settingsOpen = false
                        c.sourcesOpen = true
                    },
                    // One 0-200% volume, two legs: the
                    // panel percent control calls
                    // onVolume(player leg) then
                    // onBoost(gain leg) for one pick.
                    volumeLevel = c.volumeLevel,
                    onVolume = {
                        c.applyVolumeLegs(it, c.boostMb, true)
                    },
                    onVolumePercent = { picked ->
                        c.applyUnifiedVolume(picked / 100f, true)
                    },
                    skipAmountSec = c.skipAmountSec,
                    onSkipAmount = {
                        c.skipAmountSec = it
                        c.prefs.edit().putInt(PlayerPrefs.KEY_SKIP_AMOUNT_SEC, it).apply()
                    },
                    sleepSelection = c.sleepSelection,
                    onSleep = { c.applySleep(it) },
                    autoSkipOp = c.prefAutoSkipOp,
                    onAutoSkipOp = {
                        c.prefAutoSkipOp = it
                        c.prefs.edit().putBoolean(PlayerPrefs.KEY_AUTO_SKIP_OP, it).apply()
                        // Turning a segment on while the
                        // mode is Button would look dead:
                        // it selects Auto once (the shipped
                        // auto behaviour) in the same tap.
                        if (it && c.prefSkipMode ==
                            PlayerPrefs.SKIP_MODE_BUTTON
                        ) {
                            c.prefSkipMode =
                                PlayerPrefs.SKIP_MODE_AUTO_ONCE
                            c.prefs.edit().putString(
                                PlayerPrefs.KEY_SKIP_MODE,
                                PlayerPrefs.SKIP_MODE_AUTO_ONCE
                            ).apply()
                        }
                    },
                    autoSkipEd = c.prefAutoSkipEd,
                    onAutoSkipEd = {
                        c.prefAutoSkipEd = it
                        c.prefs.edit().putBoolean(PlayerPrefs.KEY_AUTO_SKIP_ED, it).apply()
                        if (it && c.prefSkipMode ==
                            PlayerPrefs.SKIP_MODE_BUTTON
                        ) {
                            c.prefSkipMode =
                                PlayerPrefs.SKIP_MODE_AUTO_ONCE
                            c.prefs.edit().putString(
                                PlayerPrefs.KEY_SKIP_MODE,
                                PlayerPrefs.SKIP_MODE_AUTO_ONCE
                            ).apply()
                        }
                    },
                    skipMode = c.prefSkipMode,
                    onSkipMode = {
                        c.prefSkipMode = it
                        c.prefs.edit().putString(
                            PlayerPrefs.KEY_SKIP_MODE, it
                        ).apply()
                    },
                    timeDisplay = c.timeDisplay,
                    onTimeDisplay = {
                        c.timeDisplay = it
                        c.prefs.edit().putString(
                            PlayerPrefs.KEY_TIME_DISPLAY, it
                        ).apply()
                    },
                    onPictureInPicture = c.pipAction,
                    autoplayNext = c.prefAutoplayNext,
                    onAutoplayNext = {
                        c.prefAutoplayNext = it
                        c.prefs.edit().putBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, it).apply()
                    },
                    subPreset = c.subPresetValue,
                    onSubColor = { name ->
                        com.xanyme.app.ui.theme.AppearanceStore
                            .setSubtitleColorName(c.context, name)
                    },
                    onSubPreset = { v ->
                        com.xanyme.app.ui.theme.AppearanceStore
                            .setSubtitlePreset(c.context, v)
                    },
                    playerBackground = c.playerBgValue,
                    onPlayerBackground = { v ->
                        com.xanyme.app.ui.theme.AppearanceStore
                            .setPlayerBackground(c.context, v)
                    },
                    subDelayMs = c.subDelayMs,
                    onSubDelay = { picked ->
                        val clamped = PlayerPrefs
                            .clampSubtitleOffsetMs(picked)
                        val previousOffsetMs =
                            c.subOffsetAppliedMs
                        c.subDelayMs = clamped
                        // Manual offset re-prepare
                        // (1.23.37): cues already parsed
                        // keep the old shift, so rebuild
                        // the SAME link at the same place
                        // once the taps settle (debounced,
                        // newest wins). Unchanged value,
                        // a link no longer current, or no
                        // text at all: no re-prepare. A
                        // signed-looking link never
                        // re-prepares (review fix): the
                        // rebuild would re-fetch a
                        // possibly single-use address —
                        // the note below says timing
                        // applies as new cues parse.
                        // Earlier-road file cues already
                        // re-lookup live, but the rebuild
                        // also re-shifts embedded text.
                        val offsetLink = c.currentLink
                        val offsetLinkUrl =
                            offsetLink?.url ?: ""
                        val offsetHasText =
                            offsetLink != null &&
                                c.firstFrameRendered &&
                                !c.externalParked &&
                                c.subPref != "off" &&
                                !c.subtitleIntentOff() &&
                                (offsetLink.subtitleUrls
                                    .isNotEmpty() ||
                                    c.tracks?.groups?.any {
                                        it.type ==
                                            C.TRACK_TYPE_TEXT
                                    } == true)
                        c.subOffsetReprepareJob?.cancel()
                        if (offsetLink != null &&
                            subOffsetReprepareDue(
                                previousOffsetMs, clamped,
                                offsetLinkUrl,
                                offsetLinkUrl,
                                offsetHasText
                            )
                        ) {
                            c.subOffsetReprepareJob =
                                c.scope.launch {
                                    delay(600L)
                                    val stillCurrent =
                                        c.videos.getOrNull(
                                            c.currentIndex
                                        )
                                    if (c.subDelayMs ==
                                        clamped &&
                                        c.subOffsetAppliedMs !=
                                        clamped &&
                                        subOffsetReprepareDue(
                                            previousOffsetMs,
                                            clamped,
                                            offsetLinkUrl,
                                            stillCurrent?.url
                                                ?: "",
                                            offsetHasText
                                        )
                                    ) {
                                        c.prepare(
                                            stillCurrent!!,
                                            c.exoPlayer
                                                .currentPosition
                                                .coerceAtLeast(
                                                    0L
                                                ),
                                            c.exoPlayer
                                                .playWhenReady,
                                            reattachSubtitles =
                                                true
                                        )
                                    }
                                }
                        }
                        if (offsetHasText &&
                            PlayerPrefs
                                .clampSubtitleOffsetMs(
                                    previousOffsetMs
                                ) != clamped &&
                            com.xanyme.app.data
                                .StreamWalkPolicy
                                .looksSignedUrl(
                                    offsetLinkUrl
                                )
                        ) {
                            c.playerNote = "Subtitle " +
                                "timing saved — this " +
                                "server's link can't " +
                                "be reopened safely, " +
                                "so it applies as new " +
                                "subtitles load"
                        }
                        // Earlier with no selected
                        // subtitle file cannot shift
                        // embedded cues: say so plainly
                        // instead of faking it (the
                        // fetch road says it too when a
                        // file yields no cues).
                        if (clamped < 0 &&
                            c.earlierFileEntry == null &&
                            c.tracksReady
                        ) {
                            c.playerNote = "Earlier " +
                                "timing needs a " +
                                "subtitle file on " +
                                "this server — " +
                                "subtitles stay " +
                                "on time"
                        }
                        // Remembered per series AND per
                        // donor only when the remember
                        // row is on (Patch F3, 1.23.27):
                        // borrowed files write their
                        // donor key, own files the
                        // series key (subOffsetDonorKey
                        // falls back to it).
                        if (c.subDelayRemember) {
                            PlayerPrefs.subOffsetDonorKey(
                                c.args.mediaId,
                                c.currentLink
                                    ?.borrowedSubtitlesFrom
                                    ?: ""
                            )?.let { key ->
                                c.prefs.edit()
                                    .putInt(key, clamped)
                                    .apply()
                            }
                        }
                    },
                    subDelayRemember = c.subDelayRemember,
                    onSubDelayRemember = { remember ->
                        c.subDelayRemember = remember
                        val editor = c.prefs.edit().putBoolean(
                            PlayerPrefs
                                .KEY_SUB_DELAY_REMEMBER_SERIES,
                            remember
                        )
                        // On: save the current offset
                        // for this series+donor now.
                        // Off: forget the series key
                        // and every donor key for this
                        // series, so the next episode
                        // is on-time on every server.
                        if (remember) {
                            PlayerPrefs.subOffsetDonorKey(
                                c.args.mediaId,
                                c.currentLink
                                    ?.borrowedSubtitlesFrom
                                    ?: ""
                            )?.let { key ->
                                editor.putInt(
                                    key, c.subDelayMs
                                )
                            }
                        } else {
                            PlayerPrefs
                                .subDelaySeriesKey(c.args.mediaId)
                                ?.let { editor.remove(it) }
                            c.args.mediaId?.takeIf { it > 0 }
                                ?.let { id ->
                                    val prefix =
                                        "player_sub_" +
                                            "offset_ms_" +
                                            id + "_"
                                    c.prefs.all.keys
                                        .filter {
                                            it.startsWith(
                                                prefix
                                            )
                                        }
                                        .forEach {
                                            editor.remove(it)
                                        }
                                }
                        }
                        editor.apply()
                    },
                    boostMb = c.boostMb,
                    onBoost = {
                        c.applyVolumeLegs(c.volumeLevel, it, true)
                    },
                    brightness = c.brightness,
                    onBrightness = {
                        c.brightness = it
                        c.prefs.edit().putInt(PlayerPrefs.KEY_BRIGHTNESS, it).apply()
                    },
                    decoderSoftware = c.decoderSoftware,
                    onDecoder = { c.applyDecoder(it) },
                    backgroundPlay = c.backgroundPlay,
                    onBackgroundPlay = {
                        c.backgroundPlay = it
                        c.prefs.edit().putBoolean(PlayerPrefs.KEY_BACKGROUND_PLAY, it).apply()
                    },
                    swipeBrightness = c.swipeBrightness,
                    onSwipeBrightness = {
                        c.swipeBrightness = it
                        c.prefs.edit()
                            .putBoolean(
                                PlayerPrefs.KEY_SWIPE_BRIGHTNESS,
                                it
                            )
                            .apply()
                    },
                    swipeVolume = c.swipeVolume,
                    onSwipeVolume = {
                        c.swipeVolume = it
                        c.prefs.edit()
                            .putBoolean(
                                PlayerPrefs.KEY_SWIPE_VOLUME, it
                            )
                            .apply()
                    },
                    seekSwipe = c.seekSwipe,
                    onSeekSwipe = {
                        c.seekSwipe = it
                        c.prefs.edit()
                            .putBoolean(
                                PlayerPrefs.KEY_SEEK_SWIPE, it
                            )
                            .apply()
                    },
                    onLockScreen = { c.lockScreen() },
                    fullScreen = c.fullScreen,
                    onToggleFullScreen = if (c.isTv) {
                        null
                    } else {
                        { c.fullScreen = !c.fullScreen }
                    },
                    // Patch 5 sweep: a source-only show
                    // keeps the row; its tap says plainly
                    // to download from the show page
                    // (downloadThisEpisode's own note)
                    // instead of the row vanishing.
                    onDownloadEpisode = if (!c.args.localMode) {
                        { c.downloadThisEpisode() }
                    } else {
                        null
                    },
                    // Always offered: streams hand over with
                    // headers/subtitles, direct downloads
                    // through FileProvider, and an HLS
                    // download answers with the plain
                    // cannot-open message instead of a
                    // missing row.
                    onExternalPlayer = { c.openExternalPlayer() },
                    onEpisodeList = if (c.args.episodeNumbers.isNotEmpty() && c.args.onSelectEpisode != null) {
                        {
                            c.settingsOpen = false
                            c.episodesOpen = true
                        }
                    } else {
                        null
                    },
                    onRestartEpisode = {
                        c.settingsOpen = false
                        c.exoPlayer.seekTo(0L)
                        c.exoPlayer.playWhenReady = true
                        c.playerNote = "Restarted from beginning"
                    },
                    onOpenDiagnostics = {
                        c.settingsOpen = false
                        c.args.onOpenDiagnostics()
                    },
                    onCopyLatestReport = {
                        // Scrubbed live snapshot: names,
                        // states, heights and track facts
                        // only — never URLs/tokens/cookies.
                        val audioGroups =
                            c.exoPlayer.currentTracks.groups
                                .filter {
                                    it.type ==
                                        C.TRACK_TYPE_AUDIO
                                }
                        val audioFacts = audioGroups
                            .flatMap { g ->
                                (0 until g.length).map { t ->
                                    val f =
                                        g.getTrackFormat(t)
                                    (f.language ?: "?") +
                                        "/" +
                                        (f.label ?: "?") +
                                        " supported=" +
                                        g.isTrackSupported(t) +
                                        " selected=" +
                                        g.isTrackSelected(t)
                                }
                            }.joinToString("; ")
                        buildString {
                            appendLine(
                                "Xanyme " +
                                    com.xanyme.app.BuildConfig
                                        .VERSION_NAME +
                                    " playback report"
                            )
                            appendLine(
                                "Episode: ${c.args.episodeLabel}"
                            )
                            appendLine(
                                "Source: " +
                                    (c.activeSourceName
                                        ?: "unknown")
                            )
                            appendLine(
                                "Playing server: " +
                                    (c.currentLink?.hoster
                                        ?.displayLabel
                                        ?.ifBlank {
                                            c.currentLink
                                                ?.hoster?.name
                                        } ?: "none")
                            )
                            appendLine(
                                "Audio intent: " +
                                    (c.typedAudioIntent
                                        ?.javaClass
                                        ?.simpleName
                                        ?: "default") +
                                    " revision=" +
                                    c.audioIntentRevision +
                                    " audioPick=" +
                                    c.audioPick
                            )
                            appendLine(
                                "Audio tracks: " +
                                    audioFacts.ifBlank {
                                        "none"
                                    }
                            )
                            appendLine(
                                "Manifest heights: " +
                                    c.playingManifestHeights
                                        .joinToString(",")
                            )
                            appendLine(
                                "Quality heights: " +
                                    c.variantOptions
                                        .map { it.height }
                                        .joinToString(",")
                            )
                            appendLine(
                                "Pending servers: " +
                                    c.pendingServerRows
                                        .joinToString(", ") {
                                            it.name + " [" +
                                                it.type + "]" +
                                                if (it.failed) {
                                                    " failed"
                                                } else {
                                                    ""
                                                }
                                        }
                            )
                            appendLine(
                                "Failed servers: " +
                                    qualityDroppedPairs
                                        .joinToString(", ") {
                                            it.first + " (" +
                                                it.second + ")"
                                        }
                            )
                            appendLine(
                                "Volume percent: " +
                                    volumePercent(
                                        c.volumeLevel,
                                        c.boostMb
                                    ) + " boostMb=" +
                                    c.boostMb
                            )
                            appendLine(
                                "Server details: " +
                                    if (c.loadAllRunning) {
                                        "checking in " +
                                            "background"
                                    } else {
                                        c.loadAllProgressLabel
                                            .ifBlank {
                                                "not checking"
                                            }
                                    }
                            )
                            if (c.failoverAttempts
                                    .isNotEmpty()
                            ) {
                                appendLine("Failover:")
                                com.xanyme.app.data
                                    .Diagnostics
                                    .failoverLines(
                                        c.failoverAttempts
                                    ).forEach {
                                        appendLine("- $it")
                                    }
                            }
                        }
                    }
                )
            }
        }
        // Loading bar (1.23.25 clean loading): Back
        // ONLY, phone and TV — no Source pill, no
        // Servers pill, no server names/buttons on the
        // loading screen itself (owner). Playing chrome
        // and the error surfaces keep their doors.
        // It also covers a switch whose chrome auto-hid;
        },
        {
        // while the chrome itself is up its own doors serve
        // and this bar stands down (no double top bar, no
        // focus fight with the seek claim).
        // Phone: door bar only while loading/switching
        // AND controls are wanted — buffering during
        // playback must not stick Back/Source on a
        // fullscreen picture with controls hidden
        // (1.22.34 owner proof). TV keeps the buffering
        // door (D-pad reach). One visibility truth.
        if (((c.loading || c.sourceSwitching) ||
                (c.isTv && c.buffering)) &&
            !c.chromeWanted &&
            (c.isTv || c.controlsVisible || c.loading) &&
            c.streamError == null && c.resumePrompt == null &&
            !c.externalReturnAskOpen && !c.externalBounceOpen &&
            c.externalMessage == null &&
            c.externalPickerChoices == null && !c.screenLocked && !c.inPip
        ) {
            // Claim TV focus for Back while the viewer
            // is interacting (controls up / panel just
            // closed) OR while BUFFERING with controls
            // hidden: the bar is shown then, and Back
            // must be D-pad reachable, never parked on
            // the anchor behind it.
            val claimDoor = c.isTv &&
                (c.controlsVisible || c.buffering || c.loading) &&
                !c.sourcesOpen && !c.settingsOpen && !c.episodesOpen
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = c.sidePad,
                        top = if (c.isTv) du(28f) else 12.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (c.isTv) {
                    // Escape doors on stuck loading
                    // (1.23.29): Back + Change source
                    // + Diagnostics. No server names,
                    // no finding text. Back keeps the
                    // sole initial focus claim.
                    TvControlPill(
                        label = "Back",
                        icon = Icons.Filled.ArrowBack,
                        onClick = { c.args.onBack() },
                        isFirst = true,
                        isLast = false,
                        claimFocus = claimDoor
                    )
                    if (c.args.switchLoader != null) {
                        TvControlPill(
                            label = "Change source",
                            icon = Icons.Filled.List,
                            onClick = { c.sourcesOpen = true },
                            isFirst = false,
                            isLast = false,
                            claimFocus = false
                        )
                    }
                    TvControlPill(
                        label = "Diagnostics",
                        icon = Icons.Filled.Settings,
                        onClick = { c.args.onOpenDiagnostics() },
                        isFirst = false,
                        isLast = true,
                        claimFocus = false
                    )
                } else {
                    val door: @Composable (
                        androidx.compose.ui.graphics.vector
                            .ImageVector,
                        String, () -> Unit
                    ) -> Unit = { icon, label, onClick ->
                        // Patch C: 48dp hit height, the
                        // pill itself stays 44dp visual.
                        val interaction = remember {
                            androidx.compose.foundation
                                .interaction
                                .MutableInteractionSource()
                        }
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(
                                    interactionSource =
                                        interaction,
                                    indication =
                                        androidx.compose
                                            .material3.ripple(
                                                bounded = false,
                                                radius = 20.dp
                                            ),
                                    role = androidx.compose.ui
                                        .semantics.Role.Button,
                                    onClickLabel = label
                                ) { onClick() },
                            contentAlignment = Alignment.Center
                        ) {
                        Row(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(
                                    androidx.compose.foundation
                                        .shape.RoundedCornerShape(
                                            22.dp
                                        )
                                )
                                .background(
                                    Color.Black.copy(alpha = 0.62f)
                                )
                                .padding(horizontal = 16.dp),
                            verticalAlignment =
                                Alignment.CenterVertically
                        ) {
                            Icon(
                                icon,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(
                                modifier = Modifier.width(8.dp)
                            )
                            Text(
                                label,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = androidx.compose.ui
                                    .text.font.FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        }
                    }
                    door(Icons.Filled.ArrowBack, "Back") {
                        c.args.onBack()
                    }
                    if (c.args.switchLoader != null) {
                        Spacer(
                            modifier = Modifier.width(8.dp)
                        )
                        door(Icons.Filled.List, "Change source") {
                            c.sourcesOpen = true
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    door(Icons.Filled.Settings, "Diagnostics") {
                        c.args.onOpenDiagnostics()
                    }
                }
            }
        }
        if (c.sourcesOpen) {
            if (c.isTv) {
                TvSourcesPanel(
                    options = c.args.sourceOptions,
                    activeKey = c.activeSourceKeyState,
                    activePlaying = c.firstFrameRendered && !c.loading && !c.buffering,
                    activeBuffering = c.firstFrameRendered && c.buffering,
                    onSelect = { key -> c.switchSource(key) },
                    onDismiss = { c.closePanelToControls() },
                    onActivity = { c.panelActivityTick++ }
                )
            } else {
                PhoneSourcesPanel(
                    options = c.args.sourceOptions,
                    activeKey = c.activeSourceKeyState,
                    activePlaying = c.firstFrameRendered && !c.loading && !c.buffering,
                    activeBuffering = c.firstFrameRendered && c.buffering,
                    onSelect = { key -> c.switchSource(key) },
                    onDismiss = { c.closePanelToControls() },
                    onActivity = { c.panelActivityTick++ }
                )
            }
        }
        if (c.episodesOpen) {
            if (c.isTv) {
                TvEpisodesPanel(
                    episodeNumbers = c.args.episodeNumbers,
                    currentEpisode = c.args.episodeNumber,
                    mediaId = c.args.mediaId,
                    coverUrl = c.args.coverUrl,
                    rangeIndex = c.episodeRange,
                    onRange = { c.episodeRange = it },
                    onSelect = { n ->
                        c.episodesOpen = false
                        c.args.onSelectEpisode?.invoke(n)
                    },
                    onDismiss = { c.closePanelToControls() },
                    onActivity = { c.panelActivityTick++ }
                )
            } else {
                PhoneEpisodesPanel(
                    episodeNumbers = c.args.episodeNumbers,
                    currentEpisode = c.args.episodeNumber,
                    activePlaying = c.firstFrameRendered && !c.loading && !c.buffering,
                    activeBuffering = c.firstFrameRendered && c.buffering,
                    onSelect = { n ->
                        c.episodesOpen = false
                        c.args.onSelectEpisode?.invoke(n)
                    },
                    onDismiss = { c.closePanelToControls() },
                    onActivity = { c.panelActivityTick++ }
                )
            }
        }
        // Lock screen (1.22.6 phone; 1.22.9 both faces, owner
        // override): chrome + gestures off, ONE unlock door.
        // Back unlocks via the core BackHandler; on TV the
        // Unlock pill is the only focusable node, claims focus
        // on lock, traps every direction, and OK unlocks —
        // every other key does nothing (onAnyKeyDown gate).
        if (c.screenLocked) {
          if (c.isTv) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(modifier = Modifier.padding(bottom = du(48f))) {
                    TvControlPill(
                        label = "Unlock",
                        icon = Icons.Filled.LockOpen,
                        onClick = { c.unlockScreen() },
                        isFirst = true,
                        isLast = true,
                        claimFocus = true
                    )
                }
            }
          } else {
            Box(modifier = Modifier.fillMaxSize()) {
                Button(
                    onClick = { c.unlockScreen() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Black.copy(alpha = 0.65f),
                        contentColor = Color.White
                    ),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 36.dp)
                        .height(52.dp)
                ) {
                    Text("Unlock", fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                }
            }
          }
        }
        // Exiting phone chrome: input off while it fades, so
        // a half-gone Next/control cannot be tapped.
        if (!c.isTv && c.chromeMounted && !c.chromeWanted) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .inputDisabled(true)
            )
        }
        // Skip pill (1.3.0, Part B; OWN LAYER since 1.5.0):
        // while the play head is inside a length-matched skip
        // interval, this focusable pill offers the jump to the
        // interval's end. 1.22.8 (row 78, owner's rule): the
        // pill is part of the player controls — it shows only
        // while the controls show (chromeWanted, which already
        // carries controlsVisible + lock + PiP + loading +
        // error + resume terms), so tap-off and the 5 s
        // auto-hide take controls and pill together, and
        // tap-on inside the interval brings both back. (The
        // 1.5.0–1.22.7 layer was chrome-independent and the
        // pill stayed on screen with controls off — the
        // regression the owner reported.) The panel, the
        // next-episode card and auto-skip still outrank it;
        // auto-skip and lock gates are unchanged. It animates
        // in and out on the M3 tokens (fade + rise), input off
        // while exiting. Focus: it never claims focus on
        // appear (1.17.9); when the interval passes or the
        // chrome hides while it holds focus, the hand-off
        // effects send focus to the seek bar / anchor, so
        // focus never dies with the pill and a hidden pill
        // never holds it.
        // 1.17.1 (Defect 5, owner's correction): the layer is
        // visible ONLY while an interval is active — 1.17.0's
        // gate carried `|| isTv` (to keep the MegaSkip pill
        // permanently on screen), so on TV the pills NEVER
        // left, and the MegaSkip pill beside it was a
        // hard-coded +85s whose press didn't skip. Both are
        // gone: MegaSkip is removed entirely (seeking lives
        // in the chrome now, by the viewer's Skip amount
        // setting), and this layer carries the ONE song pill
        // (opening / ending), shown during its segment and
        // hidden the moment the segment passes. [lastSkip]
        // only renders the label through the exit fade; it
        // never keeps the layer alive.
        AnimatedVisibility(
            // chromeWanted = controlsVisible && !screenLocked &&
            // !inPip && !loading && no error && no resume
            // prompt: one visibility truth for controls + pill.
            visible = skipPillVisible(
                chromeWanted = c.chromeWanted,
                hasActiveSkip = c.activeSkip != null,
                // Off mode (Patch F3): no pill at all.
                autoSkip = c.autoSkipFor(c.activeSkip?.type) ||
                    c.prefSkipMode == PlayerPrefs.SKIP_MODE_OFF,
                overlayOpen = c.nextCardVisible || c.settingsOpen ||
                    c.episodesOpen || c.sourcesOpen,
                inAutoWindow = c.skipAutoWindow,
                baseBlocked = c.screenLocked || c.inPip || c.loading ||
                    c.streamError != null || c.resumePrompt != null
            ),
            enter = com.xanyme.app.ui.theme.XMotion.sheetEnter(c.isTv),
            exit = com.xanyme.app.ui.theme.XMotion.sheetExit(c.isTv),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .then(
                    // 1.17.1 (Defect 1): the end inset is
                    // floored at the safe frame's — du(40)
                    // under-runs a 48dp crop at scale 1.
                    if (c.isTv) {
                        Modifier.padding(
                            end = maxOf(du(40f), LocalTvSafeFrame.current.insetHDp.dp),
                            bottom = du(176f)
                        )
                    } else {
                        // Clear above the bottom bar (60dp
                        // seek strip + icon row) — never
                        // overlapping seek or doors.
                        Modifier.padding(end = c.sidePad, bottom = 116.dp)
                    }
                )
        ) {
            Box(
                modifier = Modifier.inputDisabled(
                    transition.currentState == androidx.compose.animation.EnterExitState.Visible &&
                        transition.targetState == androidx.compose.animation.EnterExitState.PostExit
                )
            ) {
            val iv = c.activeSkip ?: c.lastSkip
            if (c.isTv) {
                // TV song pill (1.17.1): the ONE remaining
                // pill at the right-40 / bottom-120 anchor —
                // black 70% fill, 2u border (white 38% at
                // rest, accent focused), H18/V10 padding,
                // radius 24u, label 15u. Its press seeks to
                // the segment's end (and updates positionMs
                // in the same press, so the pill's own state
                // — and its dismissal — never waits on the
                // position ticker).
                if (iv != null) {
                    TvSkipPill(
                        label = iv.label,
                        gate = c.skipGate,
                        seekGate = c.seekGate,
                        anchorGate = c.controlsAnchorGate,
                        topRowRequester = c.topRowRequester,
                        controlsVisible = c.controlsVisible,
                        // 1.17.9: NO focus claim on appear —
                        // the pill used to seize focus the
                        // moment a song started, so the
                        // owner's centre press (meant as
                        // pause) fired the skip. It fires
                        // now only on a deliberate navigation
                        // onto it. See TvSkipPill's KDoc.
                        onFocusChange = { c.skipPillFocused = it },
                        onClick = {
                            val endMs = com.xanyme.app.data.SkipTimes
                                .landingMs(iv, c.durationMs)
                            c.exoPlayer.seekToSkipLanding(endMs)
                            c.positionMs = endMs
                        }
                    )
                }
            } else if (iv != null) {
                Button(
                    onClick = {
                        val endMs = com.xanyme.app.data.SkipTimes
                            .landingMs(iv, c.durationMs)
                        c.exoPlayer.seekToSkipLanding(endMs)
                        c.positionMs = endMs
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentStore.currentOnDark.color,
                        contentColor = AccentStore.onColorOnDark
                    ),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .onFocusChanged { c.skipPillFocused = it.isFocused || it.hasFocus }
                        .tvInitialFocusIf(c.isTv)
                        .tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = AccentStore.onColorOnDark)
                ) {
                    Text(
                        iv.label,
                        fontSize = 16.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                }
            }
            }
        }
        // Next-episode card (1.2.0, R1; OWN LAYER since 1.5.0):
        // appears when an episode ends with a next one
        // available. While it counts down, Cancel holds first
        // focus; the countdown ending PLAYS the next episode on
        // its own (owner's settled answer); any keypress stops
        // the countdown and leaves the card as a plain offer;
        // Back dismisses it (PlayerBackDiscipline). It also
        // used to compose only inside the chrome block — but at
        // episode end the chrome has been hidden for the whole
        // episode, so the card never actually rendered while
        // its countdown ran; its own layer (with the M3
        // fade + rise) is the fix, found in the 1.5.0 full-app
        // check. Surface colour now comes from the M3 role
        // (this theme's surface IS SurfaceDark).
        AnimatedVisibility(
            visible = c.nextCardEffective && c.args.onNext != null,
            enter = com.xanyme.app.ui.theme.XMotion.sheetEnter(c.isTv),
            exit = com.xanyme.app.ui.theme.XMotion.sheetExit(c.isTv),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .then(
                    if (c.isTv) {
                        Modifier.padding(
                            end = maxOf(du(40f), LocalTvSafeFrame.current.insetHDp.dp),
                            bottom = du(160f)
                        )
                    } else {
                        Modifier.padding(end = c.sidePad, bottom = 116.dp)
                    }
                )
        ) {
            Box(
                modifier = Modifier.inputDisabled(
                    transition.currentState == androidx.compose.animation.EnterExitState.Visible &&
                        transition.targetState == androidx.compose.animation.EnterExitState.PostExit
                )
            ) {
            Column(
                modifier = if (c.isTv) {
                    Modifier
                        .width(minOf(du(420f), (LocalTvSafeFrame.current.widthDp * 0.6f).dp))
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(du(12f)))
                        .background(Color.Black.copy(alpha = 0.85f))
                        .border(du(2f), AccentStore.currentOnDark.color, androidx.compose.foundation.shape.RoundedCornerShape(du(12f)))
                        .padding(du(20f))
                } else {
                    Modifier
                        .width(320.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                        .background(PlayerOverlayColors.Surface)
                        .padding(20.dp)
                }
            ) {
                Text(
                    "Up next",
                    // TV card is black in both themes.
                    color = PlayerOverlayColors.Muted,
                    fontSize = if (c.isTv) su(16f) else 14.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
                Text(
                    "Episode ${c.args.episodeNumbers.firstOrNull { it > c.args.episodeNumber } ?: (c.args.episodeNumber + 1)}",
                    color = PlayerOverlayColors.OnSurface,
                    fontSize = if (c.isTv) su(16f) else 20.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(
                    if (c.nextCardStopped) {
                        "Press Play now when you're ready."
                    } else {
                        "Playing in ${c.nextCountdown} s — Back cancels."
                    },
                    color = PlayerOverlayColors.Muted,
                    fontSize = if (c.isTv) su(13f) else 14.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Row(modifier = Modifier.padding(top = 16.dp)) {
                    OutlinedButton(
                        onClick = {
                            c.nextCardStopped = true
                            c.nextCardVisible = false
                            c.controlsVisible = true
                            c.controlsTick++
                            c.scope.launch { c.seekGate.claim() }
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .focusGate(c.nextCancelGate)
                            .focusProperties {
                                right = c.nextPlayGate.requesterOrDefault()
                                left = FocusRequester.Cancel
                                up = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                            }
                            .tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) {
                        Text("Cancel", color = Color.White, fontSize = 16.sp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = {
                            if (!c.nextFired) {
                                c.nextFired = true
                                c.nextCardVisible = false
                                c.args.onNext?.invoke()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentStore.currentOnDark.color,
                            contentColor = AccentStore.onColorOnDark
                        ),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .focusGate(c.nextPlayGate)
                            .focusProperties {
                                left = c.nextCancelGate.requesterOrDefault()
                                right = FocusRequester.Cancel
                                up = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                            }
                            .tvFocus(c.isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = AccentStore.onColorOnDark)
                    ) {
                        Text(
                            "Play now",
                            fontSize = 16.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                        )
                    }
                }
            }
            }
        }
        // The lights-down layer itself (A7): pure black at full
        // strength the moment the player opens, easing away over
        // 250 ms while the stream buffers underneath. It carries
        // no click handling, so it never eats a key or a tap.
        if (c.lightsAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = c.lightsAlpha))
            )
        }
        }
        )
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class, UnstableApi::class)
@Composable
internal fun PlayerCore(args: PlayerCoreArgs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = remember { PlayerController(args, context, scope) }
    c.args = args
    c.context = context
    // Appearance + per-show keys are derived values:
    // refresh them every recomposition (reading the
    // AppearanceStore state here keeps PlayerCore
    // subscribed, exactly as the old locals did).
    c.showSpeedKey = args.mediaId?.let { "player_speed_$it" }
    c.subColorName =
        com.xanyme.app.ui.theme.AppearanceStore.subtitleColorName
    c.subPresetValue =
        com.xanyme.app.ui.theme.AppearanceStore.subtitlePreset
    c.playerBgValue =
        com.xanyme.app.ui.theme.AppearanceStore.playerBackground
    c.showSubKey = perShowTrackPrefsKey(
        "sub", args.mediaId, args.intentIdentityOverride, args.title
    )
    c.showAudioKey = perShowTrackPrefsKey(
        "audio", args.mediaId, args.intentIdentityOverride, args.title
    )
    val intentIdentityNow = playbackIntentIdentity(
        args.mediaId, args.intentIdentityOverride, args.title
    )
    if (intentIdentityNow != c.intentIdentity) {
        c.intentIdentity = intentIdentityNow
        c.intentPrefsKey = playbackIntentPrefsKey(intentIdentityNow)
        c.playbackIntent = parsePlaybackIntent(
            c.prefs.getString(c.intentPrefsKey, null)
        )
    }
    // Keyed-remember resets (fullScreen / watched /
    // history throttle / secondary label): a core
    // reused for another episode starts these fresh,
    // exactly as remember(mediaId, episodeNumber) did.
    LaunchedEffect(args.mediaId, args.episodeNumber) {
        c.fullScreen = !context.isTv()
        c.watchedMarked = false
        c.lastHistoryWriteMs = 0L
        c.lastHistoryTitle = ""
        c.secondarySubLabel = c.prefs.getString(
            "secondary_sub_" + (args.mediaId ?: 0), "Off"
        ) ?: "Off"
    }
    DisposableEffect(Unit) {
        onDispose {
            LocalProxyServers.releaseForLinks(c.videos)
            // Row 191: leaving the player ends any external
            // handoff proxy — it must not outlive the screen
            // that handed its token out.
            ExternalPlayer.stopStreamProxy(c.context)
        }
    }
    LaunchedEffect(c.doubleTapRearmAtMs) {
        if (c.doubleTapRearmAtMs > 0L) {
            delay(PLAYER_DOUBLE_TAP_WINDOW_MS + 50L)
            c.doubleTapRearmAtMs = 0L
        }
    }
    val inPip by PipState.inPip.collectAsState()
    c.inPip = inPip
    LaunchedEffect(
        c.secondarySubLabel, c.currentIndex, c.videos
    ) {
        c.secondaryCues = emptyList()
        if (c.secondarySubLabel == "Off") {
            return@LaunchedEffect
        }
        val link = c.videos.getOrNull(c.currentIndex)
            ?: return@LaunchedEffect
        val entry = link.subtitleUrls.firstOrNull {
            it.first.equals(
                c.secondarySubLabel, ignoreCase = true
            )
        } ?: return@LaunchedEffect
        val url = entry.second
        if (!url.startsWith("http://") &&
            !url.startsWith("https://")
        ) {
            return@LaunchedEffect
        }
        c.secondaryCues = withContext(
            kotlinx.coroutines.Dispatchers.IO
        ) {
            // Shared client, subtitle-road headers
            // (donor identity when borrowed), status
            // checked, bounded streaming read.
            fetchSecondarySubtitleCues(
                url, subtitleHeadersFor(link)
            )
        }
    }
    // Saveable: if the process dies while the other player
    // is in front (a real risk on a 2 GB TV box), the return
    // must still land — and Stage 2 must not launch the
    // other player again in a loop.
    val externalDecisionMadeState = rememberSaveable {
        mutableStateOf(false)
    }
    c.externalDecisionMadeState = externalDecisionMadeState
    val externalAwaitingReturnState = rememberSaveable {
        mutableStateOf(false)
    }
    c.externalAwaitingReturnState = externalAwaitingReturnState
    val externalLaunchedAtMsState = rememberSaveable {
        mutableLongStateOf(0L)
    }
    c.externalLaunchedAtMsState = externalLaunchedAtMsState
    val externalDroppedHeadersState = rememberSaveable {
        mutableStateOf(false)
    }
    c.externalDroppedHeadersState = externalDroppedHeadersState
    val externalStoppedInternalState = rememberSaveable {
        mutableStateOf(false)
    }
    c.externalStoppedInternalState = externalStoppedInternalState
    // The External button/door was used for THIS
    // episode, whatever the Settings mode: an external
    // finish then auto-advances when auto-next is on
    // (P1, 1.22.40), not only in External mode.
    val externalUsedThisEpisodeState = rememberSaveable {
        mutableStateOf(false)
    }
    c.externalUsedThisEpisodeState = externalUsedThisEpisodeState
    // Remembered-player road (owner, 2026-12-18): External
    // player opens the remembered app DIRECTLY (both faces);
    // the picker shows only when nothing is remembered,
    // Ask-every-time picked "Another player", the panel row
    // asks to choose, or a quick bounce offered another
    // road. The launched package/activity/road ride beside
    // the handoff for the bounce check + Diagnostics
    // (never a URL or token).
    // Saveable launch metadata: if the process dies while
    // the other player is in front (2 GB box), the return
    // still knows which player/source/road it was.
    val externalLaunchedPackageState = rememberSaveable {
        mutableStateOf<String?>(null)
    }
    c.externalLaunchedPackageState = externalLaunchedPackageState
    val externalLaunchedLabelState = rememberSaveable {
        mutableStateOf<String?>(null)
    }
    c.externalLaunchedLabelState = externalLaunchedLabelState
    val externalLaunchedActivityState = rememberSaveable {
        mutableStateOf<String?>(null)
    }
    c.externalLaunchedActivityState = externalLaunchedActivityState
    val externalLaunchedRoadState = rememberSaveable {
        mutableStateOf("")
    }
    c.externalLaunchedRoadState = externalLaunchedRoadState
    val externalLaunchedSourceKeyState = rememberSaveable {
        mutableStateOf("")
    }
    c.externalLaunchedSourceKeyState = externalLaunchedSourceKeyState
    LaunchedEffect(c.sourcesOpen) {
        if (c.sourcesOpen) {
            c.args.onSourcesPanelOpen?.invoke()
        }
    }
    LaunchedEffect(c.settingsOpen) {
        if (!c.settingsOpen) c.pickOutcome = ""
    }
    val pendingFlow by ExtensionBridge
        .pendingServersFlow.collectAsState()
    c.pendingFlow = pendingFlow
    val manualPendingIdentity by ExtensionBridge
        .manualPendingIdentity.collectAsState()
    c.manualPendingIdentity = manualPendingIdentity
    c.pendingIdentityKey =
        com.xanyme.app.data.StreamWalkPolicy
            .pendingIdentityKey(
                pendingKeys = pendingFlow.keys,
                servingKey =
                    "${c.servingSourceId}|${c.servingEpisodeUrl}",
                identityEpisodeUrl = c.args.identityEpisodeUrl,
                latestManualKey = manualPendingIdentity
                    ?.takeIf {
                        it.atMs >=
                            c.pendingPlayerOpenedAtMs - 1_000L
                    }?.key,
                preferLatestManual = c.loading ||
                    c.sourceSwitching || c.loadError != null ||
                    c.videos.isEmpty()
            )
    c.pendingSourceId = c.pendingIdentityKey
        ?.substringBefore('|')?.toLongOrNull() ?: 0L
    c.pendingEpisodeUrl = c.pendingIdentityKey
        ?.substringAfter('|', "") ?: ""
    // Rows follow the identity live: the walk
    // publishing/answering/failing servers updates
    // Quality during loading, unioned by slotId.
    LaunchedEffect(c.pendingIdentityKey, pendingFlow) {
        val key = c.pendingIdentityKey ?: return@LaunchedEffect
        val sid = key.substringBefore('|')
            .toLongOrNull() ?: return@LaunchedEffect
        val epUrl = key.substringAfter('|', "")
        if (sid == 0L || epUrl.isBlank()) {
            return@LaunchedEffect
        }
        val rows = pendingFlow[key]
            ?: ExtensionBridge.pendingServerRows(
                sid, epUrl
            )
        c.pendingServerRows = c.unionPendingRows(
            sid, epUrl, rows
        )
    }
    // Auto details fill (1.23.30): after the first
    // frame only, so it never slows playback
    // start; continues while playing even with
    // the panel closed; cancelled on leave /
    // episode / source / server switch by the
    // roads that own those switches.
    LaunchedEffect(
        c.firstFrameRendered, c.servingSourceId,
        c.servingEpisodeUrl, c.videos.isNotEmpty(),
        c.loading, c.buffering, c.detailsBufferPaused,
        c.bufferedMs, c.positionMs, c.durationMs,
        // Failed-tap re-arm (gate P1-4): the tick
        // re-fires this even when first frame /
        // identity never changed.
        c.detailsAutoRearmTick
    ) {
        if (c.firstFrameRendered && !c.loading &&
            !c.buffering && !c.detailsBufferPaused &&
            c.videos.isNotEmpty() &&
            detailsFillDueLocal(
                (c.bufferedMs - c.positionMs)
                    .coerceAtLeast(0L),
                c.positionMs, c.durationMs,
                c.detailsPresetMinBufferMs,
                c.detailsPlayingMs)
        ) {
            c.startLoadAllServers(auto = true)
        }
    }
    // Buffering / low buffer pauses NEW details
    // launches (1.23.30, hysteresis 1.23.37):
    // in-flight slots finish, the queue survives —
    // a rebuffer PAUSES the fill, never cancels it
    // (cancelling threw away every queued slot and
    // the fill restarted from zero, or never, behind
    // a struggling stream). Resume waits for the
    // preset bar, not the first recovered frame.
    LaunchedEffect(
        c.buffering, c.bufferedMs, c.positionMs,
        c.durationMs, c.servingSourceId,
        c.servingEpisodeUrl
    ) {
        val paused = detailsPausedForBuffer(
            buffering = c.buffering,
            bufferedAheadMs = (c.bufferedMs - c.positionMs)
                .coerceAtLeast(0L),
            positionMs = c.positionMs,
            durationMs = c.durationMs,
            presetMinBufferMs =
                c.detailsPresetMinBufferMs,
            currentlyPaused = c.detailsBufferPaused,
            playingSinceFirstFrameMs = c.detailsPlayingMs
        )
        if (paused != c.detailsBufferPaused) {
            c.detailsBufferPaused = paused
        }
        if (c.servingSourceId != 0L &&
            c.servingEpisodeUrl.isNotBlank()
        ) {
            ExtensionBridge.setDetailsPaused(
                c.servingSourceId, c.servingEpisodeUrl,
                paused
            )
        }
    }
    // Donor reload (1.23.27): when the playing link
    // or its subtitle donor changes and timing is
    // remembered, load THAT donor's stored offset
    // (series fallback inside subtitleOffsetMs) —
    // one donor's fix never shifts another's cues.
    // Remember off = the session value stands; a
    // server switch never silently resets it. The
    // applied stamp moves with the loaded value
    // (review fix): the parser factory reads the
    // live offset, so cues parsed from here ride
    // the donor value, and a stale stamp made the
    // manual re-prepare decision compare against
    // the previous donor's offset.
    c.subOffsetDonorLabel =
        c.videos.getOrNull(c.currentIndex)
            ?.borrowedSubtitlesFrom ?: ""
    val subOffsetLinkUrl =
        c.videos.getOrNull(c.currentIndex)?.url ?: ""
    LaunchedEffect(
        c.currentIndex, subOffsetLinkUrl,
        c.subOffsetDonorLabel, c.subDelayRemember
    ) {
        if (c.subDelayRemember &&
            subOffsetLinkUrl.isNotBlank()
        ) {
            c.subDelayMs = PlayerPrefs.subtitleOffsetMs(
                c.prefs, c.args.mediaId, c.subOffsetDonorLabel
            )
            c.subOffsetAppliedMs = c.subDelayMs
        }
    }
    c.earlierLink = c.videos.getOrNull(c.currentIndex)
    c.earlierSelectedExtIdx = playerTextTracks(c.tracks)
        .firstOrNull { it.selected && it.external }
        ?.format?.id?.removePrefix("external:")
        ?.toIntOrNull()
    // The selected file itself, sign aside: the
    // timing pick reads this to tell the truth
    // before the new offset recomposes.
    val earlierLinkNow = c.earlierLink
    c.earlierFileEntry = if (
        c.subPref != "off" &&
        earlierLinkNow != null &&
        !earlierLinkNow.hardSubbed &&
        earlierLinkNow.subType != "hard"
    ) {
        c.earlierSelectedExtIdx?.let { idx ->
            earlierLinkNow.subtitleUrls.getOrNull(idx)
        }
    } else {
        null
    }
    c.earlierEntry = if (c.subDelayMs < 0) {
        c.earlierFileEntry
    } else {
        null
    }
    val earlierEntryNow = c.earlierEntry
    c.earlierFetchKey = if (
        earlierLinkNow != null && earlierEntryNow != null
    ) {
        earlierLinkNow.url + "|" + c.earlierSelectedExtIdx +
            "|" + earlierEntryNow.second
    } else {
        ""
    }
    LaunchedEffect(c.earlierFetchKey) {
        if (c.earlierFetchKey.isBlank()) {
            c.primaryEarlierCues = emptyList()
            c.primaryEarlierLoadedKey = ""
            return@LaunchedEffect
        }
        val link = c.earlierLink
            ?: return@LaunchedEffect
        val entry = c.earlierEntry
            ?: return@LaunchedEffect
        val cues = withContext(Dispatchers.IO) {
            fetchSecondarySubtitleCues(
                entry.second, subtitleHeadersFor(link)
            )
        }
        c.primaryEarlierCues = cues
        c.primaryEarlierLoadedKey = c.earlierFetchKey
        if (cues.isEmpty()) {
            c.playerNote = "Earlier timing couldn't " +
                "read this subtitle file — subtitles " +
                "stay on time"
        }
    }
    c.primaryEarlierActive = c.subDelayMs < 0 &&
        c.earlierFetchKey.isNotBlank() &&
        c.primaryEarlierLoadedKey == c.earlierFetchKey &&
        c.primaryEarlierCues.isNotEmpty()
    LaunchedEffect(c.args.activeSourceKey) {
        // Adopt a caller-side change (failover landed, or this
        // core was reused for another episode/source); a switch
        // made here updates both sides to the same key, so this
        // never fights the local truth.
        if (c.args.activeSourceKey != c.lastCallerSourceKey) {
            c.lastCallerSourceKey = c.args.activeSourceKey
            if (c.args.activeSourceKey != null) {
                c.activeSourceKeyState = c.args.activeSourceKey
            }
        } else if (c.activeSourceKeyState == null) {
            c.activeSourceKeyState = c.args.activeSourceKey
        }
    }
    LaunchedEffect(Unit) {
        var lastSeq = 0L
        ExtensionBridge.lateArrivals.collect { arrival ->
            if (arrival.seq <= lastSeq) return@collect
            lastSeq = arrival.seq
            if (arrival.atMs < c.playerOpenedAtMs - 1_000L) {
                return@collect
            }
            // Arrival a breath before Stage 2 applies the
            // link set: wait briefly for the serving
            // identity instead of dropping it live (the
            // parked copy still merges on a re-resolve).
            var waits = 0
            while ((c.loading || c.videos.isEmpty()) && waits < 5) {
                kotlinx.coroutines.delay(2_000L)
                waits++
            }
            if (c.args.localMode) {
                return@collect
            }
            // Nothing playing yet is NOT a reason to
            // drop an arrival (vanish fix): failed /
            // pending servers must still be named and
            // tappable in the Server tab. Identity is
            // the pending identity (known during
            // loading/failure), not only the serving
            // identity (known only after success).
            // Only the live-merge into a playing link
            // set waits for videos below.
            val arrivalKey =
                "${arrival.sourceId}|${arrival.episodeUrl}"
            val servingKey =
                "${c.servingSourceId}|${c.servingEpisodeUrl}"
            if (arrivalKey != servingKey &&
                arrivalKey != c.pendingIdentityKey
            ) {
                return@collect
            }
            if (arrival.videos.isNotEmpty() &&
                c.videos.isNotEmpty() && !c.loading
            ) {
                val baseUrl = (LoadedExtensions.byId(arrival.sourceId)
                    as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)
                    ?.baseUrl
                val incoming = arrival.videos.toLinks(
                    baseUrl,
                    PlaybackSettings.preferredSubType(c.context),
                    // Typed hoster identity (1.23.18):
                    // never discard which server (and
                    // stated language) arrived.
                    hoster = arrival.identity
                ).links
                // Same URL+quality returning with more
                // track evidence merges in place — never
                // a duplicate Quality row (stable identity
                // excludes subtitle/audio evidence).
                val (mergedRaw, freshIndices) =
                    mergeIncomingLinks(c.videos, incoming)
                // Drain origin stamped on the genuinely
                // fresh rows, so first frame can name
                // it honestly in Diagnostics.
                val mergedLinks = mergedRaw.mapIndexed {
                    i, link ->
                    if (i in freshIndices &&
                        !link.fromDrain
                    ) {
                        link.copy(fromDrain = true)
                    } else {
                        link
                    }
                }
                val fresh = freshIndices.map {
                    mergedLinks[it]
                }
                val evidenceChanged = mergedLinks != c.videos
                if (fresh.isNotEmpty() || evidenceChanged) {
                    val playingBefore = c.videos
                        .getOrNull(c.currentIndex)
                    val beforeSignature =
                        c.subtitleSignature(playingBefore)
                    val union = borrowSiblingSubtitles(
                        mergedLinks, c.provenNoTextUrls()
                    )
                    c.videos = union
                    val playingAfter = union
                        .getOrNull(c.currentIndex)
                    if (playingAfter != null &&
                        playingAfter.url ==
                        playingBefore?.url &&
                        c.subtitleSignature(playingAfter) !=
                        beforeSignature &&
                        playingAfter.subtitleUrls.isNotEmpty() &&
                        // Subtitle Off / hard: files ride
                        // the link, no rebuild now.
                        c.subPref != "off" &&
                        !c.subtitleIntentOff() &&
                        !playingAfter.hardSubbed &&
                        playingAfter.subType != "hard"
                    ) {
                        c.subtitleReattachKey =
                            playingAfter.url + "|" +
                                c.subtitleSignature(playingAfter)
                    }
                    // This hoster answered: its own dropped
                    // row leaves the Quality header — only
                    // that row. Same-named language servers
                    // (AniDB Japanese / English) keep theirs:
                    // removal matches name AND plain label,
                    // never the raw name alone.
                    c.currentDroppedHosters =
                        ExtensionBridge.droppedAfterArrivalSuccess(
                            c.currentDroppedHosters,
                            arrival.hosterName,
                            arrival.displayName
                        )
                    // No toast for late servers (owner,
                    // 1.22.27): they are in the Quality
                    // panel when the viewer opens it.
                }
            }
            if (arrival.dropped.isNotEmpty() &&
                arrival.videos.isEmpty()
            ) {
                // Dedup by name + label (language) +
                // reason/detail, never raw name alone:
                // the second same-named language server's
                // dropped row must be shown, not refused
                // as a repeat of the first.
                c.currentDroppedHosters =
                    ExtensionBridge.mergeLateDropped(
                        c.currentDroppedHosters, arrival.dropped
                    )
            }
            // During the details fill every arrival
            // ticks the frozen snapshot refresh
            // (scroll-idle gated in the panel).
            if (c.loadAllRunning) c.loadAllTick++
            // Every arrival refreshes the union of
            // pickable (pending + failed) servers.
            c.pendingServerRows = c.unionPendingRows(
                arrival.sourceId, arrival.episodeUrl,
                ExtensionBridge.pendingServerRows(
                    arrival.sourceId, arrival.episodeUrl
                )
            )
        }
    }
    // Pending-server rows refresh: panel open, drain
    // arrivals (videos/dropped change) and pick
    // completion all re-read the bridge's pending set.
    LaunchedEffect(
        c.settingsOpen, c.settingsSection, c.sheetDoor,
        c.servingSourceId, c.servingEpisodeUrl,
        c.videos.size, c.currentDroppedHosters, c.pendingPickBusy
    ) {
        if (c.servingSourceId != 0L &&
            c.servingEpisodeUrl.isNotBlank()
        ) {
            c.pendingServerRows = c.unionPendingRows(
                c.servingSourceId, c.servingEpisodeUrl,
                ExtensionBridge.pendingServerRows(
                    c.servingSourceId, c.servingEpisodeUrl
                )
            )
        }
    }
    // Quality-on-open (serial lazy extraction): the resolve
    // extracted only the first answering server; the rest
    // wait pending in the bridge. Opening Quality is the
    // ask — extract them one by one behind the panel and
    // merge each live through lateArrivals above. No-op
    // when nothing is pending or a drain already runs.
    // A fresh open starts on the door that was asked
    // for; tab taps then move sheetDoor (gate P1-4).
    LaunchedEffect(c.settingsOpen, c.settingsSection) {
        c.sheetDoor = c.settingsSection
    }
    LaunchedEffect(c.args.mediaId, c.args.episodeNumber) {
        c.isFillerEpisode = false
        val mid = c.args.mediaId ?: return@LaunchedEffect
        if (mid <= 0) return@LaunchedEffect
        val media = try {
            AniListApi.mediaById(mid)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        } ?: return@LaunchedEffect
        val fillers = com.xanyme.app.data.FillerGuide.load(c.context, media)
        c.isFillerEpisode = c.args.episodeNumber in fillers
    }
    // Full screen mechanism (1.12.0, phone only — TV never sees
    // the button and this effect never fires there): entering
    // asks the activity for sensor landscape and hides the
    // system bars (a swipe brings them back briefly); exiting
    // returns to natural PORTRAIT and shows the bars again.
    // The button is the mechanism (owner's word): rotation
    // alone was "very bad".
    // Portrait-return fix: exiting used to restore
    // UNSPECIFIED, which is not a return at all — with
    // auto-rotate off or no sensor event the phone stayed
    // landscape and the whole app was stranded sideways
    // (see playerOrientation). Portrait is the return; the
    // fullscreen button is the way back to landscape.
    val view = LocalView.current
    c.view = view
    LaunchedEffect(c.fullScreen) {
        if (c.isTv) return@LaunchedEffect
        PlayerFullscreenOwner.token = c.fullscreenToken
        val activity = c.context.findActivity() ?: return@LaunchedEffect
        // 1.18.3 (owner regression): 1.18.2's plain SENSOR
        // never turned the phone — held in portrait it stayed
        // portrait, the video a strip over the poster art,
        // and the toggle could not fix it (both states were
        // portrait). Fullscreen IS sensor landscape (both
        // landscape sides); entering again goes landscape
        // again, every time.
        playerOrientation(c.isTv, c.fullScreen)?.let {
            activity.requestedOrientation = it
        }
        applyPlayerSystemBars(
            activity, view,
            hideBars = shouldHidePlayerSystemBars(
                c.isTv, c.fullScreen, inPip
            )
        )
    }
    // Immersive return (owner photo): pausing, leaving to
    // another app / the background and coming back left
    // the Android status bar sitting over the fullscreen
    // video with no way to rid it — the system restores
    // the bars while another window owns the screen, and
    // the effect above never re-runs because fullScreen
    // never changed. So coming back re-applies immersive
    // on BOTH return signals: lifecycle ON_RESUME and
    // window-focus gain (either alone can land before the
    // window is really the viewer's again). Phone-only
    // and fullscreen-only through the one gate: TV, PiP
    // and the non-fullscreen player are never touched,
    // so nobody is trapped without bars. Keyed on
    // fullScreen/inPip so the listeners always read the
    // current gate; registering while already resumed
    // also re-applies once (back from PiP included),
    // which is the same idempotent hide.
    DisposableEffect(c.fullScreen, inPip) {
        val activity = if (
            shouldHidePlayerSystemBars(c.isTv, c.fullScreen, inPip)
        ) {
            c.context.findActivity()
        } else {
            null
        }
        val lifecycleOwner =
            activity as? androidx.activity.ComponentActivity
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event ==
                    androidx.lifecycle.Lifecycle.Event.ON_RESUME &&
                    activity != null
                ) {
                    applyPlayerSystemBars(
                        activity, view, hideBars = true
                    )
                }
            }
        val focusListener =
            android.view.ViewTreeObserver
                .OnWindowFocusChangeListener { hasFocus ->
                    if (hasFocus && activity != null) {
                        applyPlayerSystemBars(
                            activity, view, hideBars = true
                        )
                    }
                }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        if (activity != null) {
            view.viewTreeObserver
                .addOnWindowFocusChangeListener(focusListener)
        }
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
            if (view.viewTreeObserver.isAlive) {
                view.viewTreeObserver
                    .removeOnWindowFocusChangeListener(
                        focusListener
                    )
            }
        }
    }
    // Leaving the player must never strand the phone sideways
    // (1.12.0): the OWNING core restores orientation + bars on
    // dispose, whatever state it leaves in (1.18.3: the old
    // fullScreen-only guard left a stale owner token behind
    // after an exit-then-back). The restore is natural
    // PORTRAIT, not the old UNSPECIFIED: unspecified left
    // Details/Home landscape whenever auto-rotate was off or
    // the sensor never fired (portrait-return fix).
    // A non-owner (the next episode's core already took over)
    // touches nothing, so next-episode stays fullscreen.
    // Cache care stands down while any player core is
    // alive (1.22.55 Patch 2): automatic cleaning must
    // never run during playback, phone or TV. Counter
    // in CacheCare, so next-episode core overlap (new
    // core composed before old disposes) stays covered.
    DisposableEffect(Unit) {
        com.xanyme.app.data.CacheCare.enterPlayback()
        onDispose {
            com.xanyme.app.data.CacheCare.exitPlayback()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (!c.isTv &&
                PlayerFullscreenOwner.token === c.fullscreenToken
            ) {
                PlayerFullscreenOwner.token = null
                val activity = c.context.findActivity()
                if (activity != null) {
                    playerOrientation(
                        c.isTv, fullScreen = false
                    )?.let { activity.requestedOrientation = it }
                    WindowInsetsControllerCompat(activity.window, view)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }
    // The card is hidden AND its countdown paused while
    // settings/episodes/sources is open — one Next surface
    // at a time, and no auto-play firing under a panel.
    c.nextCardEffective = c.nextCardVisible && !c.screenLocked && !inPip && !c.settingsOpen &&
        !c.episodesOpen && !c.sourcesOpen
    LaunchedEffect(c.nextCardVisible, c.nextCardStopped) {
        if (!c.nextCardVisible || c.nextCardStopped) return@LaunchedEffect
        c.nextFired = false
        var remainingMs = 10_000L
        var lastTick = android.os.SystemClock.uptimeMillis()
        while (c.nextCardVisible && !c.nextCardStopped && remainingMs > 0L) {
            kotlinx.coroutines.delay(100L)
            val now = android.os.SystemClock.uptimeMillis()
            if (c.nextCardEffective) remainingMs -= (now - lastTick)
            lastTick = now
            c.nextCountdown =
                ((remainingMs.coerceAtLeast(0L) + 999L) / 1000L).toInt()
        }
        if (c.nextCardVisible && !c.nextCardStopped &&
            remainingMs <= 0L && !c.nextFired
        ) {
            c.nextFired = true
            c.nextCardVisible = false
            c.playerNote = "Next episode"
            c.args.onNext?.invoke()
        }
    }
    // Focus guarantee: whenever the card becomes
    // effective — first show AND after a panel closes
    // over it — Play holds focus (fresh review: panel
    // close used to claim the seek bar under the card).
    LaunchedEffect(c.nextCardEffective) {
        if (c.isTv && c.nextCardEffective) c.nextPlayGate.claim(2_000L)
    }
    DisposableEffect(Unit) {
        onDispose { c.stopLoadAllAndDrain() }
    }

    BackHandler { c.handlePlayerBack() }

    // Picture in picture lifecycle (1.22.5 doubt-review):
    // phone-only row (never on TV, even where a box declares
    // the feature), panels closed + chrome hidden on enter,
    // aspect from the actual video when known, and a plain
    // line when the phone refuses. Mode changes arrive via
    // MainActivity.onPictureInPictureModeChanged -> PipState.
    LaunchedEffect(inPip) {
        if (inPip) {
            c.settingsOpen = false
            c.sourcesOpen = false
            c.episodesOpen = false
            c.controlsVisible = false
        } else {
            // Back from PiP: controls up, panels stay closed.
            c.controlsVisible = true
        }
    }
    c.pipAction = if (
        c.context.isTv() ||
        !c.context.packageManager.hasSystemFeature(
            android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE
        )
    ) {
        null
    } else {
        {
            val activity = c.context as? android.app.Activity
            // Close everything first so no panel/chrome is
            // frozen into the small window.
            c.settingsOpen = false
            c.sourcesOpen = false
            c.episodesOpen = false
            c.controlsVisible = false
            val videoSize = runCatching { c.exoPlayer.videoSize }.getOrNull()
            val aspect = if (
                videoSize != null && videoSize.width > 0 && videoSize.height > 0
            ) {
                // PiP accepts roughly 0.42..2.39; clamp.
                val ratio = (videoSize.width.toFloat() / videoSize.height.toFloat())
                    .coerceIn(0.42f, 2.39f)
                android.util.Rational((ratio * 1000).toInt(), 1000)
            } else {
                android.util.Rational(16, 9)
            }
            val entered = activity != null && runCatching {
                activity.enterPictureInPictureMode(
                    android.app.PictureInPictureParams.Builder()
                        .setAspectRatio(aspect)
                        .build()
                )
            }.getOrDefault(false)
            if (!entered) {
                c.controlsVisible = true
                c.playerNote =
                    "Picture in picture couldn't start on this phone."
            }
            Unit
        }
    }

    // Brightness consumer (1.22.6): window attribute, restored
    // to system when the player leaves. -1 = system brightness.
    LaunchedEffect(c.brightness) {
        val activity = c.context.findActivity() ?: return@LaunchedEffect
        val attrs = activity.window.attributes
        attrs.screenBrightness = if (c.brightness < 0) {
            android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            c.brightness / 100f
        }
        activity.window.attributes = attrs
    }
    DisposableEffect(Unit) {
        onDispose {
            val activity = c.context.findActivity()
            if (activity != null) {
                val attrs = activity.window.attributes
                attrs.screenBrightness =
                    android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                activity.window.attributes = attrs
            }
        }
    }
    // Keep-screen-on: while actually playing (or
    // buffering toward play) the screen must not sleep
    // mid-episode; paused, in PiP (the small window
    // needs no wake lock on the main screen), or
    // leaving the player clears it, so a paused player
    // never holds the display awake. Buffering holds
    // the flag only with play intent (reviewer P2):
    // pausing mid-buffer keeps STATE_BUFFERING, and
    // buffering alone held the screen awake paused.
    DisposableEffect(c.isPlaying, c.buffering, c.playIntent, inPip) {
        val activity = c.context.findActivity()
        if (activity != null) {
            if ((c.isPlaying || (c.buffering && c.playIntent)) &&
                !inPip
            ) {
                activity.window.addFlags(
                    android.view.WindowManager.LayoutParams
                        .FLAG_KEEP_SCREEN_ON
                )
            } else {
                activity.window.clearFlags(
                    android.view.WindowManager.LayoutParams
                        .FLAG_KEEP_SCREEN_ON
                )
            }
        }
        onDispose {
            c.context.findActivity()?.window?.clearFlags(
                android.view.WindowManager.LayoutParams
                    .FLAG_KEEP_SCREEN_ON
            )
        }
    }
    LaunchedEffect(Unit) { c.syncVolumeFromPhone(healZero = true) }
    DisposableEffect(c.context) {
        val observer = object :
            android.database.ContentObserver(
                android.os.Handler(
                    android.os.Looper.getMainLooper()
                )
            ) {
            override fun onChange(selfChange: Boolean) {
                c.syncVolumeFromPhone()
            }
        }
        runCatching {
            c.context.contentResolver.registerContentObserver(
                android.provider.Settings.System.CONTENT_URI,
                true, observer
            )
        }
        onDispose {
            runCatching {
                c.context.contentResolver
                    .unregisterContentObserver(observer)
            }
        }
    }
    DisposableEffect(c.exoPlayer) {
        // Capture THIS instance: on a decoder rebuild the
        // dispose below must unhook the old player, not
        // whichever instance the state holds by then.
        val player = c.exoPlayer
        val listener = object : Player.Listener {
            override fun onAudioSessionIdChanged(
                audioSessionId: Int
            ) {
                c.exoPlayer.volume = if (c.isFixedVolumeDevice()) {
                    if (c.boostMb > 0) 1f else c.volumeLevel
                } else 1f
                c.attachVolumeBoost(audioSessionId)
            }
        }
        player.addListener(listener)
        // A rebuilt player may already carry a session;
        // a fresh one reports 0 here and the listener
        // above attaches when the real id lands.
        c.attachVolumeBoost(player.audioSessionId)
        onDispose {
            player.removeListener(listener)
            c.releaseVolumeEnhancer()
        }
    }
    DisposableEffect(c.exoPlayer, c.statsHud) {
        if (!c.statsHud) {
            onDispose {}
        } else {
            val listener = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
                override fun onDroppedVideoFrames(
                    eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                    droppedFrames: Int,
                    elapsedMs: Long
                ) {
                    c.droppedFramesCount += droppedFrames
                }

                override fun onVideoDecoderInitialized(
                    eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long
                ) {
                    c.activeVideoDecoder = decoderName
                }
            }
            c.exoPlayer.addAnalyticsListener(listener)
            onDispose { c.exoPlayer.removeAnalyticsListener(listener) }
        }
    }
    // Background play consumer (1.22.6): ON (default, shipped
    // behaviour) keeps audio going when the app leaves the
    // screen; OFF pauses on stop. PiP never pauses.
    DisposableEffect(c.backgroundPlay, inPip) {
        val activity = c.context.findActivity()
            as? androidx.activity.ComponentActivity
        if (activity == null) {
            onDispose {}
        } else {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP &&
                    !c.backgroundPlay && !inPip
                ) {
                    c.exoPlayer.pause()
                }
            }
            activity.lifecycle.addObserver(observer)
            onDispose { activity.lifecycle.removeObserver(observer) }
        }
    }
    // Sync flush on stop (1.23.16, row 639): leaving
    // the player sends watched progress to both
    // trackers from their own scopes — background play
    // or not, PiP or not.
    DisposableEffect(Unit) {
        val activity = c.context.findActivity()
            as? androidx.activity.ComponentActivity
        if (activity == null) {
            onDispose {}
        } else {
            val observer =
                androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event ==
                        androidx.lifecycle.Lifecycle.Event.ON_STOP
                    ) {
                        com.xanyme.app.data.AniListSync
                            .flushPush(c.context)
                        com.xanyme.app.data.MalSync
                            .flushPush(c.context)
                    }
                }
            activity.lifecycle.addObserver(observer)
            onDispose {
                activity.lifecycle.removeObserver(observer)
            }
        }
    }
    // Subtitle presentation consumer: Patch D's two-line
    // cap on every cue, composed with the 1.22.6 timing
    // delay (cues shown LATER by the chosen delay) so the
    // delay can never bypass the cap. PlayerView's own
    // cue listener runs first (added when the view takes
    // the player, in the AndroidView factory/update during
    // composition apply); this one is added from the effect
    // after apply, runs after it, and re-presents the cues
    // capped — immediately, or cleared-then-delayed when a
    // delay is chosen. Earlier-than-voice (negative,
    // 1.23.27) cannot ride this callback — the player
    // never hands over future cues — so when the parsed
    // selected-file road is active this listener
    // suppresses onCues and presents the looked-ahead
    // cue instead; embedded-only falls back to on-time
    // presentation, told plainly, never faked as shifted.
    // Ordinary cues pass through cappedSubtitleCues as the
    // exact delivered objects; only a cue that would
    // render past two lines is rebuilt.
    DisposableEffect(
        c.exoPlayer, c.subDelayMs, c.subSize,
        c.primaryEarlierActive, c.primaryEarlierCues
    ) {
        val handler = android.os.Handler(
            android.os.Looper.getMainLooper()
        )
        fun present(
            cues: List<androidx.media3.common.text.Cue>
        ) {
            val view = c.subtitleViewRef ?: return
            view.setCues(
                cappedSubtitleCues(
                    cues,
                    view.width,
                    view.height,
                    view.paddingBottom,
                    PlayerPrefs.subtitleTextSizeFraction(c.subSize)
                )
            )
        }
        fun presentEarlier() {
            val text = secondaryCueAt(
                c.primaryEarlierCues,
                subtitleCueLookupPositionMs(
                    c.exoPlayer.currentPosition
                        .coerceAtLeast(0L),
                    c.subDelayMs
                )
            )
            present(
                if (text.isNullOrBlank()) {
                    emptyList()
                } else {
                    listOf(
                        androidx.media3.common.text.Cue
                            .Builder().setText(text)
                            .build()
                    )
                }
            )
        }
        val listener = object : Player.Listener {
            override fun onCues(
                cueGroup: androidx.media3.common.text.CueGroup
            ) {
                val cues = cueGroup.cues
                handler.removeCallbacksAndMessages(null)
                if (c.primaryEarlierActive) {
                    // Suppress the on-time group; the
                    // parsed road owns the picture.
                    presentEarlier()
                } else {
                    // Parser already shifted cues by the
                    // signed offset; present as-is, no
                    // second presentation delay.
                    present(cues)
                }
            }
        }
        c.exoPlayer.addListener(listener)
        // A size/delay/player change while a cue is on
        // screen re-presents it under the new rule at
        // once, instead of waiting for the next cue group
        // (the view may not exist yet on first composition
        // — present() then simply does nothing and the
        // listener owns every cue that follows). The
        // earlier road presents its looked-ahead cue,
        // never the on-time group.
        if (c.primaryEarlierActive) {
            presentEarlier()
        } else if (c.exoPlayer.currentCues.cues.isNotEmpty()) {
            present(c.exoPlayer.currentCues.cues)
        }
        onDispose {
            handler.removeCallbacksAndMessages(null)
            c.exoPlayer.removeListener(listener)
            // Switching timing/size (or leaving) must not
            // leave the view cleared until the next cue
            // group: re-show the current cues, capped.
            // Leaving the earlier road re-shows on-time;
            // entering it must not flash the on-time
            // group (the new effect presents earlier).
            if (!c.primaryEarlierActive) {
                runCatching {
                    present(c.exoPlayer.currentCues.cues)
                }
            }
        }
    }
    // Earlier road render loop (1.23.27): onCues only
    // fires at on-time cue boundaries, so the
    // looked-ahead cue needs its own clock — 200 ms
    // off the live position (seek/pause included),
    // presenting through the same capped SubtitleView
    // road so style, size and place never change.
    LaunchedEffect(
        c.primaryEarlierActive, c.primaryEarlierCues,
        c.subDelayMs, c.subSize
    ) {
        if (!c.primaryEarlierActive) {
            return@LaunchedEffect
        }
        var lastText: String? = null
        var first = true
        while (true) {
            val text = secondaryCueAt(
                c.primaryEarlierCues,
                subtitleCueLookupPositionMs(
                    c.exoPlayer.currentPosition
                        .coerceAtLeast(0L),
                    c.subDelayMs
                )
            )
            if (first || text != lastText) {
                first = false
                lastText = text
                val view = c.subtitleViewRef
                if (view != null) {
                    view.setCues(
                        cappedSubtitleCues(
                            if (text.isNullOrBlank()) {
                                emptyList()
                            } else {
                                listOf(
                                    androidx.media3.common
                                        .text.Cue.Builder()
                                        .setText(text)
                                        .build()
                                )
                            },
                            view.width, view.height,
                            view.paddingBottom,
                            PlayerPrefs
                                .subtitleTextSizeFraction(
                                    c.subSize
                                )
                        )
                    )
                }
            }
            delay(200L)
        }
    }

    // Sleep timer expiry (1.16.0): while an end time is set, a
    // once-a-second loop keeps the chrome's remaining-minutes
    // line fresh; at zero it pauses playback, raises the plain
    // note and brings the controls up so the paused state is
    // never a silent black screen. Re-picking a duration restarts
    // this effect on the new end time; Off nulls it and the loop
    // simply never runs.
    LaunchedEffect(c.sleepEndAtMs) {
        val end = c.sleepEndAtMs ?: return@LaunchedEffect
        while (true) {
            val remaining = end - System.currentTimeMillis()
            if (remaining <= 0L) {
                c.exoPlayer.pause()
                c.playerNote = "Sleep timer — playback paused"
                c.controlsVisible = true
                c.sleepEndAtMs = null
                c.sleepRemainingMin = null
                break
            }
            c.sleepRemainingMin = ((remaining + 59_999L) / 60_000L).toInt()
            delay(1000L)
        }
    }

    // Late donor re-attach (1.23.16, row 633): the
    // playing link gained borrowed subtitle files from a
    // drain arrival — rebuild its item at the SAME
    // position and play state so the files ride now.
    // No episode restart, no place move, borrowed
    // headers ride through prepare's donor routing.
    LaunchedEffect(c.subtitleReattachKey) {
        val key = c.subtitleReattachKey
        if (key.isBlank()) return@LaunchedEffect
        val link = c.videos.getOrNull(c.currentIndex)
            ?: return@LaunchedEffect
        if (!key.startsWith(link.url + "|")) {
            return@LaunchedEffect
        }
        if (link.subtitleUrls.isEmpty() ||
            c.subPref == "off" || c.subtitleIntentOff() ||
            link.hardSubbed || link.subType == "hard"
        ) {
            c.subtitleReattachKey = ""
            return@LaunchedEffect
        }
        c.prepare(
            link,
            c.exoPlayer.currentPosition.coerceAtLeast(0L),
            c.exoPlayer.playWhenReady,
            reattachSubtitles = true
        )
        c.subtitleReattachKey = ""
    }

    val externalLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // Result code is deliberately ignored: several
        // players report CANCELED even after a full watch,
        // and some report OK with no place. The extras are
        // the evidence; no extras takes the ask path.
        c.handleExternalReturn(result.data)
    }
    c.externalLauncher = externalLauncher

    // Resolve-stage failover owed an external launch (see
    // tryNextSource): perform it now that the launcher and
    // the new link set both exist.
    LaunchedEffect(c.externalLaunchPending) {
        if (c.externalLaunchPending) {
            c.externalLaunchPending = false
            c.launchExternalPlayer(fromStart = true)
        }
    }

    // Picker cancel asked from the back chain (declared
    // before the picker functions): perform the restore.
    LaunchedEffect(c.externalPickerCancelTick) {
        if (c.externalPickerCancelTick > 0) {
            c.cancelExternalPicker()
        }
    }

    // The caller's source name arrives asynchronously (the AniList
    // road observes it when the loader resolves); adopt it until a
    // failover replaces it locally.
    LaunchedEffect(c.args.sourceName) {
        if (c.args.sourceName != null && c.activeSourceName == null) {
            c.activeSourceName = c.args.sourceName
        }
    }
    LaunchedEffect(c.args.mediaId, c.args.title) {
        c.skipMalId = null
        val mid = c.args.mediaId
        if (mid != null && mid > 0) {
            c.skipMalId = try {
                AniListApi.mediaById(mid)?.idMal
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
        }
        if (c.skipMalId == null) {
            val t = c.args.title.trim()
            if (t.isNotEmpty()) {
                val results = try {
                    AniListApi.search(t, 1, 10).first
                } catch (e: CancellationException) {
                    throw e
                } catch (t2: Throwable) {
                    emptyList()
                }
                c.skipMalId = results.firstOrNull {
                    it.title?.english.equals(t, ignoreCase = true) ||
                        it.title?.romaji.equals(t, ignoreCase = true) ||
                        it.title?.native.equals(t, ignoreCase = true)
                }?.idMal
            }
        }
    }
    LaunchedEffect(c.skipMalId, c.args.episodeNumber, c.durationMs) {
        val malId = c.skipMalId ?: return@LaunchedEffect
        // The duration gate (break 1): no fetch until the real
        // duration exists. durationMs lands once per stream, so
        // this fires the fetch exactly when it first becomes
        // known; the key guard keeps later ticks from refiring.
        if (c.durationMs <= 0L) return@LaunchedEffect
        // 1.22.13: the key carries a 5-second duration bucket.
        // A source/quality switch can change the cut (preview
        // or not) and its duration; the old mal:episode key
        // never refetched, so the first cut's timestamps were
        // matched against the new cut and Skip landed mid-song.
        // The old raw stays until the new answer lands (the
        // match gate re-checks it against the new duration).
        val key = "$malId:${c.args.episodeNumber}:${c.durationMs / 5000L}"
        if (c.skipFetchedKey == key) return@LaunchedEffect
        c.skipFetchedKey = key
        when (val out = com.xanyme.app.data.SkipTimes.fetch(malId, c.args.episodeNumber, c.durationMs / 1000.0)) {
            is com.xanyme.app.data.SkipTimes.Fetch.Found -> {
                c.skipRaw = out.raw
                com.xanyme.app.data.Diagnostics.record(
                    c.args.db, "AniSkip", malId.toString(), "Skip times",
                    "Skip times: found ${out.raw.size} for episode ${c.args.episodeNumber}",
                    "AniSkip returned ${out.raw.size} interval(s) for MAL $malId episode ${c.args.episodeNumber}; " +
                        "each is length-matched against the real stream duration before any button shows."
                )
            }
            com.xanyme.app.data.SkipTimes.Fetch.None -> {
                c.skipRaw = emptyList()
                com.xanyme.app.data.Diagnostics.record(
                    c.args.db, "AniSkip", malId.toString(), "Skip times",
                    "Skip times: none for episode ${c.args.episodeNumber}",
                    "AniSkip has no community skip times for MAL $malId episode ${c.args.episodeNumber}."
                )
            }
            com.xanyme.app.data.SkipTimes.Fetch.Unreachable ->
                com.xanyme.app.data.Diagnostics.record(
                    c.args.db, "AniSkip", malId.toString(), "Skip times",
                    "Skip times: couldn't reach the service",
                    "The AniSkip lookup for MAL $malId episode ${c.args.episodeNumber} failed or timed out; playback is unaffected."
                )
        }
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(
                playWhenReady: Boolean,
                reason: Int
            ) {
                c.playIntent = playWhenReady
                // Explicit viewer pause/play only.
                if (reason ==
                    androidx.media3.common.Player
                        .PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                ) {
                    c.explicitUserPaused = !playWhenReady
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                c.isPlaying = playing
                if (playing) c.externalParked = false
                if (!playing) {
                    val pos = c.exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = c.exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
                    c.scope.launch { c.persist(pos, dur) }
                }
            }

            override fun onCues(
                cueGroup: androidx.media3.common.text.CueGroup
            ) {
                // Cue proof (1.22.15, row 128): any real cue
                // clears the selected track forever — the
                // heal only ever fires on zero cues.
                if (cueGroup.cues.isNotEmpty()) {
                    playerTextTracks(c.tracks)
                        .firstOrNull { it.selected }
                        ?.let { selectedTrack ->
                            if (c.cueSeenTrackKey != selectedTrack.key) {
                                c.cueSeenTrackKey = selectedTrack.key
                                // Proven proof: this server's
                                // language actually produced
                                // cues — Quality may say so.
                                c.videos.getOrNull(c.currentIndex)
                                    ?.let { link ->
                                        c.recordSubtitleProof(
                                            link,
                                            c.currentEffectiveSubType(
                                                link, c.tracks
                                            ),
                                            selectedTrack
                                                .languageName ?: "",
                                            "proven"
                                        )
                                        if (selectedTrack.external) {
                                            val extIdx =
                                                selectedTrack.format.id
                                                    ?.removePrefix(
                                                        "external:"
                                                    )
                                                    ?.toIntOrNull()
                                            if (extIdx != null) {
                                                c.subtitleFormatProvedKeys =
                                                    c.subtitleFormatProvedKeys +
                                                        "${link.url}|$extIdx"
                                            }
                                        }
                                    }
                            }
                        }
                }
            }

            override fun onTracksChanged(newTracks: Tracks) {
                c.tracks = newTracks
                // The persisted subtitle choice applies once per
                // prepared item AND per text-track set
                // (prepare() resets the key; 1.22.13: a dub
                // stream whose text rendition lands in a later
                // Tracks update re-applies instead of staying
                // subtitle-less — see subtitleApplyKey).
                val link = c.videos.getOrNull(c.currentIndex)
                val itemKey = link?.let { "${it.url}#${c.currentIndex}" }
                val subKey = c.subtitleApplyKey(link, c.currentIndex, newTracks)
                val noTextSelected = newTracks.groups
                    .filter { it.type == C.TRACK_TYPE_TEXT }
                    .none { g ->
                        (0 until g.length).any { g.isTrackSelected(it) }
                    }
                if (subKey != null && (c.appliedSubPrefKey != subKey ||
                    (noTextSelected && c.subPref != "off" &&
                        // Effective-hard suppression, the
                        // same truth applySubtitlePref reads.
                        (link == null ||
                            c.currentEffectiveSubType(
                                link, newTracks
                            ) != "hard") &&
                        newTracks.groups.any { g ->
                            g.type == C.TRACK_TYPE_TEXT &&
                                (0 until g.length).any {
                                    g.isTrackSupported(it)
                                }
                        }))
                ) {
                    if (c.appliedSubPrefKey == subKey) {
                        c.subHealAttempts++
                    } else {
                        c.subHealAttempts = 0
                    }
                    c.appliedSubPrefKey = subKey
                    c.applySubtitlePref(newTracks)
                }
                // Text tracks per play in Diagnostics (row
                // 128): recorded from the stream's own list,
                // before and after the preference lands.
                c.recordTextTracks(newTracks, link)
                // Fast stated-subtitle-file check (content
                // sniff / dead-file fallback); once per file,
                // Off/hard never check.
                link?.let { c.maybeSniffSubtitleFile(it, newTracks) }
                // Explicit audio selection (1.1.8): if the track
                // selector left NOTHING selected in the audio
                // groups — a heuristic miss some muxes trigger —
                // pin the first track of the first audio group
                // ourselves instead of playing in silence. Runs
                // once per prepared item; a viewer's own pick in
                // the settings sheet (an override) is respected
                // because a selected track then exists.
                // Tracks unconditional, preferred waits
                // briefly: re-apply when the audio
                // rendition set grows (a preferred/memory
                // language landing in a later Tracks
                // update still wins); empty groups never
                // mark applied.
                val audioGroupsNow = newTracks.groups
                    .filter { it.type == C.TRACK_TYPE_AUDIO }
                // The key carries label + support, not
                // language alone: a same-language set
                // that gains a supported track (or loses
                // one) is a new set and re-applies.
                val audioKey = itemKey?.let {
                    it + "|intent:" + c.audioIntentRevision +
                        "|" + audioGroupsNow.joinToString(",") { g ->
                        g.mediaTrackGroup.id + ":" + (0 until g.length).joinToString("/") { t ->
                            val fmt = g.getTrackFormat(t)
                            (fmt.language ?: "") + ":" +
                                (fmt.label ?: "") +
                                if (g.isTrackSupported(t)) {
                                    "+"
                                } else {
                                    "-"
                                }
                        }
                    }
                }
                if (audioKey != null &&
                    audioGroupsNow.isNotEmpty() &&
                    c.appliedAudioKey != audioKey
                ) {
                    // NOT claimed here: the key is claimed
                    // at the end only when a supported
                    // audio track is actually selected.
                    // Claiming on the first Tracks update
                    // locked in silence when that update's
                    // tracks were unsupported/unselected
                    // and no later update could heal it.
                    var audioOverrideApplied = false
                    var audioRepreparing = false
                    val audioGroups = audioGroupsNow
                    // Per-show audio memory (1.2.0, hygiene R5)
                    // applies before the pin-first heuristic: the
                    // viewer's remembered choice for THIS show wins.
                    // "ext:<lang>" re-picks the separate-file audio
                    // by language; "lang:<code>" overrides to the
                    // embedded track of that language; "orig" is
                    // the video's own audio (nothing to do).
                    val explicitServerSwitch = c.typedAudioIntent is AudioIntent.ExplicitDub ||
                        c.typedAudioIntent is AudioIntent.ExplicitSub
                    val audioMemory = if (explicitServerSwitch || c.manualAudioThisSession) null
                        else c.showAudioKey?.let { c.prefs.getString(it, null) }
                    var memoryApplied = false
                    var memorySelectedLang: String? = null
                    if (audioMemory != null && audioMemory != "orig") {
                        if (audioMemory.startsWith("ext:") && link != null) {
                            val lang = audioMemory.removePrefix("ext:")
                            val idx = link.audioUrls.indexOfFirst { languageMatches(lang, it.first) }
                            if (idx >= 0 && c.audioPick != idx) {
                                c.audioPick = idx
                                c.mergeFallbackUsed = false; c.mergeHeardRetryUsed = false
                                audioRepreparing = true
                                c.prepare(link, maxOf(c.exoPlayer.currentPosition.coerceAtLeast(0L), c.pendingSeekMs), c.exoPlayer.playWhenReady)
                                memoryApplied = true
                                memorySelectedLang = lang
                            } else if (idx >= 0) {
                                memoryApplied = true
                                memorySelectedLang = lang
                            }
                        } else if (audioMemory.startsWith("lang:")) {
                            val lang = audioMemory.removePrefix("lang:")
                            for (g in audioGroups) {
                                var hit = -1
                                for (t in 0 until g.length) {
                                    val fmt = g.getTrackFormat(t)
                                    // Supported only: pinning an
                                    // unsupported remembered track
                                    // is silence with a claim on
                                    // it; fall through to the
                                    // never-silent pin instead.
                                    if (g.isTrackSupported(t) && (languageMatches(lang, fmt.language) || languageMatches(lang, fmt.label))) {
                                        hit = t
                                        break
                                    }
                                }
                                if (hit >= 0) {
                                    c.exoPlayer.trackSelectionParameters =
                                        c.exoPlayer.trackSelectionParameters.buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                            .setOverrideForType(
                                                TrackSelectionOverride(g.mediaTrackGroup, listOf(hit))
                                            )
                                            .build()
                                    audioOverrideApplied = true
                                    memoryApplied = true
                                    memorySelectedLang = lang
                                    break
                                }
                            }
                        }
                    }
                    // Preferred audio language (1.3.0, C5): only
                    // when this show has NO audio memory at all —
                    // a stored choice for the show (even "orig")
                    // outranks the Settings preference outright.
                    // The source's separate dub files are matched
                    // by the language the source itself named;
                    // embedded tracks by their declared language
                    // or label. No match → the heuristic below,
                    // unchanged. A merged dub that turns out
                    // unplayable still falls back to the video's
                    // own audio on its own (the 1.1.6 machinery),
                    // so preferring a dub at start is safe.
                    var prefApplied = false
                    var prefSelectedLang: String? = null
                    // The intent's recorded audio is per-show
                    // memory too: it leads when the per-show
                    // key has none, and a remembered "orig"
                    // blocks the Settings preference outright
                    // (failover/FORCE_HLS re-prepares land
                    // here and must re-apply, never erase).
                    val wantedAudioLang =
                        wantedAudioLanguage(
                            c.manualAudioThisSession,
                            c.manualAudioLang,
                            c.playbackIntent?.audioLang,
                            c.prefAudioLang,
                            c.typedAudioIntent
                        )
                    if (!memoryApplied &&
                        (audioMemory == null ||
                            c.manualAudioThisSession) &&
                        wantedAudioLang.isNotBlank() &&
                        link != null
                    ) {
                        val extIdx = link.audioUrls
                            .indexOfFirst { languageMatches(wantedAudioLang, it.first) }
                        if (extIdx >= 0) {
                            if (c.audioPick != extIdx) {
                                c.audioPick = extIdx
                                c.mergeFallbackUsed = false; c.mergeHeardRetryUsed = false
                                audioRepreparing = true
                                c.prepare(link, maxOf(c.exoPlayer.currentPosition.coerceAtLeast(0L), c.pendingSeekMs), c.exoPlayer.playWhenReady)
                            }
                            prefApplied = true
                            prefSelectedLang =
                                link.audioUrls[extIdx].first
                        } else {
                            for (g in audioGroups) {
                                var hit = -1
                                for (t in 0 until g.length) {
                                    val fmt = g.getTrackFormat(t)
                                    // Supported only, as memory
                                    // above: an unsupported
                                    // preferred track must not
                                    // claim the item silent.
                                    if (g.isTrackSupported(t) &&
                                        (languageMatches(wantedAudioLang, fmt.language) ||
                                            languageMatches(wantedAudioLang, fmt.label))
                                    ) {
                                        hit = t
                                        break
                                    }
                                }
                                if (hit >= 0) {
                                    c.exoPlayer.trackSelectionParameters =
                                        c.exoPlayer.trackSelectionParameters.buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                            .setOverrideForType(
                                                TrackSelectionOverride(g.mediaTrackGroup, listOf(hit))
                                            )
                                            .build()
                                    audioOverrideApplied = true
                                    prefApplied = true
                                    prefSelectedLang =
                                        g.getTrackFormat(hit).language
                                            ?: g.getTrackFormat(hit).label
                                    break
                                }
                            }
                        }
                    }
                    // Manual "original" re-apply (second-
                    // review P2): after a reattach the
                    // stale override is cleared, so pin
                    // the original embedded track by name
                    // again — the selector's auto pick
                    // must not land on a dub the viewer
                    // already refused by hand.
                    if (!memoryApplied && !prefApplied &&
                        c.manualAudioThisSession &&
                        c.manualAudioLang == "orig" &&
                        c.audioPick < 0
                    ) {
                        val embedded = mutableListOf<
                            Triple<Tracks.Group, Int, String>>()
                        var selectedPos = -1
                        for (g in audioGroups) {
                            for (t in 0 until g.length) {
                                if (!g.isTrackSupported(t)) {
                                    continue
                                }
                                val fmt = g.getTrackFormat(t)
                                if (g.isTrackSelected(t)) {
                                    selectedPos = embedded.size
                                }
                                embedded += Triple(
                                    g, t,
                                    listOfNotNull(
                                        fmt.language, fmt.label
                                    ).joinToString(" ")
                                )
                            }
                        }
                        val pos = originalAudioPickIndex(
                            embedded.map { it.third }
                        )
                        if (pos >= 0 && pos != selectedPos) {
                            val (g, t, _) = embedded[pos]
                            audioOverrideApplied = true
                            c.exoPlayer.trackSelectionParameters =
                                c.exoPlayer
                                    .trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(
                                        C.TRACK_TYPE_AUDIO, false
                                    )
                                    .setOverrideForType(
                                        TrackSelectionOverride(
                                            g.mediaTrackGroup,
                                            listOf(t)
                                        )
                                    )
                                    .build()
                        }
                    }
                    // Server-label intent (fresh-review fix,
                    // label = playback): a picked Dub server
                    // plays its dub track, a picked Soft/Hard
                    // server returns to the original audio.
                    // Precedence: a manual Audio-menu pick
                    // this session and per-show memory /
                    // preferred language win over the
                    // Soft/Hard return; an explicit Dub pick
                    // still beats an "orig" memory. Consumed
                    // once per prepared item; re-prepare paths
                    // clear it first so it can never loop.
                    var intentApplied = false
                    val intent = c.serverAudioIntent
                    if (intent != null && link != null) {
                        val embedded = mutableListOf<
                            Triple<Tracks.Group, Int, String>>()
                        val embeddedSelected = mutableSetOf<Int>()
                        for (g in audioGroups) {
                            for (t in 0 until g.length) {
                                if (!g.isTrackSupported(t)) continue
                                val fmt = g.getTrackFormat(t)
                                if (g.isTrackSelected(t)) {
                                    embeddedSelected += embedded.size
                                }
                                embedded += Triple(
                                    g, t,
                                    listOfNotNull(fmt.language, fmt.label)
                                        .joinToString(" ")
                                )
                            }
                        }
                        fun overrideEmbedded(pos: Int) {
                            val (g, t, _) = embedded[pos]
                            audioOverrideApplied = true
                            c.exoPlayer.trackSelectionParameters =
                                c.exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(
                                        C.TRACK_TYPE_AUDIO, false
                                    )
                                    .setOverrideForType(
                                        TrackSelectionOverride(
                                            g.mediaTrackGroup, listOf(t)
                                        )
                                    )
                                    .build()
                        }
                        val preferredLangs = listOfNotNull(
                            c.manualAudioLang?.takeIf { it != "orig" },
                            audioMemory
                                ?.removePrefix("ext:")
                                ?.removePrefix("lang:")
                                ?.takeIf {
                                    it.isNotBlank() && it != "orig"
                                },
                            c.prefAudioLang.takeIf { it.isNotBlank() }
                        )
                        val memoryOrPrefLang =
                            memorySelectedLang ?: prefSelectedLang
                        val memoryOrPrefIsDub = memoryOrPrefLang
                            ?.let { audioTrackIsDub(it) } == true
                        when (intent) {
                            "dub" -> {
                                val extDubPlaying = c.audioPick >= 0 &&
                                    link.audioUrls
                                        .getOrNull(c.audioPick)
                                        ?.let { audioTrackIsDub(it.first) } ==
                                    true
                                if (extDubPlaying || memoryOrPrefIsDub) {
                                    intentApplied = true
                                } else {
                                    val extIdx = dubAudioPickIndex(
                                        link.audioUrls.map { it.first },
                                        preferredLangs
                                    )
                                    if (extIdx >= 0) {
                                        if (c.audioPick != extIdx) {
                                            c.audioPick = extIdx
                                            c.mergeFallbackUsed = false; c.mergeHeardRetryUsed = false
                                            c.serverAudioIntent = null
                                            audioRepreparing = true
                                            c.prepare(
                                                link,
                                                maxOf(
                                                    c.exoPlayer
                                                        .currentPosition
                                                        .coerceAtLeast(0L),
                                                    c.pendingSeekMs
                                                ),
                                                c.exoPlayer.playWhenReady
                                            )
                                        }
                                        intentApplied = true
                                    } else {
                                        val pos = dubAudioPickIndex(
                                            embedded.map { it.third },
                                            preferredLangs
                                        )
                                        if (pos >= 0) {
                                            overrideEmbedded(pos)
                                            intentApplied = true
                                        }
                                    }
                                }
                            }
                            "original" -> when {
                                c.manualAudioThisSession -> {
                                    val manual = c.manualAudioLang
                                    if (manual != null &&
                                        manual != "orig" &&
                                        c.audioPick < 0
                                    ) {
                                        val pos = embedded
                                            .indexOfFirst {
                                                languageMatches(
                                                    manual, it.third
                                                )
                                            }
                                        if (pos >= 0) {
                                            overrideEmbedded(pos)
                                            intentApplied = true
                                        }
                                    } else if (manual == "orig") {
                                        val pos =
                                            originalAudioPickIndex(
                                                embedded.map { it.third }
                                            )
                                        if (pos >= 0) {
                                            overrideEmbedded(pos)
                                            intentApplied = true
                                        }
                                    } else {
                                        // Manual separate-file dub
                                        // preserved by language at
                                        // pick time.
                                        intentApplied = c.audioPick >= 0
                                    }
                                }
                                memoryApplied || prefApplied -> {
                                    // Per-show memory / preferred
                                    // language wins over the
                                    // Soft/Hard return.
                                    intentApplied = true
                                }
                                c.audioPick >= 0 && embedded.size > 1 -> {
                                    c.audioPick = -1
                                    c.serverAudioIntent = null
                                    audioRepreparing = true
                                    c.prepare(
                                        link,
                                        maxOf(
                                            c.exoPlayer.currentPosition
                                                .coerceAtLeast(0L),
                                            c.pendingSeekMs
                                        ),
                                        c.exoPlayer.playWhenReady
                                    )
                                    intentApplied = true
                                }
                                c.audioPick >= 0 -> {
                                    // Separate audio is the only
                                    // audio: keep it, never silent.
                                    intentApplied = true
                                }
                                else -> {
                                    // Selector landed on a dub
                                    // track by default: return
                                    // to the named original.
                                    val pos = originalAudioPickIndex(
                                        embedded.map { it.third }
                                    )
                                    val selectedIsDub =
                                        embeddedSelected.any {
                                            audioTrackIsDub(
                                                embedded[it].third
                                            )
                                        }
                                    if (pos >= 0 && selectedIsDub) {
                                        overrideEmbedded(pos)
                                        intentApplied = true
                                    }
                                }
                            }
                        }
                        if (c.serverAudioIntent == intent) {
                            c.serverAudioIntent = null
                        }
                    }
                    // Exactly one sound at start (owner:
                    // AnimeX/AniSnatch): none selected
                    // pins the first supported track —
                    // never silence, whatever memory /
                    // preference / intent applied — and
                    // several selected (merged separate
                    // audio beside the video's own)
                    // collapses to one, the picked
                    // separate file winning when merged.
                    val selectedAudio = mutableListOf<
                        Pair<Tracks.Group, Int>>()
                    for (g in audioGroups) {
                        for (t in 0 until g.length) {
                            if (g.isTrackSelected(t)) {
                                selectedAudio += g to t
                            }
                        }
                    }
                    // Never silent: no SUPPORTED track
                    // selected (none selected, or only an
                    // unsupported one) pins the first
                    // supported track. This includes the
                    // merged-separate-file shape
                    // (audioPick >= 0) when the merged
                    // track is absent/unsupported in this
                    // item — the old audioPick gate assumed
                    // the merged file would land and left
                    // those servers silent. Gated strictly
                    // behind nothing-supported-selected,
                    // and never over an override or a
                    // re-prepare this same pass just made
                    // (memory / preference / Dub intent /
                    // manual original all land first; the
                    // next Tracks update then claims).
                    val supportedSelected = selectedAudio
                        .any { (g, t) -> g.isTrackSupported(t) }
                    if (!supportedSelected &&
                        !audioOverrideApplied &&
                        !audioRepreparing
                    ) {
                        // A merged separate file that DID
                        // land supported (just unselected)
                        // wins the pin by its language —
                        // Dub intent is never traded for
                        // the embedded track when the dub
                        // itself can play.
                        val mergedLang = if (c.audioPick >= 0) {
                            link?.audioUrls
                                ?.getOrNull(c.audioPick)?.first
                        } else {
                            null
                        }
                        val supportedTracks = audioGroups
                            .flatMap { g ->
                                (0 until g.length)
                                    .filter {
                                        g.isTrackSupported(it)
                                    }.map { g to it }
                            }
                        val firstSupported = supportedTracks
                            .firstOrNull { (g, t) ->
                                mergedLang != null &&
                                    (languageMatches(
                                        mergedLang,
                                        g.getTrackFormat(t)
                                            .language
                                    ) || languageMatches(
                                        mergedLang,
                                        g.getTrackFormat(t).label
                                    ))
                            } ?: supportedTracks.firstOrNull()
                        if (firstSupported != null) {
                            c.exoPlayer.trackSelectionParameters =
                                c.exoPlayer.trackSelectionParameters.buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                    .setOverrideForType(
                                        TrackSelectionOverride(
                                            firstSupported.first.mediaTrackGroup,
                                            listOf(firstSupported.second)
                                        )
                                    )
                                    .build()
                            val pinnedMerged = mergedLang !=
                                null && (languageMatches(
                                    mergedLang,
                                    firstSupported.first
                                        .getTrackFormat(
                                            firstSupported.second
                                        ).language
                                ) || languageMatches(
                                    mergedLang,
                                    firstSupported.first
                                        .getTrackFormat(
                                            firstSupported.second
                                        ).label
                                ))
                            if (c.audioPick >= 0 &&
                                !pinnedMerged
                            ) {
                                c.playerNote =
                                    "That audio didn't load — " +
                                        "playing the video's " +
                                        "own audio"
                            }
                        }
                    } else if (selectedAudio.size > 1) {
                        val mergedLang = if (c.audioPick >= 0) {
                            link?.audioUrls
                                ?.getOrNull(c.audioPick)?.first
                        } else {
                            null
                        }
                        val keep = selectedAudio
                            .firstOrNull { (g, t) ->
                                g.isTrackSupported(t) &&
                                    mergedLang != null &&
                                    (languageMatches(
                                        mergedLang,
                                        g.getTrackFormat(t).language
                                    ) || languageMatches(
                                        mergedLang,
                                        g.getTrackFormat(t).label
                                    ))
                            } ?: selectedAudio.firstOrNull {
                                (g, t) -> g.isTrackSupported(t)
                            } ?: selectedAudio.first()
                        c.exoPlayer.trackSelectionParameters =
                            c.exoPlayer.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                .setOverrideForType(
                                    TrackSelectionOverride(
                                        keep.first.mediaTrackGroup,
                                        listOf(keep.second)
                                    )
                                )
                                .build()
                    }
                    // Claim only on a supported selected
                    // track in THIS snapshot. A pin /
                    // override / re-prepare above lands
                    // in the next Tracks update, which
                    // re-runs this block and claims then;
                    // an unsupported-only set stays
                    // unclaimed so a later supported
                    // arrival can still heal it.
                    // A re-prepare this pass reset the
                    // key for the NEW item — never
                    // re-claim the old item's key over
                    // it, or the merged item's own
                    // application would be skipped.
                    if (supportedSelected &&
                        !audioRepreparing
                    ) {
                        c.appliedAudioKey = audioKey
                    }
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                // A deliberate seek is the new truth
                // (P0, 1.22.42): seeking back — while a
                // resume seek is pending OR long after
                // it landed — updates the carried place
                // and the paused display at once, so
                // neither the ticker nor an external
                // handoff can undo the viewer's seek
                // with the old carried place.
                if (reason ==
                    Player.DISCONTINUITY_REASON_SEEK
                ) {
                    if (c.pendingSeekMs > 0L &&
                        kotlin.math.abs(
                            newPosition.positionMs -
                                c.pendingSeekMs
                        ) > 2_000L
                    ) {
                        c.pendingSeekMs = 0L
                    }
                    c.carriedPlaceMs =
                        newPosition.positionMs
                            .coerceAtLeast(0L)
                    c.positionMs = c.carriedPlaceMs
                }
            }

            override fun onRenderedFirstFrame() {
                // Patch B: the picture actually arrived —
                // clear the black-stream watchdog and
                // record prepare->first-frame + buffering
                // ms in Diagnostics (evidence for any
                // future cap talk; caps unchanged).
                if (c.firstFrameRendered) return
                c.firstFrameRendered = true
                if (c.manualPickLabel.isNotBlank()) {
                    val playingLink =
                        c.videos.getOrNull(c.currentIndex)
                    c.pickOutcome = if (playingLink != null &&
                        playingLink.url == c.manualPickUrl
                    ) {
                        "Playing " + c.manualPickLabel
                    } else {
                        // Failover landed elsewhere:
                        // say so, never claim the
                        // tapped server played.
                        c.manualPickLabel +
                            " didn't play — switched " +
                            "to another server"
                    }
                    c.manualPickLabel = ""
                    c.manualPickUrl = ""
                }
                c.watchdogState = c.watchdogState.onFirstFrame(
                    android.os.SystemClock.elapsedRealtime(),
                    c.exoPlayer.currentPosition.coerceAtLeast(0L))
                // Engine signal (1.23.22): first frame
                // with its buffered-ahead media releases
                // the behind-playback drain early and
                // closes the play-attempt record.
                if (!c.args.localMode &&
                    c.servingSourceId != 0L &&
                    c.servingEpisodeUrl.isNotBlank()
                ) {
                    val playingLink =
                        c.videos.getOrNull(c.currentIndex)
                    ExtensionBridge.noteFirstFrame(
                        c.servingSourceId,
                        c.servingEpisodeUrl,
                        bufferedAheadMs = (
                            c.exoPlayer.bufferedPosition -
                                c.exoPlayer.currentPosition
                            ).coerceAtLeast(0L),
                        serverLabel = playingLink?.let {
                            videoLinkServerName(it)
                                .ifBlank { it.hoster.name }
                        }.orEmpty(),
                        height = playingLink
                            ?.masterPinHeight
                            ?: playingLink?.let {
                                videoLinkResolution(it)
                            },
                        fromDrain = playingLink
                            ?.fromDrain == true,
                        slotId = playingLink?.hoster
                            ?.slotId.orEmpty()
                    )
                }
                // Patch A: successful play — persist the
                // last-played identity for instant Resume.
                c.recordLastPlayedOnFirstFrame()
                val nowMs =
                    android.os.SystemClock.elapsedRealtime()
                val prepareToFirstFrameMs =
                    if (c.firstFramePrepareAtMs > 0L) {
                        nowMs - c.firstFramePrepareAtMs
                    } else {
                        -1L
                    }
                val bufferingMs = c.bufferingAccumMs +
                    if (c.bufferingSinceMs > 0L) {
                        nowMs - c.bufferingSinceMs
                    } else {
                        0L
                    }
                c.scope.launch {
                    com.xanyme.app.data.Diagnostics.record(
                        c.args.db,
                        c.activeSourceName ?: "Unknown source",
                        "",
                        "Playing the stream",
                        "First frame rendered",
                        "prepare->first-frame " +
                            "${prepareToFirstFrameMs}ms, " +
                            "buffering ${bufferingMs}ms"
                    )
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                // Patch B buffering evidence: accumulate
                // STATE_BUFFERING spans since prepare.
                val bufferingNow =
                    state == Player.STATE_BUFFERING
                if (bufferingNow && c.bufferingSinceMs == 0L) {
                    c.bufferingSinceMs =
                        android.os.SystemClock
                            .elapsedRealtime()
                } else if (!bufferingNow &&
                    c.bufferingSinceMs > 0L
                ) {
                    c.bufferingAccumMs +=
                        android.os.SystemClock
                            .elapsedRealtime() -
                            c.bufferingSinceMs
                    c.bufferingSinceMs = 0L
                }
                c.buffering = bufferingNow
                if (state == Player.STATE_READY) {
                    // Ready clears the spinner outright,
                    // whatever road prepared this link.
                    c.buffering = false
                    // A FORCE_HLS retry that reached ready
                    // PROVED the hidden playlist: learn
                    // its host+shape so the next episode
                    // types HLS up front — no failed first
                    // attempt, no probe. Local files teach
                    // nothing.
                    if (!c.args.localMode &&
                        c.preparedMimeOverride ==
                        com.xanyme.app.data.StreamTyping
                            .MimeOverride.FORCE_HLS &&
                        c.preparedLinkUrl.isNotBlank()
                    ) {
                        com.xanyme.app.data.StreamTyping
                            .learnHls(c.preparedLinkUrl)
                    }
                    // Clear ALWAYS at ready (reviewer
                    // fix): a <=5 s pending place used
                    // to survive and later win over the
                    // live head in external handoff /
                    // source-switch capture.
                    val target = c.pendingSeekMs
                    c.pendingSeekMs = 0L
                    if (target > 5_000) {
                        val dur = c.exoPlayer.duration
                        if (dur == C.TIME_UNSET ||
                            target < dur - 30_000
                        ) {
                            c.exoPlayer.seekTo(target)
                        }
                    }
                }
                if (state == Player.STATE_ENDED) {
                    c.scope.launch {
                        val pos = c.exoPlayer.currentPosition.coerceAtLeast(0L)
                        val dur = c.exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: pos
                        c.persist(pos, dur)
                        c.markWatched()
                        // Delete watched downloads (Round 1): at
                        // episode END — never at the 92% mark,
                        // which would break the last stretch of
                        // a downloaded file still playing.
                        c.args.mediaId?.let { mid ->
                            com.xanyme.app.data.DownloadEngine
                                .deleteWatchedIfEnabled(c.context, mid, c.args.episodeNumber)
                        }
                    }
                    // Sleep timer (1.16.0): "End of episode" is
                    // honoured at this same choke point — pause
                    // here instead of offering or auto-playing
                    // the next episode, say so in the plain note,
                    // and clear the flag.
                    if (c.sleepAtEpisodeEnd) {
                        c.sleepAtEpisodeEnd = false
                        c.exoPlayer.pause()
                        c.playerNote = "Sleep timer — playback paused"
                        c.controlsVisible = true
                    } else if (c.prefAutoplayNext &&
                        c.args.onNext != null
                    ) {
                        // Auto-next ON = direct play (owner
                        // 1.22.39: the card asked Play-next-
                        // or-Back despite auto-next on).
                        // No prompt, no countdown — a clear
                        // note, then the next episode. The
                        // persist above already launched;
                        // NonCancellable keeps watched/
                        // history safe across navigation.
                        if (!c.nextFired) {
                            c.nextFired = true
                            c.playerNote =
                                "Next episode — playing now"
                            c.scope.launch {
                                kotlinx.coroutines
                                    .withContext(
                                        kotlinx.coroutines
                                            .NonCancellable
                                    ) {
                                        val pos = c.exoPlayer
                                            .currentPosition
                                            .coerceAtLeast(0L)
                                        val dur = c.exoPlayer
                                            .duration
                                            .takeIf {
                                                it != C.TIME_UNSET
                                            }
                                            ?.coerceAtLeast(0L)
                                            ?: pos
                                        c.persist(pos, dur)
                                        c.markWatched()
                                    }
                                c.args.onNext?.invoke()
                            }
                        }
                    } else if (c.args.onNext != null && !c.settingsOpen) {
                        // Auto-next OFF: the card is a plain
                        // stopped offer (Play now / Back),
                        // never advances on its own.
                        c.nextCardStopped = true
                        c.nextCountdown = 10
                        c.nextCardVisible = true
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // The full cause chain is logged and saved to
                // Diagnostics (1.1.9); the TV gets plain words.
                // (1.1.7 showed the chain itself so the owner could
                // report it — the Diagnostics screen is that
                // reporting path now, without raw text on screen.)
                val chain = "${error.errorCodeName}\n${error.fullReason()}"
                android.util.Log.e("XanymePlayer", "Playback error: $chain")
                // The spinner belongs to a live prepare:
                // clear it here; any retry/failover branch
                // below re-prepares and raises it again,
                // and the final error view never spins.
                c.buffering = false
                if (c.sourceSwitching) {
                    // The OLD stream died while the viewer's
                    // pick resolves: hold the error; the
                    // switch's success discards it, its
                    // failure walks it (walkDeferredStreamError).
                    c.deferredStreamError = chain
                    return
                }
                val failedLink = c.videos.getOrNull(c.currentIndex)
                val containerUnsupported =
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                        chain.contains("UnrecognizedInputFormat")
                // Was this attempt typed as HLS by a learned
                // shape (AUTO) or the silent retry itself?
                // A FORMAT failure then disproves the lesson:
                // evict it before any branch reads it, so a
                // wrong shape costs one silent untyped retry
                // (below), never a stuck retype. Network /
                // decoder failures prove nothing about the
                // typing and keep the lesson.
                val failedWasLearnedHls = failedLink != null &&
                    c.preparedLinkUrl == failedLink.url &&
                    c.preparedMimeOverride ==
                    com.xanyme.app.data.StreamTyping
                        .MimeOverride.AUTO &&
                    com.xanyme.app.data.StreamTyping
                        .isLearnedHls(failedLink.url)
                val formatFailure = containerUnsupported ||
                    error.errorCode ==
                    PlaybackException
                        .ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
                    error.errorCode ==
                    PlaybackException
                        .ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
                if (formatFailure && failedLink != null &&
                    c.preparedLinkUrl == failedLink.url &&
                    (failedWasLearnedHls ||
                        c.preparedMimeOverride ==
                        com.xanyme.app.data.StreamTyping
                            .MimeOverride.FORCE_HLS)
                ) {
                    com.xanyme.app.data.StreamTyping
                        .forgetHls(failedLink.url)
                }
                fun httpResponseCodeOf(t: Throwable?): Int? {
                    var cur = t
                    while (cur != null) {
                        if (cur is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) return cur.responseCode
                        cur = cur.cause
                    }
                    return null
                }
                val streamHttpCode = httpResponseCodeOf(error.cause) ?: httpResponseCodeOf(error)
                // 401/403 recovery gate (1.23.33):
                // structured code first, message
                // text only as fallback — Media3's
                // code often rides with no "HTTP
                // 403" words in the chain.
                val isHttpAuthFailure =
                    com.xanyme.app.data.Diagnostics
                        .isHttpAuthFailure(
                            streamHttpCode, chain
                        )
                val isStreamRateLimited = streamHttpCode == 429 ||
                    com.xanyme.app.data.SourceRateGate.isRateLimited(error)
                if (c.manualPickLabel.isNotBlank() &&
                    failedLink != null &&
                    failedLink.url == c.manualPickUrl
                ) {
                    // The tapped server/quality failed
                    // before its first frame: name why
                    // in-panel. Expectation stays until
                    // a first frame settles it, so a
                    // same-link retry that plays still
                    // confirms Playing.
                    c.pickOutcome = tapFailureOutcome(
                        c.manualPickLabel, chain,
                        streamHttpCode
                    )
                }
                when {
                    !c.args.localMode && isStreamRateLimited -> {
                        c.stopLoadAllAndDrain()
                        c.detailsStoppedKey =
                            "${c.servingSourceId}|" +
                                c.servingEpisodeUrl
                        c.watchdogState = c.watchdogState.copy(
                            phase = WatchdogPhase.TERMINAL_FAILED, actionInFlight = false)
                        c.buffering = false; c.loading = false
                        c.streamError = "This server asked us to wait (HTTP 429) — wait a moment or pick another server in Quality."
                        c.showSourceOffer = c.args.nextSourceLoader != null
                    }
                    // Local mode (1.16.0): a downloaded file that
                    // fails has no ladder to climb — no other
                    // link, no other source, nothing a retry
                    // chain could change. The failure is saved to
                    // Diagnostics and the plain error view shows,
                    // with its own Retry re-preparing the file.
                    c.args.localMode -> {
                        c.scope.launch {
                            com.xanyme.app.data.Diagnostics.record(
                                c.args.db, c.activeSourceName ?: "Downloads", "",
                                "Playing the downloaded file",
                                com.xanyme.app.data.plainStreamHeadline(chain), chain
                            )
                        }
                        c.streamError = com.xanyme.app.data.plainStreamHeadline(chain)
                        c.showSourceOffer = false
                    }
                    // A merged separate-audio item that dies retries
                    // ONCE as the plain video — a bad dub file (dead
                    // host, unusable URL) must never kill the whole
                    // episode (the 1.1.6 breakage).
                    c.audioPick >= 0 && !c.mergeHeardRetryUsed && failedLink != null && c.firstFrameRendered && c.exoPlayer.currentPosition > c.carriedPlaceMs + 3_000L && !containerUnsupported -> {
                        // Audio was heard and playback
                        // advanced: warning/fallback
                        // would be false. Retry the
                        // same merged link once here.
                        c.mergeHeardRetryUsed = true
                        c.prepare(
                            failedLink,
                            c.exoPlayer.currentPosition
                                .coerceAtLeast(0L),
                            true
                        )
                    }
                    c.audioPick >= 0 && !c.mergeFallbackUsed && !containerUnsupported && error.errorCode != PlaybackException.ERROR_CODE_DECODER_INIT_FAILED && error.errorCode != PlaybackException.ERROR_CODE_DECODING_FAILED -> {
                        c.mergeFallbackUsed = true
                        val nextAudio = failedLink?.audioUrls?.indices
                            ?.firstOrNull { it != c.audioPick }
                        if (nextAudio != null && failedLink != null) {
                            c.audioPick = nextAudio
                            c.playerNote = "That audio track wouldn't play — trying another audio track."
                            c.prepare(failedLink, c.exoPlayer.currentPosition.coerceAtLeast(0L), true)
                        } else {
                        c.serverAudioIntent = null
                        c.audioPick = -1
                        c.playerNote = "Those audio tracks wouldn't play — trying the video's own audio."
                        if (failedLink != null) {
                            c.prepare(failedLink, c.exoPlayer.currentPosition.coerceAtLeast(0L), true)
                        } else {
                            c.scope.launch {
                                com.xanyme.app.data.Diagnostics.record(
                                    c.args.db, c.activeSourceName ?: "Unknown source", "",
                                    "Playing the stream",
                                    com.xanyme.app.data.plainStreamHeadline(chain), chain
                                )
                            }
                            c.streamError = com.xanyme.app.data.plainStreamHeadline(chain)
                        }
                        }
                    }
                    // Universal stream sniff: when a link's format
                    // is unrecognized, probe its first 4 KB + Content-Type
                    // so extension-less or lying-extension HLS/DASH/SS links
                    // retry with the exact right Media3 source before guessing.
                    containerUnsupported && failedLink != null &&
                        c.streamSniffRetriedIndex != c.currentIndex &&
                        (failedLink.url.startsWith("http://", true) ||
                            failedLink.url.startsWith("https://", true)) -> {
                        c.streamSniffRetriedIndex = c.currentIndex
                        c.buffering = true
                        val targetIdx = c.currentIndex
                        val sniffGen = c.sourceGeneration
                        val targetUrl = failedLink.url
                        val resumeAt = c.positionMs
                        val origHeaders =
                            sanitiseStreamHeaders(
                                streamHeadersFor(failedLink)
                            )
                        val autoMime = com.xanyme.app.data.StreamTyping.mimeFor(
                            targetUrl,
                            com.xanyme.app.data.StreamTyping.MimeOverride.AUTO
                        )
                        c.scope.launch {
                            val head = withContext(Dispatchers.IO) {
                                fetchStreamHeadDetailed(targetUrl, origHeaders)
                            }
                            if (sniffGen != c.sourceGeneration ||
                                c.currentIndex != targetIdx ||
                                c.videos.getOrNull(c.currentIndex)?.url != targetUrl
                            ) {
                                return@launch
                            }
                            if (head?.httpCode == 429) {
                                c.buffering = false
                                c.watchdogState = c.watchdogState.copy(
                                    phase = WatchdogPhase.TERMINAL_FAILED, actionInFlight = false)
                                c.streamError = "This server asked us to wait (HTTP 429) — pick another server in Quality."
                                return@launch
                            }
                            val sniffed = head?.let {
                                com.xanyme.app.data.StreamTyping.sniffStreamMime(it.bytes, it.contentType)
                            }
                            val isHtml = head != null &&
                                com.xanyme.app.data.StreamTyping.looksLikeHtmlOrError(head.bytes, head.contentType)
                            val useFb = head?.usedFallbackHeaders == true
                            val canFallbackHeaders =
                                c.headerRetriedIndex != targetIdx &&
                                    fallbackStreamHeadersFor(origHeaders).size != origHeaders.size
                            val nextOverride = when {
                                sniffed == MimeTypes.APPLICATION_MPD &&
                                    (autoMime != MimeTypes.APPLICATION_MPD || useFb) ->
                                    com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_DASH
                                sniffed == MimeTypes.APPLICATION_SS &&
                                    (autoMime != MimeTypes.APPLICATION_SS || useFb) ->
                                    com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_SS
                                sniffed == MimeTypes.APPLICATION_M3U8 &&
                                    c.hlsRetriedIndex != targetIdx -> {
                                    c.hlsRetriedIndex = targetIdx
                                    com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_HLS
                                }
                                useFb && c.headerRetriedIndex != targetIdx -> {
                                    c.headerRetriedIndex = targetIdx
                                    com.xanyme.app.data.StreamTyping.MimeOverride.AUTO
                                }
                                isHtml && canFallbackHeaders -> {
                                    c.headerRetriedIndex = targetIdx
                                    com.xanyme.app.data.StreamTyping.MimeOverride.AUTO
                                }
                                !isHtml && c.hlsRetriedIndex != targetIdx &&
                                    com.xanyme.app.data.StreamTyping
                                        .hiddenHlsRetryEligible(targetUrl) -> {
                                    c.hlsRetriedIndex = targetIdx
                                    com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_HLS
                                }
                                formatFailure && failedWasLearnedHls &&
                                    c.untypedRetriedIndex != targetIdx -> {
                                    c.untypedRetriedIndex = targetIdx
                                    com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_UNTYPED
                                }
                                c.untypedRetriedIndex != targetIdx &&
                                    com.xanyme.app.data.StreamTyping.explicitMime(targetUrl) != null -> {
                                    c.untypedRetriedIndex = targetIdx
                                    com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_UNTYPED
                                }
                                else -> null
                            }
                            // Per-link budget (1.23.33):
                            // a different link (or a
                            // fresh resolve generation)
                            // re-arms its own two.
                            val retryKey =
                                "$sniffGen|$targetIdx|" +
                                    targetUrl
                            if (c.sameLinkRetryKey !=
                                retryKey
                            ) {
                                c.sameLinkRetryKey = retryKey
                                c.sameLinkRetryCount = 0
                            }
                            if (nextOverride != null && c.sameLinkRetryCount < 2) {
                                c.sameLinkRetryCount++
                                val retryWithFb = useFb || (isHtml && canFallbackHeaders)
                                if (retryWithFb) c.headerRetriedIndex = targetIdx
                                c.prepare(
                                    failedLink,
                                    resumeAt,
                                    true,
                                    nextOverride,
                                    useFallbackHeaders = retryWithFb,
                                    headerOverride =
                                        head?.winningHeaders
                                )
                            } else if (c.nextFailoverIndex() != null) {
                                val prevDubLang = failedLink.audioUrls
                                    .map { it.first }
                                    .elementAtOrNull(c.audioPick)
                                val nextIdx = c.nextFailoverIndex()!!
                                c.currentIndex = nextIdx
                                c.mergeFallbackUsed = false; c.mergeHeardRetryUsed = false
                                c.applyServerAudioIntent(c.videos[nextIdx], prevDubLang)
                                c.playerNote = failoverNote(
                                    failedLink, c.videos[nextIdx],
                                    fromType = c.effectiveTypeForLink(failedLink),
                                    toType = c.effectiveTypeForLink(c.videos[nextIdx])
                                )
                                c.prepare(c.videos[nextIdx], resumeAt, true)
                            } else {
                                c.scope.launch {
                                    com.xanyme.app.data.Diagnostics.record(
                                        c.args.db, c.activeSourceName ?: "Unknown source", "",
                                        "Playing the stream",
                                        com.xanyme.app.data.plainStreamHeadline(chain), chain
                                    )
                                }
                                c.buffering = false
                                c.handleStall(blackStream = !c.firstFrameRendered)
                            }
                        }
                    }
                    // The bytes defeated the extractors and this
                    // link was NOT already typed as HLS: retry the
                    // SAME link typed as HLS before walking away
                    // from it (1.1.9 — the recovery the convicted
                    // diagnosis prescribes for playlist-shaped
                    // streams whose URLs don't declare it).
                    containerUnsupported && failedLink != null &&
                        c.hlsRetriedIndex != c.currentIndex &&
                        com.xanyme.app.data.StreamTyping
                            .hiddenHlsRetryEligible(
                                failedLink.url
                            ) -> {
                        // Silent: a hidden playlist is our
                        // typing miss, not a viewer fault —
                        // no scary banner, just the spinner
                        // prepare() raises, then ready
                        // learns the shape. The remembered
                        // audio/quality/subtitle intent is
                        // untouched; prepare re-applies it.
                        c.hlsRetriedIndex = c.currentIndex
                        c.prepare(
                            failedLink, c.positionMs, true,
                            com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_HLS
                        )
                    }
                    // The reverse for a LEARNED shape: it was
                    // typed HLS up front and the bytes say
                    // otherwise — the lesson was just evicted
                    // above; retry the same link untyped
                    // once, silently, before walking away.
                    formatFailure && failedLink != null &&
                        failedWasLearnedHls &&
                        c.untypedRetriedIndex != c.currentIndex -> {
                        c.untypedRetriedIndex = c.currentIndex
                        c.prepare(
                            failedLink, c.positionMs, true,
                            com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_UNTYPED
                        )
                    }
                    // The reverse: the link DECLARED a format (its
                    // URL names .m3u8/.mpd) and the typed source
                    // still couldn't read it — retry once untyped,
                    // in case the declaration was the lie.
                    formatFailure && failedLink != null &&
                        c.untypedRetriedIndex != c.currentIndex -> {
                        c.untypedRetriedIndex = c.currentIndex
                        // Silent, same as the hidden-HLS
                        // retry: typing recovery is ours to
                        // absorb, not a banner to read.
                        c.prepare(
                            failedLink, c.positionMs, true,
                            com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_UNTYPED
                        )
                    }
                    // Universal HTTP 403 header recovery: some CDNs refuse
                    // playback when sent a foreign Referer/Origin header.
                    // Try once without Referer/Origin before moving on.
                    failedLink != null &&
                        c.headerRetriedIndex != c.currentIndex &&
                        isHttpAuthFailure &&
                        // Compare sanitised both sides
                        // (1.23.33): a difference only
                        // in stripped names is no
                        // difference at prepare.
                        sanitiseStreamHeaders(
                            fallbackStreamHeadersFor(
                                streamHeadersFor(failedLink)
                            )
                        ) != sanitiseStreamHeaders(
                            streamHeadersFor(failedLink)
                        ) -> {
                        c.headerRetriedIndex = c.currentIndex
                        c.playerNote = "Server refused headers — retrying with compatible headers…"
                        c.prepare(
                            failedLink,
                            c.exoPlayer.currentPosition.coerceAtLeast(c.positionMs).coerceAtLeast(0L),
                            true,
                            useFallbackHeaders = true
                        )
                    }
                    // Self-healing decoder retry (1.15.0, C-B7):
                    // a DECODING failure gets ONE retry of the
                    // SAME link on a second player instance whose
                    // codec selector prefers software decoders,
                    // carrying media item + position + play state
                    // across (prepare() rebuilds the item on the
                    // new instance) and releasing the first
                    // instance. This is the ladder's rung BEFORE
                    // link failover: if the software retry errors
                    // too, softwareRetryUsed stays set and the
                    // chain below continues untouched (next link
                    // → next source, Diagnostics save).
                    isDecoderPlaybackError(error) && !c.softwareRetryUsed && failedLink != null -> {
                        c.softwareRetryUsed = true
                        c.playerNote = "Playback hit a decoder problem — retrying with the software decoder."
                        val oldPlayer = c.exoPlayer
                        val resumePos = oldPlayer.currentPosition.coerceAtLeast(0L)
                        val resumePlay = oldPlayer.playWhenReady
                        val newPlayer = c.buildPlayer(softwareDecoders = true)
                        oldPlayer.removeListener(this)
                        newPlayer.addListener(this)
                        c.exoPlayer = newPlayer
                        c.prepare(failedLink, resumePos, resumePlay)
                        oldPlayer.release()
                    }
                    // Row 334 signed-URL expiry: precise
                    // HTTP 401/403 on a signed-looking
                    // link re-extracts once per
                    // episode+source through the same
                    // source/server/quality first.
                    // switchLoader null falls through to
                    // failover — it must not consume
                    // the error (reviewer fix). Never
                    // rewrites the CDN URL.
                    failedLink != null &&
                        c.args.switchLoader != null &&
                        c.activeSourceKeyState != null &&
                        c.signedReextractKey !=
                        "${c.args.mediaId}:${c.args.episodeNumber}:" +
                        c.activeSourceKeyState &&
                        com.xanyme.app.data.SourceDomain
                            .looksSigned(failedLink.url) &&
                        isHttpAuthFailure -> {
                        c.signedReextractKey =
                            "${c.args.mediaId}:${c.args.episodeNumber}:" +
                            c.activeSourceKeyState
                        c.playerNote = "Stream link expired " +
                            "— re-extracting once…"
                        c.switchSource(
                            c.activeSourceKeyState!!,
                            force = true,
                            unlockPreferredType =
                                c.effectiveTypeForLink(
                                    failedLink
                                ).takeIf {
                                    it.isNotBlank()
                                },
                            unlockResolution =
                                failedLink.resolution
                        )
                    }
                    // This link is dead; untried links remain —
                    // walk them (forward, then wrapping to the
                    // earlier ones a manual pick skipped)
                    // before the next source (1.22.9).
                    c.nextFailoverIndex() != null -> {
                        val fromLink = c.videos[c.currentIndex]
                        val prevDubLang = fromLink.audioUrls
                            .map { it.first }
                            .elementAtOrNull(c.audioPick)
                        // Nearest untried to the show's intent;
                        // failover never overwrites it.
                        c.currentIndex = c.nextFailoverIndex()!!
                        c.mergeFallbackUsed = false; c.mergeHeardRetryUsed = false
                        c.applyServerAudioIntent(
                            c.videos[c.currentIndex], prevDubLang
                        )
                        val baseNote = failoverNote(
                            fromLink, c.videos[c.currentIndex],
                            fromType =
                                c.effectiveTypeForLink(fromLink),
                            toType = c.effectiveTypeForLink(
                                c.videos[c.currentIndex]
                            )
                        )
                        c.playerNote = baseNote
                        c.prepare(c.videos[c.currentIndex], c.positionMs, true)
                    }
                    // Every link from this source is dead. The
                    // failure is saved to Diagnostics with its full
                    // text; then the player switches sources on
                    // its own (1.17.1: every launch, announced by
                    // the note — see the branch below).
                    else -> {
                        c.scope.launch {
                            com.xanyme.app.data.Diagnostics.record(
                                c.args.db, c.activeSourceName ?: "Unknown source", "",
                                "Playing the stream",
                                com.xanyme.app.data.plainStreamHeadline(chain), chain
                            )
                        }
                        if (c.args.nextSourceLoader != null) {
                            // 1.17.1 (Defect 5): failover is
                            // AUTOMATIC whenever another source
                            // remains — Auto and picked-source
                            // plays alike. The 1.17.0 gate
                            // (autoFailover only) left a play
                            // launched from a source page dead
                            // on its first failure with nothing
                            // but an offer button — the owner's
                            // "it did not change to the next
                            // source". tryNextSource announces
                            // the switch on screen ("X couldn't
                            // play — trying Y"), so it is never
                            // silent, and it lands on the error
                            // view itself when no source is
                            // left. The saved pick is untouched:
                            // failover plays THIS episode from
                            // the other source; it does not
                            // rewrite the viewer's choice.
                            c.tryNextSource()
                        } else {
                            c.streamError = com.xanyme.app.data.plainStreamHeadline(chain)
                            c.showSourceOffer = false
                        }
                    }
                }
            }
        }
        c.playerListenerRef = listener
        c.exoPlayer.addListener(listener)
        onDispose {
            // Last-chance progress save before the player goes away.
            val pos = c.exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = c.exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
            if (c.args.mediaId != null && pos > 0) {
                try {
                    runBlocking { c.persist(pos, dur) }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e("XanymePlayer", "Final progress save failed: ${t.userReason()}")
                }
            }
            // Delete watched downloads (Round 1): leaving the
            // player — Back, advancing to the next episode, an
            // episode pick — after the watched mark (92%+) also
            // removes the download. The persist above runs
            // first, so a final position past 92% marks watched
            // before this reads it. Not watched → nothing goes.
            if (c.watchedMarked && c.args.mediaId != null) {
                com.xanyme.app.data.DownloadEngine
                    .deleteWatchedIfEnabled(c.context, c.args.mediaId, c.args.episodeNumber)
            }
            c.exoPlayer.removeListener(listener)
            c.exoPlayer.release()
        }
    }

    // Stage 1: read the saved position. A position worth asking
    // about (past the opening, not at the credits) raises the resume
    // choice and holds playback; anything else starts directly.
    LaunchedEffect(c.retryTick) {
        if (c.startAtMs != null || c.resumePrompt != null) return@LaunchedEffect
        val saved = try {
            c.args.mediaId?.let { c.args.db.progress().get("$it:${c.args.episodeNumber}") }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        }
        c.savedDurationMs = saved?.durationMs?.takeIf { it > 0L } ?: 0L
        // 1.22.36 owner: Resume always resumes directly.
        // Only a FINISHED episode may ask Resume/Start over.
        val worthAsking = saved != null && saved.durationMs > 0 &&
            saved.durationMs > 0 && saved.positionMs >= saved.durationMs * 92 / 100 &&
            saved.positionMs > 10_000
        if (worthAsking) {
            c.resumePrompt = saved
            c.loading = false
        } else {
            c.startAtMs = saved?.positionMs ?: 0L
        }
    }

    // Stage 2: resolve videos once the start point is decided
    // (Retry bumps retryTick, which re-runs this).
    LaunchedEffect(c.retryTick, c.startAtMs) {
        val start = c.startAtMs ?: return@LaunchedEffect
        var failoverStarted = false
        // Row 193: first load is a generation. A manual
        // Source pick made while it resolves bumps the
        // token and wins; this load landing later is
        // dropped instead of overwriting the pick.
        val generation = ++c.sourceGeneration
        c.currentResolveGeneration = generation
        c.resolveJob = coroutineContext[Job]
        c.resolveJobKind = "load"
        // A (re)load supersedes any switch flag a dropped
        // pick left behind; this road owns the spinner now.
        c.sourceSwitching = false
        c.loading = true
        c.loadError = null
        c.streamError = null
        c.watchdogState = c.watchdogState.onResolveStart(
            android.os.SystemClock.elapsedRealtime(), false
        )
        try {
            c.pendingSeekMs = start
            c.softwareRetryUsed = false
            c.resolveFailoverUsed = false
            // Prefetch holder first (1.15.0, C-B8): if the
            // previous episode prefetched THIS episode's links,
            // they play without re-resolving. Local mode never
            // consults it (1.16.0): the loader IS the file.
            val loaded = if (c.args.localMode) {
                c.args.loader()
            } else {
                c.args.currentPrefetchKey?.let { NextLinkHolder.take(it) }
                    ?.takeIf { it.videos.isNotEmpty() }
                    ?: c.args.loader()
            }
            // Rank for THIS show: manual intent nearest
            // first (re-ranking prefetched links too, so a
            // Quality pick made after prefetch still wins),
            // else the global preferred type + resolution.
            if (generation != c.sourceGeneration) {
                // Manual pick won during loading: release
                // this set's proxy claim and stand down —
                // no prepare, no note. Flags settle only
                // if no current resolve owns them.
                LocalProxyServers.releaseForLinks(loaded.videos)
                c.settleSupersededResolve()
                return@LaunchedEffect
            }
            // Commit after prepare succeeds (below).
            c.currentDroppedHosters = loaded.dropped
            val vids = c.rankedLinks(loaded.videos, loaded.sourceName)
            if (vids.isEmpty()) throw StageException("Loading videos", "No playable videos came back")
            val replacedLinks = c.videos
            c.videos = vids
            c.servingSourceId = loaded.sourceId
            c.servingEpisodeUrl = loaded.episodeUrl
            c.servingAnimeUrl = loaded.animeUrl
            c.servingAnimeTitle = loaded.animeTitle
            c.currentIndex = 0
            c.triedLinkIndices = emptySet()
            // Credit the source that actually served these
            // links (1.22.9): on the prefetch road the loader
            // never ran, so the caller's name still names the
            // previous episode's source.
            loaded.sourceName?.let { c.activeSourceName = it }
            c.mergeFallbackUsed = false; c.mergeHeardRetryUsed = false
            c.hlsRetriedIndex = -1
            c.untypedRetriedIndex = -1
            c.streamSniffRetriedIndex = -1
            c.headerRetriedIndex = -1
            c.showSourceOffer = false
            // The first server's own type sets the audio
            // (1.22.9): with hard-sub the default first server
            // that is the video's own audio, exactly the path
            // that played on the box in 1.1.5; a Dub-first
            // preference (or a source whose only server is
            // Dub) auto-picks its dub track instead of
            // silently playing the original under a Dub label.
            // Per-show memory / preferred language still win
            // in onTracksChanged, and a merged-audio failure
            // keeps its automatic fall-back to the plain video.
            c.applyServerAudioIntent(vids[0], null)
            if (!c.args.localMode) {
                c.recordLinkList(vids, loaded.dropped, loaded.sourceName)
                // A dropped server / nearest-match choice
                // toasts only as simple "Playing X 1080p"
                // (owner, 1.22.27); the didn't-answer list
                // itself is in the Quality panel only. A
                // clean start toasts nothing.
                c.playerNote = if (
                    loaded.dropped.isNotEmpty() ||
                    c.intentDivergenceNote(vids, loaded.sourceName) != null
                ) {
                    playingNote(vids[0])
                } else {
                    null
                }
            }
            // External player choice: the internal player is
            // prepared PAUSED (so duration/place are real and
            // "play here" is instant), then the episode is
            // handed over or the ask dialog opens. Internal
            // choice prepares playing exactly as before. The
            // decision is once per episode core: a Retry, a
            // source failover or a return from the other
            // player never re-asks or re-launches on its own.
            val holdForExternal =
                c.playerChoice != ExternalPlayer.MODE_INTERNAL &&
                    !externalDecisionMadeState.value
            c.prepare(vids[0], 0L, !holdForExternal)
            loaded.commit?.invoke()
            // A retry replaced the link set: the old set's
            // proxy claim ends (first load replaces nothing).
            LocalProxyServers.releaseForLinks(replacedLinks)
            if (holdForExternal) {
                externalDecisionMadeState.value = true
                c.launchExternalPlayer(fromStart = true)
            }
        } catch (e: StageException) {
            if (generation != c.sourceGeneration) {
                // Superseded while resolving: the manual
                // pick owns the screen; no failover, no
                // error view, no Diagnostics row from the
                // stale load. (This guard used to sit
                // inside VideoResolver, where neither the
                // token nor LaunchedEffect exists.)
                c.settleSupersededResolve()
                return@LaunchedEffect
            }
            // The failure is saved with its full detail (1.1.9) —
            // the view shows the plain reason only.
            com.xanyme.app.data.Diagnostics.record(
                c.args.db, c.activeSourceName ?: "Unknown source", "", e.stage, e.reason, e.detail
            )
            // 1.17.1 (Defect 5): a RESOLVE-stage failure fails
            // over too. 1.17.0's failover lived only in the
            // stream-error ladder, so when the first source
            // couldn't even return links the app stopped on
            // the error view and never tried the next source —
            // the owner's "it did not change source" report.
            // tryNextSource runs the next source's resolve and
            // prepares it (the resume point rides
            // pendingSeekMs, set above); when no source is
            // left it lands on the error view itself. Once
            // per load — Retry re-arms it.
            if (!c.args.localMode && !c.resolveFailoverUsed && c.args.nextSourceLoader != null) {
                c.resolveFailoverUsed = true
                failoverStarted = true
                c.tryNextSource()
            } else {
                c.loadError = e
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (generation != c.sourceGeneration) {
                c.settleSupersededResolve()
                return@LaunchedEffect
            }
            c.loadError = StageException("Loading videos", t.plainUserReason(), t.fullReason())
            com.xanyme.app.data.Diagnostics.record(
                c.args.db, c.activeSourceName ?: "Unknown source", "", "Loading videos", t
            )
        }
        if (!failoverStarted && generation == c.sourceGeneration) {
            c.finishResolve(generation)
            c.loading = false
        }
    }
    PlayerUnlockEffect(c)

    // Menus hide at 15 s (spec §3.7): an open panel left alone
    // closes itself; the episodes panel rides the same rule.
    LaunchedEffect(
        c.settingsOpen, c.episodesOpen, c.sourcesOpen,
        c.controlsTick, c.panelActivityTick
    ) {
        if (c.settingsOpen || c.episodesOpen || c.sourcesOpen) {
            delay(15_000)
            c.settingsOpen = false
            c.episodesOpen = false
            c.sourcesOpen = false
        }
    }

    // Episodes panel opens on the playing episode's block
    // (1.22.8): sync on every open, so the current row —
    // the panel's focus claimant — is always composed.
    LaunchedEffect(c.episodesOpen) {
        if (c.episodesOpen) {
            c.episodeRange = episodeRangeFor(
                c.args.episodeNumbers, c.args.episodeNumber
            )
        }
    }

    // Next-episode prefetch (1.15.0, C-B8): once THIS episode is
    // playing, resolve the next episode's links on the playback
    // scope and park them in the one-entry holder. One episode
    // ahead max; failures are silent (Diagnostics only).
// Manual play = Working (owner 2026-12-18): first playing
    // frame clears a stale "Check failed" for this source.
    LaunchedEffect(
        c.isPlaying, c.activeSourceKeyState, c.servingSourceId
    ) {
        if (!c.isPlaying) return@LaunchedEffect
        // That source is playing successfully now: its
        // Unlock door is spent — tapping it would clear
        // a clearance that just proved itself (reviewer
        // P1). Serving identity, not the pick key: an
        // Auto play's key names no source. A door
        // adopted beside this source's already-working
        // playback (Dub drain beside Sub) is the
        // exception: it stands until tapped.
        if (!c.unlockDoorBesidePlayback &&
            c.servingSourceId != 0L &&
            c.unlockDoor?.sourceId == c.servingSourceId
        ) {
            c.unlockDoor = null
        }
        val sid = c.activeSourceKeyState?.toLongOrNull()
            ?: return@LaunchedEffect
        c.scope.launch {
            com.xanyme.app.data.SourceHealth.markPlayedWorking(
                sid, c.activeSourceName ?: "Source", c.args.db
            )
        }
    }

    // Controls auto-hide while playing (DESIGN-V1 Player: 5s);
    // they stay while paused, buffering or choosing in a menu.
    LaunchedEffect(
        c.controlsVisible, c.isPlaying, c.settingsOpen, c.sourcesOpen,
        c.episodesOpen, c.controlsTick, c.seekScrubbing,
        com.xanyme.app.ui.theme.AppearanceStore.controlsAutoHideSec
    ) {
        if (c.controlsVisible && c.isPlaying && !c.settingsOpen && !c.sourcesOpen &&
            !c.episodesOpen && !c.seekScrubbing
        ) {
            delay(
                com.xanyme.app.ui.theme.AppearanceStore
                    .controlsAutoHideSec * 1000L
            )
            c.controlsVisible = false
            // The chrome going away takes the system bars
            // with it (immersive return): bars the system
            // restored over a background return — or a
            // swipe brought in — must not outlive the
            // controls on a fullscreen phone player. The
            // one gate keeps TV / PiP / non-fullscreen
            // exactly as they are.
            if (shouldHidePlayerSystemBars(
                    c.isTv, c.fullScreen, inPip
                )
            ) {
                c.context.findActivity()?.let { activity ->
                    applyPlayerSystemBars(
                        activity, view, hideBars = true
                    )
                }
            }
        }
    }
    LaunchedEffect(c.seekNoteTick) {
        if (c.seekNoteTick > 0) {
            delay(1400)
            c.seekNote = null
        }
    }

    // The failover note (1.1.7) fades on its own.
    LaunchedEffect(c.playerNote) {
        if (c.playerNote != null) {
            delay(3500)
            c.playerNote = null
        }
    }

    // Deferred subtitle note delivery (reviewer P1): the
    // note earned under a cover shows the moment the
    // picture is clear — panel closed, unlocked, out of
    // PiP, loading/error/resume gone. It is re-checked
    // against the present before it speaks: subtitles
    // turned Off (or a hard server reached) under the
    // cover, text tracks that landed meanwhile, or cues
    // the "dead" track finally produced all retire it
    // silently; a retired no-subtitle note frees its
    // once-key so the link can earn it again honestly.
    c.subtitleCoverUp = c.subtitleNotesBlocked()
    LaunchedEffect(c.pendingSubtitleNote, c.subtitleCoverUp) {
        val pending = c.pendingSubtitleNote ?: return@LaunchedEffect
        if (c.subtitleCoverUp) return@LaunchedEffect
        c.pendingSubtitleNote = null
        val (key, text) = pending
        val link = c.videos.getOrNull(c.currentIndex)
        val stillTrue = c.subPref != "off" &&
            (link == null ||
                c.currentEffectiveSubType(link, c.tracks) != "hard") &&
            when {
                key.startsWith("nosub:") ->
                    playerTextTracks(c.tracks).isEmpty()
                key.startsWith("dead:") ->
                    c.cueSeenTrackKey !=
                        key.removePrefix("dead:")
                else -> true
            }
        if (stillTrue) {
            c.playerNote = text
        }
        // 1.22.36: never free the once-key — owner saw the
        // subtitle-missing message repeat over the video.
        // Once per episode at most; menu carries the rest.
    }

    // Position ticker + periodic progress save while playing.
    LaunchedEffect(Unit) {
        var ticks = 0
        while (true) {
            delay(500)
            // Unlock up (Patch 4): Media3 was released
            // and the fresh player is empty — its 0
            // position/duration must never overwrite
            // the parked place. Freeze the ticker
            // until the surface closes.
            if (unlockPending != null) continue
            val livePos =
                c.exoPlayer.currentPosition.coerceAtLeast(0L)
            if (c.exoPlayer.isPlaying &&
                livePos > c.carriedPlaceMs
            ) {
                c.carriedPlaceMs = livePos
            }
            // Details-fill time fallback clock: only
            // actual playing after a rendered first
            // frame counts toward its 20 s.
            if (c.firstFrameRendered &&
                c.exoPlayer.isPlaying
            ) {
                c.detailsPlayingMs += 500L
            }
            // Paused display is the LIVE place (P0):
            // the carried place shows only while the
            // stream is still buffering toward it —
            // a deliberate seek back while paused
            // must read where the viewer put it.
            // Ticker isolation (1.23.25 ghost fix):
            // while a panel is open the 500ms ticker
            // must not recompose the whole player +
            // panel twice a second. Live values still
            // drive persist/stall below; display
            // state catches up on panel close.
            val panelOpenNow = c.settingsOpen ||
                c.sourcesOpen || c.episodesOpen
            if (!panelOpenNow) {
                c.positionMs = if (
                    c.carriedPlaceMs > livePos + 2_000L &&
                    !c.exoPlayer.isPlaying &&
                    (c.buffering || c.loading)
                ) {
                    c.carriedPlaceMs
                } else {
                    livePos
                }
                c.bufferedMs = c.exoPlayer.bufferedPosition
                    .coerceAtLeast(0L)
                c.durationMs = c.exoPlayer.duration
                    .takeIf { it != C.TIME_UNSET }
                    ?.coerceAtLeast(0L) ?: 0L
            }
            ticks++
            if (ticks % 10 == 0 && c.exoPlayer.isPlaying) {
                c.persist(
                    livePos,
                    c.exoPlayer.duration
                        .takeIf { it != C.TIME_UNSET }
                        ?.coerceAtLeast(0L) ?: 0L
                )
            }
            // Stall watchdog (1.17.3): progress is the
            // position MOVING while the player should be
            // playing — playWhenReady set, not ended or
            // idle, no error up, no resolve in flight, no
            // resume choice holding playback. Anything else
            // (paused, ended, held) resets the clock, so
            // the watchdog can only fire on a stream that
            // owes the viewer motion and gives none.
            val nowMs = android.os.SystemClock.elapsedRealtime()
            if (c.exoPlayer.volume == 0f && c.volumeLevel > 0f) c.applyVolumeLegs(c.volumeLevel, c.boostMb, false)
            val (nextWatchdog, watchdogAction) = c.watchdogState.evaluate(
                nowMs = nowMs,
                playing = c.exoPlayer.playWhenReady,
                buffering = c.buffering || c.loading,
                positionMs = livePos,
                paused = c.explicitUserPaused,
                defer = c.streamError != null ||
                    c.resumePrompt != null || unlockPending != null,
                explicitUserPaused = c.explicitUserPaused,
                playbackSpeed = c.exoPlayer.playbackParameters.speed,
                isLive = c.exoPlayer.isCurrentMediaItemLive
            )
            if (nextWatchdog.advanceProven &&
                !c.watchdogState.advanceProven &&
                c.servingSourceId != 0L) {
                ExtensionBridge.noteAdvanceProof(
                    c.servingSourceId)
            }
            c.watchdogState = nextWatchdog
            when (watchdogAction) {
                WatchdogAction.REPREPARE_SAME_LINK -> {
                    val link = c.videos.getOrNull(c.currentIndex)
                    if (link != null && !c.args.localMode) {
                        c.playerNote =
                            "Stream stopped loading — retrying"
                        c.prepare(link, livePos, c.exoPlayer.playWhenReady)
                    }
                }
                WatchdogAction.DROP_QUALITY -> {
                    // 1080 -> 720 -> 480 before failover.
                    val curH = c.exoPlayer.videoFormat
                        ?.height ?: 1080
                    val nextH = when {
                        curH > 720 -> 720
                        curH > 480 -> 480
                        else -> 360
                    }
                    c.exoPlayer.trackSelectionParameters =
                        c.exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setMaxVideoSize(
                                nextH * 16 / 9, nextH)
                            .build()
                    c.playerNote =
                        "Stream is slow — trying ${nextH}p"
                    // In place (1.23.36): prepare() clears
                    // max size, undoing the drop. ABR
                    // switches down without reprepare.
                }
                WatchdogAction.CANCEL_RESOLVE_AND_FAILOVER -> {
                    c.pendingPickJob?.cancel()
                    c.resolveJob?.cancel()
                    c.loading = false
                    c.buffering = false
                    c.handleStall(blackStream = !c.firstFrameRendered)
                }
                WatchdogAction.TRY_DECODER_FALLBACK_KEEP_CLOCK -> {
                    if (!c.softwareRetryUsed && !c.args.localMode) {
                        c.softwareRetryUsed = true
                        val link = c.videos.getOrNull(c.currentIndex)
                        if (link != null) {
                            val oldPlayer = c.exoPlayer
                            val resumePos = oldPlayer.currentPosition.coerceAtLeast(0L)
                            val newPlayer = c.buildPlayer(softwareDecoders = true)
                            c.playerListenerRef?.let { l ->
                                oldPlayer.removeListener(l)
                                newPlayer.addListener(l)
                            }
                            c.exoPlayer = newPlayer
                            c.prepare(link, resumePos, true)
                            oldPlayer.release()
                        }
                    }
                }
                WatchdogAction.FAILOVER_NEXT_SERVER -> {
                    c.handleStall(blackStream = !c.firstFrameRendered)
                }
                WatchdogAction.NONE -> Unit
            }
            // Tracks-ready settle (reviewer P1): empty
            // groups become settled-empty only after the
            // playing settle window.
            c.checkTracksSettle()
            // Cue heal (row 128): selected-but-dead text
            // track check, same half-second heartbeat.
            c.checkSubtitleCueHeal()
            // No-subtitle note (1.22.16): zero text tracks
            // after the settle window, same heartbeat.
            c.checkNoSubtitleNote()
        }
    }

    // Sleep timer (1.16.0): the settings panel speaks in
    // selections — 0 = Off, >0 = minutes, -1 = end of episode —
    // and the chrome speaks in one line of text. A duration pick
    // sets a fresh absolute end time (re-picking resets the
    // clock); Off clears both shapes in one press.
    c.sleepSelection = when {
        c.sleepAtEpisodeEnd -> -1
        c.sleepEndAtMs != null -> c.sleepMinutes
        else -> 0
    }
    c.sleepLabel = when {
        c.sleepAtEpisodeEnd -> "Sleep at end of episode"
        c.sleepEndAtMs != null -> c.sleepRemainingMin?.let { "Sleep in $it min" } ?: "Sleep timer on"
        else -> null
    }

    // Track sheet data (1.1.6) — derived from the stream's REAL
    // track list plus the current link's separate audio files.
    // Nothing is offered that is not actually there.
    c.currentLink = c.videos.getOrNull(c.currentIndex)
    // The playing server's effective type (the one type
    // truth): summary, panel note, hard suppression and
    // the player note / Diagnostics all read this
    // derivation. Local files have no server type — the
    // panel keeps its "local" token for them.
    c.currentEffectiveType = if (c.args.localMode) {
        ""
    } else {
        c.currentLink?.let { c.currentEffectiveSubType(it, c.tracks) }
            ?: ""
    }
    // Tracks ready (reviewer P1): groups reported, or the
    // empty-groups settle elapsed for THIS link. A bare
    // non-null Tracks with no groups is not evidence of
    // an empty subtitle list.
    c.currentTracksKey = c.currentLink?.let {
        "${c.args.mediaId}:${c.args.episodeNumber}|${it.url}#${c.currentIndex}"
    }
    c.tracksReady = c.tracks?.groups?.isNotEmpty() == true ||
        (c.currentTracksKey != null &&
            c.tracksSettledLinkKey == c.currentTracksKey)
    // Every supported text track, as reported.
    c.rawSubtitleOptions = c.tracks?.groups
        ?.filter { it.type == C.TRACK_TYPE_TEXT }
        ?.flatMapIndexed { gi, g ->
            (0 until g.length)
                .filter { g.isTrackSupported(it) }
                .map { i ->
                    val format = g.getTrackFormat(i)
                        TrackOption(
                        subtitleTrackLabel(format), g.isTrackSelected(i),
                        g, i, format,
                        // Snapshot key carries the playing
                        // link (or "none"): group/index/
                        // format ids recur across servers,
                        // and a frozen snapshot must never
                        // match the previous server's rows.
                        key = "sub:" + subtitleSnapshotKey(
                            c.currentLink, c.currentIndex
                        ) + ":${g.mediaTrackGroup.id}:$i:" +
                            (format.id ?: "")
                    )
                }
        } ?: emptyList()
    // Every subtitle track verbatim (1.23.25
    // show-fully): no dedupe, no source-default twin
    // hiding, no one-per-language collapse — the
    // panel lists each track, unknown included.
    // Selection logic reads the same list unchanged.
    c.subtitleOptions = c.rawSubtitleOptions
    // While a separate audio file is merged in, IT is the audio —
    // listing the embedded tracks would just describe that same
    // file back, so the embedded list only shows for native audio.
    c.embeddedAudioOptions = if (c.audioPick >= 0) {
        emptyList()
    } else {
        // Every embedded audio track verbatim: no
        // same-language twin collapse.
        c.tracks?.groups
                ?.filter { it.type == C.TRACK_TYPE_AUDIO }
                ?.flatMapIndexed { gi, g ->
                    (0 until g.length)
                        .filter { g.isTrackSupported(it) }
                        .map { i ->
                            val format = g.getTrackFormat(i)
                            TrackOption(
                                audioTrackLabel(format), g.isTrackSelected(i),
                                g, i, format, key = "aud:${g.mediaTrackGroup.id}:$i:${format.id ?: ""}"
                            )
                        }
                } ?: emptyList()
    }
    // External audio: every separate file verbatim.
    // URL); same-language distinct files stay, disambiguated.
    c.externalAudioOptions =
        c.currentLink?.audioUrls?.mapIndexed { idx, entry ->
            TrackOption(
                label = separateAudioLabel(entry.first),
                selected = c.audioPick == idx,
                externalAudioIndex = idx,
                key = "ext:$idx:${entry.first}"
            )
        } ?: emptyList()
    c.streamInfoSummary = streamInfoPillSummary(c.tracks)
    c.unsupportedAudioNote = unsupportedTrackSummary(c.tracks, C.TRACK_TYPE_AUDIO)
    c.unsupportedSubtitleNote = unsupportedTrackSummary(c.tracks, C.TRACK_TYPE_TEXT)
    // Resolution variants of the playing stream (Server
    // tab): from Media3's track list only — no extra
    // fetch for any server, playing or not.
    // Effective pin height (1.23.22): a master+pin
    // row playing pins its own height (Auto row =
    // 0, pin cleared) on every road that prepared it
    // — manual pick, failover, drain — without
    // rewriting the viewer's remembered height; a
    // plain stated row rides the remembered height.
    c.effectiveVariantHeight = c.currentLink?.let {
        if (it.hasMasterPin) {
            it.masterPinHeight ?: 0
        } else {
            c.variantManualHeight
        }
    } ?: c.variantManualHeight
    c.playingManifestHeights = remember(c.tracks, c.currentIndex, c.manifestTick) {
        when (val manifest = c.exoPlayer.currentManifest) {
            is HlsManifest -> manifest.multivariantPlaylist?.variants
                ?.map { v ->
                    if (v.format.height > 0) v.format.height
                    else heightFromWidth(v.format.width)
                }
                ?.filter { it > 0 }.orEmpty()
            is androidx.media3.exoplayer.dash.manifest.DashManifest ->
                (0 until manifest.periodCount).flatMap { pi ->
                    val period = manifest.getPeriod(pi)
                    period.adaptationSets
                        .filter { it.type == C.TRACK_TYPE_VIDEO }
                        .flatMap { set -> set.representations }
                        .map { rep ->
                            if (rep.format.height > 0) rep.format.height
                            else heightFromWidth(rep.format.width)
                        }
                }.filter { it > 0 }
            else -> emptyList()
        }
    }
    c.variantOptions = manifestVariantOptions(
        c.tracks, c.effectiveVariantHeight,
        c.playingManifestHeights
    )
    // Narrow audio watchdog (1.23.25): only while
    // actually playing with position advancing and
    // NO supported audio selected. Buffering/slow
    // start never triggers it, and a selected track
    // is never flipped by a timer.
    LaunchedEffect(
        c.isPlaying, c.currentIndex, c.audioPick,
        c.audioIntentRevision, c.tracks
    ) {
        if (!c.isPlaying) return@LaunchedEffect
        val link = c.videos.getOrNull(c.currentIndex)
            ?: return@LaunchedEffect
        val watchKey = link.url + "|" + c.currentIndex +
            "|" + c.audioIntentRevision + "|" + c.audioPick
        if (c.audioWatchdogKey == watchKey) {
            return@LaunchedEffect
        }
        val startPos = c.exoPlayer.currentPosition
        delay(2_500L)
        if (!c.isPlaying ||
            c.exoPlayer.playbackState != Player.STATE_READY ||
            c.exoPlayer.currentPosition <= startPos + 500L
        ) {
            return@LaunchedEffect
        }
        val audioGroups = c.exoPlayer.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_AUDIO }
        val supportedSelected = audioGroups.any { g ->
            (0 until g.length).any {
                g.isTrackSelected(it) &&
                    g.isTrackSupported(it)
            }
        }
        if (supportedSelected) return@LaunchedEffect
        c.audioWatchdogKey = watchKey
        if (audioGroups.isEmpty() &&
            link.audioUrls.isNotEmpty() && c.audioPick < 0
        ) {
            // Video-only item but a separate dub file
            // exists: force-merge it, ignoring old
            // original-audio memory for this intent.
            val idx = dubAudioPickIndex(
                link.audioUrls.map { it.first },
                listOfNotNull(
                    c.manualAudioLang?.takeIf { it != "orig" },
                    c.prefAudioLang.takeIf { it.isNotBlank() }
                )
            ).takeIf { it >= 0 } ?: 0
            c.audioPick = idx
            c.mergeFallbackUsed = false
            c.mergeHeardRetryUsed = false
            c.prepare(
                link,
                maxOf(
                    c.exoPlayer.currentPosition
                        .coerceAtLeast(0L),
                    c.pendingSeekMs
                ),
                c.exoPlayer.playWhenReady
            )
            return@LaunchedEffect
        }
        val firstSupported = audioGroups.firstNotNullOfOrNull { g ->
            (0 until g.length).firstOrNull {
                g.isTrackSupported(it)
            }?.let { g to it }
        }
        if (firstSupported != null) {
            c.exoPlayer.trackSelectionParameters =
                c.exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(
                        C.TRACK_TYPE_AUDIO, false
                    )
                    .setOverrideForType(
                        TrackSelectionOverride(
                            firstSupported.first
                                .mediaTrackGroup,
                            listOf(firstSupported.second)
                        )
                    )
                    .build()
        } else {
            // No bridge async track-recovery trigger
            // exists to call here (1.23.37 check:
            // recoverMissingTracks is private to the
            // extraction road) — say it plainly and
            // leave the server choice to the viewer,
            // never a silent server swap.
            c.playerNote = "No audio track on this server"
        }
    }
    // Re-apply the effective pin height once per link,
    // when the new stream's variants land. Single-variant
    // streams need no override (nothing to pin); the key
    // is only claimed once a real choice existed, so a
    // late-arriving variant list still gets its pick.
    // Exact bitrate tapped on this link (or stated by
    // its master+pin row): that exact track only.
    c.effectiveVariantBitrate = c.currentLink?.let {
        if (it.hasMasterPin &&
            (it.masterPinHeight ?: 0) > 0
        ) {
            it.bitrate ?: 0
        } else if (
            c.variantManualBitrateLinkKey ==
                c.currentTracksKey
        ) {
            c.variantManualBitrate
        } else {
            0
        }
    } ?: 0
    c.effectiveVariantBitrateHeight =
        c.currentLink?.let {
            if (it.hasMasterPin &&
                (it.masterPinHeight ?: 0) > 0
            ) {
                it.masterPinHeight ?: 0
            } else if (
                c.variantManualBitrateLinkKey ==
                    c.currentTracksKey
            ) {
                c.variantManualBitrateHeight
            } else {
                c.effectiveVariantHeight
            }
        } ?: c.effectiveVariantHeight
    LaunchedEffect(
        c.tracks, c.currentIndex, c.effectiveVariantHeight,
        c.effectiveVariantBitrate
    ) {
        if (c.effectiveVariantHeight <= 0 &&
            c.effectiveVariantBitrate <= 0
        ) {
            return@LaunchedEffect
        }
        val linkKey = c.currentTracksKey
            ?: return@LaunchedEffect
        if (c.appliedVariantLinkKey == linkKey) {
            return@LaunchedEffect
        }
        val options = videoVariantOptions(
            c.tracks, c.effectiveVariantHeight
        )
        if (options.size <= 1) return@LaunchedEffect
        // Exact bitrate/track when the tap stated one:
        // no exact row yet = wait unclaimed, never pin
        // the nearest bitrate (review blocker).
        val target = if (c.effectiveVariantBitrate > 0) {
            exactVariantOption(
                options, c.effectiveVariantBitrateHeight,
                c.effectiveVariantBitrate
            )
        } else {
            options.firstOrNull { it.selected }
        } ?: return@LaunchedEffect
        val group = target.group ?: return@LaunchedEffect
        c.appliedVariantLinkKey = linkKey
        c.exoPlayer.trackSelectionParameters =
            c.exoPlayer.trackSelectionParameters.buildUpon()
                .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                .setOverrideForType(
                    TrackSelectionOverride(
                        group.mediaTrackGroup,
                        listOf(target.trackIndex)
                    )
                )
                .build()
    }
    // Bandwidth-only master row playing: pin the
    // EXACT-bitrate video track on the master once
    // variants land (same claim discipline as the
    // height pin above — a single-variant stream
    // needs no override and stays unclaimed, and no
    // exact track yet stays unclaimed too).
    c.bandwidthPin = c.currentLink?.takeIf {
        it.hasMasterPin && (it.masterPinHeight ?: 0) < 0
    }?.bitrate ?: 0
    LaunchedEffect(c.tracks, c.currentIndex, c.bandwidthPin) {
        if (c.bandwidthPin <= 0) return@LaunchedEffect
        val linkKey = c.currentTracksKey
            ?: return@LaunchedEffect
        if (c.appliedVariantLinkKey == linkKey) {
            return@LaunchedEffect
        }
        val target = exactVideoTrackByBitrate(
            c.tracks, c.bandwidthPin
        ) ?: return@LaunchedEffect
        c.appliedVariantLinkKey = linkKey
        c.exoPlayer.trackSelectionParameters =
            c.exoPlayer.trackSelectionParameters.buildUpon()
                .setOverrideForType(
                    TrackSelectionOverride(
                        target.first.mediaTrackGroup,
                        listOf(target.second)
                    )
                )
                .build()
    }
    c.audioOptions = buildList {
        if (c.currentLink?.audioUrls?.isNotEmpty() == true) {
            // Embedded rows ARE the video's own audio,
            // so no synthetic Original row beside them;
            // Original appears only while a separate
            // file is merged in (embedded list hidden)
            // as the way back.
            // embedded is the same choice — the
            // in-stream track wins, no twin row.
            if (c.audioPick >= 0) {
                add(
                    TrackOption(
                        label = "Original audio (in the video)",
                        selected = false,
                        externalAudioIndex = -1,
                        key = "ext:-1:original"
                    )
                )
            }
            // Every separate file shows, even beside a
            // same-language embedded track.
            addAll(c.externalAudioOptions)
        }
        addAll(c.embeddedAudioOptions)
    }

    // The settings sheet's two summary rows (study A12, 1.1.9):
    // "Audio — {what's playing}" and "Subtitles — {what's chosen}",
    // each naming its current value before it is opened.
    c.currentAudioLabel = when {
        c.audioPick >= 0 -> c.externalAudioOptions
            .firstOrNull { it.externalAudioIndex == c.audioPick }?.label
            ?: "Separate audio file"
        else -> c.embeddedAudioOptions.firstOrNull { it.selected }?.label
            ?: c.currentLink?.audioUrls?.singleOrNull()?.first
                ?.takeIf { it.isNotBlank() }
            ?: if (c.currentLink?.audioUrls?.isNotEmpty() == true) {
                "Audio track"
            } else if (c.tracksReady && c.embeddedAudioOptions.size == 1) {
                // One verified track, language unstated:
                // say so plainly, never a bare "Default"
                // that reads like a missing choice.
                "One audio track (language not stated)"
            } else {
                "Default"
            }
    }
    // Honest summary (1.22.7, row 70): never claim soft subs
    // the stream doesn't carry. Hard server (effective
    // type) / settled-empty text tracks say so; "first
    // soft sub" only when a soft track exists. Off outranks
    // the empty claim: the viewer's own choice is the
    // summary, and the panel note names the empty list —
    // hiding Off behind "None" is how it trapped.
    // Precedence (review blocker): manual track and
    // Off are the viewer's choice and outrank a hard /
    // settled-none server claim; the show's remembered
    // Off counts unless a manual pick this session
    // superseded it. One pure helper, exact fixtures.
    c.currentSubLabel = subtitleSummaryLabel(
        hardSubbed = c.currentEffectiveType == "hard",
        subPref = c.subPref,
        intentOff = c.subtitleIntentOff(),
        manualThisSession = c.manualSubtitleThisSession,
        tracksReady = c.tracksReady,
        selectedLabel = c.subtitleOptions
            .firstOrNull { it.selected }?.label,
        hasOptions = c.subtitleOptions.isNotEmpty(),
        hasStatedFiles =
            c.currentLink?.subtitleUrls?.isNotEmpty()
                == true
    )

    // Effective quality types (1.22.11, row 98): parsed
    // type, else the link's own files, else — current
    // link only — the embedded tracks this stream
    // reported, else the remembered type for this
    // source+server. Embedded evidence is read only while
    // the video's OWN audio plays (audioPick < 0): a
    // merged separate dub file would otherwise "prove"
    // Dub for a soft-sub server.
    c.embeddedAudioLangs = if (c.audioPick < 0) {
        c.tracks?.groups
            ?.filter { it.type == C.TRACK_TYPE_AUDIO }
            ?.flatMap { g ->
                (0 until g.length).map { i ->
                    val format = g.getTrackFormat(i)
                    format.language ?: format.label ?: ""
                }
            } ?: emptyList()
    } else {
        emptyList()
    }
    c.qualityTypes = c.videos.mapIndexed { idx, link ->
        effectiveSubType(
            link = link,
            embeddedTextTracks = idx == c.currentIndex &&
                c.audioPick < 0 && c.subtitleOptions.isNotEmpty(),
            embeddedAudioLangs = if (idx == c.currentIndex) {
                c.embeddedAudioLangs
            } else {
                emptyList()
            },
            remembered = c.rememberedQualityTypes[
                qualityTypeMemoryKey(
                    c.activeSourceName, link.quality, link.url
                )
            ] ?: ""
        )
    }
    // Take the type from embedded proof (row 98): when the playing
    // link's type was unknown to the source's words but
    // its own tracks proved it, remember it for this
    // source+server. Never from a manual pick.
    c.currentQualityType = c.qualityTypes.getOrNull(c.currentIndex)
    LaunchedEffect(
        c.currentQualityType, c.currentLink?.quality,
        c.activeSourceName, c.currentIndex
    ) {
        val link = c.currentLink ?: return@LaunchedEffect
        val type = c.currentQualityType ?: return@LaunchedEffect
        if (link.subType.isNotEmpty() || type.isEmpty()) {
            return@LaunchedEffect
        }
        // Only embedded-track proof teaches: the link's own
        // files / an old memory re-deriving itself must not
        // refresh the entry as if newly proven.
        val fromEmbedded = link.subtitleUrls.isEmpty() &&
            link.audioUrls.none { audioTrackIsDub(it.first) }
        if (!fromEmbedded) return@LaunchedEffect
        // A manual intent recorded while the type was
        // unstated takes the proved type for its own row.
        c.playbackIntent?.takeIf { intent ->
            intent.type.isEmpty() &&
                intent.server.isNotBlank() &&
                intent.server.equals(
                    intentServerName(link, type),
                    ignoreCase = true
                ) &&
                intent.resolution == videoLinkResolution(link)
        }?.let { c.persistPlaybackIntent(it.copy(type = type)) }
        val key = qualityTypeMemoryKey(
            c.activeSourceName, link.quality, link.url
        )
        if (c.rememberedQualityTypes[key] == type) {
            return@LaunchedEffect
        }
        val updated = (c.rememberedQualityTypes + (key to type))
            .entries.toList().takeLast(200)
            .associate { it.key to it.value }
        c.rememberedQualityTypes = updated
        c.prefs.edit()
            .putString(
                "player_quality_type_memory",
                encodeQualityTypeMemory(updated)
            )
            .apply()
    }

    // Skip intervals, length-matched against the stream's real
    // duration (1.3.0, Part B): until the duration is known the
    // raw results match NOTHING — an unverifiable timestamp is
    // never acted on. The active interval is the one the play
    // head sits inside right now.
    c.skipMatched = remember(c.skipRaw, c.durationMs) {
        if (c.durationMs > 0) {
            com.xanyme.app.data.SkipTimes.match(c.skipRaw, c.durationMs / 1000.0)
        } else {
            emptyList()
        }
    }
    // 1.17.1 (Defect 5 corrected): the pill serves the
    // OPENING and ENDING songs only — recap intervals stay
    // matched (the seek bar still marks them) but never
    // raise the pill; the owner's rule is Skip OP / Skip ED.
    c.activeSkip = com.xanyme.app.data.SkipTimes.activeAt(
        c.skipMatched.filter { it.type != "recap" },
        c.positionMs / 1000.0
    )
    // When the pill's interval ends while the pill holds focus,
    // focus goes home to the seek bar — it never dies with the
    // pill (see skipPillFocused). 1.22.8 (row 78): the pill
    // only exists while the controls show, so the seek bar is
    // claimed only then; with controls hidden the anchor
    // already holds focus (anchorParked) and a claim here
    // would target a disposed seek bar.
    LaunchedEffect(c.activeSkip) {
        if (c.activeSkip != null) c.lastSkip = c.activeSkip
        if (c.activeSkip == null && c.skipPillFocused) {
            c.skipPillFocused = false
            if (c.controlsVisible) c.seekGate.claim()
        }
    }
    LaunchedEffect(c.activeSkip?.let { "${it.type}:${it.startSec}:${it.endSec}" }) {
        val iv = c.activeSkip
        if (iv == null) {
            c.skipAutoWindow = false
            c.skipWindowKey = null
            return@LaunchedEffect
        }
        val key = "${iv.type}:${iv.startSec}:${iv.endSec}"
        if (key == c.skipWindowKey) return@LaunchedEffect
        c.skipWindowKey = key
        if (c.autoSkipFor(iv.type) ||
            c.prefSkipMode == PlayerPrefs.SKIP_MODE_OFF
        ) {
            return@LaunchedEffect
        }
        c.skipAutoWindow = true
        var remainingMs = 10_000L
        var lastTick = android.os.SystemClock.uptimeMillis()
        while (remainingMs > 0L) {
            kotlinx.coroutines.delay(50L)
            val now = android.os.SystemClock.uptimeMillis()
            if (c.isPlayingNow) remainingMs -= (now - lastTick)
            lastTick = now
        }
        c.skipAutoWindow = false
        if (c.skipPillFocused && !c.controlsVisibleNow) {
            c.skipPillFocused = false
            if (c.isTv) c.controlsAnchorGate.claim()
        }
    }
    // Focus guarantee during the window (fresh review):
    // OK must work whether controls were up or down at
    // segment start. Controls hidden + window open + no
    // overlay = Skip holds focus. Controls auto-hiding
    // mid-window re-runs this and claims Skip; a panel
    // closing mid-window does too. Deliberate Down off
    // the pill does not re-run it (no key change), so
    // escape stays escape.
    LaunchedEffect(
        c.skipAutoWindow, c.controlsVisible, c.settingsOpen,
        c.sourcesOpen, c.episodesOpen, c.nextCardVisible, c.screenLocked
    ) {
        if (c.isTv && c.skipAutoWindow && !c.controlsVisible &&
            !c.screenLocked && !c.settingsOpen && !c.sourcesOpen &&
            !c.episodesOpen && !c.nextCardVisible &&
            !c.skipGate.isFocused
        ) {
            c.skipGate.claim(1_500L)
        }
    }
    LaunchedEffect(
        c.activeSkip, c.prefAutoSkipOp, c.prefAutoSkipEd,
        c.prefSkipMode, c.isPlaying
    ) {
        val iv = c.activeSkip ?: return@LaunchedEffect
        if (!c.autoSkipFor(iv.type) || !c.isPlaying) return@LaunchedEffect
        val key = "${iv.type}:${iv.startSec}:${iv.endSec}"
        // Auto once (Patch F3) skips the first entry per
        // episode open — the shipped behaviour; Auto
        // skips every entry. This effect is keyed by the
        // active segment, so Auto cannot loop in place.
        if (c.prefSkipMode == PlayerPrefs.SKIP_MODE_AUTO_ONCE) {
            if (key in c.autoSkippedKeys) return@LaunchedEffect
            c.autoSkippedKeys = c.autoSkippedKeys + key
        }
        // Landing pad + clamp in one place (SkipTimes.landingMs).
        val endMs = com.xanyme.app.data.SkipTimes.landingMs(iv, c.durationMs)
        c.exoPlayer.seekToSkipLanding(endMs)
        c.positionMs = endMs
        c.playerNote = when (iv.type) {
            "op", "mixed-op" -> "Skipped intro"
            "ed", "mixed-ed" -> "Skipped ending"
            else -> "Skipped"
        }
    }
    LaunchedEffect(Unit) { c.lightsUp = true }
    val lightsAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (c.lightsUp) 0f else 1f,
        // Patch D: 250 ms On, 80 ms Reduced, snap Off —
        // never delays the first frame in any mode.
        animationSpec = com.xanyme.app.ui.theme.XMotion
            .exit(com.xanyme.app.ui.theme.MotionPolicy.ACCENT_MS),
        label = "lightsDown"
    )
    c.lightsAlpha = lightsAlpha

    // Material 3 chrome motion (1.5.0): the controls used to
    // SNAP — composed and disposed by a bare `if`, no
    // transition at all (the owner's "no smoothness, no
    // animations"). The PHONE chrome rides one animated progress
    // on the M3 tokens (300 ms Emphasized Decelerate in,
    // 200 ms Emphasized Accelerate out): the top bar fades and
    // settles down 16dp, the bottom bar fades and rises 16dp,
    // the centre cluster fades and scales from 96%. The
    // composition lingers for the exit (chromeMounted) — the
    // same linger the lights-down layer uses — and the focus
    // machinery is untouched: the anchor parks the moment
    // controlsVisible flips, exactly as before; a fading bar
    // never holds focus hostage. The TV chrome's visibility
    // rides the transitions pack's TvPlayerChrome instead
    // (1.16.0, at the chrome's call site below); [chromeWanted]
    // is the one visibility truth both motions read.
    // Phone (1.23.4): player chrome never shows under an
    // open panel — seek bar, doors and centre controls
    // bleeding around/through the sheet was the overlap
    // in the owner's video. Closing the panel brings the
    // chrome back (controlsVisible never flipped). TV
    // chrome behaviour is unchanged.
    c.chromeWanted = c.controlsVisible && !c.nextCardVisible && !c.screenLocked && !inPip && !c.loading && c.streamError == null && c.resumePrompt == null && !c.externalReturnAskOpen && !c.externalBounceOpen && !c.externalBounceOpen && c.externalMessage == null && c.externalPickerChoices == null &&
        (c.isTv || (!c.settingsOpen && !c.episodesOpen && !c.sourcesOpen))
    LaunchedEffect(c.chromeWanted, c.settingsOpen, c.sourcesOpen, c.episodesOpen, c.isTv) {
        if (c.isTv && c.chromeWanted && !c.settingsOpen &&
            !c.sourcesOpen && !c.episodesOpen && !c.nextCardVisible &&
            // Key-wake during the skip window must not
            // steal focus off Skip (fresh review).
            !(c.skipAutoWindow && c.skipPillFocused)
        ) {
            // Verified + bounded retry (row 97): covers
            // EVERY panel close — settings (exit linger),
            // quality/audio/subs (settings sections),
            // episodes and sources (same-frame unmount) —
            // manual, Back and the 15 s auto-close alike,
            // because all of them flip these same flags.
            claimFocusVerified(c.seekGate) {
                c.chromeWantedNow && !c.settingsOpenNow &&
                    !c.sourcesOpenNow && !c.episodesOpenNow &&
                    !c.nextCardNow && !c.pillFocusedNow &&
                    !(c.skipWindowNow && c.skipFocusedNow)
            }
        }
    }
    // 1.22.8 (row 78): the skip pill rides the chrome now, so
    // hiding the controls (tap off, 5 s auto-hide, lock, PiP,
    // loading/error/resume) hides the pill in the same frame.
    // A hidden pill must never hold or steal D-pad focus: if
    // it held focus, hand it to the always-composed anchor
    // (the controls-hidden resting place — anchorParked also
    // claims it on tap-off/auto-hide; this covers the hides
    // anchorParked does not, e.g. loading while controls were
    // up). Overlays that own focus (settings/episodes/sources,
    // next card, resume prompt) are never stolen from — the
    // pill is gated off under them already, so it cannot be
    // the focused node then. The pill never claims focus on
    // reappear (1.17.9); controls returning claim the seek
    // bar via the effect above.
    LaunchedEffect(c.chromeWanted) {
        if (!c.chromeWanted) c.tvPillFocused = false
    }
    LaunchedEffect(c.chromeWanted) {
        if (!c.chromeWanted && c.skipPillFocused && !c.skipAutoWindow) {
            c.skipPillFocused = false
            if (c.isTv && !c.settingsOpen && !c.sourcesOpen &&
                !c.episodesOpen && !c.nextCardVisible &&
                c.resumePrompt == null
            ) {
                c.controlsAnchorGate.claim()
            }
        }
    }
    LaunchedEffect(c.chromeWanted) {
        if (c.chromeWanted) {
            c.chromeMounted = true
        } else if (!c.isTv) {
            // Phone one-visibility truth (1.22.34): no
            // lingering invisible-but-tappable chrome —
            // Back/Source/Settings/transport show and
            // hide together with the tap, stable shape.
            c.chromeMounted = false
        } else {
            delay(
                com.xanyme.app.ui.theme.MotionPolicy
                    .durationFor(
                        com.xanyme.app.ui.theme.XMotion.mode,
                        com.xanyme.app.ui.theme.MotionPolicy.FOCUS_MS
                    ).toLong()
            )
            c.chromeMounted = false
        }
    }
    // The player note's own alpha (1.22.9 fresh review):
    // a failover / playing note must stay readable
    // when the controls auto-hide — it used to ride
    // chromeProgress inside the chrome block, so the very
    // news it carried faded with the bars. Lock and PiP
    // still suppress it (only Unlock shows on a locked
    // screen); loading/error/resume keep their own words.
    val playerNoteAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (c.playerNote != null && !c.screenLocked &&
            !inPip && !c.loading && c.streamError == null &&
            c.resumePrompt == null &&
            !c.externalReturnAskOpen && !c.externalBounceOpen && c.externalMessage == null &&
            c.externalPickerChoices == null
        ) {
            1f
        } else {
            0f
        },
        animationSpec = com.xanyme.app.ui.theme.XMotion
            .enter(com.xanyme.app.ui.theme.MotionPolicy.ACCENT_MS),
        label = "playerNote"
    )
    c.playerNoteAlpha = playerNoteAlpha
    // Patch D player controls: fade token (240 in /
    // 160 out, Reduced 80, Off snap); travel below is
    // gated to On. Input/play/seek never wait on it.
    val chromeProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (c.chromeWanted) 1f else 0f,
        animationSpec = if (c.chromeWanted) {
            com.xanyme.app.ui.theme.XMotion.enter(
                com.xanyme.app.ui.theme.MotionPolicy
                    .PLAYER_ENTER_MS
            )
        } else {
            com.xanyme.app.ui.theme.XMotion.exit(
                com.xanyme.app.ui.theme.MotionPolicy
                    .PLAYER_EXIT_MS
            )
        },
        label = "playerChrome"
    )
    c.chromeProgress = chromeProgress
    LaunchedEffect(c.settingsOpen, c.isTv) {
        if (c.settingsOpen) {
            c.panelMounted = true
        } else if (c.isTv) {
            c.panelMounted = false
        } else {
            delay(
                com.xanyme.app.ui.theme.MotionPolicy
                    .durationFor(
                        com.xanyme.app.ui.theme.XMotion.mode,
                        com.xanyme.app.ui.theme.MotionPolicy
                            .PLAYER_EXIT_MS
                    ).toLong()
            )
            c.panelMounted = false
        }
    }
    val panelProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (c.settingsOpen) 1f else 0f,
        animationSpec = if (c.settingsOpen) {
            com.xanyme.app.ui.theme.XMotion.enter(
                com.xanyme.app.ui.theme.MotionPolicy.SHEET_MS
            )
        } else {
            com.xanyme.app.ui.theme.XMotion.exit(
                com.xanyme.app.ui.theme.MotionPolicy
                    .PLAYER_EXIT_MS
            )
        },
        label = "playerPanel"
    )
    c.panelProgress = panelProgress
    PlayerContent(c)
}
