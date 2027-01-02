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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AnimeSourcePick
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.HistoryEntry
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LibraryStore
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.LocalPlaybackStore
import com.xanyme.app.data.LocalProxyServers
import com.xanyme.app.data.PlaybackCache
import com.xanyme.app.data.PlaybackSettings
import com.xanyme.app.data.PlaybackStore
import com.xanyme.app.data.VideoLink
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.data.fullReason
import com.xanyme.app.data.plainUserReason
import com.xanyme.app.data.userReason
import com.xanyme.app.isTv
import com.xanyme.app.ui.theme.AccentStore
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
// Player logic, resolver glue, prefs and track typing
// Owns: pure helpers, VideoResolver, PlayerPrefs, subtitle/audio typing, Quality row building
// Must never break: direct fast playback, Quality completeness, subtitle/audio language truth, external handoff data
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

/** A loader failure that names the stage it died at (plan Step 5:
 *  player errors name the stage and the real reason, never a bare
 *  "can't play"). [reason] is the plain-words line the viewer sees
 *  (1.1.9: never a raw exception name); [detail] carries the full
 *  technical text, which goes to Diagnostics, not the TV. */
class StageException(
    val stage: String,
    val reason: String,
    val detail: String = reason
) : Exception("$stage: $reason")

sealed interface ResolveOutcome {
    data class Success(
        val videos: List<VideoLink>,
        val sourceName: String,
        val sourceId: Long = 0L,
        // Hosters that failed while others answered (1.22.9,
        // row 84) — named in the Quality panel + Diagnostics,
        // never silently dropped.
        val dropped: List<ExtensionBridge.DroppedHoster> = emptyList(),
        // The episode's source URL: identity for matching
        // late hoster arrivals to THIS episode's Quality.
        val episodeUrl: String = "",
        // Patch B: the serving source's own anime entry
        // + episode list, carried from the match that
        // already fetched them. The session road used
        // to re-match after success to rebuild its
        // navigation request — a second episodes fetch
        // on every Play for paired shows (the paired
        // road bypasses the match cache). Null/empty
        // only when a road has no match to carry.
        val anime: eu.kanade.tachiyomi.animesource
            .model.SAnime? = null,
        val episodes: List<eu.kanade.tachiyomi
            .animesource.model.SEpisode> = emptyList()
    ) : ResolveOutcome

    data class Failure(val stage: String, val reason: String, val detail: String = reason) : ResolveOutcome
}

/**
 * One entry in the in-player source switcher (1.17.0, spec §4):
 * [key] is "auto" or a source id string (the same shape the
 * per-anime pick store carries); [note] is the plain line under
 * the name ("Has this anime · N episodes", Auto's rule);
 * [available] false renders the entry dimmed and untappable.
 */
data class PlayerSourceOption(
    val key: String,
    val name: String,
    val note: String?,
    val available: Boolean
)

/** The result of an in-player source switch (1.17.0, spec §4):
 *  Success hands the core the new link set + the source's name;
 *  Failure carries ONE plain-words reason for the on-screen note
 *  and leaves the current playback completely untouched. */
sealed interface SourceSwitchOutcome {
    data class Success(
        val videos: List<VideoLink>,
        val sourceName: String,
        val dropped: List<ExtensionBridge.DroppedHoster> = emptyList(),
        // The source that ACTUALLY served (exclusive manual
        // picks make this the picked source; Auto names its
        // winner instead of mislabelling the pick).
        val sourceId: Long = 0L,
        val episodeUrl: String = "",
        // Patch A: the serving show's own URL/title, so a
        // first frame can record the last-played identity
        // without re-deriving where playback came from.
        val animeUrl: String = "",
        val animeTitle: String = "",
        // Side effects (persist pick, active key, nav carry)
        // run ONLY when PlayerCore applies this result as
        // the current generation — a superseded loader must
        // never persist its pick over the viewer's newer one.
        val commit: (() -> Unit)? = null
    ) : SourceSwitchOutcome
    data class Failure(val plainReason: String) : SourceSwitchOutcome
}

/** One session-road resolve on another source: links plus
 *  the navigation request to carry if PlayerCore applies it. */
internal data class SessionResolve(
    val videos: List<VideoLink>,
    val sourceName: String,
    val sourceId: Long,
    val dropped: List<ExtensionBridge.DroppedHoster>,
    val request: com.xanyme.app.data.PlaybackRequest?,
    val episodeUrl: String = "",
    // Patch A: serving show identity (see LoadedLinks).
    val animeUrl: String = "",
    val animeTitle: String = "",
    // Plain failure reason when a catalog leg (search /
    // episodes / videos) failed (reviewer P1): carried
    // through instead of collapsing to null, so a 429
    // stop line — and the Unlock door beside it — is
    // what the viewer reads, never a generic line.
    // Non-null only with empty [videos].
    val failureReason: String? = null
)

/** What a player loader hands the core (1.22.9): the ranked
 *  link list, any hosters that dropped while resolving it
 *  (row 84), and the serving source's name/id for notes and
 *  the Diagnostics link-list record. Local downloads pass
 *  just their one file link. */
data class LoadedLinks(
    val videos: List<VideoLink>,
    val dropped: List<ExtensionBridge.DroppedHoster> = emptyList(),
    val sourceName: String? = null,
    val sourceId: Long = 0L,
    val episodeUrl: String = "",
    // Patch A: the serving show's own URL/title for the
    // last-played identity recorded on first frame.
    val animeUrl: String = "",
    val animeTitle: String = "",
    // Caller side effects, applied by PlayerCore only when
    // this load is still the current generation.
    val commit: (() -> Unit)? = null,
    // Honest failover (1.23.30): when [videos] is
    // empty because the next-source resolve failed,
    // the REAL per-source reasons ride here instead
    // of collapsing to null / a generic line.
    val failureReason: String? = null,
    val failureDetail: String = ""
)

private const val DEFAULT_UA =
    "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

/**
 * Stall watchdog threshold (1.17.3): how long playback may
 * make NO progress while it should be playing before the
 * watchdog walks the failover ladder. Long enough to ride
 * out a slow source's bad patch (the slow-source grace),
 * short enough that a dead stream doesn't sit frozen.
 */
internal const val STALL_THRESHOLD_MS = 20_000L

/** Black-stream first-frame watchdog (Patch B,
 *  tightened 1.23.22): no rendered first frame walks
 *  the same failover ladder. When NOTHING is
 *  advancing (still buffering, no picture) the bar
 *  is StreamWalkPolicy.FIRST_FRAME_WATCHDOG_MS
 *  (10s — a stuck switch, not buffering patience);
 *  when playback IS advancing (audio playing,
 *  position moving, picture black) the old 20s
 *  stall bar stands, so advancing playback is never
 *  cut at 10s. Pure: [waitedMs] is accumulated time
 *  the stream owed the viewer a picture
 *  (playWhenReady, not held/paused), so a viewer
 *  pause before the first frame never fires it on
 *  resume. */
internal fun firstFrameWatchdogDue(
    waitedMs: Long,
    firstFrameRendered: Boolean,
    alreadyFired: Boolean,
    advancing: Boolean = false
): Boolean = !firstFrameRendered && !alreadyFired &&
    (com.xanyme.app.data.StreamWalkPolicy
        .firstFrameWatchdogDue(waitedMs, advancing) ||
        (advancing &&
            waitedMs >= STALL_THRESHOLD_MS))

/** Next-episode prefetch gate (Patch B): prefetch
 *  waits until this episode's first buffer is filled
 *  (30s buffered ahead, or the whole remainder of a
 *  short episode buffered) so it never competes with
 *  the opening buffer. Halfway fallback: a short
 *  episode whose buffer never gets 30s ahead still
 *  prefetches once half watched — never so late the
 *  next episode starts cold. Unknown duration: the
 *  buffered-ahead leg alone decides. */
internal const val PREFETCH_BUFFER_AHEAD_MS = 30_000L

internal fun prefetchDue(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    weakDevice: Boolean = false
): Boolean {
    // Adaptive preload throttle: weak devices preload
    // only when this episode is fully buffered or
    // three-quarters watched — never competing with
    // the opening buffer. Strong/powerful as before.
    if (weakDevice) {
        return (durationMs > 0L &&
            bufferedMs >= durationMs) ||
            (durationMs > 0L &&
                positionMs >= durationMs * 3 / 4)
    }
    if (bufferedMs - positionMs >=
        PREFETCH_BUFFER_AHEAD_MS
    ) {
        return true
    }
    if (durationMs > 0L && bufferedMs >= durationMs) {
        return true
    }
    return durationMs > 0L &&
        positionMs >= durationMs / 2
}

/**
 * Details-fill buffer gate (1.23.37), local to the
 * player so it never depends on a StreamWalkPolicy
 * signature: preset-aware, with low-buffer hysteresis.
 * The old fixed 30 s bar starved the Light preset
 * (min 15 s / max 30 s buffered ahead is its whole
 * window) and its halfway leg launched the fill with
 * almost nothing buffered, competing with a stream
 * already struggling. Resume/start bar = the preset's
 * own minBuffer (Light 15 s, Standard 20 s, Generous
 * 30 s); the halfway leg still needs half that bar
 * buffered ahead; a fully buffered remainder is due
 * at once (nothing left to compete with). Pure.
 */
internal fun detailsFillResumeBufferMs(
    presetMinBufferMs: Int
): Long = presetMinBufferMs.coerceIn(10_000, 30_000)
    .toLong()

internal fun detailsFillHalfwayBufferMs(
    presetMinBufferMs: Int
): Long = (detailsFillResumeBufferMs(presetMinBufferMs) / 2)
    .coerceAtLeast(5_000L)

/** Pause bar, well under the resume bar (hysteresis):
 *  dipping under it pauses NEW detail launches, and
 *  only climbing back to the resume bar restarts
 *  them — a rebuffer that recovers to the 2.5-3 s
 *  after-rebuffer buffer never flaps the fill. */
internal fun detailsFillPauseBufferMs(
    presetMinBufferMs: Int
): Long = (detailsFillResumeBufferMs(presetMinBufferMs) / 4)
    .coerceIn(3_000L, 6_000L)

/** Time-based details-fill fallback (review fix):
 *  a stream that holds a steady few seconds ahead
 *  but never reaches the preset resume bar (and is
 *  not halfway) left a paused fill paused forever —
 *  resume was unreachable. Twenty seconds of actual
 *  playing since the first frame with at least 5 s
 *  buffered ahead is due: playback is proven
 *  healthy, the fill is bounded/serial behind it,
 *  and buffering still pauses new launches. Pure. */
internal fun detailsFillTimeFallbackDue(
    playingSinceFirstFrameMs: Long,
    bufferedAheadMs: Long
): Boolean = playingSinceFirstFrameMs >= 20_000L &&
    bufferedAheadMs >= 5_000L

internal fun detailsFillDueLocal(
    bufferedAheadMs: Long,
    positionMs: Long,
    durationMs: Long,
    presetMinBufferMs: Int,
    playingSinceFirstFrameMs: Long = 0L
): Boolean {
    val ahead = bufferedAheadMs.coerceAtLeast(0L)
    if (detailsFillTimeFallbackDue(
            playingSinceFirstFrameMs, ahead
        )
    ) {
        return true
    }
    if (ahead >=
        detailsFillResumeBufferMs(presetMinBufferMs)
    ) {
        return true
    }
    if (durationMs > 0L && positionMs >= 0L &&
        positionMs + ahead >= durationMs
    ) {
        // Whole remainder buffered: due even when the
        // remainder is shorter than the resume bar.
        return ahead > 0L
    }
    return durationMs > 0L &&
        positionMs >= durationMs / 2 &&
        ahead >= detailsFillHalfwayBufferMs(
            presetMinBufferMs
        )
}

/**
 * Should NEW detail launches pause for buffer health?
 * Buffering always pauses (never cancels — in-flight
 * slots finish, the queue survives); a low buffer
 * pauses before the rebuffer lands; once paused, only
 * the resume bar (or a fully buffered remainder, or
 * halfway with its minimum) unpauses. Pure.
 */
internal fun detailsPausedForBuffer(
    buffering: Boolean,
    bufferedAheadMs: Long,
    positionMs: Long,
    durationMs: Long,
    presetMinBufferMs: Int,
    currentlyPaused: Boolean,
    playingSinceFirstFrameMs: Long = 0L
): Boolean {
    if (buffering) return true
    val ahead = bufferedAheadMs.coerceAtLeast(0L)
    return if (currentlyPaused) {
        !detailsFillDueLocal(
            ahead, positionMs, durationMs,
            presetMinBufferMs,
            playingSinceFirstFrameMs
        )
    } else {
        ahead <
            detailsFillPauseBufferMs(presetMinBufferMs) &&
            !detailsFillDueLocal(
                ahead, positionMs, durationMs,
                presetMinBufferMs,
                playingSinceFirstFrameMs
            )
    }
}

/**
 * Manual subtitle-offset re-prepare decision
 * (1.23.37): the parser shifts cues at parse time, so
 * already-buffered cues keep the OLD offset until the
 * item is rebuilt. A manual change re-prepares the
 * SAME link at the same place (debounced by the
 * caller); an unchanged value, a link that is no
 * longer current, or a stream with no text at all
 * never re-prepares. A signed-looking link never
 * re-prepares either (review fix): rebuilding the
 * item re-fetches the signed address, which may be
 * single-use or aged out, and a subtitle-timing tap
 * must not kill a playing stream — the caller says
 * so plainly and the live parser offset applies to
 * cues parsed from then on. Pure.
 */
internal fun subOffsetReprepareDue(
    oldOffsetMs: Int,
    newOffsetMs: Int,
    scheduledLinkUrl: String,
    currentLinkUrl: String,
    hasText: Boolean
): Boolean = hasText &&
    scheduledLinkUrl.isNotBlank() &&
    scheduledLinkUrl == currentLinkUrl &&
    !com.xanyme.app.data.StreamWalkPolicy
        .looksSignedUrl(scheduledLinkUrl) &&
    PlayerPrefs.clampSubtitleOffsetMs(oldOffsetMs) !=
    PlayerPrefs.clampSubtitleOffsetMs(newOffsetMs)

/**
 * Quality-tap fresh-resolve decision (review fix),
 * mirroring the bridge's variantNeedsFreshResolve:
 * uninitialized always resolves; an initialized
 * placeholder (blank / about:blank / null address —
 * nothing playable rides it) resolves; an
 * initialized SIGNED address resolves fresh on the
 * tap (the kept copy may have aged). Only an
 * initialized, usable, unsigned address is final
 * and plays as stated. Pure.
 */
internal fun variantFreshResolveDue(
    initialized: Boolean,
    url: String
): Boolean =
    com.xanyme.app.data.StreamWalkPolicy
        .isBlankPlaceholderUrl(url) ||
        com.xanyme.app.data.StreamWalkPolicy
            .looksSignedUrl(url) ||
        !initialized

/**
 * Does a Quality tap enter the kept-variant fresh
 * resolve instead of preparing the stated link?
 * [matchingVariants] are the kept variants matching
 * the tapped height/title, as initialized-to-url.
 * A matching variant that needs a fresh resolve
 * enters; a tapped link that itself needs one
 * enters when a matching kept variant exists to
 * resolve against (its stated copy may be the aged
 * signed one); the kept-placeholder mirror stands:
 * an uninitialized link with any kept variant
 * enters. No kept variant at all = nothing to
 * resolve against, the stated link plays as-is.
 * Pure.
 */
internal fun keptQualityResolveDue(
    linkInitialized: Boolean,
    linkUrl: String,
    matchingVariants: List<Pair<Boolean, String>>,
    hasAnyKeptVariant: Boolean
): Boolean =
    matchingVariants.any { (initialized, url) ->
        variantFreshResolveDue(initialized, url)
    } ||
        (matchingVariants.isNotEmpty() &&
            variantFreshResolveDue(
                linkInitialized, linkUrl
            )) ||
        (!linkInitialized && hasAnyKeptVariant)

/**
 * Exact borrowed-file identity (review fix): donor
 * headers route ONLY the stamped borrowed files
 * still present on the link. A stamped set disjoint
 * from the current files routes nothing — never
 * every file (the link's own files beside a stale
 * stamp must not fetch under the donor identity) —
 * and a legacy unstamped borrowed set routes
 * nothing either: without the stamp no file can be
 * proven the donor's, so exact-stamped-only is the
 * safe road. New borrows always stamp. Pure.
 */
internal fun borrowedSubtitleRouteUrls(
    link: VideoLink
): Set<String> = link.borrowedSubtitleUrls.toSet()
    .intersect(
        link.subtitleUrls.map { it.second }.toSet()
    )

/**
 * Hard-server borrowed strip (review fix): remove
 * exactly the stamped borrowed files, keep every
 * other file (own files always stay selectable),
 * and clear the borrowed identity once no stamped
 * file remains. A legacy unstamped link is left
 * untouched — borrowedFrom alone cannot prove
 * which files are the donor's, and stripping all
 * of them could drop the server's own files.
 * Caller decides the link is hard. Pure.
 */
internal fun hardStripBorrowedSubtitles(
    link: VideoLink
): VideoLink {
    val stamped = link.borrowedSubtitleUrls.toSet()
    if (stamped.isEmpty()) return link
    return link.copy(
        subtitleUrls = link.subtitleUrls.filter {
            it.second !in stamped
        },
        borrowedSubtitlesFrom = "",
        borrowedSubtitleHeaders = emptyMap(),
        borrowedSubtitleUrls = emptyList()
    )
}

/**
 * Playback-cache header identity (review fix): the
 * cache key hashes the header set it is handed, so
 * it must name BOTH identities a prepare fetches
 * under — the stream's base headers and, when
 * subtitle routing is active, the subtitle/donor
 * headers. Subtitle entries are namespaced so a
 * donor Referer never overwrites the stream's in
 * the combined map; no subtitle routing = the base
 * set alone, exactly the old identity. Pure.
 */
internal fun playbackCacheHeaderIdentity(
    baseHeaders: Map<String, String>,
    subtitleHeaders: Map<String, String>
): Map<String, String> = if (subtitleHeaders.isEmpty()) {
    baseHeaders
} else {
    baseHeaders + subtitleHeaders.mapKeys {
        "subtitle:" + it.key
    }
}

/** Cue-heal watch window (1.22.15, row 128; reviewer P1-2):
 *  45 s of accumulated PLAYING (episode) time with a
 *  selected text track and zero cues before the
 *  twin/next-language swap. 10 s false-healed silent
 *  openings/OPs and quiet resume scenes — a healthy track
 *  was swapped away before its first line. 45 s of actual
 *  playback, restarted by any seek, is the evidence bar;
 *  a truly dead track still heals inside the first scene
 *  or so, and the cap/tried set bound the cost. */
internal const val CUE_HEAL_WINDOW_MS = 45_000L

/** Position jump (reviewer P1-2) that restarts the cue-heal
 *  watch: the ticker runs every 500 ms, so honest playback
 *  (even 2x hold-boost, speed changes mid-tick) moves the
 *  position within ~1 s of the expected advance; a seek
 *  (±10 s skip, slider, resume jump) lands far outside it.
 *  A sub-2.5 s nudge does not restart — the silent stretch
 *  it crosses is too small to change the evidence. */
internal const val CUE_HEAL_SEEK_JUMP_MS = 2_500L

/** No-subtitle note settle window (1.22.16): a text
 *  rendition can land in a later Tracks update than the
 *  video/audio groups (the 1.22.13 dub case), so "this
 *  server carries no subtitles" is only said after the
 *  stream has actually PLAYED this long with zero text
 *  tracks reported. Buffering/paused time does not count;
 *  a track arriving inside the window cancels the note. */
internal const val NO_SUB_NOTE_SETTLE_MS = 5_000L

/** Early honest subtitle note: a selected track with zero
 *  cues this long into actual playback (and past the opening
 *  window) earns a "haven't appeared yet — checking" note
 *  once, instead of silence until the 45 s heal. The heal
 *  bar itself is unchanged; this only speaks sooner. */
internal const val SUBTITLE_CHECKING_NOTE_MS = 15_000L


/**
 * True when one separate-audio track's own lang words name a
 * dub (1.22.8, row 77): an explicit dub marker ("English
 * Dub", "Dubbed", plain "Dub"), or a recognised language that
 * is not the original/Japanese audio ("English", "en",
 * "Hindi", "hi-IN", "Spanish"…). Japanese/original/default
 * audio is NOT dub evidence — a soft-sub stream's own audio
 * track must never relabel it Dub. Generic words ("Audio",
 * "Default", "Unknown", "Main") name no language and count
 * for nothing: only real language names/codes (the Locale
 * tables) qualify, never [canonicalLanguageName]'s
 * any-long-word fallback.
 */
internal fun audioTrackIsDub(lang: String): Boolean {
    val s = lang.lowercase().trim()
    if (s.isEmpty()) return false
    if (Regex("""\bdub(bed|bing)?\b""").containsMatchIn(s)) return true
    // Original-audio words outrank a stray language word
    // ("Japanese (Original)", "Original audio").
    if (Regex("""\b(original|japanese|jpn|ja)\b""").containsMatchIn(s)) {
        return false
    }
    // A bare code ("en", "hi-IN", "spa") reads by its primary
    // subtag only — 2-letter codes like it/as/or/he are also
    // English words and must never match inside a phrase.
    val primary = s.substringBefore('-').substringBefore('_')
    if (primary in DUB_LANGUAGE_CODES &&
        s.matches(Regex("""[a-z]{2,3}([-_][a-z0-9]+)*"""))
    ) {
        return true
    }
    val tokens = s.split(Regex("""[^a-z]+""")).filter { it.isNotEmpty() }
    return tokens.any { it in DUB_LANGUAGE_NAMES }
}

/**
 * Which separate/embedded audio track a Dub-labelled server
 * must actually play (fresh-review fix, label = playback):
 * the first track whose own words name a dub
 * ([audioTrackIsDub] — non-Japanese language or an explicit
 * dub marker), preferring [preferredLangs] in order (the
 * viewer's manual pick this session, then per-show memory,
 * then the preferred-language setting) when one of them
 * names a dub track that is really there. -1 when the
 * server carries no dub track at all (its picture may
 * already be dubbed; nothing to switch).
 */
internal fun dubAudioPickIndex(
    trackLangs: List<String>,
    preferredLangs: List<String>
): Int {
    val dubIndices = trackLangs.indices.filter {
        audioTrackIsDub(trackLangs[it])
    }
    if (dubIndices.isEmpty()) return -1
    for (preferred in preferredLangs) {
        if (preferred.isBlank() || preferred == "orig") continue
        val hit = dubIndices.firstOrNull {
            languageMatches(preferred, trackLangs[it])
        }
        if (hit != null) return hit
    }
    return dubIndices.first()
}

/**
 * Which embedded track is the original audio (the Soft/Hard
 * switch-back target): the first Japanese/original track,
 * or -1 when none is named (the stream default then stands
 * — never guess a language a track didn't declare).
 */
/**
 * Which audio language the auto-apply wants
 * (second-review P2): a MANUAL pick this session
 * leads everything — a late subtitle reattach
 * rebuilds the item, and the viewer's hand-picked
 * language (or "orig", which blocks any preferred
 * dub) must re-apply on the new track groups, not
 * fall back to memory/intent/Settings. Without a
 * manual pick: intent memory, then Settings.
 */
internal fun wantedAudioLanguage(
    manualThisSession: Boolean,
    manualLang: String?,
    intentAudio: String?,
    preferredLang: String,
    audioIntent: AudioIntent? = null
): String = when {
    // Explicit Dub tap beats a stale remembered "orig"
    // (Gemini 2B-4): orig must never silence Dub.
    audioIntent is AudioIntent.ExplicitDub ->
        audioIntent.languageHint?.takeIf { it.isNotBlank() }
            ?: preferredLang
    audioIntent is AudioIntent.ExplicitTrack ->
        audioIntent.language.orEmpty()
    // Explicit Sub tap: original audio, manual dub
    // from a previous server must not carry over.
    audioIntent is AudioIntent.ExplicitSub -> ""
    manualThisSession && manualLang == "orig" -> ""
    manualThisSession && !manualLang.isNullOrBlank() ->
        manualLang
    intentAudio.isNullOrBlank() -> preferredLang
    intentAudio == "orig" -> ""
    else -> intentAudio
}

internal fun originalAudioPickIndex(trackLangs: List<String>): Int =
    trackLangs.indexOfFirst {
        Regex("""\b(original|japanese|jpn|ja)\b""")
            .containsMatchIn(it.lowercase())
    }

/** No-silent-variant invariant (1.22.35, Aniyomi/Anikku
 * behaviour): when separate audio tracks exist, one is
 * ALWAYS selected — preferred language, then intent
 * (dub/original), then first real track. Generic labels
 * count as real audio. -1 only when no separate track. */
internal fun separateAudioPickIndex(
    trackLangs: List<String>,
    preferredLangs: List<String>,
    intent: String?,
    hasEmbeddedAudio: Boolean = true
): Int {
    if (trackLangs.isEmpty()) return -1
    for (preferred in preferredLangs) {
        if (preferred.isBlank()) continue
        if (preferred == "orig") {
            // Original means original (reviewer P1):
            // no original separate track = the
            // embedded/original audio (-1), never a
            // fall-through to a preferred-language
            // dub file or the first dub track.
            val orig = originalAudioPickIndex(trackLangs)
            // Video-only stream: never drop audio for an
            // unlabelled original; first real track wins.
            return if (orig >= 0 || hasEmbeddedAudio) orig else 0
        }
        val hit = trackLangs.indices.firstOrNull {
            languageMatches(preferred, trackLangs[it])
        }
        if (hit != null) return hit
    }
    return when (intent) {
        "dub" -> dubAudioPickIndex(trackLangs, preferredLangs)
            .takeIf { it >= 0 } ?: 0
        "original" -> originalAudioPickIndex(trackLangs)
            .takeIf { it >= 0 }
            ?: trackLangs.indices.firstOrNull { !audioTrackIsDub(it.let(trackLangs::get)) }
            ?: 0
        else -> originalAudioPickIndex(trackLangs)
            .takeIf { it >= 0 } ?: 0
    }
}

/** Honest separate-audio menu label. */
internal fun separateAudioLabel(raw: String): String {
    val name = displayLanguageName(raw)
    return when {
        Regex("""\b(original|japanese|jpn|ja)\b""").containsMatchIn(raw.lowercase()) ->
            if (name.contains("Original", true)) name else "$name (Original)"
        audioTrackIsDub(raw) -> "$name Dub"
        name.isBlank() -> "Audio track"
        else -> name
    }
}

/** Server-type audio intent for a link becoming current:
 *  "dub" / "original" / null (type unknown — no intent,
 *  the previous audio choice rides as before). */
internal fun serverAudioIntentFor(subType: String): String? =
    when (subType) {
        "dub" -> "dub"
        "soft", "hard", "sub" -> "original"
        else -> null
    }

/** Language names a dub audio track may carry (lowercase,
 *  Locale English display names, Japanese excluded). */
internal val DUB_LANGUAGE_NAMES: Set<String> by lazy {
    java.util.Locale.getISOLanguages()
        .mapNotNull { code ->
            java.util.Locale.forLanguageTag(code)
                .getDisplayLanguage(java.util.Locale.ENGLISH)
                .lowercase().takeIf { it.isNotBlank() && it != "japanese" }
        }
        .toSet() + setOf(
            // Names sources write that Locale spells otherwise
            // or that are not ISO display names.
            "mandarin", "cantonese", "filipino", "tagalog",
            "brazilian", "latino", "castilian"
        )
}

/** Language codes a dub audio track may carry (ISO 639-1/2,
 *  Japanese ja/jpn excluded). Only a bare code value matches,
 *  read by its primary subtag ("en-US" -> en). */
internal val DUB_LANGUAGE_CODES: Set<String> = setOf(
    "en", "eng", "hi", "hin", "te", "tel", "ta", "tam",
    "ml", "mal", "kn", "kan", "bn", "ben", "mr", "mar",
    "pa", "pan", "ur", "urd", "gu", "guj", "or", "ori",
    "as", "asm", "es", "spa", "pt", "por", "fr", "fra",
    "de", "deu", "it", "ita", "ru", "rus", "ar", "ara",
    "id", "ind", "th", "tha", "vi", "vie", "ko", "kor",
    "zh", "zho", "chi", "tl", "fil", "tr", "tur", "pl",
    "pol", "nl", "nld", "sv", "swe", "da", "dan", "no",
    "nor", "fi", "fin", "cs", "ces", "hu", "hun", "ro",
    "ron", "uk", "ukr", "el", "ell", "he", "heb", "fa",
    "fas", "ms", "msa", "my", "mya", "km", "khm", "si",
    "sin", "ne", "nep", "ps", "pus", "sw", "swa"
)

/**
 * Sub-type from the source's own server title (1.22.7, rows
 * 69-71): the extension API has no hard-sub flag, so the words
 * the site itself shows (SUB / DUB / H-SUB servers) are parsed
 * here, once. Hard wins over sub ("H-SUB" contains "SUB").
 * 1.22.8 (row 77): a dub carried as separate audioTracks with
 * no dub word in the title fell through to the subtitle-files
 * fallback and was labelled Soft sub. Dub evidence from the
 * audio tracks' own lang words ([audioTrackIsDub]) wins over
 * that fallback. 1.22.9 fresh review: it also wins over a
 * GENERIC sub word in the title ("SUB HD-2" beside an English
 * dub audio file is the dub server, not Soft) — but never
 * over an EXPLICIT marker: "soft sub" stays Soft (its dub
 * audio file is an Audio-menu option there), H-SUB stays
 * Hard, DUB stays Dub. No marker + Japanese/original audio +
 * subtitle files = soft; no marker and no files = "" (the
 * source didn't say — never guessed).
 */
internal fun parseSubType(
    title: String,
    hasSubtitleFiles: Boolean,
    audioTrackLangs: List<String> = emptyList(),
    // 1.22.11 (row 98): more of the source's OWN evidence.
    // The hoster name rides inside [title] when the source
    // names its servers there (the extension API carries no
    // separate hoster field on a Video); the stream URL's
    // own path tokens ("/dub/", "hsub", "soft-sub"…) and
    // the subtitle tracks' lang words are read too. Every
    // leg is a word the source itself wrote — a type is
    // still never invented from silence.
    urlEvidence: String = "",
    subtitleTrackLangs: List<String> = emptyList()
): String {
    val s = title.lowercase()
    val hardTitle = Regex(
        """\b(h-?sub|hard\s?-?sub(bed)?|hardsubbed|burn(ed|t)[- ]?in)\b"""
    ).containsMatchIn(s)
    val dubTitle = Regex("""\bdub(bed|bing)?\b""").containsMatchIn(s)
    // Explicit soft only ("soft sub" / "softsubbed" /
    // "multi-sub"): the generic sub word below must not
    // outrank dub audio.
    val softTitle = Regex(
        """\b(soft|multi)\s?-?sub(bed|s)?\b"""
    ).containsMatchIn(s)
    // A server naming BOTH an explicit sub kind and Dub is
    // a dual server, not one type — say nothing here; the
    // row keeps the source's own words (videoLinkLabel).
    if (dubTitle && (hardTitle || softTitle)) return ""
    if (hardTitle) return "hard"
    if (dubTitle) return "dub"
    if (softTitle) return "soft"
    if (audioTrackLangs.any { audioTrackIsDub(it) }) return "dub"
    if (Regex("""\bsub(bed|s)?\b""").containsMatchIn(s)) {
        // Generic "Sub" is its own distinct type
        // (1.23.25): the source stated the sub side,
        // not Soft and not Hard — it groups/labels as
        // Sub, never folded into Soft sub and never
        // sunk to Not stated. Dub audio evidence above
        // still wins; explicit Soft/Hard above too.
        return "sub"
    }
    // URL path tokens: whole tokens only (split on every
    // non-letter), so a hoster CDN name that merely
    // CONTAINS "dub"/"sub" as letters never counts.
    val tokens = urlEvidence.lowercase()
        .split(Regex("""[^a-z]+""")).filter { it.isNotEmpty() }
    val pairs = tokens.zipWithNext()
        .map { (a, b) -> "$a $b" }.toSet()
    val urlHard = tokens.any {
        it in setOf("hsub", "hardsub", "hardsubbed")
    } || "hard sub" in pairs || "h sub" in pairs
    val urlDub = tokens.any { it in setOf("dub", "dubbed") }
    val urlSoft = tokens.any {
        it in setOf("softsub", "multisub")
    } || "soft sub" in pairs || "multi sub" in pairs
    val urlSub = tokens.any {
        it in setOf("sub", "subs", "subbed")
    }
    val urlKinds = listOf(urlHard, urlDub, urlSoft, urlSub)
        .count { it }
    if (urlKinds == 1) {
        return when {
            urlHard -> "hard"
            urlDub -> "dub"
            urlSoft -> "soft"
            else -> "sub"
        }
    }
    // Subtitle files (or named subtitle tracks) are soft
    // subs by construction — selectable text, not burned.
    if (hasSubtitleFiles || subtitleTrackLangs.isNotEmpty()) {
        return "soft"
    }
    return ""
}

/**
 * The type a quality row may honestly show (1.22.11,
 * row 98): the link's parsed type first, then the link's
 * own separate files, then — for the CURRENT link only,
 * the caller passes these only there — the embedded
 * tracks the stream itself reported at play time
 * (selectable text tracks = soft subs exist; dub-language
 * audio with NO original/Japanese track beside it = the
 * picture's own audio is the dub), then a type remembered
 * for this source+server from an earlier play where the
 * embedded evidence proved it. Still nothing = "" and the
 * row says "Type not stated" plainly.
 */
/**
 * The language the SOURCE stated for this link's server
 * (1.23.18): typed hoster identity first, title parse
 * only as fallback. AniDB's hoster states Japanese/
 * English while its videos are titled bare "1080p" —
 * title-only reading collapsed both to Server/NOT
 * STATED. Null = truly unstated, never invented.
 */
internal fun statedLanguageOf(link: VideoLink): String? =
    link.hoster.statedLanguage.trim().takeIf {
        it.isNotBlank()
    }?.let { canonicalLanguageName(it) ?: it }
        ?: titleLanguageOf(link)

internal fun effectiveSubType(
    link: VideoLink,
    embeddedTextTracks: Boolean = false,
    embeddedAudioLangs: List<String> = emptyList(),
    remembered: String = ""
): String {
    val hasOwnSubFiles = link.subtitleUrls.isNotEmpty() &&
        link.borrowedSubtitlesFrom.isBlank()
    return when {
        // A mislabeled "hard" title must not hide real selectable
        // subtitle files or embedded text tracks that arrived.
        link.subType == "hard" && (hasOwnSubFiles || embeddedTextTracks) -> "soft"
        link.subType.isNotEmpty() -> link.subType
        // Hoster-stated type (1.23.18): a Dub server with
        // its own subtitle files is still Dub.
        link.hoster.statedType == "dub" -> "dub"
        // A hoster-stated generic Sub is the distinct
        // Sub type, stated by the source itself.
        link.hoster.statedType == "sub" -> "sub"
        // Borrowed subtitle files (1.22.41) are another
        // server's — they never prove THIS server is Soft.
        hasOwnSubFiles -> "soft"
        link.hoster.statedType in setOf("hard", "soft") ->
            link.hoster.statedType
        link.audioUrls.any { audioTrackIsDub(it.first) } -> "dub"
        embeddedTextTracks -> "soft"
        embeddedAudioLangs.any { audioTrackIsDub(it) } &&
            originalAudioPickIndex(embeddedAudioLangs) < 0 -> "dub"
        remembered in setOf("hard", "soft", "dub", "sub") -> remembered
        else -> ""
    }
}

/** Remembered quality types (1.22.11): one
 *  "source\tserver\ttype" line per server, capped by the
 *  caller. Only types the embedded tracks PROVED at play
 *  time are ever written — never a guess, never a manual
 *  pick (picking a server proves nothing about its type). */
internal fun qualityTypeMemoryKey(
    sourceName: String?,
    quality: String,
    url: String = ""
): String {
    fun clean(v: String) = v.replace(Regex("""[\t\r\n]+"""), " ")
        .trim().lowercase()
    // The stream host rides in the key (1.22.11 fresh
    // review): two servers of one source can share the
    // exact title ("1080p", "HD-1") while one is hard-sub
    // and the other soft — source+title alone let a type
    // proved on one label the other. Host is the stable
    // server identity the link itself carries.
    val host = url.substringAfter("://", url)
        .substringBefore('/').substringBefore('?')
        .substringBefore('#').substringAfterLast('@')
        .substringBefore(':')
    return clean(sourceName ?: "") + "\t" + clean(quality) +
        "\t" + clean(host)
}

internal fun parseQualityTypeMemory(
    raw: String?
): Map<String, String> =
    raw.orEmpty().lines().mapNotNull { line ->
        val parts = line.split("\t")
        // Key parts + type last; the pre-host two-part keys
        // still parse (they simply never match a host-scoped
        // lookup and age out of the capped memory).
        if (parts.size >= 3 &&
            parts.last() in setOf("hard", "soft", "dub", "sub")
        ) {
            parts.dropLast(1).joinToString("\t") to parts.last()
        } else {
            null
        }
    }.toMap()

internal fun encodeQualityTypeMemory(
    memory: Map<String, String>
): String = memory.entries.toList().takeLast(200)
    .joinToString("\n") { (key, type) -> "$key\t$type" }

/**
 * Per-show playback intent: the viewer's OWN manual Quality
 * choice for one show (type + server + resolution, with the
 * audio and subtitle mode/language that went with it). It is
 * written ONLY by a manual Quality pick (later manual audio /
 * subtitle picks update their own fields of an existing
 * intent); automatic failover, prefetch and the starting
 * server never write it, so a dead Dub server falling back to
 * Hard for one episode cannot erase "Dub for this show".
 * A show with no intent rides the global preferred type
 * (hard-sub by default) exactly as before.
 */
internal data class PlaybackIntent(
    val sourceName: String = "",
    val type: String = "",
    val server: String = "",
    val resolution: Int? = null,
    val audioLang: String = "",
    // "auto" | "off" | "track" | "hard" (built into video).
    val subtitleMode: String = "auto",
    val subtitleLang: String = ""
)

internal fun intentClean(v: String): String =
    v.replace(Regex("""[\t\r\n]+"""), " ").trim()

internal fun encodePlaybackIntent(intent: PlaybackIntent): String =
    listOf(
        intentClean(intent.sourceName),
        intentClean(intent.type),
        intentClean(intent.server),
        intent.resolution?.toString() ?: "",
        intentClean(intent.audioLang),
        intentClean(intent.subtitleMode),
        intentClean(intent.subtitleLang)
    ).joinToString("\t")

internal fun parsePlaybackIntent(raw: String?): PlaybackIntent? {
    val parts = raw?.split("\t") ?: return null
    if (parts.size < 7) return null
    val type = parts[1].trim().lowercase()
    val mode = parts[5].trim().lowercase()
    return PlaybackIntent(
        sourceName = parts[0].trim(),
        type = if (type in setOf("hard", "soft", "dub", "sub")) type else "",
        server = parts[2].trim(),
        resolution = parts[3].trim().toIntOrNull()
            ?.takeIf { it in 100..4320 },
        audioLang = parts[4].trim(),
        subtitleMode = if (mode in setOf("auto", "off", "track", "hard")) {
            mode
        } else {
            "auto"
        },
        subtitleLang = parts[6].trim()
    )
}

/**
 * Identity one show's intent is stored under. AniList plays
 * key by media id; source-only plays (no AniList identity)
 * key by the caller's stable source+show identity, so the
 * same show from the same source keeps its choice across
 * episodes while a different source/show never inherits it.
 */
internal fun playbackIntentIdentity(
    mediaId: Int?,
    explicitIdentity: String?,
    title: String
): String = when {
    // An explicit caller identity wins: a source-only play
    // that later gains a pairing id must not switch keys
    // mid-session and lose its stored choice.
    !explicitIdentity.isNullOrBlank() -> explicitIdentity.trim()
    mediaId != null -> "anilist:$mediaId"
    else -> "title:" + title.trim().lowercase()
}

/**
 * Patch A: the last-played identity in intent SHAPE, for
 * ranking only when the show has NO manual intent. This
 * is never persisted as an intent — the records stay
 * separate, and a manual Quality pick still replaces the
 * ranking wholesale from the moment it exists.
 */
internal fun lastPlayedAsIntent(
    identity: com.xanyme.app.data.LastPlayedIdentity?
): PlaybackIntent? = identity?.takeIf { it.usable }?.let {
    PlaybackIntent(
        sourceName = it.sourceName,
        type = it.type,
        server = it.serverName,
        resolution = it.resolution,
        audioLang = it.audioLang,
        subtitleMode = it.subtitleMode,
        subtitleLang = it.subtitleLang
    )
}

/** SharedPreferences key for one show's intent (hashed, so a
 *  source show URL never becomes a giant preference key). */
internal fun playbackIntentPrefsKey(identity: String): String {
    val digest = java.security.MessageDigest
        .getInstance("SHA-256")
        .digest(identity.toByteArray(Charsets.UTF_8))
    return "player_playback_intent_" +
        digest.joinToString("") { "%02x".format(it) }.take(40)
}

/**
 * Per-show track-memory key (audio / subtitle choice).
 * AniList plays keep the shipped "player_<kind>_pref_<id>"
 * key byte-exact. Source-only plays used to get NO key —
 * an audio-only or subtitle-only pick before any Quality
 * pick was remembered nowhere per-show and the next
 * episode forgot it. They now key by the same stable
 * identity the Quality intent uses (explicit source+show
 * identity, else title), hashed like the intent key.
 * Null when no identity is safe to key on (no id, no
 * explicit identity, blank title): a shared bucket would
 * leak one show's choice into every unnamed show, so
 * the pick then rides the session/global roads only.
 */
internal fun perShowTrackPrefsKey(
    kind: String,
    mediaId: Int?,
    explicitIdentity: String?,
    title: String
): String? {
    // The AniList road passes "anilist:<id>" as the
    // explicit identity: that IS the shipped media key,
    // never a new hashed bucket that orphans the memory
    // already stored under it.
    val explicit = explicitIdentity?.trim().orEmpty()
    val explicitAniListId = explicit
        .takeIf { it.startsWith("anilist:") }
        ?.removePrefix("anilist:")?.toIntOrNull()
    if (explicitAniListId != null) {
        return "player_${kind}_pref_$explicitAniListId"
    }
    if (!explicitIdentity.isNullOrBlank()) {
        return "player_${kind}_pref_id_" +
            playbackIntentPrefsKey(explicitIdentity.trim())
                .removePrefix("player_playback_intent_")
    }
    if (mediaId != null) return "player_${kind}_pref_$mediaId"
    if (title.isBlank()) return null
    return "player_${kind}_pref_id_" +
        playbackIntentPrefsKey(
            playbackIntentIdentity(null, null, title)
        ).removePrefix("player_playback_intent_")
}

/**
 * Audio field upsert for an EXISTING intent: a manual
 * audio pick replaces only the audio language; type,
 * server, resolution and subtitle fields are untouched.
 * A blank/unnamed track proves no language and returns
 * the intent unchanged — it must never erase the
 * recorded one. Null stays null: an audio-only pick
 * upserts the per-show audio memory (perShowTrackPrefsKey)
 * instead of fabricating a Quality intent, whose blank
 * type/server would distort ranking and the Quality
 * panel's "your choice" row.
 */
internal fun upsertIntentAudio(
    intent: PlaybackIntent?,
    lang: String?
): PlaybackIntent? = when {
    intent == null -> null
    lang.isNullOrBlank() -> intent
    else -> intent.copy(audioLang = lang)
}

/**
 * A manual Quality pick's fresh intent merged over the
 * show's existing one, protecting the remembered audio
 * and subtitle choices: when the fresh derivation could
 * only say "original audio" / default subtitles (the
 * picked row's own tracks had not landed, or a Soft/Hard
 * row derives "orig") and the viewer made no manual
 * audio/subtitle pick this session, the existing explicit
 * audio language and subtitle mode/language survive the
 * Quality pick. A deliberate session pick always wins —
 * the caller passes it through [fresh] and flags it.
 * Subtitles Off survives a Hard row too: "hard" there is
 * only derived from the picked row's type, never a
 * deliberate subtitle pick, so it must not resurrect
 * burned-in subtitles over a remembered Off.
 */
internal fun mergeManualQualityIntent(
    existing: PlaybackIntent?,
    fresh: PlaybackIntent,
    manualAudioThisSession: Boolean,
    manualSubtitleThisSession: Boolean
): PlaybackIntent {
    if (existing == null) return fresh
    val audioLang = if (
        !manualAudioThisSession &&
        (fresh.audioLang.isBlank() ||
            fresh.audioLang == "orig") &&
        existing.audioLang.isNotBlank() &&
        existing.audioLang != "orig"
    ) {
        existing.audioLang
    } else {
        fresh.audioLang
    }
    val keepSubtitle = !manualSubtitleThisSession &&
        ((existing.subtitleMode in setOf("off", "track") &&
            fresh.subtitleMode == "auto") ||
            (existing.subtitleMode == "off" &&
                fresh.subtitleMode == "hard"))
    return fresh.copy(
        audioLang = audioLang,
        subtitleMode = if (keepSubtitle) {
            existing.subtitleMode
        } else {
            fresh.subtitleMode
        },
        subtitleLang = if (keepSubtitle) {
            existing.subtitleLang
        } else {
            fresh.subtitleLang
        }
    )
}

/** The stored per-show intent for [identity], read
 *  outside PlayerCore (Patch B): the loaders resolve
 *  BEFORE the core exists, and the viewer's chosen
 *  server/type must lead that extraction walk. Same
 *  store, same key shape the core reads/writes. */
internal fun storedPlaybackIntent(
    context: android.content.Context,
    identity: String
): PlaybackIntent? {
    @Suppress("DEPRECATION")
    val prefs = android.preference.PreferenceManager
        .getDefaultSharedPreferences(context)
    return parsePlaybackIntent(
        prefs.getString(playbackIntentPrefsKey(identity), null)
    )
}

/**
 * Subtitle proof memory: whether a server's stated subtitle
 * language actually PRODUCED CUES ("proven") or was checked
 * and gave none / served a dead file ("dead"), per
 * source+server+type+language. Quality wording and ranking
 * read it, so "source-stated" is never dressed up as working
 * and a server that already failed is not picked first again
 * while a same-type alternate exists. Dead entries expire
 * sooner (sources fix files); proven entries last longer.
 */
internal fun subtitleProofKey(
    sourceName: String?,
    link: VideoLink,
    type: String,
    language: String
): String {
    fun clean(v: String) = intentClean(v).lowercase()
    val server = videoLinkServerName(link, type)
        .ifBlank { link.quality }
    val lang = canonicalLanguageName(language)
        ?: cleanSubtitleLabel(language)
    return listOf(
        clean(sourceName ?: ""), clean(server),
        clean(type), clean(lang)
    ).joinToString("\t")
}

internal fun parseSubtitleProofMemory(
    raw: String?,
    nowMs: Long
): Map<String, String> =
    raw.orEmpty().lines().mapNotNull { line ->
        val parts = line.split("\t")
        if (parts.size < 2) return@mapNotNull null
        val value = parts.last()
        val state = value.substringBefore(':')
        val atMs = value.substringAfter(':', "").toLongOrNull()
            ?: return@mapNotNull null
        val maxAgeMs = when (state) {
            "proven" -> 90L * 24 * 60 * 60 * 1000
            "dead" -> 14L * 24 * 60 * 60 * 1000
            else -> return@mapNotNull null
        }
        if (nowMs - atMs > maxAgeMs) {
            null
        } else {
            parts.dropLast(1).joinToString("\t") to value
        }
    }.toMap()

internal fun encodeSubtitleProofMemory(
    memory: Map<String, String>
): String = memory.entries.toList().takeLast(200)
    .joinToString("\n") { (key, value) -> "$key\t$value" }

/** "proven" / "dead" / null for one link's subtitle language
 *  (the wanted language first, then any language it states). */
internal fun subtitleProofStateForLink(
    proof: Map<String, String>,
    sourceName: String?,
    link: VideoLink,
    type: String,
    wantedLang: String
): String? {
    // No wanted language (subtitles Off): proof about a
    // language nobody asked for must not rank servers.
    if (proof.isEmpty() || wantedLang.isBlank()) return null
    fun stateFor(lang: String): String? {
        if (lang.isBlank()) return null
        return proof[
            subtitleProofKey(sourceName, link, type, lang)
        ]?.substringBefore(':')
    }
    stateFor(wantedLang)?.let { return it }
    val states = link.subtitleUrls.mapNotNull { stateFor(it.first) }
    return when {
        "proven" in states -> "proven"
        "dead" in states -> "dead"
        else -> null
    }
}

/**
 * Rank one episode's links for playback: the show's manual
 * intent when it has one (nearest match first — type, then
 * subtitle language, server, resolution, audio, with proven
 * subtitles ahead of dead ones), else the global preferred
 * type (hard by default) with resolution descending inside
 * each type. Effective types are read, not only the parsed
 * word: a Dub carried as separate audio or a Soft carried as
 * subtitle files must honour the preference too. Stable:
 * equal links keep the source's own order. This ordering is
 * the starting server AND the failover ladder.
 */
internal fun rankLinkIndices(
    links: List<VideoLink>,
    intent: PlaybackIntent?,
    preferredSubType: String,
    sourceName: String? = null,
    types: List<String>? = null,
    subtitleProof: Map<String, String> = emptyMap(),
    preferredSubtitleLang: String = "",
    preferredAudioLang: String = "",
    priorityOrder: List<String> = emptyList(),
    // The viewer's Preferred quality setting: the
    // auto-pick actually tries it first (second-
    // review P2 — it only sorted the Quality panel
    // before, ranking hardcoded 1080). A per-show
    // intent resolution still wins over it.
    preferredQuality: Int =
        com.xanyme.app.data.PlaybackSettings.DEFAULT_QUALITY
): List<Int> {
    val effectivePriority = if (priorityOrder.isNotEmpty()) {
        priorityOrder
    } else {
        // Preserve the proved secondary order per
        // preference when no custom priority is stored.
        when (preferredSubType) {
            "soft" -> listOf("soft", "sub", "hard", "dub")
            "dub" -> listOf("dub", "soft", "sub", "hard")
            else -> listOf("hard", "soft", "sub", "dub")
        }
    }
    fun typeScore(type: String): Int =
        com.xanyme.app.data.StreamEngine.priorityRank(
            type, effectivePriority
        ) * 100_000
    fun typeOf(idx: Int): String {
        val stated = types?.getOrNull(idx)
            ?: effectiveSubType(links[idx])
        // A generic "Sub" server ranks as its own
        // distinct type in the priority lists above —
        // never folded into Soft, never sunk below
        // Dub as unknown.
        return stated
    }
    fun score(idx: Int): Int {
        val link = links[idx]
        val type = typeOf(idx)
        val res = videoLinkResolution(link)
        if (intent == null) {
            // Global default: preferred type, then preferred
            // subtitle/audio language, then resolution.
            // Unstated ("Auto") resolution sits mid-ladder:
            // behind a stated 1080p, ahead of a stated 360p.
            // Preferred quality 1080 default: distance
            // penalty capped small — variants rank inside
            // their group, never a global re-sort that
            // jumps a 2160 row over language/type truth.
            var global = typeScore(type) +
                minOf(
                    400,
                    kotlin.math.abs(
                        (res ?: 720) - preferredQuality
                    ) / 3
                )
            // Extension metadata honoured inside the type:
            // preferred flag, then bitrate as tie-break.
            if (link.preferred) global -= 300
            global -= minOf(50, (link.bitrate ?: 0) / 100_000)
            if (preferredSubtitleLang.isNotBlank()) {
                global += when {
                    linkStatesLanguage(
                        link, type, preferredSubtitleLang,
                        forAudio = false
                    ) -> 0
                    type == "hard" -> 4_000
                    link.subtitleUrls.isEmpty() -> 7_000
                    else -> 10_000
                }
            }
            if (preferredAudioLang.isNotBlank()) {
                global += when {
                    linkStatesLanguage(
                        link, type, preferredAudioLang,
                        forAudio = true
                    ) -> 0
                    link.audioUrls.isEmpty() -> 800
                    else -> 2_000
                }
            }
            when (subtitleProofStateForLink(
                subtitleProof, sourceName, link, type,
                preferredSubtitleLang
            )) {
                "proven" -> global -= 5_000
                "dead" -> global += 6_000
            }
            return global
        }
        var total = if (intent.type.isNotBlank()) {
            subTypeRank(type, intent.type) * 100_000
        } else {
            typeScore(type)
        }
        if (link.preferred) total -= 300
        total -= minOf(50, (link.bitrate ?: 0) / 100_000)
        // Subtitle language (Off asks for nothing, hard subs
        // are built in — neither is penalised for a missing
        // stated file; an unstated embedded rendition may
        // still carry it, so unstated beats stated-other).
        if (intent.subtitleMode != "off" &&
            intent.subtitleLang.isNotBlank()
        ) {
            // Hard intent carries its language now (a Hindi
            // hard-sub pick): title-stated language ranks
            // inside hard; an unstated hard server may still
            // be it, a stated-other one is not. Off asks for
            // nothing and is never penalised (protect Off).
            total += when {
                linkStatesLanguage(
                    link, type, intent.subtitleLang,
                    forAudio = false
                ) -> 0
                intent.subtitleMode == "hard" &&
                    type == "hard" &&
                    titleLanguageOf(link) == null -> 2_000
                intent.subtitleMode == "hard" -> 6_000
                type == "hard" -> 4_000
                link.subtitleUrls.isEmpty() -> 7_000
                else -> 10_000
            }
        }
        // Server identity, then the serving source.
        if (intent.server.isNotBlank()) {
            // Language-preserving identity (P2-1): an
            // "Abyss Hindi" intent scores the Japanese
            // Abyss as a different server, not a match.
            val server = intentServerName(link, type)
            total += when {
                server.equals(intent.server, ignoreCase = true) -> 0
                server.contains(intent.server, ignoreCase = true) ||
                    (server.isNotBlank() &&
                        intent.server.contains(
                            server, ignoreCase = true
                        )) -> 1_000
                else -> 3_000
            }
        }
        if (intent.sourceName.isNotBlank() &&
            !sourceName.isNullOrBlank() &&
            !intent.sourceName.equals(sourceName, ignoreCase = true)
        ) {
            total += 1_500
        }
        // Resolution: exact first, higher nearer than lower,
        // unstated ("Auto") behind a stated near match.
        val wantedRes = intent.resolution
        total += when {
            wantedRes == null -> minOf(
                300,
                kotlin.math.abs(
                    (res ?: 720) - preferredQuality
                ) / 4
            )
            // Unstated may be adaptive at the wanted height:
            // near, behind exact, ahead of a stated lower row.
            res == null -> 100
            res == wantedRes -> 0
            res > wantedRes ->
                minOf(900, (res - wantedRes) / 2)
            else -> minOf(900, wantedRes - res)
        }
        // Audio language: a stated match first; no stated
        // audio can still be the embedded/original track.
        if (intent.audioLang.isNotBlank() &&
            intent.audioLang != "orig"
        ) {
            total += when {
                linkStatesLanguage(
                    link, type, intent.audioLang,
                    forAudio = true
                ) -> 0
                // A Dub row whose title states another
                // language is a stated mismatch, not an
                // unstated maybe.
                type == "dub" &&
                    titleLanguageOf(link) != null -> 2_500
                link.audioUrls.isEmpty() -> 800
                else -> 2_000
            }
        } else if (intent.audioLang == "orig" &&
            link.audioUrls.isNotEmpty()
        ) {
            total += 400
        }
        // Proven subtitles ahead, dead ones behind — inside
        // the same type, never enough to change the type.
        val proofLang = if (intent.subtitleMode == "off") {
            ""
        } else {
            intent.subtitleLang.ifBlank { preferredSubtitleLang }
        }
        when (subtitleProofStateForLink(
            subtitleProof, sourceName, link, type, proofLang
        )) {
            "proven" -> total -= 5_000
            "dead" -> total += 6_000
        }
        return total
    }
    return links.indices.sortedWith(
        compareBy<Int> { score(it) }.thenBy { it }
    )
}

/** Next failover link: the nearest untried link to the
 *  show's intent (or the global order with no intent),
 *  never a wrap-order accident. Null = all tried. */
internal fun nextFailoverLinkIndex(
    links: List<VideoLink>,
    tried: Set<Int>,
    intent: PlaybackIntent?,
    preferredSubType: String,
    sourceName: String? = null,
    types: List<String>? = null,
    subtitleProof: Map<String, String> = emptyMap(),
    preferredSubtitleLang: String = "",
    preferredAudioLang: String = "",
    preferredQuality: Int =
        com.xanyme.app.data.PlaybackSettings.DEFAULT_QUALITY
): Int? = rankLinkIndices(
    links, intent, preferredSubType, sourceName, types,
    subtitleProof, preferredSubtitleLang, preferredAudioLang,
    preferredQuality = preferredQuality
).firstOrNull { it !in tried }

/** Plain name of an intent for notes: "Dub · Reanime · 1080p". */
internal fun playbackIntentLabel(intent: PlaybackIntent): String {
    val parts = mutableListOf<String>()
    if (intent.type.isNotEmpty()) parts += subTypeLabel(intent.type)
    if (intent.server.isNotBlank()) parts += intent.server
    intent.resolution?.let { parts += "${it}p" }
    return parts.joinToString(" · ").ifBlank { "your choice" }
}

/**
 * Note when the nearest link is NOT the show's exact manual
 * choice, or null when it is (or no intent exists). Unstated
 * subtitle/audio languages do not count as divergence — an
 * embedded track may still carry them; only a stated
 * mismatch, or a different type/server/resolution, is named.
 * The intent itself is kept either way.
 */
internal fun playbackIntentDivergenceNote(
    intent: PlaybackIntent?,
    chosen: VideoLink,
    chosenType: String = effectiveSubType(chosen)
): String? {
    intent ?: return null
    // No Quality choice recorded (audio/subtitle memory
    // only): there is no server choice to diverge from,
    // and the label would read "your choice" twice.
    if (intent.type.isBlank() && intent.server.isBlank() &&
        intent.resolution == null
    ) {
        return null
    }
    val server = intentServerName(chosen, chosenType)
    val typeDiff = intent.type.isNotEmpty() &&
        intent.type != chosenType
    val serverDiff = intent.server.isNotBlank() &&
        !server.equals(intent.server, ignoreCase = true)
    val resDiff = intent.resolution != null &&
        videoLinkResolution(chosen) != intent.resolution
    val subDiff = intent.subtitleMode != "off" &&
        intent.subtitleLang.isNotBlank() &&
        !linkStatesLanguage(
            chosen, chosenType, intent.subtitleLang,
            forAudio = false
        ) &&
        (chosen.subtitleUrls.isNotEmpty() ||
            titleLanguageOf(chosen) != null)
    val audioDiff = intent.audioLang.isNotBlank() &&
        intent.audioLang != "orig" &&
        !linkStatesLanguage(
            chosen, chosenType, intent.audioLang,
            forAudio = true
        ) &&
        (chosen.audioUrls.isNotEmpty() ||
            (chosenType == "dub" &&
                titleLanguageOf(chosen) != null))
    if (!typeDiff && !serverDiff && !resDiff &&
        !subDiff && !audioDiff
    ) {
        return null
    }
    return "Your ${playbackIntentLabel(intent)} choice " +
        "isn't on this episode — playing nearest: " +
        "${videoLinkLabel(chosen, chosenType)}. " +
        "Your choice is kept for the next episodes."
}

/**
 * Skip Intro/Outro pill visibility (1.22.8, row 78): the
 * pill is part of the player controls. [chromeWanted] is the
 * one controls-visibility truth (controlsVisible + lock +
 * PiP + loading + error + resume terms), so tap-off and the
 * auto-hide hide pill and controls together on both faces,
 * and tap-on inside the interval brings both back.
 * Auto-skip keeps its own rule (no pill ever, segment
 * skipped) and an open overlay (settings/episodes/sources/
 * next card) still outranks the pill.
 */
/** Which 50-block of the episodes panel holds [current]
 *  (1.22.8): the panel opens on the playing episode's
 *  block, never block 0 with the claimant uncomposed.
 *  Current absent (special/decimal numbering): the nearest
 *  block at-or-before it, else the first. Empty list: 0. */
internal fun episodeRangeFor(
    episodeNumbers: List<Int>,
    current: Int
): Int {
    if (episodeNumbers.isEmpty()) return 0
    val chunks = episodeNumbers.chunked(50)
    val exact = chunks.indexOfFirst { current in it }
    if (exact >= 0) return exact
    val before = chunks.indexOfLast { chunk ->
        chunk.any { it < current }
    }
    return if (before >= 0) before else 0
}

internal fun skipPillVisible(
    chromeWanted: Boolean,
    hasActiveSkip: Boolean,
    autoSkip: Boolean,
    overlayOpen: Boolean,
    // 1.22.10 owner rule: Skip Intro/Outro appears on the
    // fullscreen picture by itself for 10 seconds when the
    // segment starts (even with controls off), then
    // disappears; after that window it lives in the
    // controls — tap/OK shows controls + Skip together,
    // tap off hides both. [baseBlocked] = lock/PiP/loading/
    // error/resume, which outrank even the auto window.
    inAutoWindow: Boolean = false,
    baseBlocked: Boolean = false
): Boolean = hasActiveSkip && !autoSkip && !overlayOpen &&
    !baseBlocked && (chromeWanted || inAutoWindow)

/**
 * The Skip landing seek (pill both faces + auto-skip): EXACT
 * seek parameters set explicitly for this one seek, so the
 * landing is the requested millisecond (SkipTimes.landingMs)
 * and never a sync sample snapped back inside the song —
 * and never dependent on the player's ambient parameters.
 * (In the pinned Media3 1.7.1 SeekParameters.DEFAULT already
 * equals EXACT, verified in the AAR, so today this is a
 * guarantee rather than a behaviour change; it keeps the
 * landing exact if the default or a future sync-seek setting
 * ever changes.) Scoped to the skip: DEFAULT is restored
 * immediately after the seek is issued — the seek carries
 * the parameters in effect when it was queued.
 * SeekParameters is Media3's UnstableApi (present in the
 * pinned 1.7.1); the opt-in is contained to this helper.
 */
@OptIn(UnstableApi::class)
internal fun ExoPlayer.seekToSkipLanding(endMs: Long) {
    setSeekParameters(SeekParameters.EXACT)
    try {
        seekTo(endMs)
    } finally {
        setSeekParameters(SeekParameters.DEFAULT)
    }
}

/** Plain group name for a sub-type. "" = the source
 *  didn't say, and the row/header says exactly that
 *  (1.22.11, row 98 — "Other servers" hid the missing
 *  type instead of naming it). */
internal fun subTypeLabel(subType: String): String = when (subType) {
    "hard" -> "Hard sub"
    "dub" -> "Dub"
    "soft" -> "Soft sub"
    "sub" -> "Sub"
    else -> "Type not stated"
}

/** The source's own generic "Sub" word, type unproven
 *  (Kwik shape): the label says Sub and
 *  plainly that the kind is not stated — the same
 *  words in the group header, the row label and
 *  Diagnostics (Quality consistent, reviewer P1). */
internal fun genericSubLabel(link: VideoLink): String? =
    if ((link.hoster.statedType == "sub" ||
        Regex(
            """\bsub(bed|s)?\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(
            link.quality + " " + link.hoster.name
        )) &&
        !Regex(
            """\b(h-?sub|hard\s?-?sub|soft\s?-?sub|multi\s?-?sub|dub(bed)?)\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(
            link.quality + " " + link.hoster.name
        )
    ) {
        "Sub"
    } else {
        null
    }

/**
 * The settings panel's no-subtitle note (1.22.16): the
 * panel used to say "hard subs" for EVERY empty subtitle
 * list, dub included — the owner could not tell whether
 * the source carried none or the app had failed. Only a
 * hard server (parsed [hardSubbed], or an effective type
 * the embedded tracks proved hard on an earlier play)
 * may claim built-in subtitles; every other server says
 * plainly that it carries none the app can show and
 * names the doors that do (Soft sub / Hard sub in
 * Quality). "Playable" is deliberate: the panel sees the
 * supported options only, so an unsupported track in the
 * stream must not be reported as absent. [subType] is the
 * EFFECTIVE type (the one type truth panel/note/Diagnostics
 * share); "local" is the downloaded-file token the caller
 * passes — a file has no Quality servers to try. Subtitle
 * files stated but producing no playable track are a load
 * failure, never "carries none" — on a downloaded file
 * exactly as on a stream.
 */
internal fun noSubtitlePanelNote(
    hardSubbed: Boolean,
    subType: String,
    hasSubtitleFiles: Boolean = false,
    // Best loaded donor (rankedSubtitleDonors), when the
    // caller holds the loaded link set: the note then
    // offers that donor by name instead of a dead end.
    // Blank = no donor known to this caller.
    donorLabel: String = "",
    pendingDonorLabel: String = ""
): String = when {
    hardSubbed || subType == "hard" ->
        "Subtitles are built into the video (hard subs) — " +
            "there is no soft subtitle choice on this server."
    hasSubtitleFiles && subType == "local" ->
        "Subtitle files are with this file, but none " +
            "loaded as a playable track — nothing for " +
            "the app to show."
    hasSubtitleFiles ->
        "Subtitle files were given, but none loaded as " +
            "a playable track. Next: pick a Soft sub or " +
            "Hard sub server in Quality" +
            if (donorLabel.isNotBlank()) {
                ", or borrow subtitles from $donorLabel."
            } else {
                "."
            }
    subType == "local" ->
        "This file carries no subtitles — " +
            "nothing for the app to show."
    donorLabel.isNotBlank() ->
        "No subtitles on this server — tap Subtitles " +
            "to load from $donorLabel."
    pendingDonorLabel.isNotBlank() ->
        "No subtitles on this server — open Subtitles " +
            "to load from $pendingDonorLabel."
    else ->
        "No subtitles on this server — open Subtitles " +
            "to pick a donor server, or switch server " +
            "in Quality."
}

/**
 * The once-per-link player note when the playing stream
 * reports ZERO text tracks (1.22.16) — the viewer is
 * told on the picture, without opening any panel,
 * whether the source or the load is at fault. A server
 * that stated subtitle files but produced no text track
 * is a load failure, never "source carries none".
 * Every wording names the next action (1.23.27): a
 * generic Sub server with no text (the AniYT shape)
 * must not dead-end at a toast — when a loaded donor
 * exists it is named, otherwise Quality is the door.
 */
internal fun noSubtitlePlayerNote(
    subType: String,
    localMode: Boolean,
    hasSubtitleFiles: Boolean,
    donorLabel: String = "",
    pendingDonorLabel: String = ""
): String = when {
    // Files given but not loaded outranks the local/stream
    // split: a downloaded file whose subtitle files failed
    // to load must not be reported as carrying none.
    hasSubtitleFiles && localMode ->
        "Subtitle files didn't load in this file."
    hasSubtitleFiles ->
        "Subtitles didn't load in this stream — " +
            "open Subtitles to load from another server" +
            if (donorLabel.isNotBlank()) {
                ", or borrow from $donorLabel."
            } else {
                "."
            }
    localMode -> "This file carries no subtitles."
    donorLabel.isNotBlank() ->
        "No subtitles on this server — tap Subtitles " +
            "to load from $donorLabel."
    pendingDonorLabel.isNotBlank() ->
        "No subtitles on this server — open Subtitles " +
            "to load from $pendingDonorLabel."
    else ->
        "No subtitles on this server — open Subtitles " +
            "to pick a donor server, or switch server " +
            "in Quality."
}

/**
 * Plain Diagnostics verdict for one text-track record
 * (1.22.16): source-carries-none vs files-given-but-not-
 * loaded vs present-but-unsupported vs present-but-none-
 * selected vs selected (cues not yet proven — the cue
 * heal's own record carries the selected-but-no-cues
 * verdict after its 45 s window). Off and hard are the
 * viewer's/server's design, never a fault.
 */
internal fun textTrackVerdict(
    hardSubbed: Boolean,
    subPref: String,
    trackCount: Int,
    supportedCount: Int,
    selectedName: String?,
    subType: String,
    hasSubtitleFiles: Boolean
): String = when {
    hardSubbed ->
        "Verdict: hard subs built into the video " +
            "(text disabled) — text tracks ($trackCount)"
    subPref == "off" ->
        "Verdict: subtitles off by viewer — " +
            "text tracks ($trackCount)" +
            when {
                trackCount == 0 && hasSubtitleFiles ->
                    " · subtitle files given but no " +
                        "text track loaded"
                trackCount == 0 ->
                    " · this server also carries none"
                else -> ""
            }
    trackCount == 0 && hasSubtitleFiles ->
        "Verdict: subtitle files given but no text " +
            "track loaded (load side, not source-none) — " +
            "text tracks (0)"
    trackCount == 0 ->
        "Verdict: source carries no subtitles on " +
            when (subType) {
                "dub" -> "this Dub server"
                "soft" -> "this Soft sub server"
                else -> "this server"
            } + " — text tracks (0)"
    supportedCount == 0 ->
        "Verdict: subtitle tracks present but none " +
            "playable (unsupported) — text tracks ($trackCount)"
    selectedName != null ->
        "Verdict: subtitle track selected " +
            "($selectedName), cues not yet proven — " +
            "text tracks ($trackCount)"
    else ->
        "Verdict: subtitle tracks present but none " +
            "selected (selection side) — " +
            "text tracks ($trackCount)"
}

/**
 * Resolution a link states, in its field or its title,
 * bounded to real video heights (144..4320, the same
 * bound the stated-variant parser uses). An out-of-bound
 * field (a negative bandwidth pin, a width, a year, a
 * 9999 sentinel) never becomes a height: the title is
 * read instead, and its first IN-BOUND stated height
 * wins — "9999p 720p" is 720, "10800p" states no height
 * at all (never its 800 suffix), "1080p60" is 1080.
 */
internal fun videoLinkResolution(link: VideoLink): Int? {
    link.resolution?.takeIf { it in 144..4320 }
        ?.let { return it }
    Regex(
        """(?<!\d)(\d{3,4})\s?[xX×]\s?(\d{3,4})(?!\d)"""
    ).findAll(link.quality).forEach { match ->
        val width = match.groupValues[1].toIntOrNull()
        val height = match.groupValues[2].toIntOrNull()
        if (width != null && height != null &&
            width in 144..7680 && height in 144..4320
        ) {
            return height
        }
    }
    Regex(
        """(?<!\d)(\d{3,4})\s?p(?![a-zA-Z])""",
        RegexOption.IGNORE_CASE
    ).findAll(link.quality).forEach { match ->
        match.groupValues[1].toIntOrNull()
            ?.takeIf { it in 144..4320 }
            ?.let { return it }
    }
    return null
}

/**
 * Snapshot identity of the PLAYING link's subtitle
 * tracks: its exact slot (else hoster identity), URL,
 * stated title and row index, or "none" when nothing
 * is playing. Subtitle row keys carry this, so a
 * frozen panel snapshot can never match the previous
 * server's tracks as this server's (same group/index/
 * format ids recur across links) or tick a stale row.
 */
internal fun subtitleSnapshotKey(
    link: VideoLink?,
    index: Int
): String = link?.let {
    listOf(
        it.hoster.slotId.trim()
            .ifBlank { it.hoster.key },
        it.url,
        it.quality,
        index.toString()
    ).joinToString("|")
} ?: "none"

/**
 * Subtitles summary precedence: the viewer's manual
 * track pick first, then Off (their own mode, or the
 * show's remembered Off when no manual pick this
 * session supersedes it), then hard subs in the video,
 * then a settled none, then Auto. Off/manual are the
 * viewer's choice and are never hidden behind a hard
 * or empty server claim.
 */
internal fun subtitleSummaryLabel(
    hardSubbed: Boolean,
    subPref: String,
    intentOff: Boolean,
    manualThisSession: Boolean,
    tracksReady: Boolean,
    selectedLabel: String?,
    hasOptions: Boolean,
    hasStatedFiles: Boolean = false
): String = when {
    subPref.startsWith("track:") ->
        selectedLabel ?: if (tracksReady) {
            "Auto (chosen track not in this source)"
        } else {
            "Chosen track"
        }
    subPref == "off" ||
        (intentOff && !manualThisSession) -> "Off"
    hardSubbed -> "Hard subs (in video)"
    tracksReady && !hasOptions && hasStatedFiles ->
        "Subtitle files given — none loaded"
    tracksReady && !hasOptions -> "None in this stream"
    subPref == "auto" -> selectedLabel
        ?.let { "Auto \u00b7 $it" }
        ?: if (!hasOptions) {
            "Auto"
        } else {
            "Auto \u00b7 none selected"
        }
    else -> selectedLabel ?: if (tracksReady) {
        "Auto (chosen track not in this source)"
    } else {
        "Chosen track"
    }
}

/**
 * Server name alone (1.22.15, row 126): the source title with
 * the type/resolution words stripped when the type is known.
 * Unknown type keeps the source's own words — a dual
 * "SUB/DUB" server must not be flattened (1.22.11, row 98).
 * "" when the title named only a type/resolution.
 */
internal fun videoLinkServerName(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link)
): String {
    // Hoster identity wins (1.23.18): the server's own
    // stated name, stripped the same way; the bare
    // video title ("1080p") is only the fallback when
    // no hoster name was threaded. Generic "Server"
    // downstream then means truly no name anywhere.
    var server = link.hoster.name.ifBlank { link.quality }
        .replace(
            if (effectiveType.isNotEmpty() ||
                link.hoster.statedType.isNotBlank()
            ) {
                Regex(
                    """\b(h-?sub|hard\s?-?sub(bed)?|hardsubbed|soft\s?-?sub|multi\s?-?sub|sub(bed)?|subs|dub(bed)?)\b""",
                    RegexOption.IGNORE_CASE
                )
            } else {
                Regex("""(?!x)x""")
            }, " "
        )
        .replace(Regex("""\b\d{3,4}\s?p\b""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\b\d{3,4}\s?x\s?\d{3,4}\b"""), " ")
        .replace(
            Regex(
                """\b\d+(\.\d+)?\s?(kbps|mbps|kbit|mbit)\b""",
                RegexOption.IGNORE_CASE
            ), " "
        )
        .replace(Regex("""[\[\](){}|/\\:;,_]+"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
    if (server.equals("auto", ignoreCase = true)) server = ""
    // Expanded master Auto row (1.23.22): its title
    // is "<server> Auto" — the Auto word is the
    // quality choice, not part of the server name,
    // or the Auto row would split into its own
    // server block beside its height rows. Only
    // stripped when a real name remains.
    val withoutAuto = server
        .replace(
            Regex(
                """\bauto\b""",
                RegexOption.IGNORE_CASE
            ), " "
        )
        .replace(Regex("""\s+"""), " ").trim()
    if (withoutAuto.isNotBlank()) server = withoutAuto
    // The title's language belongs to the Quality group
    // header ("Dub · Hindi"), not the server name — strip
    // it when a real server name remains ("VidStream Hindi"
    // → "VidStream"; a server named only "Hindi" keeps it).
    val titleLang = statedLanguageOf(link)
    if (titleLang != null) {
        val stripped = qualityServerWithoutLanguage(
            server, titleLang
        )
        if (stripped.isNotBlank()) server = stripped
    }
    return server.trim(' ', '-', '·', '|')
}

/**
 * Server name for DISPLAY when [videoLinkServerName]
 * is blank (the source stated only a title like
 * "1080p", a type and/or a language): keep that stated
 * title, type and language so blank-server twins stay
 * tellable apart instead of every one reading plain
 * "Server". A named server is returned unchanged;
 * nothing stated at all still reads "Server". The
 * bare [videoLinkServerName] stays blank for identity
 * roads (intent, grouping, sibling inheritance) — only
 * the shown name is disambiguated.
 */
internal fun videoLinkServerDisplayName(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link)
): String {
    val server = videoLinkServerName(link, effectiveType)
    if (server.isNotBlank()) return server
    val title = link.quality.trim().takeUnless {
        it.isBlank() || it.equals("auto", ignoreCase = true)
    }
    val typeLabel = if (effectiveType.isNotEmpty()) {
        subTypeLabel(effectiveType)
    } else {
        genericSubLabel(link)
    }
    val language = qualityRowLanguage(link, effectiveType)
        .trim().ifBlank { null }
    val parts = mutableListOf<String>()
    title?.let { parts += it }
    val titleText = title.orEmpty()
    if (typeLabel != null &&
        !titleText.contains(typeLabel, ignoreCase = true) &&
        !Regex(
            "\\b" + Regex.escape(
                typeLabel.substringBefore(' ')
            ) + "\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(titleText)
    ) {
        parts += typeLabel
    }
    if (language != null &&
        !Regex(
            "\\b" + Regex.escape(language) + "\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(parts.joinToString(" "))
    ) {
        parts += language
    }
    return parts.joinToString(" \u00b7 ")
        .ifBlank { "Server" }
}

/**
 * Server name as the per-show intent stores/compares it
 * (fresh-review P2-1): the display server name PLUS the
 * title language it was picked under — "Abyss Hindi",
 * not bare "Abyss". The Quality header still carries
 * the language for display (videoLinkServerName strips
 * it there), but the intent identity must keep it, or
 * a Hindi pick matches the Japanese Abyss in the
 * extraction walk (chosenServerRank) and in link
 * ranking. A server whose whole name IS the language
 * ("Hindi") keeps it once, never doubled.
 */
internal fun intentServerName(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link)
): String {
    val server = videoLinkServerName(link, effectiveType)
    val lang = statedLanguageOf(link) ?: return server
    return when {
        server.isBlank() -> lang
        server.equals(lang, ignoreCase = true) -> server
        Regex(
            "\\b" + Regex.escape(lang) + "\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(server) -> server
        else -> "$server $lang"
    }
}

/**
 * One Quality ROW (1.22.15, row 126): server + resolution
 * only. The type is stated ONCE, in its section header
 * (Hard sub / Soft sub / Dub / Type not stated) — repeating
 * it on every row under that header is what made the list
 * read mixed. [videoLinkLabel] keeps the type for notes,
 * Diagnostics and the Quality summary, where no header
 * stands above it.
 */
internal fun videoLinkRowLabel(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link)
): String {
    val server = videoLinkServerName(link, effectiveType)
        .ifBlank { "Server" }
    val res = videoLinkResolution(link)
    // Plain Aniyomi row (1.22.42): server + resolution
    // only. Audio/subtitle languages ride the detail
    // line; a "Multi-audio ·" prefix only truncated
    // the server name the viewer is choosing by.
    val bitrate = plainBitrateLabel(link.bitrate)
    return listOfNotNull(
        server,
        res?.let { "${it}p" },
        bitrate
    ).joinToString(" · ")
}

/** Stated bitrate in plain rounded words (1.23.18):
 *  "5 Mbps" / "800 kbps", rounded to nearest, never
 *  truncated and never invented when unstated. */
internal fun plainBitrateLabel(bitrateBps: Int?): String? {
    val bps = bitrateBps ?: return null
    if (bps <= 0) return null
    return if (bps >= 1_000_000) {
        "${kotlin.math.round(bps / 1_000_000.0).toInt()
            .coerceAtLeast(1)} Mbps"
    } else {
        "${kotlin.math.round(bps / 1_000.0).toInt()
            .coerceAtLeast(1)} kbps"
    }
}

/**
 * Identity of one server choice inside Quality: group +
 * server + language. The same server in Japanese and
 * English is two choices (AniDB jpn/eng) — keying on
 * group+server alone merged their counts, headers and
 * Server-tab rows into one indistinguishable choice.
 */
internal fun qualityServerKey(
    group: String,
    server: String,
    language: String
): String =
    group.trim().lowercase() + "|" +
        server.trim().ifBlank { "Server" }.lowercase() +
        "|" + language.trim().lowercase()

/** Language codes that may ride a server name for the
 *  plain language the row already states ("AniDB jpn"
 *  under a Japanese row reads the code twice). */
private val QUALITY_LANGUAGE_CODES = mapOf(
    "japanese" to listOf("jpn", "ja"),
    "english" to listOf("eng", "en"),
    "chinese" to listOf("chi", "zho", "zh"),
    "korean" to listOf("kor", "ko"),
    "hindi" to listOf("hin", "hi"),
    "tamil" to listOf("tam", "ta"),
    "telugu" to listOf("tel", "te"),
    "spanish" to listOf("spa", "es"),
    "portuguese" to listOf("por", "pt"),
    "french" to listOf("fra", "fr"),
    "german" to listOf("deu", "de"),
    "italian" to listOf("ita", "it"),
    "russian" to listOf("rus", "ru"),
    "arabic" to listOf("ara", "ar"),
    "indonesian" to listOf("ind", "id"),
    "thai" to listOf("tha", "th"),
    "vietnamese" to listOf("vie", "vi")
)

/** Server name with the row's own language (word or
 *  code) removed, so the label states it exactly once,
 *  first: "AniDB · Japanese"/"AniDB jpn" -> "AniDB". */
internal fun qualityServerWithoutLanguage(
    server: String,
    language: String
): String {
    val words = listOf(language) +
        (QUALITY_LANGUAGE_CODES[language.lowercase()]
            ?: emptyList())
    var cleaned = server
    for (word in words) {
        cleaned = cleaned.replace(
            Regex(
                "\\b" + Regex.escape(word) + "\\b",
                RegexOption.IGNORE_CASE
            ), " "
        )
    }
    return cleaned
        .replace(Regex("(\\s*[·•|]\\s*)+"), " · ")
        .replace(Regex("\\s+"), " ")
        .trim(' ', '·', '•', '|', '-', '_')
}

/**
 * Quality row label (Patch A, language rows): the row
 * states its language itself when one is known — the
 * group header alone left same-server Japanese/English
 * rows reading as bare identical "1080p" choices.
 * Multi-row server (named once in its "AniDB ·
 * Japanese" header): "Japanese · 1080p". Single-row
 * server: "Japanese · AniDB · 1080p". No known
 * language: unchanged — multi-row plain "1080p",
 * single-row its full label, and a row with no known
 * resolution never collapses to a blank row. One
 * helper for phone and TV, so the faces cannot drift.
 * Pure, so the contract tests drive it directly.
 */
internal fun qualityRowDisplayLabel(
    fullLabel: String,
    resolution: Int?,
    serverRowCount: Int,
    language: String = "",
    server: String = ""
): String {
    val lang = language.trim()
    if (lang.isBlank()) {
        // Unchanged content, one order both faces:
        // multi-row plain resolution; single-row
        // "Server · 1080p" (the caller's display-cleaned
        // server when given, else the full label as-is).
        return when {
            serverRowCount > 1 && resolution != null ->
                listOfNotNull(
                    "${resolution}p",
                    Regex(
                        """\d+\s*(?:Mbps|kbps)""",
                        RegexOption.IGNORE_CASE
                    ).find(fullLabel)?.value
                ).joinToString(" · ")
            server.isNotBlank() && resolution != null ->
                "${server.trim()} · ${resolution}p"
            server.isNotBlank() -> server.trim()
            else -> fullLabel
        }
    }
    if (resolution != null && serverRowCount > 1) {
        // Inside a server block the header states
        // server + language + type once (1.23.18);
        // the row is the quality itself, bitrate
        // stated plainly when the source stated it.
        val bitrate = Regex(
            """\d+\s*(?:Mbps|kbps)""",
            RegexOption.IGNORE_CASE
        ).find(fullLabel)?.value
        return listOfNotNull(
            "${resolution}p", bitrate
        ).joinToString(" · ")
    }
    val plainServer = qualityServerWithoutLanguage(
        server.ifBlank {
            fullLabel.replace(
                Regex(
                    "\\s*·\\s*\\d{3,4}p\\s*$",
                    RegexOption.IGNORE_CASE
                ), ""
            )
        },
        lang
    )
    return listOfNotNull(
        lang,
        plainServer.takeIf { it.isNotBlank() },
        resolution?.let { "${it}p" }
    ).joinToString(" · ")
}

/**
 * One server row's plain label with its type (1.22.7):
 * "Soft sub · HD-2 · 1080p". Used where the row stands
 * alone (notes, Diagnostics, summary) — never inside the
 * Quality sections, whose header already names the type.
 */
internal fun videoLinkLabel(
    link: VideoLink,
    // The row's effective type (effectiveSubType): the
    // embedded/remembered evidence may name a type the
    // link itself never carried.
    effectiveType: String = effectiveSubType(link)
): String {
    val parts = mutableListOf<String>()
    // Every standalone label names its type — or plainly
    // that the source didn't state one (1.22.11, row 98).
    parts += if (effectiveType.isEmpty()) {
        genericSubLabel(link) ?: subTypeLabel(effectiveType)
    } else {
        subTypeLabel(effectiveType)
    }
    statedLanguageOf(link)?.let { parts += it }
    val server = videoLinkServerName(link, effectiveType)
    if (server.isNotEmpty()) parts += server
    videoLinkResolution(link)?.let { parts += "${it}p" }
    return parts.joinToString(" · ")
        .ifBlank { link.quality.ifBlank { "Auto" } }
}

/**
 * Quality section header (1.22.41 reviewer fix): the
 * AUDIO language first when it is actually known —
 * an explicit "<lang> audio" title phrase (KickAssAnime
 * "Japanese Soft sub · Japanese audio"), a single
 * stated audio language, a Dub title language, or a
 * bare language-code server name (AniDB jpn/eng).
 * A Soft/Hard title language alone is the SUBTITLE
 * language ("English Soft sub" = Japanese audio,
 * English text) and is named as such, never grouped
 * as if English were heard. Subtitle languages ride
 * the row detail either way.
 */
internal fun qualityAudioLanguage(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link)
): String? {
    val titleLang = titleLanguageOf(link)
    // Hoster-stated language (1.23.18): a Dub server's
    // language is heard; a bare-language server's too
    // (AniDB Japanese/English); an original-language
    // Sub server's is the audio. A Soft/Hard server
    // stating a non-original language names its
    // SUBTITLES, not its audio — never grouped as heard.
    val hosterLang = link.hoster.statedLanguage.trim()
        .takeIf { it.isNotBlank() }
        ?.let { canonicalLanguageName(it) ?: it }
    val hosterAudio = hosterLang?.takeIf { lang ->
        effectiveType == "dub" ||
            link.hoster.statedType.isBlank() ||
            link.hoster.statedType == "dub" ||
            lang in setOf("Japanese", "Korean", "Chinese")
    }
    val explicitAudio = TITLE_LANGUAGES.firstOrNull { lang ->
        Regex(
            "\\b" + lang + "\\s+audio\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(link.quality)
    }
    val statedAudio = link.audioUrls
        .mapNotNull { canonicalLanguageName(it.first) }
        .distinct()
    val bareCodeServer = titleLang != null &&
        link.quality.lowercase()
            .split(Regex("[^a-z]+"))
            .any {
                it in setOf(
                    "jpn", "ja", "eng", "en", "chi",
                    "zho", "zh", "kor", "ko",
                    "hin", "tam", "tel", "spa", "por",
                    "fra", "deu", "ita", "rus", "ara",
                    "ind", "tha", "vie"
                )
            }
    return explicitAudio
        ?: hosterAudio
        ?: statedAudio.singleOrNull()
        // Multi-audio groups under its original/first
        // language (1.22.42): "Japanese · Soft sub" with
        // every audio language on the row detail, never
        // a "Multi-audio" bucket the viewer cannot read
        // as a language choice.
        ?: statedAudio.firstOrNull {
            it.equals("Japanese", ignoreCase = true)
        }
        ?: statedAudio.firstOrNull()
        ?: titleLang?.takeIf {
            effectiveType == "dub" || bareCodeServer
        }
}

/**
 * The language one Quality ROW states: the known audio
 * language, else the title language (a Soft/Hard title
 * language is the subtitle language — still the word
 * that tells this row from its same-server sibling).
 * "" when the source stated neither; never invented.
 */
internal fun qualityRowLanguage(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link)
): String =
    // Hoster-stated language first (1.23.18): it is
    // the word that tells Japanese from English rows.
    link.hoster.statedLanguage.trim()
        .takeIf { it.isNotBlank() }
        ?.let { canonicalLanguageName(it) ?: it }
        ?: qualityAudioLanguage(link, effectiveType)
        ?: titleLanguageOf(link)
        ?: ""

/** Stable identity of one Quality row (1.23.26):
 * type + hoster identity + resolution + language +
 * URL host. Same-name Sub/Soft/Dub twins differ by
 * type; duplicate links differ by linkIndex at the
 * call site. Never shown to the user. */
internal fun qualityRowStableKey(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link)
): String {
    val host = runCatching {
        java.net.URI(link.url).host ?: ""
    }.getOrDefault("")
    // Full identity (1.23.38): exact URL, headers
    // and track files — same-host twins differing
    // in any of them are different qualities.
    val headers = link.headers.entries
        .map { it.key.trim().lowercase() + "=" + it.value.trim() }
        .sorted().joinToString(",")
    val subs = link.subtitleUrls
        .map { it.first.lowercase() + "=" + it.second }
        .sorted().joinToString(",")
    val audios = link.audioUrls
        .map { it.first.lowercase() + "=" + it.second }
        .sorted().joinToString(",")
    return effectiveType + "|" + link.hoster.key +
        "|" + (videoLinkResolution(link) ?: 0) + "|" +
        qualityRowLanguage(link, effectiveType)
            .lowercase() + "|" + host.lowercase() +
        "|bw:" + (link.bitrate ?: 0) +
        "|pin:" + (link.masterPinHeight ?: 0) +
        "|url:" + link.url +
        "|title:" + link.quality +
        "|hdr:" + headers +
        "|sub:" + subs + "|aud:" + audios
}

internal fun qualityGroupLabel(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link)
): String {
    val titleLang = statedLanguageOf(link)
    val audioLang = qualityAudioLanguage(link, effectiveType)
    val typeWords = if (effectiveType.isEmpty()) {
        genericSubLabel(link) ?: subTypeLabel(effectiveType)
    } else {
        subTypeLabel(effectiveType)
    }
    return when {
        audioLang != null -> "$audioLang · $typeWords"
        titleLang != null &&
            (effectiveType == "soft" ||
                effectiveType == "hard" ||
                effectiveType == "sub") ->
            "${subTypeLabel(effectiveType)} · " +
                "$titleLang subtitles"
        else -> typeWords
    }
}

/**
 * Quality rows after collapsing exact duplicates (1.22.15,
 * row 126; reviewer P1-3): same server + same type + same
 * resolution + same stated subtitle-language set + same
 * stated audio-language set + same URL host is ONE choice
 * in the list, however many URLs the source returned for
 * it. Server/type/resolution alone hid real choices: two
 * unnamed 1080p soft-sub links on different hosts, or one
 * carrying Hindi subs and one not, collapsed into a single
 * row and the other link was unreachable by hand. A blank
 * (unnamed) server now stays blank in the key instead of
 * reading "server", so unnamed links collapse ONLY when
 * host and language sets truly match too. The failover
 * ladder still holds every link — only the list collapses.
 * When the playing link is one of a duplicate set it is
 * the representative, so the current row is always the
 * claimed/selected one and switching back lands on the
 * same row. Order is each set's first appearance.
 */
/**
 * Every link is a Quality row (1.23.25 show-fully):
 * duplicate links/heights stay visible inline, told
 * apart by their full detail — no representative-row
 * collapse hides a choice. [types]/[currentIndex]
 * ride for signature stability with existing callers.
 */
internal fun qualityRowIndices(
    links: List<VideoLink>,
    types: List<String>,
    currentIndex: Int
): List<Int> = links.indices.toList()

/**
 * Merge late-arrival / hand-pick links into the live set
 * (fresh-review P2): a link whose URL+quality already
 * exists is the SAME server returning with more evidence
 * (subtitle/audio files) — its tracks merge into the
 * existing row instead of duplicating the server beside
 * itself. Truly new links append. Returns the merged
 * list and the indices that are genuinely fresh.
 *
 * Identity is exact, never URL+title alone (review
 * blocker): the merge key carries the exact slot, the
 * stated type (sub-type and video type), the stated
 * MIME, the stream headers, the subtitle/audio track
 * sets and the borrowed-subtitle identity. Two links
 * that state DIFFERENT facts on any of those axes are
 * two choices and both stay reachable — merging them
 * kept the old row's headers/type/MIME and silently
 * dropped the incoming choice. A return that only
 * FILLS facts in (blank slot/type/MIME, a subset of
 * the headers/tracks/borrowed set growing richer)
 * still merges in place, when exactly one existing row
 * is compatible; two compatible rows are ambiguous and
 * the arrival claims neither by guess. The merged row
 * keeps the INCOMING slot when one is stated, so a
 * stated-variant resolve landing on an unstated row
 * leaves that row carrying its exact slot.
 */
internal fun mergeIncomingLinks(
    existing: List<VideoLink>,
    incoming: List<VideoLink>
): Pair<List<VideoLink>, List<Int>> {
    val out = existing.toMutableList()
    val fresh = mutableListOf<Int>()
    fun trackSet(
        tracks: List<Pair<String, String>>
    ): Set<String> = tracks.map {
        it.first.lowercase() + "=" + it.second
    }.toSet()
    fun headerSet(
        headers: Map<String, String>
    ): Set<String> = headers.entries.map {
        it.key.lowercase() + "=" + it.value
    }.toSet()
    fun keyOf(link: VideoLink): String = listOf(
        link.url,
        link.quality.lowercase(),
        link.hoster.key,
        "slot:" + link.hoster.slotId.trim().lowercase(),
        "type:" + link.subType.trim().lowercase() +
            "/" + link.statedVideoType.trim().uppercase(),
        "mime:" + link.statedMimeType
            ?.trim()?.lowercase().orEmpty(),
        "h:" + (videoLinkResolution(link) ?: 0),
        "bw:" + (link.bitrate ?: 0),
        "pin:" + (link.masterPinHeight ?: 0),
        "subs:" + trackSet(link.subtitleUrls)
            .sorted().joinToString(","),
        "audio:" + trackSet(link.audioUrls)
            .sorted().joinToString(","),
        "headers:" + headerSet(link.headers)
            .sorted().joinToString(","),
        "borrowed:" +
            link.borrowedSubtitlesFrom.trim().lowercase() +
            ":" + link.borrowedSubtitleUrls
                .sorted().joinToString(",") +
            ":" + headerSet(link.borrowedSubtitleHeaders)
                .sorted().joinToString(",")
    ).joinToString("|")
    fun <T> subsetEither(a: Set<T>, b: Set<T>): Boolean =
        a.containsAll(b) || b.containsAll(a)
    fun compatible(
        old: VideoLink,
        link: VideoLink
    ): Boolean {
        if (old.url != link.url ||
            !old.quality.equals(
                link.quality, ignoreCase = true
            ) ||
            videoLinkResolution(old) !=
                videoLinkResolution(link) ||
            old.masterPinHeight != link.masterPinHeight
        ) {
            return false
        }
        // Exact slot: two stated slots never merge.
        val oldSlot = old.hoster.slotId.trim()
        val newSlot = link.hoster.slotId.trim()
        if (oldSlot.isNotBlank() &&
            newSlot.isNotBlank() &&
            !oldSlot.equals(newSlot, ignoreCase = true)
        ) {
            return false
        }
        // Stated hoster identity (name/language/type):
        // both stated and different = two servers.
        // Slot is separate identity above; the
        // stated name/language/type compare here
        // must not re-block a slot fill-in.
        fun statedKey(h: com.xanyme.app.data.HosterIdentity) =
            h.name.trim().lowercase() + "|" +
                h.statedLanguage.trim().lowercase() +
                "|" + h.statedType.trim().lowercase()
        if (old.hoster.isStated && link.hoster.isStated &&
            statedKey(old.hoster) != statedKey(link.hoster)
        ) {
            return false
        }
        // Stated type/MIME/bitrate: a blank fills in,
        // two different stated values stay distinct.
        if (old.subType.isNotBlank() &&
            link.subType.isNotBlank() &&
            !old.subType.equals(
                link.subType, ignoreCase = true
            )
        ) {
            return false
        }
        if (old.statedVideoType.isNotBlank() &&
            link.statedVideoType.isNotBlank() &&
            !old.statedVideoType.equals(
                link.statedVideoType, ignoreCase = true
            )
        ) {
            return false
        }
        val oldMime = old.statedMimeType?.trim().orEmpty()
        val newMime = link.statedMimeType?.trim().orEmpty()
        if (oldMime.isNotBlank() && newMime.isNotBlank() &&
            !oldMime.equals(newMime, ignoreCase = true)
        ) {
            return false
        }
        if (old.bitrate != null && link.bitrate != null &&
            old.bitrate != link.bitrate
        ) {
            return false
        }
        if (old.hardSubbed != link.hardSubbed &&
            old.subType.isNotBlank() &&
            link.subType.isNotBlank()
        ) {
            return false
        }
        // Headers/tracks/borrowed identity may only
        // grow richer (subset either way); disjoint
        // stated sets are different choices.
        if (!subsetEither(
                headerSet(old.headers),
                headerSet(link.headers)
            ) ||
            !subsetEither(
                trackSet(old.subtitleUrls),
                trackSet(link.subtitleUrls)
            ) ||
            !subsetEither(
                trackSet(old.audioUrls),
                trackSet(link.audioUrls)
            ) ||
            !subsetEither(
                old.borrowedSubtitleUrls.toSet(),
                link.borrowedSubtitleUrls.toSet()
            ) ||
            !subsetEither(
                headerSet(old.borrowedSubtitleHeaders),
                headerSet(link.borrowedSubtitleHeaders)
            )
        ) {
            return false
        }
        if (old.borrowedSubtitlesFrom.isNotBlank() &&
            link.borrowedSubtitlesFrom.isNotBlank() &&
            !old.borrowedSubtitlesFrom.equals(
                link.borrowedSubtitlesFrom,
                ignoreCase = true
            )
        ) {
            return false
        }
        return true
    }
    for (link in incoming) {
        var at = out.indexOfFirst {
            keyOf(it) == keyOf(link)
        }
        if (at < 0) {
            val candidates = out.indices.filter { i ->
                compatible(out[i], link)
            }
            if (candidates.size == 1) {
                at = candidates.first()
            }
        }
        if (at < 0) {
            fresh += out.size
            out += link
        } else {
            val old = out[at]
            fun unionTracks(
                a: List<Pair<String, String>>,
                b: List<Pair<String, String>>
            ): List<Pair<String, String>> =
                (a + b).distinctBy {
                    it.first.lowercase() + "=" + it.second
                }
            val mergedType = old.subType
                .ifBlank { link.subType }
            out[at] = old.copy(
                // Headers union (subset either way, so
                // no name carries two values); the
                // incoming stated set is never dropped.
                headers = old.headers + link.headers,
                subtitleUrls = unionTracks(
                    old.subtitleUrls, link.subtitleUrls
                ),
                audioUrls = unionTracks(
                    old.audioUrls, link.audioUrls
                ),
                hardSubbed = old.hardSubbed ||
                    link.hardSubbed ||
                    mergedType == "hard",
                subType = mergedType,
                resolution = old.resolution
                    ?: link.resolution,
                bitrate = old.bitrate ?: link.bitrate,
                borrowedSubtitlesFrom =
                    old.borrowedSubtitlesFrom.ifBlank {
                        link.borrowedSubtitlesFrom
                    },
                borrowedSubtitleHeaders =
                    old.borrowedSubtitleHeaders +
                        link.borrowedSubtitleHeaders,
                // Borrowed-file identity unions with
                // the tracks it names (1.23.37); a copy
                // either side proved initialized is
                // final, never demoted to placeholder.
                borrowedSubtitleUrls = (
                    old.borrowedSubtitleUrls +
                        link.borrowedSubtitleUrls
                    ).distinct(),
                initialized = old.initialized ||
                    link.initialized,
                // Identity fills in, never blanks out,
                // and the INCOMING exact slot wins: a
                // stated resolve landing on an unstated
                // row leaves it carrying that slot.
                hoster = com.xanyme.app.data.HosterIdentity(
                    name = old.hoster.name
                        .ifBlank { link.hoster.name },
                    displayLabel = old.hoster.displayLabel
                        .ifBlank {
                            link.hoster.displayLabel
                        },
                    statedLanguage =
                        old.hoster.statedLanguage
                            .ifBlank {
                                link.hoster.statedLanguage
                            },
                    statedType = old.hoster.statedType
                        .ifBlank { link.hoster.statedType },
                    slotId = link.hoster.slotId
                        .ifBlank { old.hoster.slotId }
                ),
                statedMimeType = old.statedMimeType
                    ?.takeIf { it.isNotBlank() }
                    ?: link.statedMimeType,
                statedVideoType = old.statedVideoType
                    .ifBlank { link.statedVideoType },
                // A master+pin arrival fills the pin
                // in; a plain arrival never clears it.
                hasMasterPin = old.hasMasterPin ||
                    link.hasMasterPin,
                masterPinHeight = if (old.hasMasterPin) {
                    old.masterPinHeight
                } else {
                    link.masterPinHeight
                },
                fromDrain = old.fromDrain || link.fromDrain
            )
        }
    }
    return out to fresh
}

/**
 * Stamp a stated-variant resolve's exact [slotId] onto
 * the link it produced (review blocker): conversion
 * alone can lose the slot (the resolved Video may carry
 * no hoster identity), and the merged row then cannot
 * be told from a same-title twin. The tapped slot is
 * the truth post-resolve; stated name/language/type
 * fill from the resolved link first, then the existing
 * row of that slot. A blank slot changes nothing.
 */
internal fun stampStatedSlot(
    link: VideoLink,
    slotId: String,
    existing: com.xanyme.app.data.HosterIdentity?
): VideoLink {
    val slot = slotId.trim()
    if (slot.isBlank()) return link
    val hoster = com.xanyme.app.data.HosterIdentity(
        name = link.hoster.name
            .ifBlank { existing?.name.orEmpty() },
        displayLabel = link.hoster.displayLabel
            .ifBlank { existing?.displayLabel.orEmpty() },
        statedLanguage = link.hoster.statedLanguage
            .ifBlank {
                existing?.statedLanguage.orEmpty()
            },
        statedType = link.hoster.statedType
            .ifBlank { existing?.statedType.orEmpty() },
        slotId = slot
    )
    val type = link.subType.ifBlank {
        hoster.statedType.takeIf {
            it in setOf("hard", "soft", "dub", "sub")
        }.orEmpty()
    }
    return link.copy(
        hoster = hoster,
        subType = type,
        hardSubbed = link.hardSubbed || type == "hard"
    )
}

/**
 * One server's known links for Server-tab master
 * expansion (1.23.22): the label the expansion
 * names rows with, the hoster identity its rows
 * convert back under, and the links themselves,
 * playing link first inside its group.
 */
internal data class KnownMasterGroup(
    val serverLabel: String,
    val hoster: com.xanyme.app.data.HosterIdentity?,
    val links: List<VideoLink>
)

/**
 * Group the links the player already holds by
 * server for expandKnownMasters, playing server
 * first and the playing link first inside it, so a
 * bounded serial pass spends its budget on what is
 * playing before anything else. Links that need no
 * expansion never enter: already-expanded pin rows,
 * a stated row whose master already expanded beside
 * it (same URL + hoster identity), exact repeats,
 * local/proxy addresses and non-http shapes (the
 * engine would refuse those anyway — asking it
 * would only spend the budget). Pure.
 */
internal fun knownMasterGroups(
    links: List<VideoLink>,
    currentIndex: Int
): List<KnownMasterGroup> {
    val expandedMasters = links
        .filter { it.hasMasterPin }
        .map { it.url + "|" + it.hoster.key }
        .toSet()
    val seen = mutableSetOf<String>()
    val known = links.filter { link ->
        val url = link.url.trim()
        !link.hasMasterPin &&
            (url.startsWith("http://") ||
                url.startsWith("https://")) &&
            !url.contains("://localhost") &&
            !url.contains("://127.0.0.1") &&
            (url + "|" + link.hoster.key) !in
            expandedMasters &&
            seen.add(
                url + "|" + link.hoster.key + "|" +
                    link.quality.lowercase()
            )
    }
    if (known.isEmpty()) return emptyList()
    val playing = links.getOrNull(currentIndex)
    fun groupKey(link: VideoLink): String =
        link.hoster.key + "|" +
            videoLinkServerName(link).lowercase()
    val ordered = known.sortedWith(
        compareBy<VideoLink> {
            if (playing != null &&
                groupKey(it) == groupKey(playing)
            ) {
                0
            } else {
                1
            }
        }.thenBy { if (it === playing) 0 else 1 }
    )
    return ordered.groupBy { groupKey(it) }
        .values.map { group ->
            val first = group.first()
            KnownMasterGroup(
                serverLabel = first.hoster.name
                    .ifBlank {
                        videoLinkServerName(first)
                    }
                    .ifBlank { "Server" },
                hoster = first.hoster
                    .takeIf { it.isStated },
                links = group
            )
        }
}

/**
 * A known link back in the extension Video shape
 * expandKnownMasters reads: URL, title, resolution,
 * headers and separate tracks exactly as the link
 * holds them. Internal data / memo never rode the
 * link, so they stay unstated here — expansion
 * only fetches the playlist and copies the row, it
 * never needs the extension's opaque data.
 */
internal fun VideoLink.toKnownVideo(): Video = Video(
    videoUrl = url,
    videoTitle = quality,
    resolution = resolution,
    bitrate = bitrate,
    headers = if (headers.isEmpty()) {
        null
    } else {
        okhttp3.Headers.Builder().apply {
            headers.forEach { (name, value) ->
                add(name, value)
            }
        }.build()
    },
    preferred = preferred,
    subtitleTracks = subtitleUrls.map {
        eu.kanade.tachiyomi.animesource.model.Track(
            it.second, it.first
        )
    },
    audioTracks = audioUrls.map {
        eu.kanade.tachiyomi.animesource.model.Track(
            it.second, it.first
        )
    }
)

/**
 * Which merged row a manual pending pick plays
 * (gate P1-10): resolved by IDENTITY + intent, never
 * by URL alone and never "ranked first". Candidates
 * are the genuinely fresh rows when the pick added
 * any; otherwise the existing rows that ARE this
 * server (same stated hoster identity and one of the
 * incoming URLs/qualities — a same-URL row of the
 * other language is not this pick). Among candidates
 * the viewer's intent wins: closest to the preferred
 * resolution, then incoming order, then row order.
 * -1 when nothing is this server. Pure.
 */
internal fun manualPendingTargetIndex(
    merged: List<VideoLink>,
    incoming: List<VideoLink>,
    freshIndices: List<Int>,
    preferredResolution: Int?
): Int {
    if (incoming.isEmpty() || merged.isEmpty()) return -1
    val incomingIdentities = incoming
        .map { it.hoster.key }
        .filter { it != "||" }
        .toSet()
    // Exact slot first (review blocker): a stated
    // resolve stamped with its slot targets that slot's
    // row even when a same-URL/title twin of another
    // slot stands beside it; the row must still be the
    // resolved variant (same URL, title or height).
    val incomingSlots = incoming
        .map { it.hoster.slotId.trim().lowercase() }
        .filter { it.isNotBlank() }
        .toSet()
    val candidates = if (freshIndices.isNotEmpty()) {
        freshIndices.filter { it in merged.indices }
    } else {
        merged.indices.filter { i ->
            val link = merged[i]
            val urlQualityMatch = incoming.any {
                it.url == link.url &&
                    it.quality.equals(
                        link.quality, ignoreCase = true
                    )
            }
            if (incomingSlots.isNotEmpty()) {
                link.hoster.slotId.trim().lowercase() in
                    incomingSlots &&
                    incoming.any { inc ->
                        inc.hoster.slotId.trim()
                            .equals(
                                link.hoster.slotId.trim(),
                                ignoreCase = true
                            ) &&
                            (inc.url == link.url ||
                                inc.quality.equals(
                                    link.quality,
                                    ignoreCase = true
                                ) ||
                                (videoLinkResolution(inc) !=
                                    null &&
                                    videoLinkResolution(inc) ==
                                    videoLinkResolution(link)))
                    }
            } else if (incomingIdentities.isNotEmpty()) {
                link.hoster.key in incomingIdentities &&
                    urlQualityMatch
            } else {
                urlQualityMatch
            }
        }
    }
    if (candidates.isEmpty()) return -1
    fun incomingOrder(index: Int): Int {
        val link = merged[index]
        val at = incoming.indexOfFirst {
            (incomingSlots.isEmpty() ||
                it.hoster.slotId.trim().equals(
                    link.hoster.slotId.trim(),
                    ignoreCase = true
                )) &&
                it.url == link.url &&
                it.quality.equals(
                    link.quality, ignoreCase = true
                ) &&
                (incomingIdentities.isEmpty() ||
                    it.hoster.key == link.hoster.key)
        }
        return if (at < 0) incoming.size else at
    }
    return candidates.minWithOrNull(
        compareBy<Int> { index ->
            val res = videoLinkResolution(merged[index])
            if (preferredResolution == null ||
                res == null
            ) {
                Int.MAX_VALUE
            } else {
                kotlin.math.abs(res - preferredResolution)
            }
        }.thenBy { incomingOrder(it) }
            .thenBy { it }
    ) ?: -1
}

/**
 * Honest server detail (1.22.15, rows 126/128): subtitle
 * and audio languages the source actually stated for this
 * server, or plainly "not stated by source" — never
 * "shown after play" as the only information, which
 * promised dub subtitles the server may not carry. For
 * the CURRENT link the caller may pass the languages its
 * own embedded tracks reported at play time; those are
 * observed fact for that row only.
 */
/** Extension quality text preserved (AniZen target):
 *  the raw source title minus what the row already
 *  states (server, type, resolution, language) — a
 *  remainder like "Premium", "HD-2", "60fps" or "HEVC"
 *  rides the detail instead of being silently dropped. */
/** One secondary-subtitle cue (simple on-demand dual
 *  subs): parsed from a stated SRT/WebVTT file only,
 *  shown as a second line; primary track untouched. */
internal data class SecondaryCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

internal fun parseSecondaryCues(raw: String): List<SecondaryCue> {
    fun stamp(value: String): Long? {
        val parts = value.trim().replace(',', '.')
            .split(":")
        if (parts.size !in 2..3) return null
        val secParts = parts.last().split(".")
        val sec = secParts.getOrNull(0)?.toLongOrNull()
            ?: return null
        val ms = secParts.getOrNull(1)
            ?.padEnd(3, '0')?.take(3)?.toLongOrNull() ?: 0L
        val min = parts[parts.size - 2].toLongOrNull()
            ?: return null
        val hour = if (parts.size == 3) {
            parts[0].toLongOrNull() ?: return null
        } else {
            0L
        }
        return ((hour * 60 + min) * 60 + sec) * 1000 + ms
    }
    val out = mutableListOf<SecondaryCue>()
    val blocks = raw.replace("\r\n", "\n")
        .split(Regex("\n\\s*\n"))
    for (block in blocks) {
        val lines = block.lines().map { it.trim() }
            .filter { it.isNotEmpty() }
        val timing = lines.firstOrNull { "-->" in it }
            ?: continue
        val sides = timing.split("-->")
        if (sides.size != 2) continue
        val start = stamp(sides[0]) ?: continue
        val end = stamp(
            sides[1].trim().split(Regex("\\s+")).first()
        ) ?: continue
        val text = lines.dropWhile { "-->" !in it }
            .drop(1).joinToString("\n")
            .replace(Regex("<[^>]+>"), "")
            .trim()
        if (text.isNotBlank() && end > start) {
            out += SecondaryCue(start, end, text)
        }
        if (out.size >= 4000) break
    }
    return out
}

internal fun secondaryCueAt(
    cues: List<SecondaryCue>,
    positionMs: Long
): String? = cues.firstOrNull {
    positionMs in it.startMs until it.endMs
}?.text

/**
 * Cue lookup position for a signed offset (1.23.27):
 * positive offset = subtitles shown LATER, so at
 * playback position P the cue that belongs at
 * P - offset is on screen; negative (earlier) looks
 * ahead to P + |offset|. One sign rule for every cue
 * road — the secondary line used to look up
 * position + delay, the opposite direction from the
 * primary presentation delay.
 */
internal fun subtitleCueLookupPositionMs(
    positionMs: Long,
    offsetMs: Int
): Long = positionMs -
    PlayerPrefs.clampSubtitleOffsetMs(offsetMs).toLong()

internal fun secondaryCueAtOffset(
    cues: List<SecondaryCue>,
    positionMs: Long,
    offsetMs: Int
): String? = secondaryCueAt(
    cues, subtitleCueLookupPositionMs(positionMs, offsetMs)
)

internal fun subtitlePresentationDelayMs(offsetMs: Int): Long =
    PlayerPrefs.clampSubtitleOffsetMs(offsetMs)
        .coerceAtLeast(0).toLong()

/**
 * Signed subtitle offset at parse time (Gemini): shifts
 * every cue by -30s..+30s so EARLIER works on primary
 * external AND embedded text, zero extra HTTP. Wired in
 * prepare() via DefaultMediaSourceFactory.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class OffsetSubtitleParserFactory(
    private val offsetMsProvider: () -> Int
) : androidx.media3.extractor.text.SubtitleParser.Factory {
    private val delegate =
        androidx.media3.extractor.text.DefaultSubtitleParserFactory()
    override fun supportsFormat(format: Format): Boolean =
        delegate.supportsFormat(format)
    override fun getCueReplacementBehavior(format: Format): Int =
        delegate.getCueReplacementBehavior(format)
    override fun create(format: Format):
        androidx.media3.extractor.text.SubtitleParser {
        val inner = delegate.create(format)
        return object : androidx.media3.extractor.text.SubtitleParser {
            override fun parse(
                data: ByteArray, offset: Int, length: Int,
                outputOptions: androidx.media3.extractor.text.SubtitleParser.OutputOptions,
                output: androidx.media3.common.util.Consumer<androidx.media3.extractor.text.CuesWithTiming>
            ) {
                val shiftUs = PlayerPrefs
                    .clampSubtitleOffsetMs(offsetMsProvider())
                    .toLong() * 1_000L
                if (shiftUs == 0L) {
                    inner.parse(data, offset, length, outputOptions, output)
                    return
                }
                inner.parse(data, offset, length, outputOptions,
                    androidx.media3.common.util.Consumer { cues ->
                    val start = if (cues.startTimeUs ==
                        androidx.media3.common.C.TIME_UNSET) {
                        cues.startTimeUs
                    } else {
                        (cues.startTimeUs + shiftUs).coerceAtLeast(0L)
                    }
                    val dur = cues.durationUs
                    output.accept(
                        androidx.media3.extractor.text.CuesWithTiming(
                            cues.cues, start, dur
                        )
                    )
                    })
            }
            override fun getCueReplacementBehavior(): Int =
                inner.cueReplacementBehavior
            override fun reset() = inner.reset()
        }
    }
}

/** Bounded streaming read: at most [limit] bytes
 *  ever land in memory, however large the answer
 *  claims to be. Pure over the stream. */
internal fun readBoundedBytes(
    input: java.io.InputStream,
    limit: Int
): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (out.size() < limit) {
        val want = minOf(buffer.size, limit - out.size())
        val read = input.read(buffer, 0, want)
        if (read <= 0) break
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

const val SECONDARY_SUB_MAX_BYTES = 2_000_000

/**
 * Fetch secondary-subtitle cues (second-review P2):
 * the SHARED client (same DNS-over-HTTPS, cookies
 * and UA lockstep as every other road — a bare
 * HttpURLConnection resolved through the ISP
 * resolver that sinkholes source domains), the
 * subtitle road's own headers (donor identity for
 * borrowed files, never the stream's raw set), a
 * real status check (a 403 error page is not
 * cues), and a bounded streaming read (the old
 * readBytes().take() held the WHOLE answer in
 * memory first). App-road marker: never
 * deadline-cancelled by a resolving candidate.
 */
internal fun fetchSecondarySubtitleCues(
    url: String,
    headers: Map<String, String>
): List<SecondaryCue> {
    if (!url.startsWith("http://", ignoreCase = true) &&
        !url.startsWith("https://", ignoreCase = true)
    ) {
        return emptyList()
    }
    val client = eu.kanade.tachiyomi.network.NetworkHelper
        .get().client.newBuilder()
        .connectTimeout(
            8, java.util.concurrent.TimeUnit.SECONDS
        )
        .readTimeout(
            8, java.util.concurrent.TimeUnit.SECONDS
        )
        .build()
    val builder = okhttp3.Request.Builder().url(url)
    headers.forEach { (name, value) ->
        if (!name.equals("Host", ignoreCase = true) &&
            !name.equals(
                "Content-Length", ignoreCase = true
            ) &&
            !name.equals("Connection", ignoreCase = true) &&
            !name.equals(
                "Accept-Encoding", ignoreCase = true
            )
        ) {
            runCatching { builder.header(name, value) }
        }
    }
    builder.header("X-Xanyme-App-Road", "1")
    return runCatching {
        client.newCall(builder.build()).execute()
            .use { response ->
                if (response.code !in 200..299) {
                    return@use emptyList()
                }
                val body = response.body
                    ?: return@use emptyList()
                val bytes = body.byteStream().use {
                    readBoundedBytes(
                        it, SECONDARY_SUB_MAX_BYTES
                    )
                }
                parseSecondaryCues(
                    String(bytes, Charsets.UTF_8)
                )
            }
    }.getOrDefault(emptyList())
}

internal fun extensionQualityText(link: VideoLink): String {
    var text = link.quality.trim()
    if (text.isBlank()) return ""
    val server = videoLinkServerName(link)
    if (server.isNotBlank()) {
        text = text.replace(server, "", ignoreCase = true)
    }
    text = text
        .replace(
            Regex(
                "\\b(hard|soft)?\\s*(sub|dub|subbed|dubbed)\\b",
                RegexOption.IGNORE_CASE
            ), ""
        )
        .replace(
            Regex("\\b\\d{3,4}p\\b", RegexOption.IGNORE_CASE),
            ""
        )
        // A dimension ("1280x720") is the same resolution
        // fact the row already states as 720p — never
        // detail-line jargon beside Audio/Subtitles.
        .replace(
            Regex(
                "\\b\\d{3,4}\\s*x\\s*\\d{3,4}\\b",
                RegexOption.IGNORE_CASE
            ),
            ""
        )
        .replace(
            Regex(
                "\\b(english|japanese|hindi|tamil|telugu|" +
                    "korean|chinese|multi)\\b",
                RegexOption.IGNORE_CASE
            ), ""
        )
        .replace(Regex("[\\s·|\\-–—:()\\[\\]]+"), " ")
        .trim()
    return if (text.length >= 2 &&
        text.any { it.isLetter() }
    ) {
        text
    } else {
        ""
    }
}

internal fun videoLinkDetail(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link),
    embeddedSubtitleLangs: List<String> = emptyList(),
    embeddedAudioLangs: List<String> = emptyList(),
    // "proven" / "dead" proof memory. Only "dead" is
    // said, in plain words; a working or unchecked
    // language is just named (1.22.42 — no
    // "source-stated, not checked yet" jargon, no
    // counts: the group header already counts rows).
    subtitleProofState: String? = null,
    // "No subtitles" is claimed only when KNOWN
    // (reviewer P1): the AniDB shape — a hard-sub
    // sibling and no soft donor to borrow from.
    // Otherwise the detail says not stated; an
    // embedded track may still carry subtitles.
    knownNoSubtitles: Boolean = false
): String {
    fun langs(raws: List<String>): List<String> = raws
        .mapNotNull { raw ->
            canonicalLanguageName(cleanSubtitleLabel(raw))
                ?: cleanSubtitleLabel(raw).takeIf {
                    it.isNotBlank() &&
                        it.lowercase() !in setOf(
                            "und", "unknown", "default", "cc"
                        )
                }
        }
        .distinctBy { it.lowercase() }
    val titleLang = titleLanguageOf(link)
    // Borrowed files never ride a hard-sub picture.
    val statedSubFiles = if (
        effectiveType == "hard" &&
        link.borrowedSubtitlesFrom.isNotBlank()
    ) {
        emptyList()
    } else {
        link.subtitleUrls
    }
    val subLangs = langs(
        statedSubFiles.map { it.first } + embeddedSubtitleLangs +
            if (effectiveType == "soft" ||
                effectiveType == "hard" ||
                effectiveType == "sub"
            ) {
                listOfNotNull(titleLang)
            } else {
                emptyList()
            }
    )
    val audioLangs = langs(
        link.audioUrls.map { it.first } + embeddedAudioLangs +
            if (effectiveType == "dub") {
                listOfNotNull(titleLang)
            } else {
                emptyList()
            }
    )
    // AniDB shape (1.22.42): a dub whose only sibling
    // is hard sub has no soft donor to borrow from —
    // say exactly that, before the tap.
    if (effectiveType == "dub" && subLangs.isEmpty()) {
        val dubLang = audioLangs.firstOrNull()
        val claim = if (knownNoSubtitles) {
            "no subtitles from source"
        } else {
            "subtitles not stated by source"
        }
        return if (dubLang != null) {
            "$dubLang dub · $claim"
        } else {
            "Dub · $claim"
        }
    }
    val parts = mutableListOf<String>()
    extensionQualityText(link).takeIf { it.isNotBlank() }
        ?.let { parts += it }
    if (audioLangs.isNotEmpty()) {
        parts += "Audio: " + audioLangs.joinToString(", ")
    }
    when {
        effectiveType == "hard" ->
            parts += "Subtitles: built into video" +
                if (subLangs.isNotEmpty()) {
                    " (${subLangs.joinToString(", ")})"
                } else {
                    ""
                }
        subLangs.isNotEmpty() &&
            link.borrowedSubtitlesFrom.isNotBlank() ->
            parts += "Subtitles: " +
                subLangs.joinToString(", ") +
                " (from another server)"
        subLangs.isNotEmpty() ->
            parts += "Subtitles: " +
                subLangs.joinToString(", ") +
                if (subtitleProofState == "dead") {
                    " — didn't load last time"
                } else {
                    ""
                }
        else -> parts += if (knownNoSubtitles) {
            "Subtitles: none from source"
        } else {
            "Subtitles: not stated by source"
        }
    }
    return parts.joinToString(" · ")
}

/**
 * Clean a subtitle track's words (1.22.7): "English soft sub"
 * -> "English". Canonical language name when one is named;
 * otherwise the label with sub-type words stripped.
 */
internal fun cleanSubtitleLabel(raw: String): String {
    // Strip type words FIRST, then canonicalise: "Spanish subs"
    // canonicalised whole read back as itself and never merged
    // with the embedded "Spanish" twin (doubt review).
    val cleaned = raw
        .replace(
            Regex(
                """\b(soft\s?-?sub|hard\s?-?sub|subtitles?|subs?|dub(bed)?)\b""",
                RegexOption.IGNORE_CASE
            ), " "
        )
        .replace(Regex("""\s+"""), " ")
        .trim(' ', '-', '·', '|')
    canonicalLanguageName(cleaned)?.let { return it }
    return cleaned.ifBlank { raw.trim() }
}

internal fun Video.toLink(
    baseUrl: String?,
    // Typed hoster identity (1.23.18): explicit from
    // the arrival/outcome when the caller holds it,
    // else the bridge registry, else internalData.
    hoster: com.xanyme.app.data.HosterIdentity? = null
): VideoLink? {
    // ALL headers the source sent ride along to playback, not just
    // UA/Referer — some hosters refuse to stream without the rest.
    // Headers exact: a stated set rides untouched — no
    // User-Agent is injected into it (a stated set without
    // a UA is the source's own choice; adding ours makes
    // a set neither side sent, and UA-bound tokens refuse
    // it). Only a video stating NO headers at all gets
    // the app default UA alone, so a bare link is not
    // asked with an empty identity.
    val headers = com.xanyme.app.data.StreamEngine.dedupeHeaders(
        this.headers?.toList().orEmpty()
    ).toMutableMap()
    if (headers.isEmpty()) {
        headers["User-Agent"] = DEFAULT_UA
    }
    // Every URL is normalized by the one shared sanitizer
    // (eu.kanade.tachiyomi.network.normalizeUrlForHttp, 1.1.7):
    // absolute URLs pass through byte-identical, scheme-less
    // shapes are repaired, and a video whose own URL can't be
    // made usable is skipped by the caller (per-item tolerance) —
    // one malformed link never kills the whole list.
    val url = eu.kanade.tachiyomi.network.normalizeUrlForPlayback(videoUrl, baseUrl) ?: return null
    // 1.22.8 (row 77): the audio tracks' own lang words ride
    // into the parse, so a dub carried as separate audio is
    // grouped/labelled Dub, never Soft sub by fallback.
    val identity = hoster
        ?: com.xanyme.app.data.ExtensionBridge
            .hosterIdentityFor(this)
        ?: com.xanyme.app.data.StreamWalkPolicy
            .hosterIdentity(
                "", listOf(videoTitle), internalData
            )
    val parsedType = parseSubType(
        videoTitle,
        subtitleTracks.isNotEmpty(),
        audioTracks.map { it.lang },
        urlEvidence = url,
        subtitleTrackLangs = subtitleTracks.map { it.lang }
    )
    // Hoster-stated type fills a silent title (never
    // overrides the link's own parsed evidence).
    val subType = parsedType.ifBlank {
        identity.statedType.takeIf {
            it in setOf("hard", "soft", "dub", "sub")
        }.orEmpty()
    }
    // Separate tracks unconditional, never silently
    // dropped: sanitize against source base, then the
    // video's own address; a stated track no door can
    // rewrite rides VERBATIM for the player to try,
    // exactly as the extension stated it. Only a blank/
    // placeholder address (no track there at all) cannot
    // ride — it is named in droppedTracks, verbatim,
    // instead of vanishing. Step 2: real subtitle files
    // are never discarded because the title says hard
    // sub; they stay selectable. The source's separate
    // audio files (usually the dub) ride along too.
    val droppedTracks =
        mutableListOf<com.xanyme.app.data.DroppedTrack>()
    fun convertTracks(
        kind: String,
        tracks: List<eu.kanade.tachiyomi
            .animesource.model.Track>
    ): List<Pair<String, String>> =
        tracks.mapNotNull { t ->
            if (com.xanyme.app.data.StreamWalkPolicy
                    .isBlankPlaceholderUrl(t.url)
            ) {
                droppedTracks +=
                    com.xanyme.app.data.DroppedTrack(
                        kind = kind,
                        lang = t.lang,
                        url = t.url,
                        reason = "blank track address (" +
                            eu.kanade.tachiyomi.network
                                .urlShapeClass(t.url) + ")"
                    )
                null
            } else {
                val cleaned =
                    eu.kanade.tachiyomi.network
                        .normalizeUrlForPlayback(t.url, baseUrl)
                        ?: eu.kanade.tachiyomi.network
                            .normalizeUrlForPlayback(t.url, url)
                        ?: t.url
                t.lang to cleaned
            }
        }.distinctBy { (lang, u) ->
            // Exact stated label + URL only: SDH /
            // forced / regional twins at one URL
            // are distinct choices.
            lang.trim().lowercase() + "|" + u
        }
    val subtitleUrls = convertTracks("subtitle", subtitleTracks)
    val audioUrls = convertTracks("audio", audioTracks)
    // Master+pin stamp (1.23.22): an expanded row
    // carries its pin into the link, whichever road
    // converted it (opening resolve, drain arrival,
    // Server-tab expansion). Null = plain stated row.
    val masterPin =
        com.xanyme.app.data.ExtensionBridge
            .masterPinFor(this)
    return VideoLink(
        url = url,
        quality = videoTitle.ifBlank { resolution?.let { "${it}p" } ?: "Auto" },
        headers = headers,
        subtitleUrls = subtitleUrls,
        audioUrls = audioUrls,
        hardSubbed = subType == "hard",
        subType = subType,
        resolution = resolution,
        preferred = preferred,
        bitrate = bitrate,
        timestamps = timestamps.map {
            com.xanyme.app.data.ChapterMark(
                it.start, it.end, it.name, it.type.name
            )
        },
        evidence = com.xanyme.app.data.StreamEngine.StreamEvidence()
            .write(
                com.xanyme.app.data.StreamEngine.EvidenceKind.SOURCE_FACT,
                videoTitle
            )
            .write(
                com.xanyme.app.data.StreamEngine.EvidenceKind.APP_GUESS,
                subType
            ),
        hoster = identity,
        // Newer-ABI facts, reflective safe access: an
        // extension compiled against a newer model than
        // the object in hand degrades to unstated here,
        // never a crash; stated values ride verbatim.
        statedMimeType = com.xanyme.app.data
            .VideoAbiCompat.mimeTypeOf(this),
        statedVideoType = com.xanyme.app.data
            .VideoAbiCompat.typeNameOf(this),
        memoJson = com.xanyme.app.data
            .VideoAbiCompat.memoJsonOf(this),
        statusName = com.xanyme.app.data
            .VideoAbiCompat.statusNameOf(this),
        droppedTracks = droppedTracks.toList(),
        hasMasterPin = masterPin != null,
        masterPinHeight = masterPin?.height,
        // Kept-placeholder mirror (1.23.37): the
        // link carries the stated Video's own
        // initialized fact into the player.
        initialized = initialized
    )
}

/** Map a source's videos to playable links, skipping any single
 *  malformed item instead of failing the whole list (1.1.7). */
/** Server rank for the viewer's preferred sub-type (1.22.9,
 *  owner: hard-subs by DEFAULT, Soft/Dub as options). The
 *  preferred type leads, then the other NAMED types, and an
 *  unnamed server ("") last — fresh review: unknown never
 *  beats a named Soft/Dub/Hard server under any preference
 *  (it used to tie or outrank the non-preferred named types,
 *  so an unlabelled server could start ahead of a known
 *  Soft/Dub one). Resolution order is kept inside each rank
 *  (stable sort) and the failover ladder walks this order.
 *  A server picked by hand in the player always wins — this
 *  only orders the starting list. */
internal fun subTypeRank(subType: String, preferred: String): Int =
    when (preferred) {
        "soft" -> when (subType) {
            "soft" -> 0
            "sub" -> 1
            "hard" -> 2
            "dub" -> 3
            else -> 4
        }
        "dub" -> when (subType) {
            "dub" -> 0
            "soft" -> 1
            "sub" -> 2
            "hard" -> 3
            else -> 4
        }
        "sub" -> when (subType) {
            "sub" -> 0
            "soft" -> 1
            "hard" -> 2
            "dub" -> 3
            else -> 4
        }
        else -> when (subType) { // "hard", the default
            "hard" -> 0
            "soft" -> 1
            "sub" -> 2
            "dub" -> 3
            else -> 4
        }
    }

/**
 * Server-family key for donor matching (1.23.27): the
 * server's own name with type / language / resolution
 * words removed, letters+digits only — "Yuki Dub" and
 * "Yuki Soft sub" share "yuki"; "AniYT Sub" is "aniyt".
 * Blank when the source named no server at all; a blank
 * key never matches anything.
 */
internal fun subtitleServerFamilyKey(link: VideoLink): String {
    val raw = videoLinkServerName(link)
        .ifBlank { link.hoster.name }
    val words = raw.lowercase()
        .split(Regex("[^a-z0-9]+"))
        .filter { it.isNotBlank() }
        .filterNot { word ->
            word in setOf(
                "sub", "subs", "subbed", "dub", "dubbed",
                "soft", "hard", "multi", "server", "hd",
                "sd", "auto", "default"
            ) || canonicalLanguageName(word) != null ||
                Regex("""\d{3,4}p?""").matches(word)
        }
    return words.joinToString("")
}

private fun subtitleStreamHost(link: VideoLink): String =
    link.url.substringAfter("://", "")
        .substringBefore('/').substringBefore('?')
        .substringBefore('#').substringAfterLast('@')
        .substringBefore(':').lowercase()

/** OP / ED / chapter marks a link states, by kind word. */
private fun subtitleMarksOf(
    link: VideoLink,
    vararg kinds: String
): List<Double> = link.timestamps
    .filter { mark ->
        val words = (mark.kind + " " + mark.name).lowercase()
        kinds.any { kind ->
            Regex("""\b$kind\b""").containsMatchIn(words)
        }
    }
    .map { it.startSec }
    .sorted()

/**
 * Encode-match rank between a recipient and a donor
 * (1.23.27), from the chapter data the links actually
 * carry — no duration field exists on a link, so the
 * last chapter end is the duration proxy, and OP/ED
 * starts say whether both encodes include the opening
 * at the same place. 0 = marks line up (<=2 s), 1 = no
 * recipient marks to compare (neutral, never a guess)
 * or close (<=10 s), 2 = recipient has marks but the
 * donor states none (encode unknown), 3 = marks far
 * apart (a different cut — the borrowed cues would
 * drift). Second value = total seconds apart, for
 * ordering inside a rank.
 */
internal fun subtitleEncodeMatch(
    recipient: VideoLink,
    donor: VideoLink
): Pair<Int, Double> {
    if (recipient.timestamps.isEmpty()) return 1 to 0.0
    if (donor.timestamps.isEmpty()) return 2 to 9_999.0
    var worst = 0.0
    var total = 0.0
    fun compare(a: List<Double>, b: List<Double>) {
        val x = a.firstOrNull() ?: return
        val y = b.firstOrNull() ?: return
        val diff = kotlin.math.abs(x - y)
        worst = maxOf(worst, diff)
        total += diff
    }
    compare(
        subtitleMarksOf(recipient, "op", "opening", "intro"),
        subtitleMarksOf(donor, "op", "opening", "intro")
    )
    compare(
        subtitleMarksOf(recipient, "ed", "ending", "outro"),
        subtitleMarksOf(donor, "ed", "ending", "outro")
    )
    // Duration proxy: last stated chapter end.
    val recipientEnd = recipient.timestamps
        .maxOfOrNull { it.endSec } ?: 0.0
    val donorEnd = donor.timestamps
        .maxOfOrNull { it.endSec } ?: 0.0
    if (recipientEnd > 0.0 && donorEnd > 0.0) {
        val diff = kotlin.math.abs(recipientEnd - donorEnd)
        worst = maxOf(worst, diff)
        total += diff
    }
    // First chapter start: a recap/preview head shifts
    // every cue after it.
    compare(
        listOf(recipient.timestamps.minOf { it.startSec }),
        listOf(donor.timestamps.minOf { it.startSec })
    )
    val rank = when {
        worst <= 2.0 -> 0
        worst <= 10.0 -> 1
        else -> 3
    }
    return rank to total
}

/**
 * May this link receive borrowed subtitle files?
 * Dub evidence, a generic Sub server (the AniYT shape:
 * the source stated the sub side but no files and no
 * kind — eligible in the loaded set, 1.23.27), or a
 * Soft/unknown server PROVEN to carry no text track.
 * A proven Soft server without that proof keeps its
 * embedded subtitles un-doubled; hard never borrows;
 * a server with files (own or already borrowed) never
 * borrows over them.
 */
internal fun subtitleBorrowRecipient(
    link: VideoLink,
    provenNoTextUrls: Set<String> = emptySet()
): Boolean {
    if (link.subtitleUrls.isNotEmpty() ||
        link.hardSubbed || link.subType == "hard" ||
        effectiveSubType(link) == "hard"
    ) {
        return false
    }
    val dubEvidence = link.subType == "dub" ||
        link.audioUrls.any { audioTrackIsDub(it.first) } ||
        Regex(
            """\b(dub|dubbed)\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(link.quality)
    return dubEvidence ||
        effectiveSubType(link) == "sub" ||
        link.url in provenNoTextUrls
}

/**
 * Donors for [recipient] from the LOADED [links] only,
 * best first (1.23.27). The old choice was one global
 * donor for every recipient — Soft first, then most
 * languages, Japanese tie-break — blind to which
 * encode the recipient actually is, so a Dub cut with
 * the OP removed borrowed cues timed for a cut with
 * it. Ranking now, per recipient (1.23.37: encode
 * BEFORE family — a same-family donor from a
 * different cut drifts every cue, a different-family
 * donor from the same cut does not): encode match
 * from chapter / OP / ED / duration-proxy marks
 * where stated, same server family (name, then
 * shared host), same
 * type (Soft/Sub), a subtitle language the viewer or
 * the recipient states, most languages (the owner
 * rule: the same languages as sub), Japanese audio,
 * closest resolution, then loaded order. Pure; no
 * network — unselected servers are never opened here.
 */
internal fun rankedSubtitleDonors(
    links: List<VideoLink>,
    recipient: VideoLink,
    preferredSubtitleLang: String = ""
): List<VideoLink> {
    fun isDonorItself(link: VideoLink): Boolean =
        link.url == recipient.url &&
            link.hoster.key == recipient.hoster.key &&
            link.quality.equals(
                recipient.quality, ignoreCase = true
            )
    // Soft/Sub/unknown-with-files donors only: a hard
    // sibling has no files to lend and a dub donor's
    // files are not the sub server's set.
    val donors = links.filter {
        it.subtitleUrls.isNotEmpty() &&
            it.borrowedSubtitlesFrom.isBlank() &&
            !it.hardSubbed && it.subType != "hard" &&
            effectiveSubType(it) != "dub" &&
            effectiveSubType(it) != "hard" &&
            !isDonorItself(it)
    }
    if (donors.isEmpty()) return emptyList()
    val recipientFamily = subtitleServerFamilyKey(recipient)
    val recipientHost = subtitleStreamHost(recipient)
    fun familyRank(donor: VideoLink): Int {
        val donorFamily = subtitleServerFamilyKey(donor)
        return when {
            recipientFamily.isNotBlank() &&
                donorFamily == recipientFamily -> 0
            recipientFamily.length >= 3 &&
                donorFamily.length >= 3 &&
                (donorFamily.startsWith(recipientFamily) ||
                    recipientFamily.startsWith(donorFamily)) -> 1
            recipientHost.isNotBlank() &&
                subtitleStreamHost(donor) == recipientHost -> 2
            else -> 3
        }
    }
    fun typeRank(donor: VideoLink): Int {
        val donorType = effectiveSubType(donor)
        val recipientType = effectiveSubType(recipient)
        return when {
            donorType.isNotBlank() &&
                donorType == recipientType &&
                donorType in setOf("soft", "sub") -> 0
            donorType == "soft" -> 1
            donorType == "sub" -> 2
            donorType.isBlank() -> 3
            else -> 4
        }
    }
    fun languageRank(donor: VideoLink): Int {
        val wanted = listOf(
            preferredSubtitleLang,
            statedLanguageOf(recipient).orEmpty()
        ).filter { it.isNotBlank() }
        if (wanted.isEmpty()) return 1
        return if (wanted.any { lang ->
                donor.subtitleUrls.any {
                    languageMatches(lang, it.first)
                }
            }
        ) {
            0
        } else {
            1
        }
    }
    fun languageCount(link: VideoLink): Int =
        link.subtitleUrls.map { sub ->
            (canonicalLanguageName(sub.first)
                ?: sub.first).lowercase()
        }.distinct().size
    fun japaneseAudio(link: VideoLink): Boolean =
        statedLanguageOf(link) == "Japanese" ||
            link.audioUrls.any {
                languageMatches("Japanese", it.first)
            }
    fun resolutionDiff(donor: VideoLink): Int {
        val a = videoLinkResolution(recipient)
        val b = videoLinkResolution(donor)
        return if (a != null && b != null) {
            kotlin.math.abs(a - b)
        } else {
            9_999
        }
    }
    return donors.withIndex().sortedWith(
        compareBy<IndexedValue<VideoLink>> {
            subtitleEncodeMatch(recipient, it.value).first
        }
            .thenBy {
                subtitleEncodeMatch(recipient, it.value).second
            }
            .thenBy { familyRank(it.value) }
            .thenBy { typeRank(it.value) }
            .thenBy { languageRank(it.value) }
            .thenByDescending { languageCount(it.value) }
            .thenBy { if (japaneseAudio(it.value)) 0 else 1 }
            .thenBy { resolutionDiff(it.value) }
            .thenBy { it.index }
    ).map { it.value }
}

/**
 * The donor choices to OFFER for a recipient with no
 * text (panel row / note): ranked loaded donors with
 * their plain labels, best first. Empty = no loaded
 * donor; the note then names Quality as the next door.
 * Offering is a loaded-set read only — choosing one
 * borrows through [borrowSiblingSubtitles]; nothing
 * here opens an unselected server.
 */
internal fun subtitleDonorChoices(
    links: List<VideoLink>,
    recipient: VideoLink,
    preferredSubtitleLang: String = ""
): List<Pair<VideoLink, String>> =
    rankedSubtitleDonors(
        links, recipient, preferredSubtitleLang
    ).map { donor ->
        donor to videoLinkLabel(donor).ifBlank {
            "the sub server"
        }
    }

/**
 * Universal subtitle borrowing (1.22.41, owner rule:
 * dub must offer the same subtitle languages as sub,
 * all sources; donor matching 1.23.27). A recipient
 * ([subtitleBorrowRecipient]: Dub, generic Sub, or
 * proven-no-text) borrows the files of ITS best
 * loaded sibling donor ([rankedSubtitleDonors] —
 * encode/family first, not one global donor).
 * Hard-sub servers never borrow (burned-in text plus a
 * file would double-subtitle), a server with its own
 * files never borrows, and borrowed files are labelled
 * ([VideoLink.borrowedSubtitlesFrom]) in Quality, the
 * Subtitles panel and Diagnostics. The files ride the
 * normal roads from here: internal subtitle tracks,
 * the remembered language choice, and the external
 * handoff (downloaded chosen file + VLC renditions).
 * Source-default order is preserved: the donor's files
 * ride in the donor's own order, unknown languages
 * included. Pure, contract-tested.
 */
internal fun borrowSiblingSubtitles(
    links: List<VideoLink>,
    // Playing links PROVEN to carry no text track
    // (tracksReady and no supported text group,
    // 1.23.16 row 633): a Soft/unknown recipient may
    // borrow then — and only then, because without
    // that proof its subtitles may be embedded and
    // borrowing would double them. Hard never borrows.
    provenNoTextUrls: Set<String> = emptySet(),
    preferredSubtitleLang: String = ""
): List<VideoLink> {
    if (links.none {
            subtitleBorrowRecipient(it, provenNoTextUrls)
        }
    ) {
        return links
    }
    return links.map { link ->
        if (!subtitleBorrowRecipient(link, provenNoTextUrls)) {
            link
        } else {
            // Auto borrowing refuses a rank-3 donor
            // (1.23.37): marks far apart = a different
            // cut, its cues would drift all episode.
            // The viewer's own explicit donor tap
            // (borrowSubtitlesFromExplicitDonor) still
            // borrows it — their choice, said plainly.
            val donor = rankedSubtitleDonors(
                links, link, preferredSubtitleLang
            ).firstOrNull {
                subtitleEncodeMatch(link, it).first < 3
            }
            if (donor == null) {
                link
            } else {
                link.copy(
                    subtitleUrls = donor.subtitleUrls,
                    borrowedSubtitlesFrom =
                        videoLinkLabel(donor).ifBlank {
                            "the sub server"
                        },
                    // Donor headers ride with the files:
                    // the subtitle host may refuse the
                    // recipient server's Referer/Origin.
                    borrowedSubtitleHeaders =
                        com.xanyme.app.data.StreamEngine
                            .borrowedHeaders(donor.headers),
                    borrowedSubtitleUrls =
                        donor.subtitleUrls.map { it.second }
                )
            }
        }
    }
}

/**
 * Pending (unloaded) subtitle donors ranked zero-network
 * (Gemini): same family first, then Soft, then Sub;
 * never Dub/Hard/failed. Naming only — extraction happens
 * solely on the viewer's explicit donor tap.
 */
internal fun rankedPendingSubtitleDonors(
    pending: List<com.xanyme.app.data.ExtensionBridge.PendingServerRow>,
    recipient: VideoLink
): List<com.xanyme.app.data.ExtensionBridge.PendingServerRow> {
    fun family(name: String): String = name.lowercase()
        .replace(Regex("""\b(sub|dub|soft|hard|server)\b"""), " ")
        .replace(Regex("[^a-z0-9]+"), " ").trim()
    val recipientFamily = family(
        recipient.hoster.name.ifBlank { videoLinkLabel(recipient) }
    )
    return pending.withIndex().filter { (_, row) ->
        !row.failed && row.type.lowercase() !in setOf("dub", "hard")
    }.sortedWith(
        compareBy<IndexedValue<com.xanyme.app.data.ExtensionBridge.PendingServerRow>> {
            val f = family(it.value.rawHosterName.ifBlank { it.value.name })
            if (recipientFamily.isNotBlank() && f == recipientFamily) 0 else 1
        }.thenBy {
            when (it.value.type.lowercase()) {
                "soft" -> 0; "sub" -> 1; "" -> 2; else -> 3
            }
        }.thenBy { it.index }
    ).map { it.value }
}

/** Borrow from the ONE donor the viewer tapped (Gemini). */
internal fun borrowSubtitlesFromExplicitDonor(
    links: List<VideoLink>,
    recipientIndex: Int,
    donor: VideoLink
): List<VideoLink> {
    if (recipientIndex !in links.indices ||
        donor.subtitleUrls.isEmpty()
    ) return links
    return links.mapIndexed { i, link ->
        if (i != recipientIndex) link else link.copy(
            subtitleUrls = donor.subtitleUrls,
            borrowedSubtitlesFrom = videoLinkLabel(donor)
                .ifBlank { "another server" },
            borrowedSubtitleHeaders =
                com.xanyme.app.data.StreamEngine
                    .borrowedHeaders(donor.headers),
            borrowedSubtitleUrls =
                donor.subtitleUrls.map { it.second }
        )
    }
}

/**
 * Proof-of-no-text re-trigger (1.23.27): the playing
 * link just proved it carries no text track, so run
 * the donor search again over the LOADED set only —
 * no background opening of unselected servers, ever.
 * The caller re-attaches when the playing link gained
 * files (the existing late-donor re-attach road).
 */
internal fun borrowAfterNoTextProof(
    links: List<VideoLink>,
    provenNoTextUrl: String,
    preferredSubtitleLang: String = ""
): List<VideoLink> = if (provenNoTextUrl.isBlank()) {
    links
} else {
    borrowSiblingSubtitles(
        links, setOf(provenNoTextUrl), preferredSubtitleLang
    )
}

/**
 * Convert stated videos to playable links. A video
 * that cannot become a link is NEVER silently
 * dropped: it returns in [LinkConversion.dropped]
 * named verbatim (title + stated address + plain
 * reason), beside the links that converted. One
 * malformed item still never fails the whole list.
 */
internal fun List<Video>.toLinks(
    baseUrl: String?,
    preferredSubType: String = PlaybackSettings.DEFAULT_SUB_TYPE,
    // One hoster's identity for the whole list when
    // the caller holds it (late arrival, hand pick).
    hoster: com.xanyme.app.data.HosterIdentity? = null
): com.xanyme.app.data.LinkConversion {
    // Validated declared base (Patch 4): a
    // placeholder baseUrl must never resolve
    // relative video/subtitle URLs onto a CDN.
    val siteBase = com.xanyme.app.data.SourceDomain
        .validatedSiteBase(baseUrl)
    val dropped =
        mutableListOf<com.xanyme.app.data.DroppedVideo>()
    val rawLinks = mapNotNull { v ->
        val converted = runCatching {
            v.toLink(siteBase, hoster)
        }
        val link = converted.getOrNull()
        if (link == null) {
            dropped += com.xanyme.app.data.DroppedVideo(
                title = v.videoTitle,
                url = v.videoUrl,
                reason = converted.exceptionOrNull()
                    ?.let {
                        "conversion failed (" +
                            it::class.simpleName + ")"
                    }
                    ?: "unusable link shape (" +
                        eu.kanade.tachiyomi.network
                            .urlShapeClass(v.videoUrl) + ")"
            )
        }
        link
    }
    // Sibling inheritance (1.22.36): quality variants of one
    // server often carry tracks on only one row; variants on
    // the same host+server share audio/subtitle sets so Audio
    // never shows Default-only when a sibling knows languages.
    val links = rawLinks.map { link ->
        val host = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#]+)")
            .find(link.url)?.groupValues?.get(1)?.lowercase() ?: ""
        val siblings = rawLinks.filter { other ->
            val otherHost = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#]+)")
                .find(other.url)?.groupValues?.get(1)?.lowercase() ?: ""
            otherHost == host && host.isNotEmpty() &&
                videoLinkServerName(link).isNotBlank() &&
                other.subType == link.subType &&
                // Siblings share the SAME hoster identity
                // (1.23.18): Japanese variants never
                // inherit English tracks or vice versa.
                other.hoster.key == link.hoster.key &&
                statedLanguageOf(other) ==
                    statedLanguageOf(link) &&
                videoLinkServerName(other).equals(
                    videoLinkServerName(link), ignoreCase = true
                )
        }
        link.copy(
            audioUrls = if (link.audioUrls.isEmpty()) {
                siblings.flatMap { it.audioUrls }
                    .distinctBy { it.first.lowercase() + "|" + it.second }
            } else link.audioUrls,
            // Same-server variant tracks are the
            // server's own facts: inherit unconditional
            // (hard label never erases selectable files).
            subtitleUrls = if (link.subtitleUrls.isEmpty()) {
                siblings.flatMap { it.subtitleUrls }
                    .distinctBy { it.first.lowercase() + "|" + it.second }
            } else link.subtitleUrls,
            siblingVariants = siblings
                .filter { it.url != link.url }
                .map {
                    (it.resolution?.let { r -> "${r}p" }
                        ?: it.quality) to it.url
                }
                .distinctBy { it.second }
        )
    }
    // Dub/empty-subtitle servers borrow a sibling's
    // subtitle files (1.22.41, universal — see
    // borrowSiblingSubtitles). After sibling-variant
    // inheritance, so a same-server variant's own files
    // always win over a borrowed set.
    val withBorrowed = borrowSiblingSubtitles(links)
    // Global order for a show with no manual intent: the
    // preferred type first by EFFECTIVE type (a Dub carried
    // as separate audio / Soft as subtitle files counts —
    // the raw parsed word alone ignored the preference for
    // those), resolution descending inside each type. The
    // player re-ranks by the show's intent when it has one.
    return com.xanyme.app.data.LinkConversion(
        links = rankLinkIndices(
            withBorrowed, null, preferredSubType,
            preferredQuality = com.xanyme.app.data.PlaybackSettings.cachedPreferredQuality
        ).map { withBorrowed[it] },
        dropped = dropped.toList()
    )
}

/** Plain name for one link in a note: its EFFECTIVE type
 *  when one is known ("Soft sub" — parsed, or proved by
 *  the link's own files/audio), else its full row label.
 *  The caller may pass a fuller effective type (embedded /
 *  remembered evidence for the playing link). */
internal fun linkNoteName(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link)
): String =
    if (effectiveType.isNotEmpty()) {
        subTypeLabel(effectiveType)
    } else {
        videoLinkLabel(link, effectiveType)
    }

/** Failover note naming the TYPES (1.22.9, row 84):
 *  "Soft sub wouldn't play — trying Hard sub". Same type on
 *  both sides says "another … server" so the switch is
 *  still visible. [stall] swaps the verb for the watchdog. */
internal fun failoverNote(
    from: VideoLink,
    to: VideoLink,
    stall: Boolean = false,
    fromType: String = effectiveSubType(from),
    toType: String = effectiveSubType(to)
): String {
    val verb = if (stall) "stopped loading" else "wouldn't play"
    // Clean note (1.22.70): type + language only, never a
    // server/source name over the picture.
    fun cleanLabel(link: VideoLink, type: String): String =
        listOfNotNull(
            subTypeLabel(type),
            titleLanguageOf(link)
        ).joinToString(" · ")
    val toPart = if (fromType.isNotEmpty() &&
        fromType == toType &&
        titleLanguageOf(from) == titleLanguageOf(to)
    ) {
        "another ${cleanLabel(to, toType)} server"
    } else {
        cleanLabel(to, toType)
    }
    return "${cleanLabel(from, fromType)} $verb — trying $toPart"
}

/** Simple playing note (owner, 1.22.27): "Playing VidStream
 *  1080p" — the only server words that may toast. Which
 *  servers didn't answer lives ONLY inside the Quality
 *  panel (qualityDroppedNote), never as a toast over the
 *  picture or over the select-player dialog. Null when
 *  neither a server name nor a resolution is known. */
internal fun playingNote(
    playing: VideoLink,
    playingType: String = effectiveSubType(playing)
): String? {
    // Clean note (1.22.70 owner video: "Playing Yuki"):
    // no server/source name in the toast, ever — names
    // live in Quality/Diagnostics only.
    val res = videoLinkResolution(playing)
    val parts = listOfNotNull(
        res?.let { "${it}p" }
    )
    return if (parts.isEmpty()) {
        null
    } else {
        "Playing " + parts.joinToString(" ")
    }
}

/** Speed chip ladder (1.22.9): the settings panel's own
 *  choices, tap cycles to the next and wraps. */
internal val SPEED_CHOICES =
    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

internal fun nextSpeedChoice(current: Float): Float =
    SPEED_CHOICES.firstOrNull { it > current + 0.001f }
        ?: SPEED_CHOICES.first()

internal fun speedChipLabel(speed: Float): String =
    if (speed == 1f) "1×" else "${speed}×"

/** Screen-fit cycle label (resizePref 0/1/2, same words as
 *  the settings panel's Screen fit row). */
internal fun fitChipLabel(resizePref: Int): String =
    listOf("Fit", "Fill", "Stretch").getOrElse(resizePref) { "Fit" }

/**
 * The source switcher's INSTANT option list: Auto + every
 * enabled source, available immediately. The matcher pass
 * then updates each row's note/availability as it answers —
 * the Source door must never wait for awaitAll over every
 * source's title match before it can even open (a slow
 * source hid the door for the whole loading screen).
 */
internal fun instantSourceOptions(): List<PlayerSourceOption> =
    listOf(
        PlayerSourceOption(
            key = "auto",
            name = "Auto",
            note = "Uses the first source that has this anime",
            available = true
        )
    ) + LoadedExtensions.enabled().map { source ->
        PlayerSourceOption(
            key = source.id.toString(),
            name = source.name,
            note = "Tap to try",
            available = true
        )
    }

/** The viewer's preferred hoster language for server
 *  ordering: the audio language on the Dub side, the
 *  subtitle language on the Sub side, falling back to
 *  the other when the side's own is unset. "" = no
 *  preference; source order then stands. */
internal fun preferredHosterLanguage(
    context: android.content.Context,
    preferredType: String?
): String {
    @Suppress("DEPRECATION")
    val prefs = android.preference.PreferenceManager
        .getDefaultSharedPreferences(context)
    val audio = prefs.getString(PlayerPrefs.KEY_AUDIO_LANG, "")
        .orEmpty()
    val sub = prefs.getString(PlayerPrefs.KEY_SUB_LANG, "")
        .orEmpty()
    return if (preferredType?.lowercase() == "dub") {
        audio.ifBlank { sub }
    } else {
        sub.ifBlank { audio }
    }
}

/** Remembered language leads next episode: Dub uses
 *  remembered audio, Hard/Soft remembered subtitle,
 *  then last-played, then global. */
internal fun preferredHosterLanguage(
    context: android.content.Context,
    preferredType: String?,
    intent: PlaybackIntent?,
    lastPlayed: PlaybackIntent?
): String {
    val dub = preferredType?.lowercase() == "dub"
    fun langOf(i: PlaybackIntent?): String =
        if (i == null) "" else if (dub) {
            i.audioLang.takeUnless {
                it.equals("orig", true)
            }.orEmpty()
        } else {
            i.subtitleLang
        }
    return langOf(intent).ifBlank { langOf(lastPlayed) }
        .ifBlank {
            preferredHosterLanguage(context, preferredType)
        }
}

/**
 * Staged resolver for the AniList road. Tries the preferred source
 * first, then the rest; per source the title match goes through
 * [com.xanyme.app.data.TitleMatcher] (stored pairing first, then
 * AniList's full name set), then episodes -> videos, keeping each
 * failure as one plain line, so when nothing works the error view
 * can name the furthest stage reached and why. Every source
 * failure is also recorded in Diagnostics with its full text.
 *
 * [exclude] skips sources entirely — the playback failover passes
 * the sources it has already tried, so "try the next source" never
 * re-tries a dead one.
 */
object VideoResolver {

    /** Last-working / health order for failover
     *  candidates (pure rank in StreamWalkPolicy). */
    fun healthOrderedPublic(
        sources: List<eu.kanade.tachiyomi.animesource
            .AnimeCatalogueSource>
    ): List<eu.kanade.tachiyomi.animesource
        .AnimeCatalogueSource> {
        val order = com.xanyme.app.data.StreamWalkPolicy
            .failoverOrder(
                picked = sources.map { false },
                lastSuccessAtMs = sources.map {
                    com.xanyme.app.data.SourceHealth
                        .lastStreamSuccessAtMs(it.id)
                },
                healthRank = sources.map {
                    com.xanyme.app.data.SourceHealth
                        .failoverHealthRank(it.id)
                },
                latencyEmaMs = sources.map {
                    com.xanyme.app.data.SourceHealth
                        .latencyEmaMs(it.id)
                },
                coolingDown = sources.map {
                    com.xanyme.app.data.SourceHealth
                        .isCoolingDown(it.id)
                }
            )
        return order.map { sources[it] }
    }

    /**
     * Patch A direct road: the one source that actually
     * played this show last, straight to its own show URL
     * — episodes then videos, manual lane when the viewer
     * tapped, no AniList fetch and no title search. Null
     * on any failure: the caller falls through to the
     * full matching road, which is now the background
     * fallback only. The manual intent's chosen server
     * still leads when it names this source; otherwise
     * the last-played server (language preserved) leads.
     * Neither record is written here.
     */
    private suspend fun tryLastPlayedDirect(
        mediaId: Int,
        episode: Int,
        identity: com.xanyme.app.data.LastPlayedIdentity,
        manual: Boolean,
        preferredSubType: String,
        preferredLanguage: String,
        preferredServer: String,
        preferredServerSourceName: String,
        recordDoor: Boolean,
        db: AppDatabase?,
        // Exclusive pick of THIS source: a blank-source
        // legacy intent server must not lead here — only
        // a server recorded on this source (or the
        // last-played server below) may. Type/language
        // still carry through the caller.
        exclusive: Boolean = false
    ): ResolveOutcome.Success? {
        val source = LoadedExtensions.byId(identity.sourceId)
            ?: return null
        val breakerWait = if (manual) {
            ExtensionBridge.manualBreakerWaitSeconds(source)
        } else {
            ExtensionBridge.breakerWaitSeconds(source)
        }
        if (breakerWait > 0) return null
        val startedAt = System.currentTimeMillis()
        return try {
            val anime = eu.kanade.tachiyomi.animesource
                .model.SAnime.create().apply {
                    url = identity.animeUrl
                    title = identity.animeTitle
                }
            // Instant Resume (1.22.70 owner video: ~11 s):
            // resuming the SAME episode needs no episode
            // list fetch — the identity already carries
            // that episode's own URL. Go straight to its
            // videos; only a different episode (next ep)
            // fetches the list. Failure falls through to
            // matching exactly as before.
            val knownEp =
                if (episode == identity.episodeNumber &&
                    identity.episodeUrl.isNotBlank()
                ) {
                    eu.kanade.tachiyomi.animesource.model
                        .SEpisode.create().apply {
                            url = identity.episodeUrl
                            episode_number = episode.toFloat()
                            name = "Episode $episode"
                        }
                } else {
                    null
                }
            val episodes = if (knownEp != null) {
                listOf(knownEp)
            } else {
                withTimeoutOrNull(
                    com.xanyme.app.data.StreamWalkPolicy
                        .TITLE_MATCH_MS
                ) {
                    ExtensionBridge.episodes(
                        source, anime, manual
                    ).sortedBy { it.episode_number }
                } ?: return null
            }
            val ep = knownEp ?: episodes.getOrNull(
                com.xanyme.app.data.TitleMatcher
                    .exactEpisodePick(
                        episodes.map { it.episode_number },
                        episodes.map { it.name },
                        episode
                    )
            ) ?: return null
            val leadServer = preferredServer.takeIf {
                it.isNotBlank() &&
                    ((preferredServerSourceName.isBlank() &&
                        !exclusive) ||
                        preferredServerSourceName.equals(
                            source.name, ignoreCase = true
                        ))
            } ?: identity.serverName.takeIf { it.isNotBlank() }
            val attemptTimeout = if (manual) {
                com.xanyme.app.data.StreamWalkPolicy
                    .PLAYER_VIDEO_ATTEMPT_MS
            } else {
                com.xanyme.app.data.StreamWalkPolicy
                    .PLAYER_VIDEO_ATTEMPT_BACKGROUND_MS
            }
            val videos = withTimeoutOrNull(attemptTimeout) {
                ExtensionBridge.videos(
                    source, ep, manual,
                    preferredType = preferredSubType,
                    preferredLanguage =
                        preferredLanguage.ifBlank { null },
                    preferredServer = leadServer,
                    recordDoor = recordDoor,
                    doorMediaId = mediaId
                )
            } ?: return null
            if (videos.isEmpty()) return null
            val agreedVideos = videos.filter {
                com.xanyme.app.data.TitleMatcher
                    .videoEpisodeAgrees(
                        it.videoTitle, it.videoUrl, episode
                    )
            }
            if (agreedVideos.isEmpty()) return null
            val dropped = ExtensionBridge.takeDropped(source, ep)
            val links = agreedVideos.toLinks(
                (source as? eu.kanade.tachiyomi.animesource
                    .online.AnimeHttpSource)?.baseUrl,
                preferredSubType
            ).links
            if (links.isEmpty()) {
                LocalProxyServers.releaseForVideos(videos)
                return null
            }
            ExtensionBridge.noteAttemptTiming(
                source.name, "Last-played direct",
                System.currentTimeMillis() - startedAt,
                "ok ${links.size} links"
            )
            if (db != null) {
                com.xanyme.app.data.Diagnostics.record(
                    db, source.name, source.id.toString(),
                    "Resolve timing",
                    "Played from ${source.name}",
                    ExtensionBridge
                        .drainAttemptTimingNotesFor(source.name)
                        .joinToString("\n")
                )
            }
            ResolveOutcome.Success(
                links, source.name, source.id, dropped,
                episodeUrl = ep.url,
                anime = anime,
                // Known-episode road carries NO list: a
                // one-episode list would poison the session
                // episode picker (fresh review P1-4). The
                // consumer keeps its real list on empty.
                episodes = if (knownEp != null) {
                    emptyList()
                } else {
                    episodes
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            ExtensionBridge.noteAttemptTiming(
                source.name, "Last-played direct",
                System.currentTimeMillis() - startedAt,
                t.plainUserReason()
            )
            null
        }
    }

    suspend fun resolveDetailed(
        mediaId: Int,
        episode: Int,
        preferredSourceId: String?,
        db: AppDatabase? = null,
        exclude: Set<Long> = emptySet(),
        // Manual = the viewer's Play/switch tap (videos go
        // straight through). Prefetch and downloads pass
        // false: background, yields to manual, never eats
        // the source's limit. The title matcher is always
        // background either way.
        manual: Boolean = true,
        // Preferred server sub-type (1.22.9): the viewer's
        // Settings choice orders the link list, both faces;
        // hard-sub first is the default.
        preferredSubType: String = PlaybackSettings.DEFAULT_SUB_TYPE,
        // Preferred hoster language (audio on Dub side,
        // subtitle on Sub side): orders the serial walk
        // inside the preferred side. "" = source order.
        preferredLanguage: String = "",
        // Exclusive = a manual Source pick: ONLY that source
        // may serve. The old road fell through to other
        // sources and then persisted/labelled the pick as if
        // the picked source had played.
        exclusive: Boolean = false,
        // Unlock-door road (reviewer P1): only the
        // player's play/switch/failover roads pass true;
        // downloads and prefetch through this same
        // resolver record no door.
        recordDoor: Boolean = false,
        // Patch B: the viewer's chosen server for this
        // show (per-show intent) leads the extraction
        // walk — only on the source it was chosen on
        // ([preferredServerSourceName] blank = legacy,
        // leads only on a non-exclusive road, never on
        // a newly picked exclusive source), on
        // an exact whole-name match, and never across
        // the Sub/Dub type gate (ExtensionBridge /
        // StreamWalkPolicy.chosenServerRank judge).
        preferredServer: String = "",
        preferredServerSourceName: String = "",
        // Patch A: what actually played last for this
        // show. When allowed (no other manual pick, source
        // still enabled, not excluded) the direct
        // one-source road runs FIRST — instant, manual
        // lane — and matching every source is only the
        // fallback. Separate from the manual intent above:
        // the intent's server still leads on its source.
        lastPlayed: com.xanyme.app.data.LastPlayedIdentity? = null,
        // Actual creator origin (1.23.38): download
        // resolves name DOWNLOAD so a download
        // failure never strikes/parks as Play.
        origin: com.xanyme.app.data.StreamWalkPolicy
            .RoadOrigin? = null
    ): ResolveOutcome = withContext(Dispatchers.IO) {
        if (manual) {
            com.xanyme.app.data.ExtensionBridge
                .beginManualResolve()
            // Drain yields to the tap: behind-playback
            // Quality extraction stops before this road.
            com.xanyme.app.data.ExtensionBridge
                .yieldDrainsToManualTap()
        }
        // The resolve deadline starts NOW, direct road
        // included (P2): its short budget is spent from
        // the same total the fallback legs nest inside.
        val resolveStartedAt = System.currentTimeMillis()
        try {
        if (lastPlayed != null &&
            com.xanyme.app.data.lastPlayedFastPathAllowed(
                identity = lastPlayed,
                mediaId = mediaId,
                preferredSourceId = preferredSourceId,
                exclusive = exclusive,
                exclude = exclude,
                enabledSourceIds = LoadedExtensions.enabled()
                    .map { it.id }.toSet(),
                pkgBySourceId = mapOf(
                    lastPlayed.sourceId to
                        LoadedExtensions.pkgOf(lastPlayed.sourceId)
                )
            )
        ) {
            withTimeoutOrNull(
                com.xanyme.app.data.StreamWalkPolicy
                    .directRoadBudgetMs(manual)
            ) {
                tryLastPlayedDirect(
                    mediaId, episode, lastPlayed, manual,
                    preferredSubType, preferredLanguage,
                    preferredServer, preferredServerSourceName,
                    recordDoor, db, exclusive
                )
            }?.let { return@withContext it }
            // Direct road failed (show moved, episode not
            // there yet, source down): matching below is
            // the fallback, last-played source first in it.
        }
        val media = withTimeoutOrNull(5_000L) {
            AniListApi.mediaById(mediaId)
        } ?: return@withContext ResolveOutcome.Failure(
                "Finding the show",
                "Couldn't load this anime's details. Check the connection and try again."
            )
        val all = LoadedExtensions.enabled().filter { it.id !in exclude }
        if (all.isEmpty()) {
            return@withContext ResolveOutcome.Failure(
                "Finding the show",
                if (exclude.isEmpty()) {
                    if (LoadedExtensions.all().isEmpty()) {
                        "No source is installed yet. Install one from the Sources tab, then try again."
                    } else {
                        "Every installed source is switched off. Turn one on from the Sources tab, then try again."
                    }
                } else {
                    "No other source is installed to try."
                }
            )
        }
        val ordered = if (preferredSourceId != null) {
            // Exclusive name match (reviewer P2): a numeric
            // pick matches by ID only — a different source
            // merely NAMED like the id must never serve an
            // exclusive pick; a legacy name pick matches by
            // name only when exactly one source carries it
            // (two same-named sources: guessing serves the
            // wrong one silently).
            val preferred = if (
                preferredSourceId.toLongOrNull() != null
            ) {
                all.filter { it.id.toString() == preferredSourceId }
            } else {
                val byName = all.filter {
                    it.name.equals(preferredSourceId, ignoreCase = true)
                }
                if (exclusive && byName.size != 1) {
                    return@withContext ResolveOutcome.Failure(
                        "Finding the show",
                        if (byName.isEmpty()) {
                            "That source is not available right now."
                        } else {
                            "More than one source has that name — pick it again from the Source list."
                        }
                    )
                }
                byName
            }
            if (exclusive) {
                if (preferred.isEmpty()) {
                    return@withContext ResolveOutcome.Failure(
                        "Finding the show",
                        "That source is not available right now."
                    )
                }
                preferred
            } else {
                // Picked first, then last-working /
                // health order (1.22.54) — never
                // package alphabet, Seanime not last
                // by construction.
                val rest = all.filter { it !in preferred }
                preferred + healthOrderedPublic(rest)
            }
        } else {
            healthOrderedPublic(all)
        }.let { base ->
            // Patch A fallback order: manual pick first,
            // then the last-played source, then health
            // order. Exclusive keeps its single source.
            if (exclusive || lastPlayed == null) {
                base
            } else {
                val byId = base.associateBy { it.id }
                com.xanyme.app.data.orderLastPlayedFirst(
                    sourceIds = base.map { it.id },
                    manualPickId =
                        preferredSourceId?.toLongOrNull(),
                    lastPlayedSourceId = lastPlayed.sourceId
                ).mapNotNull { byId[it] }
            }
        }
        val stageRank = mapOf("Finding the show" to 0, "Loading episodes" to 1, "Loading videos" to 2)
        var furthestStage = "Finding the show"
        val failures = mutableListOf<String>()
        val failureDetails = mutableListOf<String>()
        // Total resolve deadline across sources
        // (1.22.45): title match + videos per source no
        // longer stack without a cap. resolveStartedAt is
        // declared above the direct road (P2).
        val resolveTotalMs = if (manual) {
            com.xanyme.app.data.StreamWalkPolicy
                .RESOLVE_TOTAL_MANUAL_MS
        } else {
            com.xanyme.app.data.StreamWalkPolicy
                .RESOLVE_TOTAL_BACKGROUND_MS
        }
        fun resolveRemainingMs(): Long = resolveTotalMs -
            (System.currentTimeMillis() - resolveStartedAt)
        val policy = com.xanyme.app.data.StreamWalkPolicy
        var alternativesTried = 0
        val attemptTimings = mutableListOf<String>()
        for ((sourceIndex, source) in ordered.withIndex()) {
            if (resolveRemainingMs() < 3_000L) {
                failures += "Stopped after " +
                    "${resolveTotalMs / 1000} seconds — " +
                    "the remaining sources were not tried"
                break
            }
            // Bounded failover (1.22.54): the picked/
            // first source gets the full manual budget;
            // every alternative (later source, or any
            // source on the next-source road) gets a
            // short probe share, max count capped, and
            // its 429s are background-origin so they
            // never block a later direct manual Play.
            val alternative = !exclusive &&
                (sourceIndex > 0 || exclude.isNotEmpty())
            if (alternative &&
                alternativesTried >=
                policy.FAILOVER_MAX_ALTERNATIVES
            ) {
                failures += "Stopped after " +
                    "${policy.FAILOVER_MAX_ALTERNATIVES} " +
                    "alternative sources — pick a source " +
                    "yourself to try another"
                break
            }
            // Breaker-open sources skip instantly, no
            // title-match burn, no alt slot spent.
            val breakerWait = if (manual) {
                com.xanyme.app.data.ExtensionBridge
                    .manualBreakerWaitSeconds(source)
            } else {
                com.xanyme.app.data.ExtensionBridge
                    .breakerWaitSeconds(source)
            }
            if (breakerWait > 0) {
                failures += "${source.name} — " +
                    "rate-limited, waiting about " +
                    "$breakerWait seconds (skipped)"
                attemptTimings += policy.attemptTimingLine(
                    source.name, "breaker", 0L,
                    "skipped, ${breakerWait}s wait"
                )
                continue
            }
            if (alternative) alternativesTried++
            val attemptStartedAt =
                System.currentTimeMillis()
            // ONE 20s attempt clock per source
            // (owner bound): matching + videos nest
            // inside it, no leg overdraws. Alternatives
            // keep their shorter probe total.
            val attemptBudgetMs = if (alternative) {
                (if (manual) policy.FAILOVER_ALT_MATCH_MS +
                    policy.FAILOVER_ALT_PROBE_MS
                else policy.FAILOVER_ALT_MATCH_BACKGROUND_MS +
                    policy.FAILOVER_ALT_PROBE_BACKGROUND_MS)
            } else {
                // One 20s clock: direct + AniList +
                // prior elapsed charged, NO floor
                // overdraw; spent = fail over now.
                (20_000L - (attemptStartedAt -
                    resolveStartedAt)).coerceAtLeast(0L)
            }
            fun attemptRemainingMs(): Long =
                attemptBudgetMs -
                    (System.currentTimeMillis() -
                        attemptStartedAt)
            var stage = "Finding the show"
            try {
                // Round 1: each source attempt is hard-bounded —
                // a hanging source fails over to the next instead
                // of holding playback (and every later source)
                // behind it forever.
                // Budgets fit inside each other:
                // title match 20s; videos attempt 64s manual
                // (bridge bound 63s, walk total 60s inside
                // it) / 28s background (bridge 27s inside
                // it). A 429
                // no longer waits in-line — the host breaker
                // fails fast with a plain wait message and
                // the resolver moves to the next source.
                // Nested remaining (1.22.46 P1-C):
                // match and videos are SEQUENTIAL legs
                // of one total deadline — each leg's
                // budget is recomputed from the time
                // left AT ITS START, never both taken
                // from the same pre-match remaining
                // (20s match + 36s videos could stack
                // past the total).
                val matchTimeout = com.xanyme.app.data
                    .StreamWalkPolicy.nestedLegMs(
                        if (alternative) {
                            if (manual) {
                                policy.FAILOVER_ALT_MATCH_MS
                            } else {
                                policy
                                    .FAILOVER_ALT_MATCH_BACKGROUND_MS
                            }
                        } else {
                            policy.TITLE_MATCH_MS
                        },
                        resolveTotalMs,
                        System.currentTimeMillis() -
                            resolveStartedAt
                    ).coerceAtMost(
                        attemptRemainingMs()
                    )
                if (matchTimeout < 1_000L) {
                    throw java.util.concurrent
                        .TimeoutException(
                            "20 second source attempt reached"
                        )
                }
                val match = when (val out = withTimeoutOrNull(matchTimeout) {
                    com.xanyme.app.data.TitleMatcher.match(
                        source, media, db,
                        manual = manual && !alternative,
                        // Patch A: on its own source the
                        // last-played entry is known — no
                        // title search in the fallback either.
                        lastPlayed = lastPlayed
                    )
                } ?: throw java.util.concurrent.TimeoutException()) {
                    is com.xanyme.app.data.TitleMatcher.Outcome.Found -> out
                    is com.xanyme.app.data.TitleMatcher.Outcome.NotFound ->
                        throw StageException(stage, "Couldn't find it on ${source.name}")
                    is com.xanyme.app.data.TitleMatcher.Outcome.Errored ->
                        throw out.error
                }
                stage = "Loading episodes"
                // Exact whole-number episode only: a
                // fractional special (5.5) or the list
                // position must never stand in for the
                // asked episode — plain failure instead.
                val ep = match.episodes.getOrNull(
                    com.xanyme.app.data.TitleMatcher
                        .exactEpisodePick(
                            match.episodes.map {
                                it.episode_number
                            },
                            match.episodes.map { it.name },
                            episode
                        )
                ) ?: throw StageException(stage, "Episode $episode is not in this source's list")
                stage = "Loading videos"
                val altProbeMs = if (manual) {
                    policy.FAILOVER_ALT_PROBE_MS
                } else {
                    policy.FAILOVER_ALT_PROBE_BACKGROUND_MS
                }
                val attemptTimeout = com.xanyme.app.data
                    .StreamWalkPolicy.nestedLegMs(
                        if (alternative) {
                            altProbeMs + 3_000L
                        } else if (manual) {
                            com.xanyme.app.data
                                .StreamWalkPolicy
                                .PLAYER_VIDEO_ATTEMPT_MS
                        } else {
                            com.xanyme.app.data
                                .StreamWalkPolicy
                                .PLAYER_VIDEO_ATTEMPT_BACKGROUND_MS
                        },
                        resolveTotalMs,
                        System.currentTimeMillis() -
                            resolveStartedAt
                    ).coerceAtMost(attemptRemainingMs())
                if (attemptTimeout < 1_000L) {
                    throw java.util.concurrent
                        .TimeoutException(
                            "resolve deadline reached"
                        )
                }
                val videos = withTimeoutOrNull(attemptTimeout) {
                    ExtensionBridge.videos(
                        source, ep, manual,
                        preferredType = preferredSubType,
                        preferredLanguage =
                            preferredLanguage.ifBlank { null },
                        // Manual intent server leads on its
                        // source; with no intent server, the
                        // last-played server leads on ITS
                        // source (Patch A, separate records).
                        preferredServer = preferredServer
                            .takeIf {
                                it.isNotBlank() &&
                                    ((preferredServerSourceName
                                        .isBlank() &&
                                        !exclusive) ||
                                        preferredServerSourceName
                                            .equals(
                                                source.name,
                                                ignoreCase = true
                                            ))
                            } ?: lastPlayed?.takeIf {
                                it.sourceId == source.id &&
                                    it.serverName.isNotBlank()
                            }?.serverName,
                        recordDoor = recordDoor,
                        doorMediaId = mediaId,
                        origin = origin,
                        // Pre-extraction type gate on
                        // the auto-failover road (hoster
                        // names); manual exclusive pick
                        // bypasses (1.22.46).
                        autoTypeGate = !exclusive &&
                            (sourceIndex > 0 ||
                                exclude.isNotEmpty()),
                        // Alternative probe road: short
                        // walk, background lane/strikes.
                        probeBudgetMs = if (alternative) {
                            altProbeMs
                        } else {
                            null
                        }
                    )
                } ?: throw java.util.concurrent.TimeoutException()
                if (videos.isEmpty()) throw StageException(stage, "No playable videos came back")
                val agreedVideos = videos.filter {
                    com.xanyme.app.data.TitleMatcher
                        .videoEpisodeAgrees(
                            it.videoTitle, it.videoUrl,
                            episode
                        )
                }
                if (agreedVideos.isEmpty()) {
                    throw StageException(
                        stage,
                        "Servers answered with a " +
                            "different episode — not played"
                    )
                }
                // Type-constrained auto failover
                // (1.22.45): after a first source failed
                // (or on the next-source road), a source
                // offering ONLY the other Sub/Dub side is
                // skipped, never played silently. A
                // manual exclusive pick bypasses this —
                // the viewer's hand pick always works.
                if (!exclusive &&
                    (sourceIndex > 0 || exclude.isNotEmpty()) &&
                    !com.xanyme.app.data.StreamWalkPolicy
                        .failoverTypeAllowed(
                            preferredSubType,
                            videos.map {
                                com.xanyme.app.data
                                    .StreamWalkPolicy
                                    .statedType(it.videoTitle)
                            }
                        )
                ) {
                    LocalProxyServers.releaseForVideos(videos)
                    val side = if (
                        com.xanyme.app.data.StreamWalkPolicy
                            .sideOf(preferredSubType) == "dub"
                    ) "Sub" else "Dub"
                    throw StageException(
                        stage,
                        "${source.name} only has the $side " +
                            "side for this episode — not " +
                            "auto-played; pick that source " +
                            "yourself to watch it"
                    )
                }
                // Dropped hosters (1.22.9, row 84): a hoster
                // that failed while others answered is named
                // in Diagnostics here and rides the Success so
                // the Quality panel can name it too — the silent
                // drop is how TV ended up on hard-sub with no
                // explanation.
                val dropped = ExtensionBridge.takeDropped(source, ep)
                if (dropped.isNotEmpty() && db != null) {
                    com.xanyme.app.data.Diagnostics.record(
                        db, source.name, source.id.toString(),
                        "Loading videos",
                        "Server didn't answer: " + dropped.joinToString {
                            it.hosterName.ifBlank { "(unnamed server)" }
                        },
                        dropped.joinToString("\n\n") {
                            "${it.hosterName}\n${it.detail}"
                        }
                    )
                }
                // Malformed individual links are skipped, not
                // fatal; the list is ranked by the viewer's
                // preferred sub-type (hard first by default).
                val links = agreedVideos.toLinks(
                    (source as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl,
                    preferredSubType
                ).links
                if (links.isEmpty()) {
                    // These links never reach a session, so a
                    // local-proxy lease started for them ends
                    // here rather than leaking per failed source.
                    LocalProxyServers.releaseForVideos(videos)
                    throw StageException(stage, "No usable video links came back")
                }
                attemptTimings += policy.attemptTimingLine(
                    source.name, stage,
                    System.currentTimeMillis() -
                        attemptStartedAt,
                    "ok ${links.size} links"
                )
                if (db != null) {
                    com.xanyme.app.data.Diagnostics.record(
                        db, source.name,
                        source.id.toString(),
                        "Resolve timing",
                        "Played from ${source.name}",
                        (attemptTimings +
                            com.xanyme.app.data
                                .ExtensionBridge
                                .drainAttemptTimingNotesFor(
                                    source.name
                                ))
                            .joinToString("\n")
                    )
                }
                return@withContext ResolveOutcome.Success(
                    links, source.name, source.id, dropped,
                    episodeUrl = ep.url,
                    // Patch B: carry the match's anime +
                    // episodes; no second fetch after.
                    anime = match.anime,
                    episodes = match.episodes
                )
            } catch (e: StageException) {
                // No generation guard here: VideoResolver is
                // a plain resolver with no screen state — the
                // generation token lives in PlayerCore, and
                // its Stage 2 catch is where a superseded
                // load is dropped.
                if ((stageRank[e.stage] ?: 0) > (stageRank[furthestStage] ?: 0)) furthestStage = e.stage
                failures += "${source.name} — ${e.stage}: ${e.reason}"
                failureDetails += "${source.name} — ${e.stage}: ${e.detail}"
                attemptTimings += policy.attemptTimingLine(
                    source.name, e.stage,
                    System.currentTimeMillis() -
                        attemptStartedAt, e.reason
                )
                if (db != null) {
                    com.xanyme.app.data.Diagnostics.record(
                        db, source.name, source.id.toString(), e.stage, e.reason, e.detail
                    )
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if ((stageRank[stage] ?: 0) > (stageRank[furthestStage] ?: 0)) furthestStage = stage
                failures += "${source.name} — $stage: ${t.plainUserReason()}"
                failureDetails += "${source.name} — $stage: ${t.fullReason()}"
                attemptTimings += policy.attemptTimingLine(
                    source.name, stage,
                    System.currentTimeMillis() -
                        attemptStartedAt,
                    t.plainUserReason()
                )
                if (db != null) {
                    com.xanyme.app.data.Diagnostics.record(
                        db, source.name, source.id.toString(), stage, t
                    )
                }
            }
        }
        ExtensionBridge.clearResolveStage(manual)
        if (db != null && attemptTimings.isNotEmpty()) {
            com.xanyme.app.data.Diagnostics.record(
                db, "Resolver", "",
                "Resolve timing",
                "No source played",
                (attemptTimings +
                    com.xanyme.app.data.ExtensionBridge
                        .drainAttemptTimingNotes())
                    .joinToString("\n")
            )
        }
        ResolveOutcome.Failure(
            stage = furthestStage,
            reason = failures.joinToString("  •  ").take(300),
            detail = failureDetails.joinToString("\n")
        )
        } finally {
            if (manual) {
                com.xanyme.app.data.ExtensionBridge
                    .endManualResolve()
            }
        }
    }
}

/**
 * Subtitle format from the URL's own extension (path or
 * query), as a whole token — ".srt" inside a host name or a
 * longer word is not an extension. No extension stated:
 * WebVTT is the starting guess only; the content sniff
 * ([sniffSubtitleMime]) corrects it from the file itself,
 * because extension-less subtitle URLs are commonly SRT/ASS
 * and a wrong parser gives a selected track with no cues.
 */
internal fun subtitleMime(url: String): String {
    // Path/query only: ".srt" inside the host name
    // (subs.srt.example.com/en) is not an extension.
    val pathAndQuery = if (url.contains("://")) {
        url.substringAfter("://").substringAfter('/', "")
    } else {
        url
    }
    val ext = Regex(
        """\.(vtt|srt|ass|ssa|ttml|dfxp|xml)(?=$|[^a-z0-9])""",
        RegexOption.IGNORE_CASE
    ).find(pathAndQuery)?.groupValues?.get(1)?.lowercase()
    return when (ext) {
        "srt" -> MimeTypes.APPLICATION_SUBRIP
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        "ttml", "dfxp", "xml" -> MimeTypes.APPLICATION_TTML
        else -> MimeTypes.TEXT_VTT
    }
}

/**
 * Subtitle format from the file's own first bytes (and, as a
 * backstop, its Content-Type) — content wins over both the
 * URL extension and a lying header. Null = nothing
 * recognisable in the head that was read; the caller must
 * not invent a format from that.
 */
/** Head of one subtitle file (first 8 KB), with the
 *  link's headers carried exactly as playback carries
 *  them. Local files read from disk. Null on any fetch
 *  failure — that proves nothing about the file. */
internal fun fetchSubtitleHead(
    subUrl: String,
    headers: Map<String, String>,
    onCleanHeadersUsed: () -> Unit = {}
): Triple<String, Int, String?>? {
    if (subUrl.startsWith("file:", ignoreCase = true)) {
        val path = Uri.parse(subUrl).path ?: return null
        val file = java.io.File(path)
        if (!file.isFile) return Triple("", 404, null)
        val bytes = file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var read = 0
            while (read < buffer.size) {
                val n = input.read(
                    buffer, read, buffer.size - read
                )
                if (n <= 0) break
                read += n
            }
            buffer.copyOf(read)
        }
        return Triple(
            String(bytes, Charsets.UTF_8), 200, null
        )
    }
    if (!subUrl.startsWith("http://", ignoreCase = true) &&
        !subUrl.startsWith("https://", ignoreCase = true)
    ) {
        return null
    }
    val client = eu.kanade.tachiyomi.network.NetworkHelper
        .get().client.newBuilder()
        .connectTimeout(
            8, java.util.concurrent.TimeUnit.SECONDS
        )
        .readTimeout(
            8, java.util.concurrent.TimeUnit.SECONDS
        )
        .build()
    fun request(withRange: Boolean): Triple<String, Int, String?> {
        val builder = okhttp3.Request.Builder().url(subUrl)
        headers.forEach { (name, value) ->
            if (!name.equals("Host", ignoreCase = true) &&
                !name.equals(
                    "Content-Length", ignoreCase = true
                ) &&
                !name.equals("Connection", ignoreCase = true)
            ) {
                runCatching { builder.header(name, value) }
            }
        }
        builder.header(
            "Accept",
            "text/vtt, application/x-subrip, text/plain, */*"
        )
        if (withRange) {
            builder.header("Range", "bytes=0-8191")
        }
        return client.newCall(builder.build()).execute()
            .use { response ->
                val body = response.body
                val head = if (body == null) {
                    ""
                } else {
                    body.byteStream().use { input ->
                        val buffer = ByteArray(8192)
                        var read = 0
                        while (read < buffer.size) {
                            val n = input.read(
                                buffer, read,
                                buffer.size - read
                            )
                            if (n <= 0) break
                            read += n
                        }
                        String(
                            buffer.copyOf(read),
                            Charsets.UTF_8
                        )
                    }
                }
                Triple(
                    head, response.code,
                    response.header("Content-Type")
                )
            }
    }
    val first = request(withRange = true)
    // A server that refuses ranges still gets one plain
    // chance before any verdict is read from it.
    val afterRange = if (first.second == 416) {
        request(withRange = false)
    } else {
        first
    }
    // Cross-host subtitle CDNs often return HTTP 401/403 when sent the
    // video hoster's Referer/Origin/Cookie. Retry once with clean headers
    // (User-Agent + Accept only) before calling the subtitle dead.
    if (afterRange.second == 429) return afterRange
    if (afterRange.second == 401 || afterRange.second == 403) {
        val cleaned = cleanSubtitleHeadersFor(headers)
        if (cleaned.size != headers.size) {
            val cleanBuilder = okhttp3.Request.Builder().url(subUrl)
            cleaned.forEach { (name, value) ->
                runCatching { cleanBuilder.header(name, value) }
            }
            cleanBuilder.header(
                "Accept",
                "text/vtt, application/x-subrip, text/plain, */*"
            )
            val cleanAttempt = runCatching {
                client.newCall(cleanBuilder.build()).execute().use { response ->
                    val body = response.body
                    val head = if (body == null) {
                        ""
                    } else {
                        body.byteStream().use { input ->
                            val buffer = ByteArray(8192)
                            var read = 0
                            while (read < buffer.size) {
                                val n = input.read(buffer, read, buffer.size - read)
                                if (n <= 0) break
                                read += n
                            }
                            String(buffer.copyOf(read), Charsets.UTF_8)
                        }
                    }
                    Triple(head, response.code, response.header("Content-Type"))
                }
            }.getOrNull()
            if (cleanAttempt != null && cleanAttempt.second in 200..299) {
                onCleanHeadersUsed()
                return cleanAttempt
            }
        }
    }
    return afterRange
}

/** Keep only safe non-identifying headers when retrying cross-host subtitles. */
internal fun cleanSubtitleHeadersFor(headers: Map<String, String>): Map<String, String> =
    headers.filterKeys { name ->
        !name.equals("Referer", ignoreCase = true) &&
            !name.equals("Origin", ignoreCase = true) &&
            !name.equals("Cookie", ignoreCase = true) &&
            !name.equals("Authorization", ignoreCase = true) &&
            !name.equals("Host", ignoreCase = true) &&
            !name.equals("Content-Length", ignoreCase = true) &&
            !name.equals("Connection", ignoreCase = true)
    }

/**
 * Fallback headers for HTTP 403 stream recovery: strips a conflicting
 * foreign Referer/Origin/Cookie while keeping User-Agent and the rest,
 * so CDNs that reject the embed's hoster referer get one clean try.
 */
internal fun fallbackStreamHeadersFor(headers: Map<String, String>): Map<String, String> =
    headers.filterKeys { name ->
        !name.equals("Referer", ignoreCase = true) &&
            !name.equals("Origin", ignoreCase = true) &&
            !name.equals("Cookie", ignoreCase = true) &&
            !name.equals("Authorization", ignoreCase = true) &&
            !name.equals("Host", ignoreCase = true) &&
            !name.equals("Content-Length", ignoreCase = true) &&
            !name.equals("Connection", ignoreCase = true)
    }.ifEmpty { mapOf("User-Agent" to DEFAULT_UA) }

/** Header ladder for a refused stream, in order:
 *  stream-host Referer synthesis, then clean (no
 *  Referer/Origin/Cookie/Auth). Original headers
 *  always tried first by the caller. */
internal fun headerLadderFor(
    streamUrl: String,
    headers: Map<String, String>
): List<Map<String, String>> {
    val host = runCatching {
        java.net.URI(streamUrl).let {
            if (it.scheme != null && it.host != null) {
                it.scheme + "://" + it.host + "/"
            } else null
        }
    }.getOrNull()
    val out = mutableListOf<Map<String, String>>()
    if (host != null) {
        // Synthesized host Referer never carries
        // source/embed Cookie/Auth (1.23.35).
        val withHost = headers.filterKeys {
            !it.equals("Referer", true) &&
                !it.equals("Origin", true) &&
                !it.equals("Cookie", true) &&
                !it.equals("Authorization", true)
        } + ("Referer" to host)
        if (withHost != headers) out += withHost
    }
    val clean = fallbackStreamHeadersFor(headers)
    if (clean != headers && clean !in out) out += clean
    return out
}

/**
 * Bounded 4 KB sniff of a stream URL's leading bytes and Content-Type
 * so universal container/manifest recovery picks HLS, DASH, or
 * SmoothStreaming from real bytes instead of guessing from extensions.
 */
internal data class StreamHeadResult(
    val bytes: ByteArray,
    val contentType: String?,
    val httpCode: Int,
    val usedFallbackHeaders: Boolean = false,
    // Winning probe headers ride to prepare,
    // never discarded for a boolean.
    val winningHeaders: Map<String, String>? = null,
    val finalUrl: String? = null
)

internal fun fetchStreamHeadDetailed(
    streamUrl: String,
    headers: Map<String, String>
): StreamHeadResult? {
    if (com.xanyme.app.data.StreamWalkPolicy
            .looksSignedUrl(streamUrl)
    ) return null
    if (!streamUrl.startsWith("http://", ignoreCase = true) &&
        !streamUrl.startsWith("https://", ignoreCase = true)
    ) {
        return null
    }
    val client = eu.kanade.tachiyomi.network.NetworkHelper
        .get().client.newBuilder()
        .connectTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    fun probeOnce(
        hdrs: Map<String, String>,
        withRange: Boolean,
        fallbackFlag: Boolean
    ): Pair<StreamHeadResult?, Int> {
        val builder = okhttp3.Request.Builder().url(streamUrl)
        hdrs.forEach { (name, value) ->
            if (!name.equals("Host", ignoreCase = true) &&
                !name.equals("Content-Length", ignoreCase = true) &&
                !name.equals("Connection", ignoreCase = true) &&
                !name.equals("Accept-Encoding", ignoreCase = true)
            ) {
                runCatching { builder.header(name, value) }
            }
        }
        builder.header("X-Xanyme-App-Road", "1")
        if (withRange) builder.header("Range", "bytes=0-4095")
        return runCatching {
            client.newCall(builder.build()).execute().use { response ->
                val code = response.code
                if (code !in 200..299 && code != 206) return@use (null to code)
                val body = response.body ?: return@use (null to code)
                val bytes = body.byteStream().use { input ->
                    val buffer = ByteArray(4096)
                    var read = 0
                    while (read < buffer.size) {
                        val n = input.read(buffer, read, buffer.size - read)
                        if (n <= 0) break
                        read += n
                    }
                    buffer.copyOf(read)
                }
                StreamHeadResult(
                    bytes = bytes,
                    contentType = response.header("Content-Type"),
                    httpCode = code,
                    usedFallbackHeaders = fallbackFlag,
                    winningHeaders = if (fallbackFlag) hdrs else null,
                    finalUrl = response.request.url.toString()
                ) to code
            }
        }.getOrDefault(null to 0)
    }

    val (first, firstCode) = probeOnce(headers, withRange = true, fallbackFlag = false)
    if (first != null) return first
    if (firstCode == 429) {
        // 1.23.33: carry 429 to caller hard-stop;
        // null was ambiguous and fell through.
        return StreamHeadResult(ByteArray(0), null, 429, false)
    }
    if (firstCode == 400 || firstCode == 405 || firstCode == 416) {
        val (noRange, noRangeCode) = probeOnce(headers, withRange = false, fallbackFlag = false)
        if (noRangeCode == 429) {
            return StreamHeadResult(ByteArray(0), null, 429, false)
        }
        if (noRange != null) return noRange
    }
    if (firstCode == 401 || firstCode == 403) {
        for (variant in headerLadderFor(streamUrl, headers)) {
            val (fb, fbCode) = probeOnce(variant, withRange = true, fallbackFlag = true)
            if (fbCode == 429) {
                return StreamHeadResult(ByteArray(0), null, 429, true)
            }
            if (fb != null) return fb
        }
    }
    return null
}

internal fun fetchStreamHead(
    streamUrl: String,
    headers: Map<String, String>
): Pair<ByteArray, String?>? =
    fetchStreamHeadDetailed(streamUrl, headers)?.let { it.bytes to it.contentType }

internal fun sniffSubtitleMime(
    contentHead: String,
    contentType: String? = null
): String? {
    val head = contentHead.trimStart(
        '\uFEFF', ' ', '\t', '\r', '\n'
    )
    val lower = head.lowercase()
    when {
        lower.startsWith("webvtt") -> return MimeTypes.TEXT_VTT
        lower.contains("[script info]") ||
            lower.contains("[v4+ styles]") ||
            lower.contains("[v4 styles]") ||
            (lower.contains("[events]") &&
                lower.contains("dialogue:")) ->
            return MimeTypes.TEXT_SSA
        lower.startsWith("<?xml") || lower.startsWith("<tt") ||
            lower.contains("<tt ") ||
            lower.contains("ttml") && lower.contains("<") ->
            return MimeTypes.APPLICATION_TTML
        // SRT timing uses a comma before the milliseconds.
        Regex("""\d{1,2}:\d{2}:\d{2},\d{3}\s*-->""")
            .containsMatchIn(head) ->
            return MimeTypes.APPLICATION_SUBRIP
        // Header-less WebVTT timing (dot milliseconds).
        Regex("""(\d{1,2}:)?\d{2}:\d{2}\.\d{3}\s*-->""")
            .containsMatchIn(head) ->
            return MimeTypes.TEXT_VTT
    }
    val type = contentType?.lowercase().orEmpty()
    return when {
        "text/vtt" in type -> MimeTypes.TEXT_VTT
        "subrip" in type || "x-srt" in type ->
            MimeTypes.APPLICATION_SUBRIP
        "x-ssa" in type || "x-ass" in type -> MimeTypes.TEXT_SSA
        "ttml" in type -> MimeTypes.APPLICATION_TTML
        else -> null
    }
}

/**
 * True when a stated subtitle file's answer is plainly not
 * subtitles: an HTTP error, an HTML/JSON error page, or an
 * empty body. Unknown binary/obfuscated content is NOT
 * called dead here — the cue heal still gets its say.
 */
internal fun subtitleContentLooksDead(
    contentHead: String,
    httpCode: Int
): Boolean {
    if (httpCode >= 400) return true
    val head = contentHead.trimStart(
        '\uFEFF', ' ', '\t', '\r', '\n'
    ).lowercase()
    if (head.isEmpty()) return true
    return head.startsWith("<!doctype html") ||
        head.startsWith("<html") ||
        head.startsWith("{\"") ||
        head.startsWith("[{\"")
}

/** Alternate parsers to try, in order, when the current one
 *  produced no cues and the content could not be sniffed. */
internal fun subtitleParserFallbacks(currentMime: String): List<String> =
    listOf(
        MimeTypes.TEXT_VTT,
        MimeTypes.APPLICATION_SUBRIP,
        MimeTypes.TEXT_SSA,
        MimeTypes.APPLICATION_TTML
    ).filter { it != currentMime }

/** Plain format name for notes/diagnostics. */
internal fun subtitleFormatName(mime: String): String = when (mime) {
    MimeTypes.APPLICATION_SUBRIP -> "SRT"
    MimeTypes.TEXT_SSA -> "ASS"
    MimeTypes.APPLICATION_TTML -> "TTML"
    else -> "WebVTT"
}

/**
 * The MediaItem for one video link (1.1.9) — the convicted fix.
 * The item carries an explicit MIME type whenever the URL declares
 * the format (path or query: the real 123Anime master playlist
 * lives at an extension-less path with `?t.m3u8` in the query and
 * a lying image/jpeg content type, which is exactly what routed
 * 1.1.8's playback to the progressive extractors and killed it
 * with UnrecognizedInputFormatException). Subtitle configurations
 * ride along exactly as before.
 *
 * Internal (not private) so the contract test can build items
 * through the very code prepare() runs and assert the typing +
 * the media-source routing it produces.
 */
/**
 * Which external subtitle file starts DEFAULT.
 * Blank / "source-default" preference = the source's
 * own first file in source order — blank is not
 * English, and a blank-language first track stays
 * the source default without being relabelled.
 * A stated preference flags its first match only;
 * no match flags none (never a forced English or
 * first-file substitute for a stated choice).
 * "off" flags none. Pure.
 */
internal fun defaultSubtitleIndex(
    langs: List<String>,
    preferredSubLang: String
): Int = when {
    langs.isEmpty() -> -1
    preferredSubLang.equals("off", true) -> -1
    preferredSubLang.isBlank() ||
        preferredSubLang.equals("source-default", true) -> 0
    else -> langs.indexOfFirst {
        languageMatches(preferredSubLang, it)
    }
}

internal fun buildVideoMediaItem(
    link: VideoLink,
    override: com.xanyme.app.data.StreamTyping.MimeOverride =
        com.xanyme.app.data.StreamTyping.MimeOverride.AUTO,
    // Sniffed/corrected subtitle formats by subtitle index:
    // the file's own content outranks its URL extension.
    subtitleMimeOverrides: Map<Int, String> = emptyMap(),
    // The viewer's subtitle language ("" or
    // "source-default" = the source's own first file,
    // in source order — blank is NEVER English;
    // "off" = none): exactly that one file is
    // flagged DEFAULT so the selector itself starts
    // on it (1.22.42 soft-sub auto-select — the
    // override in applySubtitlePref then confirms
    // the same track; flagging every file, or none,
    // left the pick to tie-breaking/manual).
    preferredSubLang: String = ""
): MediaItem {
    val defaultSubIdx = defaultSubtitleIndex(
        link.subtitleUrls.map { it.first },
        preferredSubLang
    )
    // One external file per language (1.22.7): same-language
    // twins were half the duplicate-English rows; the embedded
    // twin is dropped in dedupeSubtitleOptions.
    // Keep same-language alternates (1.22.14): UI/Auto
    // dedupe to one row, but a dead first file must not
    // delete the working twin before playback.
    val externalSubs = link.subtitleUrls
    val subtitles = externalSubs.mapIndexed { idx, (lang, url) ->
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
            .setId("external:$idx")
            .setMimeType(subtitleMimeOverrides[idx] ?: subtitleMime(url))
            .setLanguage(subtitleLanguageCode(lang) ?: lang)
            // The language in WORDS rides as the track's label
            // (1.3.0, C5): the source's own key ("hi", "Hindi")
            // is what it named — the player's track list shows
            // the name, never a bare code. Nothing is invented:
            // an unrecognised key displays as itself.
            .setLabel(cleanSubtitleLabel(lang))
            .setSelectionFlags(
                if (idx == defaultSubIdx) {
                    C.SELECTION_FLAG_DEFAULT
                } else {
                    0
                }
            )
            .build()
    }
    val builder = MediaItem.Builder()
        .setUri(link.url)
        .setSubtitleConfigurations(subtitles)
    // Universal typing: a MIME/container kind the
    // source itself stated (newer ABI) first under
    // AUTO, then declared format, then disguised-
    // playlist shapes (.txt playlist, extension-less
    // master/variant) type as HLS/DASH up front;
    // truly unknown links keep the sniff + same-
    // server typed retry, never a format dead end.
    // A stated progressive file is never retyped,
    // and an explicit override still wins over the
    // stated value (sniff/viewer correction road).
    val statedMime = if (
        override ==
            com.xanyme.app.data.StreamTyping.MimeOverride.AUTO
    ) {
        link.statedMimeType
            ?.substringBefore(';')?.trim()
            ?.takeIf { '/' in it }
            ?: when (link.statedVideoType.uppercase()) {
                "HLS" -> MimeTypes.APPLICATION_M3U8
                "DASH" -> MimeTypes.APPLICATION_MPD
                else -> null
            }
    } else {
        null
    }
    (statedMime
        ?: com.xanyme.app.data.StreamTyping.mimeFor(link.url, override)
        ?: if (
            override ==
                com.xanyme.app.data.StreamTyping
                    .MimeOverride.FORCE_UNTYPED
        ) {
            null
        } else when (
            com.xanyme.app.data.StreamWalkPolicy
                .linkKind(link.url)
        ) {
            com.xanyme.app.data.StreamWalkPolicy
                .LinkKind.HLS ->
                MimeTypes.APPLICATION_M3U8
            com.xanyme.app.data.StreamWalkPolicy
                .LinkKind.DASH ->
                MimeTypes.APPLICATION_MPD
            com.xanyme.app.data.StreamWalkPolicy
                .LinkKind.SS ->
                MimeTypes.APPLICATION_SS
            else -> null
        })?.let { builder.setMimeType(it) }
    return builder.build()
}

/** The MediaItem for a separate audio file, typed the same way. */
internal fun buildAudioMediaItem(
    url: String,
    override: com.xanyme.app.data.StreamTyping.MimeOverride =
        com.xanyme.app.data.StreamTyping.MimeOverride.AUTO,
    languageLabel: String = "",
    externalIndex: Int = -1
): MediaItem {
    val effectiveOverride = if (
        override == com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_HLS &&
        com.xanyme.app.data.StreamTyping.hasProgressiveExtension(url)
    ) {
        com.xanyme.app.data.StreamTyping.MimeOverride.AUTO
    } else {
        override
    }
    val builder = MediaItem.Builder().setUri(url)
        // Merged-audio identity (1.23.25): the separate
        // dub file keeps its language/index as a tag so
        // selection + Diagnostics can name it instead
        // of guessing from a bare URI.
        .setTag(
            "xanyme:ext-audio:$externalIndex:" +
                languageLabel.trim().lowercase()
        )
        .setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder()
                .setTitle(
                    languageLabel.ifBlank {
                        "Separate audio"
                    }
                )
                .build()
        )
    (com.xanyme.app.data.StreamTyping.mimeFor(url, effectiveOverride)
        ?: if (
            effectiveOverride ==
                com.xanyme.app.data.StreamTyping
                    .MimeOverride.FORCE_UNTYPED
        ) {
            null
        } else when (
            com.xanyme.app.data.StreamWalkPolicy
                .linkKind(url)
        ) {
            com.xanyme.app.data.StreamWalkPolicy
                .LinkKind.HLS ->
                MimeTypes.APPLICATION_M3U8
            com.xanyme.app.data.StreamWalkPolicy
                .LinkKind.DASH ->
                MimeTypes.APPLICATION_MPD
            com.xanyme.app.data.StreamWalkPolicy
                .LinkKind.SS ->
                MimeTypes.APPLICATION_SS
            else -> null
        })?.let { builder.setMimeType(it) }
    return builder.build()
}

/**
 * Player preferences (1.1.6): subtitle appearance, resize mode,
 * speed and the subtitle choice persist in the default
 * SharedPreferences — the same store the DNS mode lives in — so the
 * viewer's choices survive across episodes and app restarts. The
 * size/position mappings are the contract the render harness checks.
 * Patch D re-based the distance ladder low, like hard subs
 * (Normal 5.5% phone / 7% TV — the TV value still clears a
 * cheap panel's overscan crop).
 */
internal object PlayerPrefs {
    const val KEY_SUB_SIZE = "player_sub_size" // 0 Small, 1 Medium, 2 Large
    const val KEY_SUB_POSITION = "player_sub_position" // 0 Low, 1 Normal, 2 Raised
    const val KEY_RESIZE = "player_resize" // 0 Fit, 1 Zoom, 2 Stretch
    const val KEY_SPEED = "player_speed" // float
    // Auto-skip openings/endings (Round 1, Settings switch):
    // default FALSE — the manual Skip pill is the shipped
    // behaviour; on, a matched OP/ED segment is skipped the
    // moment playback enters it.
    const val KEY_AUTO_SKIP = "auto_skip_enabled" // legacy combined; seeds OP/ED defaults
    const val KEY_AUTO_SKIP_OP = "auto_skip_op_enabled"
    const val KEY_AUTO_SKIP_ED = "auto_skip_ed_enabled"
    // The viewer's volume level (1.17.11, audit D10): written
    // by every volume change, read at player build and at the
    // control's first composition - the level used to reset
    // to 100% on every episode change.
    const val KEY_VOLUME = "player_volume" // float
    const val KEY_AUTOPLAY_NEXT = "player_autoplay_next" // Boolean; absent = true (autoplay on)
    // Skip amount (1.17.1, Defect 5 corrected): how far the
    // player's seek controls jump, chosen by the viewer in
    // the video settings — 10 s is the default. This
    // REPLACES the 1.15.0 MegaSkip (a hard-coded "+85s" pill
    // the owner rejected: the amount was baked in, matched
    // nothing he chose, and the pill never left the screen).
    // The seek buttons read this value; no control anywhere
    // carries a baked-in seconds number of its own.
    const val KEY_SKIP_AMOUNT_SEC = "player_skip_amount_sec"
    const val SKIP_AMOUNT_DEFAULT_SEC = 10
    val SKIP_AMOUNT_CHOICES = (5..90 step 5).toList()
    fun skipAmountSec(prefs: android.content.SharedPreferences): Int {
        val stored = prefs.getInt(KEY_SKIP_AMOUNT_SEC, SKIP_AMOUNT_DEFAULT_SEC)
        return if (stored in SKIP_AMOUNT_CHOICES) stored else SKIP_AMOUNT_DEFAULT_SEC
    }
    const val KEY_SUB_PREF = "player_sub_pref" // "auto" | "off" | "track:<key>"
    // Preferred track languages (1.3.0, C5): the canonical
    // language NAME ("Hindi"), or "" for no preference. Applied
    // when an episode starts, under the per-show memory (the
    // show keys below) — a per-show track/off choice always
    // wins; under Auto the subtitle preference picks the
    // language (1.22.13, even when the show memory is "auto").
    const val KEY_SUB_LANG = "player_sub_lang"
    const val KEY_AUDIO_LANG = "player_audio_lang"
    // 1.22.6 player-settings rebuild (Option A): every new row
    // below has a real consumer in PlayerCore; audio delay has
    // no ExoPlayer consumer and is deferred named, no row.
    const val KEY_SUB_DELAY_MS = "player_sub_delay_ms" // legacy global delay; per-series key below
    // Subtitle timing remember (Patch F3): off (default)
    // the timing resets to on-time every episode; on, it
    // is remembered per series under
    // "player_sub_delay_ms_<mediaId>".
    const val KEY_SUB_DELAY_REMEMBER_SERIES =
        "player_sub_delay_remember_series"
    fun subDelaySeriesKey(mediaId: Int?): String? =
        mediaId?.takeIf { it > 0 }?.let { "player_sub_delay_ms_$it" }
    // Signed subtitle offset (1.23.27): borrowed cues
    // timed for another encode can be WAY off, not only
    // late. Positive = subtitles LATER, negative =
    // EARLIER, clamped to +-30 s everywhere it is read,
    // written or labelled. Persisted per series AND per
    // donor: the offset that fixes Yuki's files on a Dub
    // cut must not shift the same series' own subtitles
    // or another donor's. The series-only key above is
    // the legacy fallback for own (non-borrowed) files.
    const val SUB_OFFSET_MIN_MS = -30_000
    const val SUB_OFFSET_MAX_MS = 30_000
    fun clampSubtitleOffsetMs(offsetMs: Int): Int =
        offsetMs.coerceIn(SUB_OFFSET_MIN_MS, SUB_OFFSET_MAX_MS)
    fun subOffsetDonorKey(
        mediaId: Int?,
        donorLabel: String
    ): String? {
        val id = mediaId?.takeIf { it > 0 } ?: return null
        val slug = donorLabel.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return if (slug.isBlank()) {
            subDelaySeriesKey(id)
        } else {
            "player_sub_offset_ms_${id}_$slug"
        }
    }
    /**
     * The stored offset for this series+donor, clamped:
     * donor key first, then the legacy series key (an
     * offset remembered before donor keys existed still
     * applies), then on-time. [stored] returns null for
     * an absent key — pure, so the persistence contract
     * is testable without a device.
     */
    fun subtitleOffsetMs(
        stored: (String) -> Int?,
        mediaId: Int?,
        donorLabel: String = ""
    ): Int {
        val donorKey = subOffsetDonorKey(mediaId, donorLabel)
        val seriesKey = subDelaySeriesKey(mediaId)
        val value = donorKey?.let(stored)
            ?: seriesKey?.let(stored)
            ?: 0
        return clampSubtitleOffsetMs(value)
    }
    fun subtitleOffsetMs(
        prefs: android.content.SharedPreferences,
        mediaId: Int?,
        donorLabel: String = ""
    ): Int = subtitleOffsetMs(
        stored = { key ->
            if (prefs.contains(key)) prefs.getInt(key, 0)
            else null
        },
        mediaId = mediaId,
        donorLabel = donorLabel
    )
    // Skip Intro/Outro mode (Patch F3): "button" (manual
    // pill, shipped default) / "auto" (skip every entry)
    // / "auto_once" (skip the first entry per episode) /
    // "off" (no pill, no auto). The OP/ED switches still
    // choose WHICH segments auto applies to. Absent key
    // seeds from the old switches: shipped auto skipped
    // once per segment per episode open, so it seeds
    // Auto once — nobody's behaviour changes on update.
    const val KEY_SKIP_MODE = "player_skip_mode"
    const val SKIP_MODE_BUTTON = "button"
    const val SKIP_MODE_AUTO = "auto"
    const val SKIP_MODE_AUTO_ONCE = "auto_once"
    const val SKIP_MODE_OFF = "off"
    val SKIP_MODE_CHOICES = listOf(
        SKIP_MODE_BUTTON, SKIP_MODE_AUTO,
        SKIP_MODE_AUTO_ONCE, SKIP_MODE_OFF
    )
    val SKIP_MODE_LABELS = listOf(
        "Button", "Auto", "Auto once", "Off"
    )
    fun skipMode(prefs: android.content.SharedPreferences): String {
        val stored = prefs.getString(KEY_SKIP_MODE, null)
        if (stored in SKIP_MODE_CHOICES) return stored!!
        val legacyAuto = prefs.getBoolean(
            KEY_AUTO_SKIP_OP,
            prefs.getBoolean(KEY_AUTO_SKIP, false)
        ) || prefs.getBoolean(
            KEY_AUTO_SKIP_ED,
            prefs.getBoolean(KEY_AUTO_SKIP, false)
        )
        return if (legacyAuto) SKIP_MODE_AUTO_ONCE else SKIP_MODE_BUTTON
    }
    // Mark watched at (Patch F3): 70/80/90/100 percent.
    // 90 is the plan default (the old hard-coded bar was
    // 92, close enough that nobody's library flips).
    const val KEY_MARK_WATCHED_PERCENT = "player_mark_watched_percent"
    val MARK_WATCHED_CHOICES = listOf(70, 80, 90, 100)
    const val MARK_WATCHED_DEFAULT = 90
    fun markWatchedPercent(
        prefs: android.content.SharedPreferences
    ): Int {
        val stored = prefs.getInt(
            KEY_MARK_WATCHED_PERCENT, MARK_WATCHED_DEFAULT
        )
        return if (stored in MARK_WATCHED_CHOICES) stored
        else MARK_WATCHED_DEFAULT
    }
    fun markWatchedFraction(
        prefs: android.content.SharedPreferences
    ): Double = markWatchedPercent(prefs) / 100.0
    // Time display (Patch F3): elapsed+total (shipped) /
    // remaining.
    const val KEY_TIME_DISPLAY = "player_time_display"
    const val TIME_ELAPSED_TOTAL = "elapsed_total"
    const val TIME_REMAINING = "remaining"
    fun timeDisplay(prefs: android.content.SharedPreferences): String =
        if (prefs.getString(KEY_TIME_DISPLAY, null) == TIME_REMAINING) {
            TIME_REMAINING
        } else {
            TIME_ELAPSED_TOTAL
        }
    // Double-tap seek seconds (Patch F4, phone): 10
    // default / 15 / 30 / 0 = off (centre double-tap
    // play/pause always stays). Absent key seeds from
    // the viewer's skip-buttons amount when it is one of
    // the choices, so today's double-tap step survives.
    const val KEY_DOUBLE_TAP_SEC = "player_double_tap_sec"
    val DOUBLE_TAP_CHOICES = listOf(10, 15, 30, 0)
    fun doubleTapSec(prefs: android.content.SharedPreferences): Int {
        if (prefs.contains(KEY_DOUBLE_TAP_SEC)) {
            val stored = prefs.getInt(KEY_DOUBLE_TAP_SEC, 10)
            return if (stored in DOUBLE_TAP_CHOICES) stored else 10
        }
        val skip = skipAmountSec(prefs)
        return if (skip in listOf(10, 15, 30)) skip else 10
    }
    // TV Left/Right seek seconds (Patch F5): 10 default /
    // 15 / 30, seeded like double-tap above. Instant-seek
    // with controls hidden and Up/Down opening controls
    // are unchanged — only the step size is the viewer's.
    const val KEY_TV_SEEK_SEC = "player_tv_seek_sec"
    val TV_SEEK_CHOICES = listOf(10, 15, 30)
    fun tvSeekSec(prefs: android.content.SharedPreferences): Int {
        if (prefs.contains(KEY_TV_SEEK_SEC)) {
            val stored = prefs.getInt(KEY_TV_SEEK_SEC, 10)
            return if (stored in TV_SEEK_CHOICES) stored else 10
        }
        val skip = skipAmountSec(prefs)
        return if (skip in TV_SEEK_CHOICES) skip else 10
    }
    const val KEY_VOLUME_BOOST_MB = "player_volume_boost_mb" // LoudnessEnhancer gain
    const val KEY_STATS_HUD = "player_stats_hud" // Boolean, live Stats for Nerds overlay
    const val KEY_BRIGHTNESS = "player_brightness" // -1 system, else 25/50/75/100
    const val KEY_DECODER_SOFTWARE = "player_decoder_software" // Boolean
    const val KEY_BACKGROUND_PLAY = "player_background_play" // Boolean, absent = true (shipped behaviour)
    // Patch C touch gestures (phone only): swipe
    // brightness (left half) / volume (right half) are
    // ON by default (owner locked); horizontal
    // seek-swipe is OFF by default (it fights
    // double-tap seek). Toggles live in the player
    // settings panel, phone face only — TV never
    // reads these keys.
    const val KEY_SWIPE_BRIGHTNESS = "player_swipe_brightness"
    const val SWIPE_BRIGHTNESS_DEFAULT = true
    const val KEY_SWIPE_VOLUME = "player_swipe_volume"
    const val SWIPE_VOLUME_DEFAULT = true
    const val KEY_SEEK_SWIPE = "player_seek_swipe"
    const val SEEK_SWIPE_DEFAULT = false
    // Player choice (external player): "internal" (default) |
    // "external" | "ask" — Settings writes it, PlayerCore
    // reads it when an episode opens. The values and the
    // intent building live in ExternalPlayer (data package).
    const val KEY_PLAYER_CHOICE = ExternalPlayer.KEY_MODE
    // Signed timing choices (1.23.27): half-second
    // steps near on-time, wider steps out to the
    // +-30 s clamp — a borrowed encode can be a whole
    // opening apart. Negative = earlier, positive =
    // later; every row is labelled in plain words by
    // subtitleTimingLabel.
    val SUB_DELAY_CHOICES = listOf(
        -30_000, -20_000, -15_000, -10_000, -7_500,
        -5_000, -4_000, -3_000, -2_000, -1_500, -1_000,
        -500, 0, 500, 1_000, 1_500, 2_000, 3_000, 4_000,
        5_000, 7_500, 10_000, 15_000, 20_000, 30_000
    )
    val BOOST_CHOICES_MB = listOf(0, 200, 400, 600)

    /**
     * Caption text height as a fraction of the video view
     * height (Patch D ladder: Small 0.045 / Medium 0.0533
     * default — SubtitleView's own default — / Large
     * 0.065). The stored size INDEX is unchanged, so an
     * existing Small/Medium/Large pick migrates onto the
     * new ladder in place; there is no second size row.
     */
    fun subtitleTextSizeFraction(size: Int): Float = when (size) {
        0 -> 0.045f
        2 -> 0.065f
        else -> 0.0533f
    }

    /** Side inset each side (Patch D): cue lines wrap at
     *  ~80% of the view width, never edge to edge. */
    const val SUBTITLE_SIDE_INSET_FRACTION = 0.10f

    /** A cue never renders more than this many lines
     *  (Patch D); longer text wraps/ellipsizes into it
     *  (see subtitleCueLines). */
    const val SUBTITLE_MAX_LINES = 2

    /** Controls-up caps (Patch D, owner locked): the lift
     *  is small only — never the old 22-26% climb, and
     *  never Patch C's 112dp chrome-clearance floor,
     *  which put cues a quarter up a landscape phone.
     *  The cap wins over clearing the chrome bar; the
     *  cue stays low like hard subs while controls show. */
    const val SUBTITLE_CHROME_CAP_PHONE = 0.115f
    const val SUBTITLE_CHROME_CAP_TV = 0.10f

    /**
     * Subtitle distance from the bottom edge (Patch D):
     * Low 4% / Normal 5.5% phone and 7% TV (default;
     * the TV value clears overscan) / Raised 8%. The
     * stored position INDEX is unchanged — old Low /
     * Raised / High picks land on Low / Normal / Raised
     * at the new low heights, so a deliberate relative
     * pick (lower / normal / higher) is preserved.
     */
    fun subtitleBottomPaddingFraction(
        position: Int,
        isTv: Boolean
    ): Float = when (position) {
        0 -> 0.04f
        2 -> 0.08f
        else -> if (isTv) 0.07f else 0.055f
    }

    /**
     * Total bottom offset while the controls are up: the
     * base distance lifted a little, hard-capped at
     * ~11.5% phone / 10% TV on every position. The cap
     * is the whole rule — no dp floor is stacked under
     * it (Patch C's 112dp budget is retired here).
     */
    fun subtitleChromeBottomFraction(
        position: Int,
        isTv: Boolean
    ): Float {
        val base = subtitleBottomPaddingFraction(position, isTv)
        return if (isTv) {
            minOf(base + 0.03f, SUBTITLE_CHROME_CAP_TV)
        } else {
            minOf(base + 0.055f, SUBTITLE_CHROME_CAP_PHONE)
        }
    }

    /** The one budget the SubtitleView padding reads. */
    fun subtitleBottomBudgetFraction(
        position: Int,
        chromeUp: Boolean,
        isTv: Boolean
    ): Float = if (chromeUp) {
        maxOf(
            subtitleBottomPaddingFraction(position, isTv),
            subtitleChromeBottomFraction(position, isTv)
        )
    } else {
        subtitleBottomPaddingFraction(position, isTv)
    }

    fun resizeMode(mode: Int): Int = when (mode) {
        1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
}

/**
 * Patch D cue line cap, pure so the contract tests can
 * drive it with a fake measure: wrap [text] into at
 * most [PlayerPrefs.SUBTITLE_MAX_LINES] lines of
 * [maxWidth] (same unit [measure] returns), preserving
 * authored line breaks as segment boundaries. Text
 * that needs a third line is ellipsized into the
 * second — the max-lines behaviour every player with
 * a line cap shows — instead of climbing the picture.
 * A single word wider than the line is broken by
 * characters so it still fits the cap. Blank text
 * wraps to no lines. The caller only rebuilds a cue
 * when this returns fewer lines than the text would
 * render, so ordinary cues pass through untouched.
 */
internal fun subtitleCueLines(
    text: String,
    maxWidth: Float,
    measure: (String) -> Float,
    maxLines: Int = PlayerPrefs.SUBTITLE_MAX_LINES
): List<String> {
    if (text.isBlank() || maxWidth <= 0f) return emptyList()
    val lines = mutableListOf<String>()
    for (segment in text.split("\n")) {
        val words = segment.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        var current = ""
        fun flush() {
            if (current.isNotEmpty()) {
                lines += current
                current = ""
            }
        }
        for (word in words) {
            val candidate =
                if (current.isEmpty()) word else "$current $word"
            when {
                measure(candidate) <= maxWidth -> current = candidate
                measure(word) <= maxWidth -> {
                    flush()
                    current = word
                }
                else -> {
                    // One word wider than the whole line:
                    // break it by characters.
                    flush()
                    var rest = word
                    while (measure(rest) > maxWidth &&
                        rest.length > 1
                    ) {
                        var cut = rest.length - 1
                        while (cut > 1 &&
                            measure(rest.substring(0, cut)) > maxWidth
                        ) {
                            cut--
                        }
                        lines += rest.substring(0, cut)
                        rest = rest.substring(cut)
                    }
                    current = rest
                }
            }
        }
        flush()
    }
    if (lines.size <= maxLines) return lines
    val kept = lines.take(maxLines)
        .toMutableList()
    var last = kept.last()
    while (last.isNotEmpty() &&
        measure("$last\u2026") > maxWidth
    ) {
        last = last.dropLast(1).trimEnd()
    }
    kept[kept.lastIndex] = "$last\u2026"
    return kept
}

/**
 * Patch D cue presentation cap: the cues as the
 * SubtitleView should show them. A text cue that
 * would render past [PlayerPrefs.SUBTITLE_MAX_LINES]
 * lines at the viewer's size inside the 10% side
 * insets is rebuilt with its text wrapped/ellipsized
 * into the cap (positioning fields preserved);
 * every other cue — bitmap cues, ordinary one/two
 * line dialogue — passes through as the exact object
 * the player delivered, so the proven cue path is
 * untouched for normal subtitles. Measurement uses
 * the same bold typeface and fractional size the
 * real cue wears, against the padded view height.
 * Unknown view size (not laid out yet) returns the
 * cues unchanged rather than guessing.
 */
internal fun cappedSubtitleCues(
    cues: List<androidx.media3.common.text.Cue>,
    viewWidthPx: Int,
    viewHeightPx: Int,
    bottomPaddingPx: Int,
    sizeFraction: Float
): List<androidx.media3.common.text.Cue> {
    if (cues.isEmpty() || viewWidthPx <= 0 ||
        viewHeightPx <= 0
    ) {
        return cues
    }
    val paint = android.graphics.Paint().apply {
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textSize = sizeFraction *
            (viewHeightPx - bottomPaddingPx)
                .coerceAtLeast(1).toFloat()
    }
    val maxWidth = viewWidthPx *
        (1f - 2f * PlayerPrefs.SUBTITLE_SIDE_INSET_FRACTION) *
        0.98f
    return cues.map { cue ->
        val text = cue.text?.toString()
            ?: return@map cue
        val uncapped = subtitleCueLines(
            text, maxWidth,
            measure = { paint.measureText(it) },
            maxLines = Int.MAX_VALUE
        )
        if (uncapped.size <= PlayerPrefs.SUBTITLE_MAX_LINES) {
            cue
        } else {
            val capped = subtitleCueLines(
                text, maxWidth,
                measure = { paint.measureText(it) }
            )
            androidx.media3.common.text.Cue.Builder()
                .setText(capped.joinToString("\n"))
                .setTextAlignment(cue.textAlignment)
                .setLine(cue.line, cue.lineType)
                .setLineAnchor(cue.lineAnchor)
                .setPosition(cue.position)
                .setPositionAnchor(cue.positionAnchor)
                .setSize(cue.size)
                .setWindowColor(cue.windowColor)
                .build()
        }
    }
}

/**
 * Patch C touch-gesture policy (phone only, pure so the
 * contract tests can drive it off-device). Double-tap
 * thirds: left 35% seeks back, centre 30% play/pause
 * (owner locked), right 35% seeks forward. A swipe must
 * travel [PLAYER_SWIPE_THRESHOLD_DP] before it claims
 * the press, so a tap with a little finger drift stays
 * a tap. Vertical swipe maps 70% of the picture height
 * to the full brightness/volume range; horizontal
 * seek-swipe (off by default) maps a full-width swipe
 * to [PLAYER_SEEK_SWIPE_FULL_WIDTH_MS].
 */
internal enum class PlayerTapZone { LEFT, CENTRE, RIGHT }

internal const val PLAYER_DOUBLE_TAP_WINDOW_MS = 350L
internal const val PLAYER_SWIPE_THRESHOLD_DP = 24f
internal const val PLAYER_SEEK_SWIPE_FULL_WIDTH_MS = 120_000L

internal fun playerTapZone(xFraction: Float): PlayerTapZone = when {
    xFraction < 0.35f -> PlayerTapZone.LEFT
    xFraction > 0.65f -> PlayerTapZone.RIGHT
    else -> PlayerTapZone.CENTRE
}

/** Accumulated double-tap seek total shown in the ripple:
 *  repeated taps the same way add up (+10, +20, …); a
 *  direction change restarts from one skip amount. */
internal fun nextAccumulatedSeekSec(
    previousTotalSec: Int,
    previousForward: Boolean?,
    forward: Boolean,
    skipAmountSec: Int
): Int = if (previousTotalSec > 0 && previousForward == forward) {
    previousTotalSec + skipAmountSec
} else {
    skipAmountSec
}

/** Brightness/volume level after a vertical swipe:
 *  up (negative dy) raises, down lowers, clamped. */
internal fun swipeLevelFraction(
    startFraction: Float,
    dyPx: Float,
    heightPx: Float,
    // Volume swipes ride the one 0-200% volume, so
    // their ceiling is 2f; brightness keeps 1f.
    maxFraction: Float = 1f
): Float {
    val ceiling = maxFraction.coerceAtLeast(0f)
    if (heightPx <= 0f) {
        return startFraction.coerceIn(0f, ceiling)
    }
    return (startFraction - dyPx / (heightPx * 0.7f))
        .coerceIn(0f, ceiling)
}

/** Swipe brightness as a window percent, never 0 — a
 *  fully black picture would strand the viewer. */
internal fun swipeBrightnessPercent(
    startPercent: Int,
    dyPx: Float,
    heightPx: Float
): Int = (swipeLevelFraction(startPercent / 100f, dyPx, heightPx) * 100f)
    .toInt().coerceIn(1, 100)

/** Seek-swipe preview/commit target, clamped to the
 *  episode; unknown duration never seeks. */
internal fun seekSwipeTargetMs(
    startMs: Long,
    dxPx: Float,
    widthPx: Float,
    durationMs: Long
): Long {
    if (widthPx <= 0f || durationMs <= 0L) return startMs
    val delta = (dxPx / widthPx *
        PLAYER_SEEK_SWIPE_FULL_WIDTH_MS).toLong()
    return (startMs + delta).coerceIn(0L, durationMs)
}

/** Player clock label ("1:23"), the chrome fmt shape. */
internal fun playerTimeLabel(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = (ms / 1000).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/**
 * Chrome time text (Patch F3): elapsed + total as
 * shipped, or remaining with a leading minus. Unknown
 * duration falls back to elapsed alone in both modes —
 * an invented total would be a lie. Pure.
 */
internal fun playerTimeDisplayLabel(
    positionMs: Long,
    durationMs: Long,
    remaining: Boolean
): String = when {
    durationMs <= 0L -> playerTimeLabel(positionMs)
    remaining -> "-" + playerTimeLabel(
        (durationMs - positionMs).coerceAtLeast(0L)
    )
    else -> playerTimeLabel(positionMs) + " / " +
        playerTimeLabel(durationMs)
}

/**
 * Phone bottom chrome on a narrow portrait screen
 * (fresh-review P2-2): the one-row bar (full time +
 * Episodes/Audio/CC/Quality/External/Next at 48dp
 * doors) needs ~410dp and overflowed a 360dp portrait
 * phone, pushing essential doors off the edge.
 * Portrait narrower than 440dp is the narrow rule;
 * landscape is never narrow here, so the landscape
 * bar is byte-for-byte the old layout. Inside the
 * rule: the time reads compact (elapsed or remaining
 * only, and it ellipsizes before any door shrinks),
 * the optional Episodes door leaves the bottom row
 * under 400dp (it stays in the player Settings
 * panel), the External preparing words drop to the
 * spinner, and text doors tighten their padding.
 * Audio/CC/Quality/External/Next — the essentials —
 * stay visible at full 48dp hit areas at every
 * width.
 */
internal fun phoneChromeNarrowPortrait(
    widthDp: Int,
    heightDp: Int
): Boolean = heightDp > widthDp && widthDp < 440

internal fun phoneChromeShowEpisodesDoor(
    widthDp: Int,
    heightDp: Int
): Boolean =
    !phoneChromeNarrowPortrait(widthDp, heightDp) ||
        widthDp >= 400

/** 1.22.6: which panel sections compose. Null = the gear's full
 *  Option A list; a quick door shows ONLY its section — no two
 *  doors land on the same screen. Step 3 adds Speed + Server. */
internal fun playerPanelSections(quick: String?): List<String> = when (quick) {
    "audio" -> listOf("audio")
    "subs" -> listOf("subs", "sublook")
    "quality" -> listOf("quality")
    // Step 3 split sheets: Speed and Server are their own
    // doors, never the gear's full list in disguise.
    "speed" -> listOf("speed")
    "server" -> listOf("server")
    else -> listOf(
        "episode", "sublook", "audiolook", "playback", "skipnext", "more"
    )
}

/** Step 3 sheet doors, in switcher order. */
internal val PLAYER_SHEET_DOORS =
    listOf("audio", "subs", "quality", "speed", "server")

internal fun playerSheetTitle(door: String?): String = when (door) {
    "audio" -> "Audio"
    "subs" -> "Subtitles"
    "quality" -> "Quality"
    "speed" -> "Speed"
    "server" -> "Server"
    else -> "Player settings"
}

/** Phone sheet tab labels (1.23.18): five EQUAL tabs
 *  fit 360dp — Audio / Subs / Quality / Speed /
 *  Server, icon + label, nothing cut, no scrolling. */
internal val PLAYER_SHEET_PHONE_LABELS = listOf(
    "audio" to "Audio",
    "subs" to "Subs",
    "quality" to "Quality",
    "speed" to "Speed",
    "server" to "Server"
)

/** Phone audio row (1.23.4): language only. Codec,
 *  channel and mime words ("Stereo \u2022 MP4A-LATM",
 *  "mp4a.40.2") are diagnostics, not a choice the
 *  viewer makes; TV rows keep the full label. */
internal fun plainPhoneAudioLabel(label: String): String {
    val first = label.substringBefore("\u2022").trim()
    return first.ifBlank { label.trim() }
        .ifBlank { "Audio" }
}

/** Phone server name, once and clean (1.23.4): source
 *  titles like "CatStream \u2022 \u2022 audio \u2022 Subtitles
 *  English ..." or "VidStreaming \u2022 Espa\u00f1a \u2022 Espa\u00f1a
 *  audio" name the server first; everything after the
 *  first separator is language/type detail that the
 *  row's plain detail line already carries once. */
internal fun cleanPhoneServerName(raw: String): String {
    var name = raw.split("\u2022", "|").firstOrNull()
        ?.trim().orEmpty()
    name = name.replace(
        Regex(
            "\\s+(audio|subtitles?|subs?|dub(bed)?)\\s*$",
            RegexOption.IGNORE_CASE
        ), ""
    ).trim(' ', '-', '\u2022', '|')
    // A doubled trailing word ("Espana Espana") reads once.
    val words = name.split(Regex("\\s+"))
        .filter { it.isNotBlank() }
    if (words.size >= 2 &&
        words.last().equals(
            words[words.size - 2], ignoreCase = true
        )
    ) {
        name = words.dropLast(1).joinToString(" ")
    }
    return name.ifBlank { "Server" }
}

/** Phone Quality group (1.23.4): language + Sub/Dub in
 *  plain words ("Japanese \u2022 Sub", "English \u2022 Dub").
 *  Hard/soft stays a TV/Diagnostics distinction; on
 *  the phone it only crowded the header. */
internal fun plainPhoneQualityGroup(group: String): String =
    group
        .replace(
            Regex("\\b(hard|soft)\\s+sub\\b", RegexOption.IGNORE_CASE),
            "Sub"
        )
        .replace(
            Regex("\\btype not stated\\b", RegexOption.IGNORE_CASE),
            "Not stated"
        )
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { "Not stated" }

/** Phone Quality row detail: the languages are the
 *  choice, so they stay — subtitle languages always,
 *  audio languages when there is more than one to
 *  pick between (the row label already names the
 *  single audio language). Technical extension text
 *  and other diagnostics words drop. The row
 *  reserves two detail lines, so the list wraps
 *  instead of ellipsising away. */
internal fun plainPhoneQualityDetail(
    detail: String?
): String? {
    val d = detail?.trim().orEmpty()
    if (d.isBlank()) return null
    val kept = mutableListOf<String>()
    for (segment in d.split(" \u00b7 ").map { it.trim() }) {
        when {
            segment.contains("Mbps") -> kept += segment
            segment.startsWith("Subtitles:") ->
                kept += segment
            segment.startsWith("Audio:") &&
                segment.contains(",") -> kept += segment
            segment.contains(
                "no subtitles from source"
            ) -> kept += "Subtitles: none from source"
            segment.contains(
                "subtitles not stated by source"
            ) -> kept +=
                "Subtitles: not stated by source"
            segment.contains(
                "Your choice for this show"
            ) -> kept += "Your choice for this show"
        }
    }
    return kept.distinct().joinToString(" \u00b7 ")
        .ifBlank { null }
}

/** Phone resolution row (1.23.4): "1080p", never
 *  "1080p (1920\u00d71080)" plus a "Playing now" on every
 *  row. Bitrate rounds to a plain whole number. */
internal fun plainPhoneVariantLabel(label: String): String =
    label.substringBefore("(").trim().ifBlank { label.trim() }

internal fun plainPhoneVariantDetail(
    detail: String?
): String? {
    val d = detail?.trim().orEmpty()
    if (d.isBlank()) return null
    val mbps = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*Mbps")
        .find(d)?.groupValues?.get(1)?.toDoubleOrNull()
    return mbps?.let {
        "${kotlin.math.round(it).toInt()
            .coerceAtLeast(1)} Mbps"
    }
}

/** Step 3 layout: phone portrait = bottom sheet; phone
 *  landscape and TV = right drawer (D-pad walk unchanged). */
internal enum class PlayerSheetLayout { BOTTOM_SHEET, RIGHT_DRAWER }

internal fun playerSheetLayout(
    isTv: Boolean,
    widthDp: Int,
    heightDp: Int
): PlayerSheetLayout =
    if (!isTv && heightDp > widthDp) {
        PlayerSheetLayout.BOTTOM_SHEET
    } else {
        PlayerSheetLayout.RIGHT_DRAWER
    }

/** Speed choices shared by the sheet and the gear list. */
internal val PLAYER_SPEED_CHOICES =
    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/**
 * Plain signed timing label (1.23.27): the direction
 * is always said — "2s earlier" / "On time" / "0.5s
 * later" — never a bare signed number the viewer must
 * decode. Out-of-range values label as the clamp.
 */
internal fun subtitleTimingLabel(delayMs: Int): String {
    val clamped = PlayerPrefs.clampSubtitleOffsetMs(delayMs)
    if (clamped == 0) return "On time"
    val seconds = kotlin.math.abs(clamped) / 1000.0
    val amount = if (seconds % 1.0 == 0.0) {
        "${seconds.toInt()}s"
    } else {
        String.format(
            java.util.Locale.US, "%.1fs", seconds
        )
    }
    return amount +
        if (clamped < 0) " earlier" else " later"
}

internal fun volumeBoostLabel(boostMb: Int): String =
    if (boostMb <= 0) "Off" else "+${boostMb / 100} dB"

/**
 * What the remote's Back key does in the player (1.2.0, hygiene
 * item 1). Before 1.2.0 the player had NO Back handler at all:
 * Back over the open settings panel popped the whole player
 * destination. The discipline is a pure function so the contract
 * is testable off-device: the topmost overlay eats Back first —
 * the settings panel, then the next-episode card — and only with
 * nothing open does Back leave the player.
 */
internal enum class PlayerBackAction {
    CLOSE_PANEL, DISMISS_NEXT_CARD, HIDE_CONTROLS, EXIT
}

internal object PlayerBackDiscipline {
    fun onBack(settingsOpen: Boolean, nextCardVisible: Boolean): PlayerBackAction = when {
        settingsOpen -> PlayerBackAction.CLOSE_PANEL
        nextCardVisible -> PlayerBackAction.DISMISS_NEXT_CARD
        else -> PlayerBackAction.EXIT
    }

    /** Full ladder (1.22.12, rows 106-107): panel first,
     *  then the card, then visible controls hide, and only
     *  with nothing up does Back exit. Never exit from
     *  under a layer. */
    fun onBack(
        panelOpen: Boolean,
        nextCardVisible: Boolean,
        controlsVisible: Boolean
    ): PlayerBackAction = when {
        panelOpen -> PlayerBackAction.CLOSE_PANEL
        nextCardVisible -> PlayerBackAction.DISMISS_NEXT_CARD
        controlsVisible -> PlayerBackAction.HIDE_CONTROLS
        else -> PlayerBackAction.EXIT
    }
}

/**
 * Picture-in-picture mode bus (1.22.5 doubt-review):
 * MainActivity.onPictureInPictureModeChanged publishes
 * here; the player collects it to close panels and hide
 * chrome inside PiP, and to bring controls back on exit.
 */
object PipState {
    val inPip = kotlinx.coroutines.flow.MutableStateFlow(false)
}

// Material 3 motion tokens (1.5.0 player): the published M3
// easing curves — Emphasized for the play/pause morph,
// Emphasized Decelerate for elements entering, Emphasized
// Accelerate for elements leaving. Durations ride with the
// call sites (300 ms in / 200 ms out for chrome, 150 ms for
// icon morphs — M3 Medium-2 / Short-3).
internal val M3Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
internal val M3EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
internal val M3EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/**
 * Next-episode derivation, AniList road (pure, contract-tested
 * — 1.5.0): a next episode exists when the current one is
 * below the show's total; an unknown total never hides it.
 * Extracted because the wiring had NO test pin before 1.5.0 —
 * the audit found Next present in the dex but unsurfaced, and
 * nothing would have caught a derivation break either.
 */
internal fun hasNextEpisode(
    episode: Int,
    totalEpisodes: Int?,
    airedEpisodes: Int? = null
): Boolean =
    // 1.22.13: an aired count past this episode proves a next
    // one exists even when the AniList total is stale/short
    // (split-cour totals) — the total arriving async used to
    // make Next vanish mid-play. Unknown total still shows it.
    (airedEpisodes != null && episode < airedEpisodes) ||
        episode < (totalEpisodes ?: Int.MAX_VALUE)

/**
 * True when a playback error is one the tree's ladder attributes
 * to DECODING (1.15.0, spec C-B7): the decoder-init / decoder-query
 * / decoding-failed error codes, or a cause chain that names a
 * decoder failure. Container, network and DRM failures are NOT
 * decoder failures — they keep their existing ladder rungs.
 */
internal fun isDecoderPlaybackError(error: PlaybackException): Boolean =
    error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
        error.errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
        error.errorCodeName.contains("DECODER") ||
        error.errorCodeName.contains("DECODING")

/**
 * Next-episode link prefetch holder (1.15.0, spec C-B8): ONE entry,
 * in memory only. The playing episode's core resolves the NEXT
 * episode's links on the playback scope and parks them here; the
 * next episode's core checks the holder (by its key) BEFORE it
 * calls its loader, so the next-episode control and autoplay start
 * from the prefetched links when they exist. Keys are
 * route-shaped: (source id, next-episode url) on the extension
 * route, (source id, episode number) on the AniList route — a
 * different anime or source produces a different key, so a stale
 * entry can never be consumed by the wrong episode; it is simply
 * overwritten by the next prefetch or dropped by [clear].
 */
internal object NextLinkHolder {
    private var key: String? = null
    // The WHOLE LoadedLinks rides the holder (1.22.9 fresh
    // review), not just the link list: the dropped hosters
    // (for the Quality panel) and the serving source's
    // name/id (for the Diagnostics link-list record) used to
    // be thrown away at prefetch, so a prefetched episode
    // played with no dropped-server list and a record
    // credited to whatever source the caller last named.
    private var loaded: LoadedLinks? = null

    @Synchronized
    fun put(k: String, v: LoadedLinks) {
        // An overwritten prefetch will never play: its
        // local-proxy lease (if any) ends here instead of
        // leaking a server per abandoned prefetch. The entry
        // being replaced cannot be the playing one — playing
        // takes it out of the holder first.
        loaded?.takeIf { it !== v }
            ?.let { LocalProxyServers.releaseForLinks(it.videos) }
        key = k
        loaded = v
    }

    @Synchronized
    fun peek(k: String): LoadedLinks? =
        loaded?.takeIf { key == k && it.videos.isNotEmpty() }

    @Synchronized
    fun take(k: String): LoadedLinks? {
        val v = peek(k) ?: return null
        key = null
        loaded = null
        return v
    }

    @Synchronized
    fun clear() {
        loaded?.let { LocalProxyServers.releaseForLinks(it.videos) }
        key = null
        loaded = null
    }
}

/**
 * Next-episode derivation, source road (pure, contract-tested
 * — 1.5.0; REWORKED 1.22.13): the episode with the smallest
 * number GREATER than [current], wherever it sits in the
 * source's list. The old index+1 rule assumed ascending order;
 * sources that list newest-first (common) made Next point at
 * the PREVIOUS episode and vanish entirely on episode 1 (the
 * list's last entry) — intermittent by source, back after
 * exit/replay through a differently-ordered list. A 7.5
 * special after 7 is still next (smallest greater number);
 * duplicate numbers (sub/dub rows) never count as next.
 * Null when nothing greater exists.
 */
internal fun nextEpisodeInList(
    episodes: List<eu.kanade.tachiyomi.animesource.model.SEpisode>,
    current: Int
): eu.kanade.tachiyomi.animesource.model.SEpisode? =
    episodes
        .filter { it.episode_number > current.toFloat() }
        .minByOrNull { it.episode_number }

/** Previous-episode twin of [nextEpisodeInList] (1.22.13):
 *  the largest number SMALLER than [current], list order
 *  irrelevant — the old index-1 rule broke the same way on
 *  newest-first lists. */
internal fun prevEpisodeInList(
    episodes: List<eu.kanade.tachiyomi.animesource.model.SEpisode>,
    current: Int
): eu.kanade.tachiyomi.animesource.model.SEpisode? =
    episodes
        .filter { it.episode_number < current.toFloat() }
        .maxByOrNull { it.episode_number }

/**
 * Focus bookkeeping for the settings panel (1.2.0, hygiene
 * item 1). A selection that re-prepares the stream (audio, a
 * quality) resets the player's track list; the panel's option
 * rows leave composition for a beat, and the focused row takes
 * the panel's focus with it — the owner's "after selecting
 * anything in settings, focus is gone". Every row click records
 * its key here BEFORE the selection applies; when the row
 * recomposes it sees its key pending and claims focus back. If
 * the row never returns (its option vanished with the rebuild),
 * the panel falls back to the Audio summary row — the panel's
 * home — instead of focus dying. Pure state, no composition, so
 * the contract tests drive it directly.
 */
internal class PanelFocusRestore {
    var pendingKey by mutableStateOf<String?>(null)
        private set

    fun onRowSelected(key: String) {
        pendingKey = key
    }

    fun clearPending() { pendingKey = null }

    fun onRowFocused(key: String) {
        if (pendingKey == key) pendingKey = null
    }

    fun fallbackHome() {
        pendingKey = HOME_KEY
    }

    companion object {
        const val HOME_KEY = "sum:source"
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

/** Languages a server title may name outright ("Hindi Dub",
 *  "English Sub"). Token-matched, so a server called
 *  "Hindian" never reads as Hindi. */
internal val TITLE_LANGUAGES = listOf(
    "Hindi", "English", "Telugu", "Tamil", "Malayalam",
    "Kannada", "Bengali", "Marathi", "Punjabi", "Urdu",
    "Gujarati", "Japanese", "Korean", "Chinese", "Spanish",
    "Portuguese", "French", "German", "Italian", "Russian",
    "Arabic", "Indonesian", "Thai", "Vietnamese", "Filipino",
    "Turkish", "Polish", "Dutch", "Swedish", "Danish",
    "Norwegian", "Finnish", "Czech", "Hungarian", "Romanian",
    "Ukrainian", "Greek", "Hebrew", "Persian", "Malay",
    "Burmese", "Khmer", "Sinhala", "Nepali", "Pashto", "Swahili"
)

/**
 * The language a server TITLE itself states ("Hindi Dub ·
 * VidStream" → Hindi), or null when it names none. This is
 * the missing leg Quality grouping/intent/ranking never
 * read: Hindi Dub and English Dub collapsed into one "Dub"
 * section, and a manual Hindi pick recorded no language, so
 * the next episode could start on the English dub server.
 */
internal fun titleLanguageOf(link: VideoLink): String? {
    // By POSITION (reviewer P1): the first language the
    // title names wins — list order (Hindi first) used to
    // read "English Hindi Dub" as Hindi.
    val tokens = link.quality.lowercase()
        .split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
    // Language CODES as server names too (1.22.41:
    // AniDB's jpn / eng / chi / kor servers named no
    // language the Quality groups could read, so every
    // row grouped as unstated). Token-matched, so a
    // server merely containing the letters never counts.
    val codes = mapOf(
        "jpn" to "Japanese", "ja" to "Japanese",
        "eng" to "English", "en" to "English",
        "chi" to "Chinese", "zho" to "Chinese",
        "kor" to "Korean", "ko" to "Korean",
        "hin" to "Hindi", "hi" to "Hindi",
        "tam" to "Tamil", "tel" to "Telugu",
        "spa" to "Spanish", "por" to "Portuguese",
        "fra" to "French", "deu" to "German",
        "ita" to "Italian", "rus" to "Russian",
        "ara" to "Arabic", "ind" to "Indonesian",
        "tha" to "Thai", "vie" to "Vietnamese", "mar" to "Marathi",
        "mr" to "Marathi", "pan" to "Punjabi",
        "pa" to "Punjabi", "urd" to "Urdu",
        "ur" to "Urdu", "ben" to "Bengali",
        "bn" to "Bengali", "kan" to "Kannada",
        "kn" to "Kannada", "mal" to "Malayalam",
        "ml" to "Malayalam", "guj" to "Gujarati",
        "gu" to "Gujarati"
    )
    return tokens.firstNotNullOfOrNull { token ->
        TITLE_LANGUAGES.firstOrNull { it.lowercase() == token }
            ?: codes[token]
    }
}

/** Does this link state [lang] — in its subtitle/audio
 *  files, or in its title for the matching type (Dub title
 *  language is audio; Hard/Soft title language is subs)? */
internal fun linkStatesLanguage(
    link: VideoLink,
    type: String,
    lang: String,
    forAudio: Boolean
): Boolean {
    if (lang.isBlank()) return false
    val files = if (forAudio) link.audioUrls else link.subtitleUrls
    if (files.any { languageMatches(lang, it.first) }) return true
    val titleLang = statedLanguageOf(link) ?: return false
    if (!titleLang.equals(lang, ignoreCase = true)) return false
    return if (forAudio) {
        type == "dub" || type.isEmpty()
    } else {
        type == "hard" || type == "soft" || type.isEmpty()
    }
}

/**
 * The canonical English name of a language a SOURCE named —
 * by code ("hi", "hin", "en-US"), by name ("Hindi") or inside a
 * longer label ("Hindi Dub") — or null when the value names
 * nothing recognisable (1.3.0, C5). The owner's languages are
 * first-class in the alias table: Hindi, Telugu and Tamil sit
 * beside English. This only ever READS what the source itself
 * declared; a value that names no language yields null, and no
 * language is ever invented for a track that didn't declare one.
 */
internal fun canonicalLanguageName(raw: String?): String? =
    // Step 2: one honest classifier (StreamEngine). HI is
    // Hindi only with no other language named, else SDH;
    // unknown words invent no language and stay raw upstream.
    com.xanyme.app.data.StreamEngine.canonicalLanguage(raw)

/**
 * True when [candidateRaw] — a track language, a track label, or
 * a separate-audio key — names the [preferred] language. Matches
 * on the canonical name, and on the raw words as a backstop (a
 * label like "Hindi Dub" names Hindi even before
 * canonicalisation). Best-effort by design: a non-match falls
 * back to today's behaviour, never to a guess.
 */
internal fun languageMatches(preferred: String, candidateRaw: String?): Boolean {
    if (preferred.isBlank() || candidateRaw.isNullOrBlank()) return false
    val cand = canonicalLanguageName(candidateRaw)
    if (cand != null && cand.equals(preferred, ignoreCase = true)) return true
    return candidateRaw.contains(preferred, ignoreCase = true)
}

internal fun trackKey(format: Format): String {
    val lang = canonicalLanguageName(format.language)
        ?: canonicalLanguageName(format.label)
        ?: cleanSubtitleLabel(format.label ?: format.language ?: "Subtitles")
    val region = format.language?.substringAfter('-', "")
        ?.takeIf { it.isNotBlank() }?.uppercase()
    val roles = mutableListOf<String>()
    val labelText = format.label.orEmpty().lowercase()
    if (format.selectionFlags and C.SELECTION_FLAG_FORCED != 0 ||
        "forced" in labelText) roles += "forced"
    if (format.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0 ||
        "sdh" in labelText ||
        "hearing" in labelText) roles += "sdh"
    if (format.roleFlags and C.ROLE_FLAG_COMMENTARY != 0 ||
        "commentary" in labelText) roles += "commentary"
    if (format.selectionFlags and
        C.SELECTION_FLAG_DEFAULT != 0) roles += "default"
    val suffix = listOfNotNull(region, roles.joinToString("+").takeIf { it.isNotBlank() }).joinToString("|")
    return if (suffix.isBlank()) lang else "$lang|$suffix"
}

internal fun playingIdentityLine(type: String?, audioLanguage: String?, subtitleLanguage: String?, height: Int?, autoPlayingHeight: Int? = null): String {
    val parts = mutableListOf<String>()
    parts += type?.takeIf { it.isNotBlank() } ?: "Type not stated"
    parts += audioLanguage?.takeIf { it.isNotBlank() }?.let { "$it audio" } ?: "Audio not stated"
    parts += subtitleLanguage?.takeIf { it.isNotBlank() }?.let { "$it subs" } ?: "Subs not stated"
    parts += when {
        autoPlayingHeight != null && autoPlayingHeight > 0 -> "Auto (playing ${autoPlayingHeight}p)"
        height != null && height > 0 -> "${height}p"
        else -> "Quality not stated"
    }
    return parts.joinToString(" · ")
}

internal fun audioTrackLabel(format: Format): String {
    val langName = format.language?.let { displayLanguageName(it) }
    val labelName = format.label?.takeIf { it.isNotBlank() }
    val base = when {
        langName != null && labelName != null && !labelName.contains(langName, true) -> "$langName · $labelName"
        langName != null -> langName
        labelName != null -> labelName
        else -> "Audio (language not stated)"
    }
    val details = mutableListOf<String>()
    if (format.selectionFlags and C.SELECTION_FLAG_DEFAULT != 0) details += "Default"
    if (format.roleFlags and C.ROLE_FLAG_COMMENTARY != 0) details += "Commentary"
    if (format.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0) details += "Audio description"
    when (format.channelCount) {
        6 -> details += "5.1"; 8 -> details += "7.1"
        2 -> details += "Stereo"; 1 -> details += "Mono"
        else -> if (format.channelCount > 0) details += "${format.channelCount} ch"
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
internal fun audioFormatDetail(format: Format): String {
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

internal fun subtitleTrackLabel(format: Format): String {
    // Plain language words only (1.22.7): "English soft sub"
    // and bare codes both read "English".
    val base = format.language?.let { canonicalLanguageName(it) }
        ?: format.label?.takeIf { it.isNotBlank() }
            ?.let { cleanSubtitleLabel(it) }
        ?: format.language?.let { displayLanguageName(it) }
        ?: "Subtitles"
    val details = mutableListOf<String>()
    format.language?.substringAfter('-', "")
        ?.takeIf { it.isNotBlank() }
        ?.let { details += it.uppercase() }
    val labelText = format.label.orEmpty().lowercase()
    if (format.selectionFlags and C.SELECTION_FLAG_FORCED != 0 ||
        "forced" in labelText) details += "Forced"
    if (format.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0 ||
        "sdh" in labelText) details += "SDH"
    if (format.roleFlags and C.ROLE_FLAG_COMMENTARY != 0 ||
        "commentary" in labelText) details += "Commentary"
    if (format.selectionFlags and
        C.SELECTION_FLAG_DEFAULT != 0) details += "Default"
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
internal data class TrackOption(
    val label: String,
    val selected: Boolean,
    val group: Tracks.Group? = null,
    val trackIndex: Int = -1,
    val format: Format? = null,
    val externalAudioIndex: Int = -2,
    // Stable unique identity for list/focus keys — never the
    // label (same-label distinct tracks are real choices).
    val key: String = label
)

/**
 * One HLS master variant of the PLAYING stream, for the
 * Quality panel's Resolution rows (owner, 2026-12-18:
 * AnimeTadka/ToonPlay showed no quality selection while
 * WatchAnimeWorld showed 720/480 — WAW's extension returns
 * one Video per resolution, Tadka/ToonPlay return ONE
 * Video whose master playlist carries the variants inside,
 * and the host never surfaced them).
 *
 * The variants come from Media3's own track list for the
 * stream already playing — zero extra network, no master
 * fetch for servers not playing (serial/lazy extraction
 * and the no-background-hammering rule stand). Picking a
 * row pins that variant with a TrackSelectionOverride;
 * Auto clears the override and adaptive selection picks
 * the best for the connection (the default).
 */
internal data class VideoVariantOption(
    val label: String,
    val detail: String,
    /** Format height, 0 when the master stated none. */
    val height: Int,
    val bitrate: Int,
    val group: Tracks.Group?,
    val trackIndex: Int,
    /** The viewer's manual pick (not Auto). */
    val selected: Boolean,
    /** The variant actually playing right now. */
    val playingNow: Boolean,
    val key: String
)

/** "1080p", or the bitrate when the master hid the size. */
internal fun variantLabel(height: Int, bitrate: Int): String =
    when {
        height > 0 -> "${height}p"
        bitrate > 0 -> "%.1f Mbps".format(bitrate / 1_000_000.0)
        else -> "Quality"
    }

/**
 * The height a remembered manual pick lands on in a new
 * stream: exact, else the highest below it (a data-saving
 * 480 pick never jumps UP to 1080), else the lowest there
 * is. Null when nothing is known. Pure, contract-tested.
 */
internal fun nearestVariantHeight(
    heights: List<Int>,
    wanted: Int
): Int? {
    val known = heights.filter { it > 0 }.distinct().sorted()
    if (known.isEmpty() || wanted <= 0) return null
    return known.lastOrNull { it <= wanted } ?: known.first()
}

/**
 * Variant rows for [tracks]: supported video tracks,
 * deduped by height (highest bitrate wins; the playing
 * track wins a tie), best first. A single-variant master
 * (or a direct file) yields one row — the panel then says
 * plainly Auto / only quality instead of inventing rows.
 */
internal fun videoVariantOptions(
    tracks: Tracks?,
    manualHeight: Int
): List<VideoVariantOption> {
    val facts = tracks?.groups
        ?.filter { it.type == C.TRACK_TYPE_VIDEO }
        ?.flatMap { g ->
            (0 until g.length)
                .filter { g.isTrackSupported(it) }
                .map { i ->
                    Triple(g, i, g.getTrackFormat(i))
                }
        } ?: return emptyList()
    // Every variant track is a row (1.23.25
    // show-fully): duplicate heights at different
    // bitrates stay visible, detail tells them apart.
    val byHeight = facts
    val manualLanded = nearestVariantHeight(
        byHeight.map { it.third.height }, manualHeight
    )
    return byHeight.map { (g, i, format) ->
        val height = format.height.coerceAtLeast(0)
        val bitrate = format.bitrate.coerceAtLeast(0)
        val playingNow = g.isTrackSelected(i)
        val parts = mutableListOf<String>()
        if (bitrate > 0) {
            parts += "%.2f Mbps".format(bitrate / 1_000_000.0)
        }
        if (playingNow) parts += "Playing now"
        VideoVariantOption(
            // Aniyomi-clear (1.22.41): "1080p (1920×1080)"
            // with the bitrate on the detail line.
            label = variantLabel(height, bitrate) +
                if (format.width > 0 && height > 0) {
                    " (${format.width}×$height)"
                } else {
                    ""
                },
            detail = parts.joinToString(" · "),
            height = height,
            bitrate = bitrate,
            group = g,
            trackIndex = i,
            selected = manualHeight > 0 &&
                height == manualLanded,
            playingNow = playingNow,
            key = "qv:$height:$bitrate:${format.id.orEmpty()}:$i"
        )
    }.sortedWith(
        compareByDescending<VideoVariantOption> { it.height }
            .thenByDescending { it.bitrate }
    )
}

/**
 * Playing-server qualities from Media3 tracks PLUS
 * the HLS manifest Media3 already parsed (1.23.25):
 * zero extra network, tap-to-load safe. A manifest
 * height with no track row yet still shows (720p
 * must not vanish); selecting it pins max size in
 * PlayerScreen until its track lands.
 */
internal fun manifestVariantOptions(
    tracks: Tracks?,
    manualHeight: Int,
    manifestHeights: List<Int>
): List<VideoVariantOption> {
    val base = videoVariantOptions(tracks, manualHeight)
    val trackHeights = tracks?.groups
        ?.filter { it.type == C.TRACK_TYPE_VIDEO }
        ?.flatMap { g ->
            (0 until g.length).map {
                g.getTrackFormat(it).height
            }
        }.orEmpty()
    val trackWidths = tracks?.groups
        ?.filter { it.type == C.TRACK_TYPE_VIDEO }
        ?.flatMap { g ->
            (0 until g.length).map {
                g.getTrackFormat(it).width
            }
        }.orEmpty()
    val known = manifestHeights(
        trackHeights, trackWidths, manifestHeights
    )
    val existing = base.map { it.height }.toSet()
    val synthetic = known.filter { it !in existing }
        .map { height ->
            VideoVariantOption(
                label = "${height}p",
                detail = "From playing stream",
                height = height,
                bitrate = 0,
                group = null,
                trackIndex = -1,
                selected = manualHeight == height,
                playingNow = false,
                key = "qv:manifest:$height"
            )
        }
    return (base + synthetic).sortedWith(
        compareByDescending<VideoVariantOption> {
            it.height
        }.thenByDescending { it.bitrate }
    )
}

/**
 * The variant a manifest tap pins (review blocker):
 * exact height AND exact bitrate when the tap stated
 * a bitrate — never the nearest bitrate, which played
 * a different track than the row the viewer tapped.
 * With track data available the exact track row (its
 * group/trackIndex) is the target; a bitrate-only tap
 * (height unstated) likewise matches bitrate exactly.
 * No exact row = null, and the caller pins by size /
 * waits for the exact track instead of substituting.
 * A height-only tap keeps the selected/first row at
 * that height. Pure, contract-tested.
 */
internal fun exactVariantOption(
    options: List<VideoVariantOption>,
    height: Int,
    bitrate: Int
): VideoVariantOption? = when {
    bitrate > 0 && height > 0 -> options
        .filter {
            it.height == height && it.bitrate == bitrate
        }
        .let { exact ->
            exact.firstOrNull { it.group != null }
                ?: exact.firstOrNull()
        }
    bitrate > 0 -> options
        .filter { it.bitrate == bitrate }
        .let { exact ->
            exact.firstOrNull { it.group != null }
                ?: exact.firstOrNull()
        }
    height > 0 -> options
        .filter { it.height == height }
        .let { atHeight ->
            atHeight.firstOrNull { it.selected }
                ?: atHeight.firstOrNull()
        }
    else -> null
}

/**
 * Identifies semantically distinct audio variants within the same
 * language (e.g. Commentary, Audio Description, Instrumental,
 * Atmos, 5.1/7.1 surround) so deduplicating identical stream
 * renditions never hides real choices from the viewer.
 */
internal fun audioVariantQualifier(
    label: String?,
    format: Format? = null
): String {
    val text = listOfNotNull(label, format?.label)
        .joinToString(" ")
        .lowercase()
    val tags = mutableListOf<String>()
    if (text.contains("commentary")) tags += "commentary"
    if (text.contains("description") ||
        Regex("""\b(ad|audio\s*desc)\b""").containsMatchIn(text) ||
        (format != null && (format.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO) != 0)
    ) {
        tags += "ad"
    }
    if (text.contains("instrumental") || text.contains("karaoke") ||
        text.contains("music only") || text.contains("sing")) {
        tags += "inst"
    }
    if (text.contains("atmos")) tags += "atmos"
    if (text.contains("7.1") || format?.channelCount == 8) {
        tags += "7.1"
    } else if (text.contains("5.1") || format?.channelCount == 6) {
        tags += "5.1"
    } else if (text.contains("mono") || format?.channelCount == 1) {
        tags += "mono"
    }
    return tags.joinToString("+")
}

private fun shortVideoCodecName(format: Format): String? {
    val mime = format.sampleMimeType?.lowercase().orEmpty()
    val codec = format.codecs?.lowercase().orEmpty()
    return when {
        mime.contains("hevc") || codec.startsWith("hvc1") || codec.startsWith("hev1") -> "HEVC"
        mime.contains("av01") || codec.startsWith("av01") -> "AV1"
        mime.contains("vp9") || codec.startsWith("vp09") || codec.startsWith("vp9") -> "VP9"
        mime.contains("avc") || codec.startsWith("avc1") || codec.startsWith("avc3") -> "H.264"
        mime.contains("mpeg4") -> "MPEG-4"
        else -> format.sampleMimeType?.substringAfter('/')?.uppercase()
            ?.takeIf { it.isNotBlank() && it != "UNKNOWN" }
    }
}

private fun shortAudioCodecName(format: Format): String? {
    val mime = format.sampleMimeType?.lowercase().orEmpty()
    val codec = format.codecs?.lowercase().orEmpty()
    return when {
        mime.contains("eac3") || codec.contains("ec-3") -> "E-AC-3"
        mime.contains("ac3") || codec.contains("ac-3") -> "AC-3"
        mime.contains("opus") || codec.contains("opus") -> "Opus"
        mime.contains("flac") -> "FLAC"
        mime.contains("mp4a") || mime.contains("aac") || codec.startsWith("mp4a") -> "AAC"
        mime.contains("mpeg") -> "MP3"
        mime.contains("vorbis") -> "Vorbis"
        mime.contains("dts") -> "DTS"
        else -> format.sampleMimeType?.substringAfter('/')?.uppercase()
            ?.takeIf { it.isNotBlank() && it != "UNKNOWN" }
    }
}

/**
 * Compact technical stream summary (resolution · codec · fps ·
 * bitrate · audio codec/channels) derived solely from Media3's
 * currently selected video/audio Formats. Empty string when no
 * track details are available yet.
 */
internal fun streamInfoPillSummary(tracks: Tracks?): String {
    if (tracks == null) return ""
    val videoFormat = tracks.groups
        .firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
        ?.let { g ->
            (0 until g.length)
                .firstOrNull { g.isTrackSelected(it) }
                ?.let { g.getTrackFormat(it) }
        }
    val audioFormat = tracks.groups
        .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        ?.let { g ->
            (0 until g.length)
                .firstOrNull { g.isTrackSelected(it) }
                ?.let { g.getTrackFormat(it) }
        }
    val parts = mutableListOf<String>()
    if (videoFormat != null) {
        if (videoFormat.height > 0) parts += "${videoFormat.height}p"
        shortVideoCodecName(videoFormat)?.let { parts += it }
        if (videoFormat.frameRate > 0f && videoFormat.frameRate < 240f) {
            val fps = videoFormat.frameRate
            val rounded = kotlin.math.round(fps)
            parts += if (kotlin.math.abs(fps - rounded) < 0.1f) {
                "${rounded.toInt()} fps"
            } else {
                String.format(java.util.Locale.US, "%.2f fps", fps)
            }
        }
        val bps = when {
            videoFormat.averageBitrate > 0 -> videoFormat.averageBitrate
            videoFormat.bitrate > 0 -> videoFormat.bitrate
            else -> 0
        }
        if (bps >= 1_000_000) {
            parts += String.format(java.util.Locale.US, "%.1f Mbps", bps / 1_000_000.0)
        } else if (bps > 0) {
            parts += "${bps / 1000} kbps"
        }
    }
    if (audioFormat != null) {
        val audParts = mutableListOf<String>()
        shortAudioCodecName(audioFormat)?.let { audParts += it }
        when (audioFormat.channelCount) {
            8 -> audParts += "7.1"
            6 -> audParts += "5.1"
            2 -> audParts += "Stereo"
            1 -> audParts += "Mono"
            else -> if (audioFormat.channelCount > 0) audParts += "${audioFormat.channelCount}ch"
        }
        if (audParts.isNotEmpty()) parts += audParts.joinToString(" ")
    }
    return parts.joinToString(" · ")
}

/**
 * Summarizes unsupported tracks of [trackType] (e.g. AC-3/DTS
 * audio or PGS/SSA subtitles the device decoder rejects) so the
 * panel explains why they are missing and can offer External
 * player handoff instead of silently hiding them.
 */
internal fun unsupportedTrackSummary(
    tracks: Tracks?,
    trackType: Int
): String {
    if (tracks == null) return ""
    val labels = tracks.groups
        .filter { it.type == trackType }
        .flatMap { g ->
            (0 until g.length)
                .filter { !g.isTrackSupported(it) }
                .map { i ->
                    val f = g.getTrackFormat(i)
                    val lang = canonicalLanguageName(f.language)
                        ?: f.label?.takeIf { it.isNotBlank() }
                    val codec = when (trackType) {
                        C.TRACK_TYPE_AUDIO -> shortAudioCodecName(f)
                        else -> f.sampleMimeType?.substringAfter('/')?.uppercase()
                    }
                    listOfNotNull(lang, codec).joinToString(" ")
                        .ifBlank { codec ?: "unknown format" }
                }
        }
        .distinct()
    if (labels.isEmpty()) return ""
    val kind = if (trackType == C.TRACK_TYPE_AUDIO) "audio" else "subtitle"
    val count = labels.size
    val noun = if (count == 1) "track" else "tracks"
    return "$count unsupported $kind $noun (${labels.take(3).joinToString(", ")}) " +
        "can't decode in the built-in player."
}

/**
 * Compact signed offset label for the sync header
 * (1.23.27): "+0.5s later" / "-2.0s earlier" / "On
 * time", clamped to +-30 s. The word rides along so
 * the sign is never the only direction signal.
 */
internal fun formatSubDelayLabel(delayMs: Int): String {
    val clamped = PlayerPrefs.clampSubtitleOffsetMs(delayMs)
    if (clamped == 0) return "On time"
    val sign = if (clamped < 0) "-" else "+"
    val direction = if (clamped < 0) "earlier" else "later"
    return String.format(
        java.util.Locale.US, "%s%.1fs %s",
        sign, kotlin.math.abs(clamped) / 1000.0, direction
    )
}

/**
 * Compact multi-line text for the toggleable Stats for Nerds HUD
 * overlay on both phone and TV. Derived strictly from live player
 * facts (no invented metrics).
 */
internal fun formatStatsHudText(
    streamInfo: String,
    bufferedAheadMs: Long,
    droppedFrames: Int,
    decoderSoftware: Boolean,
    decoderName: String? = null,
    host: String? = null
): String {
    val lines = mutableListOf<String>()
    if (streamInfo.isNotBlank()) lines += streamInfo
    val bufSec = (bufferedAheadMs.coerceAtLeast(0L)) / 1000.0
    val dec = when {
        !decoderName.isNullOrBlank() -> decoderName
        decoderSoftware -> "Software"
        else -> "Hardware"
    }
    lines += String.format(
        java.util.Locale.US,
        "Buffer: %.1fs · Dropped: %d · %s",
        bufSec,
        droppedFrames.coerceAtLeast(0),
        dec
    )
    if (!host.isNullOrBlank()) {
        lines += "Host: $host"
    }
    return lines.joinToString("\n")
}

/** One audio row per language + distinct variant (1.22.41,
 *  Aniyomi-clear, same rule subtitles already had): same-
 *  language identical twins are one choice — the selected
 *  one wins, else the first — while distinct variants like
 *  Commentary, 5.1, or Atmos remain selectable. A track
 *  naming no language keeps its exact identity and is never
 *  deleted. At most one row stays selected. */
internal fun dedupeTrackOptions(options: List<TrackOption>): List<TrackOption> {
    val deduped = options.groupBy { option ->
        val f = option.format
        val lang = canonicalLanguageName(f?.language)
            ?: canonicalLanguageName(f?.label)
        if (lang != null) {
            val variant = audioVariantQualifier(option.label, f)
            if (variant.isNotEmpty()) {
                "lang:${lang.lowercase()}|$variant"
            } else {
                "lang:${lang.lowercase()}"
            }
        } else {
            val id = f?.id?.takeIf { it.isNotBlank() }
            if (f != null && id != null) {
                listOf(
                    id, f.language, f.label, f.codecs,
                    f.sampleMimeType, f.channelCount,
                    f.bitrate, f.selectionFlags, f.roleFlags
                ).joinToString("|")
            } else {
                "unique:" + option.key
            }
        }
    }.values.map { dupes ->
        val best = dupes.firstOrNull { it.selected }
            ?: dupes.first()
        if (dupes.any { it.selected }) {
            best.copy(selected = true)
        } else {
            best
        }
    }
    var seenSelected = false
    val singleSelected = deduped.map { option ->
        if (option.selected && seenSelected) {
            option.copy(selected = false)
        } else {
            if (option.selected) seenSelected = true
            option
        }
    }
    val labelCounts = singleSelected.groupingBy { it.label }.eachCount()
    val labelSeen = mutableMapOf<String, Int>()
    return singleSelected.map { option ->
        if ((labelCounts[option.label] ?: 0) > 1) {
            val n = (labelSeen[option.label] ?: 0) + 1
            labelSeen[option.label] = n
            if (n > 1) option.copy(label = "${option.label} ($n)") else option
        } else {
            option
        }
    }
}


/**
 * One subtitle row per language (1.22.7, row 71): external
 * file + embedded rendition of the same language are ONE
 * choice — the twin is dropped (selected wins, then the
 * non-forced track, then the first). Labels are already
 * cleaned by subtitleTrackLabel. Audio keeps the exact-
 * identity rule (dedupeTrackOptions); subtitles do not —
 * same-language subtitle twins are never distinct choices
 * a viewer can tell apart.
 */
internal fun dedupeSubtitleOptions(options: List<TrackOption>): List<TrackOption> {
    fun rank(o: TrackOption): Int {
        val f = o.format ?: return 0
        val external = f.id?.startsWith("external:") == true
        val forced = f.selectionFlags and C.SELECTION_FLAG_FORCED != 0
        val sdh = f.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0
        return when {
            forced -> 4
            sdh && external -> 3
            sdh -> 2
            external -> 1
            else -> 0
        }
    }
    val byLanguage = options.groupBy { option ->
        val f = option.format
        val lang = canonicalLanguageName(f?.language)
            ?: canonicalLanguageName(f?.label)
        lang?.lowercase() ?: ("unknown:" + option.key)
    }
    val kept = byLanguage.values.map { twins ->
        val best = twins.sortedWith(
            compareBy<TrackOption> { rank(it) }
                .thenBy { if (it.selected) 0 else 1 }
        ).first()
        // Selected flag transfers from a dropped twin so
        // the row/summary never say none selected while
        // that language is playing.
        if (twins.any { it.selected }) {
            best.copy(selected = true)
        } else {
            best
        }
    }
    var seenSelected = false
    return kept.map { option ->
        if (option.selected && seenSelected) {
            option.copy(selected = false)
        } else {
            if (option.selected) seenSelected = true
            option
        }
    }
}

/** One text track as the Auto pick sees it (1.22.13). */
internal data class SubtitleCandidate(
    val language: String?,
    val label: String?,
    val selectionFlags: Int,
    val roleFlags: Int,
    val supported: Boolean
)

/**
 * Which subtitle Auto actually selects (1.22.13, dub subs
 * not showing). Auto used to only clear overrides and trust
 * the track selector: a soft server's external file is
 * flagged DEFAULT (buildVideoMediaItem) so it showed, but a
 * dub server's subtitles usually ride as an embedded
 * rendition with no default flag and no preferred-text
 * language is ever set on the selector — so it selected
 * NOTHING and the dub played subtitle-less while the CC
 * menu listed the track. Auto now pins a real track, the
 * "Auto (first soft sub)" the summary always promised:
 * the preferred language first (a full track before an SDH
 * one), then the stream's own DEFAULT, then the first full
 * track; forced (signs-only) tracks are the last resort,
 * never ahead of a full track in any language. Unsupported
 * tracks never win. -1 = no usable text track at all.
 */
internal fun subtitleAutoPickIndex(
    candidates: List<SubtitleCandidate>,
    preferredLang: String
): Int {
    val usable = candidates.indices.filter { candidates[it].supported }
    if (usable.isEmpty()) return -1
    fun forced(i: Int) =
        candidates[i].selectionFlags and C.SELECTION_FLAG_FORCED != 0
    fun sdh(i: Int) =
        candidates[i].roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0
    fun isDefault(i: Int) =
        candidates[i].selectionFlags and C.SELECTION_FLAG_DEFAULT != 0
    fun pref(i: Int) = preferredLang.isNotBlank() &&
        (languageMatches(preferredLang, candidates[i].language) ||
            languageMatches(preferredLang, candidates[i].label))
    val tiers: List<(Int) -> Boolean> = listOf(
        { pref(it) && !forced(it) && !sdh(it) },
        { pref(it) && !forced(it) },
        { isDefault(it) && !forced(it) && !sdh(it) },
        { !forced(it) && !sdh(it) },
        { isDefault(it) && !forced(it) },
        { !forced(it) },
        { pref(it) },
        { isDefault(it) },
        { true }
    )
    for (tier in tiers) {
        usable.firstOrNull(tier)?.let { return it }
    }
    return -1
}

/**
 * The place an external handoff must resume from
 * (1.22.42, changed-server root cause): after a
 * Quality/audio/subtitle change the new stream is
 * still buffering toward the carried place and its
 * live head reads 0–4 s, while [carriedMs] (recorded
 * by prepare() itself) holds the truth. A live head
 * ahead of the carried place (seek landed, playing)
 * stands; a deliberate seek back clears the carried
 * place in onPositionDiscontinuity, so it can never
 * undo the viewer's own seek. Pure, contract-tested.
 */
internal fun externalResumeMs(
    liveMs: Long,
    carriedMs: Long,
    pendingMs: Long,
    tickerMs: Long,
    startAtMs: Long
): Long = when {
    pendingMs > liveMs + 2_000L -> pendingMs
    carriedMs > liveMs + 2_000L -> carriedMs
    liveMs > 0L -> liveMs
    else -> maxOf(pendingMs, carriedMs, tickerMs, startAtMs)
}

/** BCP-47 code for a preferred subtitle language
 *  name, for the track selector's preferred-text
 *  language (soft-sub auto-select, 1.22.42). */
internal fun subtitleLanguageCode(name: String): String? {
    // Region tag preserved (en-US stays en-US).
    val raw = name.trim()
    if (raw.matches(Regex("[A-Za-z]{2,3}-[A-Za-z]{2}"))) {
        val parts = raw.split("-")
        return parts[0].lowercase() + "-" +
            parts[1].uppercase()
    }
    val canonical = canonicalLanguageName(name)
    // Reverse of the one language table: every
    // recognised name maps to its 2-letter code,
    // Marathi/Punjabi/Urdu included.
    val fromTable = com.xanyme.app.data.StreamEngine
        .LANGUAGE_NAMES.entries
        .firstOrNull {
            it.value == canonical &&
                it.key.length == 2
        }?.key
    return fromTable ?: raw.lowercase()
        .takeIf { it.matches(Regex("[a-z]{2,3}")) }
}

/** One text track of the playing stream, addressed for an
 *  override and named for Diagnostics (1.22.15, row 128). */
internal data class PlayerTextTrack(
    val group: Tracks.Group,
    val index: Int,
    val format: Format,
    val key: String,
    val selected: Boolean,
    val supported: Boolean
) {
    val external: Boolean
        get() = format.id?.startsWith("external:") == true
    val languageName: String?
        get() = canonicalLanguageName(format.language)
            ?: canonicalLanguageName(format.label)
}

/** Every text track the stream reports, supported or not —
 *  Diagnostics records all of them; selection uses the
 *  supported ones. Key = group/track address + identity,
 *  stable for one prepared item. */
internal fun playerTextTracks(current: Tracks?): List<PlayerTextTrack> =
    current?.groups.orEmpty()
        .withIndex()
        .filter { it.value.type == C.TRACK_TYPE_TEXT }
        .flatMap { (gi, group) ->
            (0 until group.length).map { i ->
                val fmt = group.getTrackFormat(i)
                PlayerTextTrack(
                    group = group,
                    index = i,
                    format = fmt,
                    key = "txt:${fmt.id}|${fmt.language}|${fmt.label}|${fmt.selectionFlags}|$i",
                    selected = group.isTrackSelected(i),
                    supported = group.isTrackSupported(i)
                )
            }
        }

/** One text track as the cue-heal pick sees it (row 128). */
internal data class CueHealCandidate(
    val key: String,
    val languageName: String?,
    val external: Boolean,
    val forced: Boolean,
    val sdh: Boolean,
    val supported: Boolean
)

/**
 * Next track when the selected one produced ZERO cues
 * while playing (1.22.15, row 128): its same-language twin
 * first (embedded before external, full before SDH), then
 * the preferred language, then English, then any other
 * full track; forced (signs-only) last. Tried tracks and
 * the current one never repeat, so the heal cannot cycle
 * back onto a dead track. Null = nothing left to try.
 */
internal fun cueHealNextKey(
    candidates: List<CueHealCandidate>,
    currentKey: String,
    currentLanguage: String?,
    triedKeys: Set<String>,
    preferredLang: String
): String? {
    fun tier(c: CueHealCandidate): Int = when {
        currentLanguage != null &&
            c.languageName.equals(currentLanguage, ignoreCase = true) -> 0
        preferredLang.isNotBlank() &&
            c.languageName.equals(preferredLang, ignoreCase = true) -> 1
        c.languageName.equals("English", ignoreCase = true) -> 2
        else -> 3
    }
    return candidates.withIndex()
        .filter { (_, c) ->
            c.supported && c.key != currentKey &&
                c.key !in triedKeys
        }
        .sortedWith(
            compareBy<IndexedValue<CueHealCandidate>> { tier(it.value) }
                .thenBy { it.value.forced }
                .thenBy { it.value.sdh }
                .thenBy { it.value.external }
                .thenBy { it.index }
        )
        .firstOrNull()?.value?.key
}

/** Input off for an EXITING layer: taps/keys/focus-entry are
 *  consumed while it fades, so a half-gone Next/skip/chrome
 *  can never be pressed (transition duplicates). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun Modifier.inputDisabled(disabled: Boolean): Modifier =
    if (!disabled) {
        this
    } else {
        this
            .focusProperties { enter = { FocusRequester.Cancel } }
            // Back is EXEMPT (1.22.12, row 106): an exiting
            // layer must never swallow the press that closes
            // the next layer / hides controls / exits.
            .onPreviewKeyEvent { it.key != Key.Back }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            }
    }

/** Panel focus containment: D-pad focus cannot leave the
 *  open panel's rows for the chrome/video behind it. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun Modifier.focusTrap(): Modifier =
    this.focusGroup().focusProperties {
        exit = { FocusRequester.Cancel }
    }

/**
 * Panel containment, exit-aware (1.22.11, row 97): while a
 * panel is OPEN it traps focus as before; the moment it
 * starts EXITING (the settings panel lingers ~240 ms for
 * its slide-out) the trap comes OFF and the whole subtree
 * goes non-focusable — canFocus=false on the group, focus
 * entry cancelled, keys/taps consumed — so the seek bar's
 * return claim can land IMMEDIATELY instead of being
 * refused by the dying panel (the owner's "panel closed
 * by itself, can't select, control returns some time
 * later"). Episodes/sources panels unmount in the same
 * frame they close, so they never have an exiting state;
 * the verified claim below covers their close frame.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun Modifier.panelContainment(exiting: Boolean): Modifier =
    if (!exiting) {
        this.focusTrap()
    } else {
        this
            .focusGroup()
            .focusProperties {
                canFocus = false
                enter = { FocusRequester.Cancel }
            }
            // Back exempt here too (1.22.12, row 106): the
            // 240 ms exit linger ate Back presses.
            .onPreviewKeyEvent { it.key != Key.Back }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes
                            .forEach { it.consume() }
                    }
                }
            }
    }

/**
 * Verified focus claim (1.22.11, row 97): claim, OBSERVE
 * the landing, retry bounded — the claimNewPlacement
 * shape, extended across a panel's exit linger. The old
 * single claim() fired while the exiting panel still
 * trapped focus, was refused silently, and nothing ever
 * reclaimed: arrows went to a disposed node until the
 * controls auto-hid. [stillWanted] is re-read before
 * every round, so a viewer who has already navigated
 * somewhere deliberate (pill row, Skip) is never yanked
 * back; a key lost inside the dying panel does NOT stop
 * the retry — the next arrow must work.
 */
internal suspend fun claimFocusVerified(
    gate: FocusGate,
    stillWanted: () -> Boolean
): Boolean {
    if (gate.isFocused) return true
    repeat(6) {
        if (!stillWanted()) return gate.isFocused
        if (gate.claimNewPlacement(
                gate.attachGeneration,
                timeoutMs = 400L
            )
        ) {
            return true
        }
        kotlinx.coroutines.delay(120L)
    }
    return gate.isFocused
}

/** Panel activity observer (1.22.8): reports pointer
 *  activity inside an open panel WITHOUT consuming it
 *  (Initial pass), so touch browsing restarts the 15 s
 *  auto-close exactly as remote keys do via the root
 *  preview. Fresh-review fix: a long drag/scroll or a
 *  hovering pointer (air-mouse) is activity too — the
 *  down-only observer let the panel auto-close mid-drag.
 *  Move/scroll reports are throttled to one per 2 s so a
 *  drag cannot recompose the player per pointer event;
 *  the 15 s window only needs the restart, not the stream. */
internal fun Modifier.panelActivityObserver(
    onActivity: () -> Unit
): Modifier = this.pointerInput(onActivity) {
    awaitPointerEventScope {
        var lastMoveReportMs = 0L
        while (true) {
            val event = awaitPointerEvent(
                androidx.compose.ui.input.pointer.PointerEventPass.Initial
            )
            val down = event.changes.any {
                it.pressed && !it.previousPressed
            }
            if (down) {
                lastMoveReportMs =
                    event.changes.firstOrNull()?.uptimeMillis ?: 0L
                onActivity()
            } else if (
                event.type ==
                androidx.compose.ui.input.pointer.PointerEventType.Move ||
                event.type ==
                androidx.compose.ui.input.pointer.PointerEventType.Scroll
            ) {
                // Drag (pressed move), hover move and wheel
                // scroll all count; position must actually
                // change for a move, so a resting pointer's
                // duplicate events never keep the panel open.
                val moved = event.changes.any {
                    it.position != it.previousPosition
                }
                val nowMs =
                    event.changes.firstOrNull()?.uptimeMillis ?: 0L
                if ((moved ||
                        event.type ==
                        androidx.compose.ui.input.pointer
                            .PointerEventType.Scroll) &&
                    nowMs - lastMoveReportMs >= 2_000L
                ) {
                    lastMoveReportMs = nowMs
                    onActivity()
                }
            }
        }
    }
}

/** AniList road: resolve by AniList id + episode number. */
/** Which player core currently owns fullscreen state
 *  (1.18.2): next-episode navigation composes the new
 *  core before disposing the old; only the owner may
 *  restore orientation/bars on dispose, or episode 2+
 *  un-fullscreens itself. */
internal object PlayerFullscreenOwner {
    @Volatile var token: Any? = null
}

/** True while a player core owns the activity orientation
 *  (MainActivity's portrait return must not fight it). */
internal fun playerOwnsOrientation(): Boolean =
    PlayerFullscreenOwner.token != null

/**
 * The ONE gate for hiding the phone player's system bars,
 * pure so the contract test can pin it: only a fullscreen
 * phone player outside PiP is immersive. TV is never
 * touched, a non-fullscreen phone player keeps its bars
 * (never trapped without them), and PiP owns its window.
 * Every re-apply road — fullscreen toggle, lifecycle
 * resume, window-focus gain, controls auto-hide, external
 * return — asks this same question. Lives with the other
 * pure player seams here, not in PlayerScreen.kt: loading
 * that file's class on the JVM threw ClassFormatError in
 * the contract test (CI 1.23.16).
 */
internal fun shouldHidePlayerSystemBars(
    isTv: Boolean,
    fullScreen: Boolean,
    inPip: Boolean
): Boolean = !isTv && fullScreen && !inPip


/**
 * The phone player's orientation truth, pure so the contract
 * test can pin it: TV is never touched (null = leave the
 * activity exactly as it is); fullscreen is sensor landscape
 * (both landscape sides, the sensor picks the right one);
 * anything else — exit-fullscreen, leaving the player, back
 * from another player — is natural PORTRAIT.
 *
 * Portrait, deliberately NOT the old UNSPECIFIED restore:
 * unspecified hands the choice back to the sensor and the
 * system rotation lock, so with auto-rotate off (or the
 * phone still held sideways / lying flat, no sensor event)
 * the activity simply stayed landscape — Details and Home
 * stranded sideways after the player or an external-player
 * return, with no in-app way back. A portrait request
 * rotates home regardless of the lock and the grip; the
 * fullscreen button re-enters landscape every time. Natural
 * portrait only (not sensor/user portrait): no upside-down
 * return, and a locked user-rotation cannot veto it.
 */
internal fun playerOrientation(
    isTv: Boolean,
    fullScreen: Boolean
): Int? = when {
    isTv -> null
    fullScreen ->
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
}



/** Wall-clock playback watchdog (Gemini): defer-safe,
 *  same-link retries never reset the clock. */
internal enum class WatchdogPhase { IDLE, RESOLVING, PREPARING_FIRST_FRAME, PLAYING, REBUFFERING, TERMINAL_FAILED }
internal enum class WatchdogAction { NONE, CANCEL_RESOLVE_AND_FAILOVER, TRY_DECODER_FALLBACK_KEEP_CLOCK, FAILOVER_NEXT_SERVER, REPREPARE_SAME_LINK, DROP_QUALITY }
internal data class PlaybackWatchdogState(
    val phase: WatchdogPhase = WatchdogPhase.IDLE,
    val phaseStartedAtMs: Long = 0L,
    val linkKey: String = "",
    val resolveDeadlineMs: Long = 20_000L,
    val lastPositionMs: Long = -1L,
    val lastProgressAtMs: Long = 0L,
    val firstFrameRendered: Boolean = false,
    val decoderFallbackTried: Boolean = false,
    val actionInFlight: Boolean = false,
    val lastEvaluateAtMs: Long = 0L,
    // 1.23.35 accumulated no-advance budget: drip
    // advance/rebuffer cycles accumulate; only
    // sustained real-rate advance (>=5s) resets.
    val accumulatedStallMs: Long = 0L,
    val sustainedAdvanceMs: Long = 0L,
    val reprepareTried: Boolean = false,
    val qualityDropTried: Boolean = false,
    val hasMaster: Boolean = false,
    val attemptStartedAtMs: Long = -1L,
    val firstFramePositionMs: Long = -1L,
    val advanceProven: Boolean = false,
    val graceUntilMs: Long = 0L
) {
    fun onResolveStart(nowMs: Long, isManualSingleTap: Boolean) = copy(
        phase = WatchdogPhase.RESOLVING, phaseStartedAtMs = nowMs,
        // One 20s attempt clock incl. prepare.
        resolveDeadlineMs = 20_000L,
        attemptStartedAtMs = nowMs,
        accumulatedStallMs = 0L, sustainedAdvanceMs = 0L,
        reprepareTried = false, qualityDropTried = false,
        advanceProven = false,
        firstFrameRendered = false, decoderFallbackTried = false, actionInFlight = false)
    fun onPrepare(nowMs: Long, linkKey: String, hasMaster: Boolean = false): PlaybackWatchdogState =
        if (linkKey == this.linkKey && phase != WatchdogPhase.IDLE &&
            phase != WatchdogPhase.TERMINAL_FAILED) {
            copy(actionInFlight = false, hasMaster = hasMaster || this.hasMaster)
        } else copy(phase = WatchdogPhase.PREPARING_FIRST_FRAME,
            phaseStartedAtMs = nowMs, linkKey = linkKey,
            lastPositionMs = -1L, lastProgressAtMs = nowMs,
            firstFrameRendered = false, decoderFallbackTried = false,
            actionInFlight = false, hasMaster = hasMaster,
            accumulatedStallMs = 0L, sustainedAdvanceMs = 0L,
            reprepareTried = false, qualityDropTried = false,
            advanceProven = false,
            attemptStartedAtMs = if (attemptStartedAtMs >= 0L &&
                nowMs - attemptStartedAtMs < 20_000L) attemptStartedAtMs else nowMs)
    fun onFirstFrame(nowMs: Long, positionMs: Long) = copy(
        phase = WatchdogPhase.PLAYING, phaseStartedAtMs = nowMs,
        firstFrameRendered = true, lastPositionMs = positionMs,
        firstFramePositionMs = positionMs,
        lastProgressAtMs = nowMs, actionInFlight = false)
    fun evaluate(nowMs: Long, playing: Boolean, buffering: Boolean,
        positionMs: Long, paused: Boolean, defer: Boolean,
        explicitUserPaused: Boolean = false,
        playbackSpeed: Float = 1f,
        isLive: Boolean = false
    ): Pair<PlaybackWatchdogState, WatchdogAction> {
        if (actionInFlight) return copy(lastEvaluateAtMs = nowMs) to WatchdogAction.NONE
        // Honour intent (1.23.36): explicit pause,
        // system/audio-focus pause (!playing), ended/
        // idle/error/resume hold (defer) never
        // accumulate stall and never force-resume.
        // Prompts/doors/sheets while playWhenReady
        // stays true still do not freeze it.
        if (explicitUserPaused ||
            ((paused || !playing) &&
                (phase == WatchdogPhase.PLAYING ||
                    phase == WatchdogPhase.REBUFFERING))) {
            val shift = if (lastEvaluateAtMs > 0L) nowMs - lastEvaluateAtMs else 0L
            return copy(
                phaseStartedAtMs = phaseStartedAtMs + shift,
                lastProgressAtMs = lastProgressAtMs + shift,
                attemptStartedAtMs = if (attemptStartedAtMs >= 0L) attemptStartedAtMs + shift else -1L,
                lastEvaluateAtMs = nowMs) to WatchdogAction.NONE
        }
        val wallDelta = if (lastEvaluateAtMs > 0L)
            (nowMs - lastEvaluateAtMs).coerceIn(0L, 2_000L) else 0L
        var st = copy(lastEvaluateAtMs = nowMs)
        val posDelta = if (lastPositionMs >= 0L) positionMs - lastPositionMs else 0L
        // Seek / ad / live discontinuity (1.23.36): a
        // jump far beyond wall-clock*speed (either
        // direction) is a new position, not advance
        // proof and not a stall. Rebase, keep budget.
        val speed = playbackSpeed.coerceIn(0.25f, 4f)
        val expectedDelta = (wallDelta * speed).toLong()
        val discontinuity = lastPositionMs >= 0L && wallDelta > 0L &&
            (posDelta < -250L || posDelta > expectedDelta + 4_000L)
        if (discontinuity &&
            (phase == WatchdogPhase.PLAYING ||
                phase == WatchdogPhase.REBUFFERING)) {
            return copy(lastEvaluateAtMs = nowMs,
                lastPositionMs = positionMs,
                lastProgressAtMs = nowMs,
                graceUntilMs = nowMs + 3_000L,
                sustainedAdvanceMs = 0L) to WatchdogAction.NONE
        }
        // Speed-aware real rate: 0.5x advancing 500ms
        // per wall second is healthy, not drip.
        val realAdvance = posDelta >= 125L &&
            (wallDelta == 0L ||
                posDelta * 5 >= expectedDelta * 4)
        if (realAdvance) {
            val sustained = sustainedAdvanceMs + wallDelta
            st = st.copy(lastPositionMs = positionMs, lastProgressAtMs = nowMs,
                sustainedAdvanceMs = sustained,
                accumulatedStallMs = if (sustained >= 5_000L) 0L else accumulatedStallMs,
                advanceProven = advanceProven ||
                    (firstFramePositionMs >= 0L &&
                        positionMs - firstFramePositionMs >= 4_000L))
            if (phase == WatchdogPhase.REBUFFERING && !buffering) {
                st = st.copy(phase = WatchdogPhase.PLAYING, phaseStartedAtMs = nowMs)
            }
            if (firstFrameRendered || phase == WatchdogPhase.PLAYING ||
                phase == WatchdogPhase.REBUFFERING) {
                // Trickle below real rate still falls
                // through to the accumulated budget.
                if (st.accumulatedStallMs < 12_000L) return st to WatchdogAction.NONE
            }
        } else if (phase == WatchdogPhase.PLAYING ||
            phase == WatchdogPhase.REBUFFERING) {
            // Frozen READY or buffering or drip: all
            // accumulate, none resets.
            st = st.copy(
                accumulatedStallMs = accumulatedStallMs +
                    if (nowMs < graceUntilMs) 0L
                    else wallDelta,
                sustainedAdvanceMs = 0L,
                phase = if (buffering) WatchdogPhase.REBUFFERING else phase)
            if (posDelta > 0L) st = st.copy(lastPositionMs = positionMs)
        }
        val elapsed = nowMs - phaseStartedAtMs
        val noProgress = nowMs - maxOf(lastProgressAtMs, phaseStartedAtMs)
        val attemptElapsed = if (attemptStartedAtMs >= 0L) nowMs - attemptStartedAtMs else elapsed
        return when (phase) {
            WatchdogPhase.RESOLVING ->
                if (elapsed >= resolveDeadlineMs)
                    st.copy(actionInFlight = true) to WatchdogAction.CANCEL_RESOLVE_AND_FAILOVER
                else st to WatchdogAction.NONE
            WatchdogPhase.PREPARING_FIRST_FRAME -> when {
                !firstFrameRendered && attemptElapsed >= 20_000L ->
                    st.copy(actionInFlight = true) to WatchdogAction.FAILOVER_NEXT_SERVER
                !firstFrameRendered && positionMs > 0 && elapsed >= 15_000L ->
                    st.copy(actionInFlight = true) to WatchdogAction.FAILOVER_NEXT_SERVER
                !firstFrameRendered && positionMs > 0 && elapsed >= 10_000L && !decoderFallbackTried ->
                    st.copy(decoderFallbackTried = true) to WatchdogAction.TRY_DECODER_FALLBACK_KEEP_CLOCK
                noProgress >= 10_000L ->
                    st.copy(actionInFlight = true) to WatchdogAction.FAILOVER_NEXT_SERVER
                else -> st to WatchdogAction.NONE
            }
            WatchdogPhase.PLAYING, WatchdogPhase.REBUFFERING -> when {
                st.accumulatedStallMs >= 12_000L ->
                    st.copy(actionInFlight = true) to WatchdogAction.FAILOVER_NEXT_SERVER
                st.accumulatedStallMs >= 9_000L && hasMaster && !qualityDropTried ->
                    st.copy(qualityDropTried = true) to WatchdogAction.DROP_QUALITY
                st.accumulatedStallMs >= 6_000L && !reprepareTried ->
                    st.copy(reprepareTried = true) to WatchdogAction.REPREPARE_SAME_LINK
                else -> st to WatchdogAction.NONE
            }
            else -> st to WatchdogAction.NONE
        }
    }
}

/**
 * Source-door matcher notes (1.22.54 Patch 1): NEVER
 * an all-source fan-out during loading. Deferred
 * until no manual resolve is active (playback stable
 * / loading done), capped at 3 concurrent, 20s each,
 * and stops starting new matches the moment a play/
 * switch resolve begins. Details->Player answers ride
 * TitleMatcher's cache, so the common road is instant
 * cache hits after the deferral.
 */
internal suspend fun refineSourceOptionsDeferred(
    media: com.xanyme.app.data.Media,
    db: AppDatabase,
    // Patch A: the last-played source is checked first
    // and through its known entry (no title search).
    lastPlayed: com.xanyme.app.data.LastPlayedIdentity? = null,
    apply: (PlayerSourceOption) -> Unit
) {
    // Wait out loading (bounded: a wedged resolve must
    // not queue matcher work forever behind it).
    var waitedMs = 0L
    while (com.xanyme.app.data.ExtensionBridge
            .isManualResolveActive() &&
        waitedMs < 90_000L
    ) {
        kotlinx.coroutines.delay(1_000L)
        waitedMs += 1_000L
    }
    if (com.xanyme.app.data.ExtensionBridge
            .isManualResolveActive()
    ) {
        return
    }
    val gate = kotlinx.coroutines.sync.Semaphore(
        1 /* serial: explicit Source switcher only, no fan-out */
    )
    coroutineScope {
        // Last-played first (Patch A): its note lands
        // first and rides the matcher cache/known entry.
        val enabled = LoadedExtensions.enabled()
        val byId = enabled.associateBy { it.id }
        val orderedSources =
            com.xanyme.app.data.orderLastPlayedFirst(
                enabled.map { it.id }, null,
                lastPlayed?.sourceId
            ).mapNotNull { byId[it] }
        orderedSources.map { source ->
            async {
                gate.acquire()
                try {
                    // Play/switch started: cancel the
                    // remaining fan-out plainly.
                    if (com.xanyme.app.data
                            .ExtensionBridge
                            .isManualResolveActive()
                    ) {
                        return@async
                    }
                    val out = withTimeoutOrNull(
                        com.xanyme.app.data
                            .StreamWalkPolicy
                            .MATCHER_FANOUT_TIMEOUT_MS
                    ) {
                        com.xanyme.app.data.TitleMatcher
                            .match(
                                source, media, db,
                                lastPlayed = lastPlayed
                            )
                    }
                    apply(
                        when (out) {
                            is com.xanyme.app.data
                                .TitleMatcher.Outcome.Found ->
                                PlayerSourceOption(
                                    key = source.id
                                        .toString(),
                                    name = source.name,
                                    note = "Has this anime · " +
                                        "${out.episodes.size} episodes",
                                    available = true
                                )
                            is com.xanyme.app.data
                                .TitleMatcher.Outcome
                                .NotFound ->
                                PlayerSourceOption(
                                    key = source.id
                                        .toString(),
                                    name = source.name,
                                    note = "Doesn't list this anime",
                                    available = false
                                )
                            else -> PlayerSourceOption(
                                key = source.id.toString(),
                                name = source.name,
                                note = "Couldn't check — tap to try",
                                available = true
                            )
                        }
                    )
                } finally {
                    gate.release()
                }
            }
        }.awaitAll()
    }
}

/** Next untried link after [from], wrapping to
 * earlier untried links; null when all tried.
 * Failover must try every server before giving up. */
internal fun nextUntriedLinkIndex(
    from: Int,
    count: Int,
    tried: Set<Int>
): Int? {
    if (count <= 0) return null
    for (step in 1..count) {
        val idx = (from + step) % count
        if (idx !in tried) return idx
    }
    return null
}


internal fun heightFromWidth(width: Int): Int = when (width) {
    in 3820..3860 -> 2160
    in 1900..1940 -> 1080
    in 1260..1300 -> 720
    in 840..864 -> 480
    in 620..660 -> 360
    else -> 0
}
