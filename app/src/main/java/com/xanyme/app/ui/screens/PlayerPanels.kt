package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.motionIncoming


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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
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
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VolumeUp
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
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
import com.xanyme.app.ui.components.SubtitlePreviewText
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
// Player panels and chrome
// Owns: external-player dialogs, settings panel rows, TV/phone chrome bars, episodes/sources panels, skip pill, gestures
// Must never break: every control works or speaks plainly, D-pad focus order, no dead/silent buttons
// Sections in this file: external dialogs | sheet tabs +
// door map | PlayerSettingsPanel (tab bodies) | panel rows
// | TV/phone chrome | episodes/sources panels | gestures.
// Deferred split (named, not done here): panel rows +
// sheet tabs into PlayerSheetRows.kt once this UI is
// phone/TV-proved — moving them mid-redesign is the
// giant risky rewrite the owner ruled out.
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

/**
 * External-player dialog (ask every time / did you finish /
 * cannot hand off): the resume prompt's overlay shape — dim
 * full screen, episode title, plain message, big focusable
 * choices, primary takes first focus on TV. Back answers
 * [onBack], same as the visible Back door.
 */
@Composable
internal fun ExternalPlayerDialog(
    isTv: Boolean,
    title: String,
    message: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String?,
    onSecondary: (() -> Unit)?,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .motionIncoming("external-dialog", isTv)
            .background(Color.Black.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(48.dp)
                .fillMaxWidth(0.8f)
        ) {
            Text(
                title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = androidx.compose.ui.text.font
                    .FontWeight.Medium
            )
            Text(
                message,
                color = Color(0xFFCCCCCC),
                fontSize = 16.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
                    .fillMaxWidth()
            )
            Button(
                onClick = onPrimary,
                colors = ButtonDefaults.buttonColors(
                    containerColor =
                        MaterialTheme.colorScheme.primary,
                    contentColor =
                        MaterialTheme.colorScheme.onPrimary
                ),
                shape = androidx.compose.foundation.shape
                    .RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(56.dp)
                    .then(
                        if (isTv) {
                            Modifier.tvClaimFocusUntilDelivered(true)
                        } else {
                            Modifier
                        }
                    )
                    .tvFocus(
                        isTv,
                        androidx.compose.foundation.shape
                            .RoundedCornerShape(12.dp),
                        focusedScale = 1.05f,
                        ringColor =
                            MaterialTheme.colorScheme.onPrimary
                    )
            ) {
                Text(
                    primaryLabel,
                    fontSize = 18.sp,
                    fontWeight = androidx.compose.ui.text.font
                        .FontWeight.Bold
                )
            }
            if (secondaryLabel != null && onSecondary != null) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onSecondary,
                    shape = androidx.compose.foundation.shape
                        .RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(56.dp)
                        .tvFocus(
                            isTv,
                            androidx.compose.foundation.shape
                                .RoundedCornerShape(12.dp),
                            focusedScale = 1.05f
                        )
                ) {
                    Text(
                        secondaryLabel,
                        fontSize = 18.sp,
                        color = Color.White
                    )
                }
            }
            TextButton(shape = RoundedCornerShape(12.dp), onClick = onBack) {
                Text(
                    "Back",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 16.sp
                )
            }
        }
    }
}

/**
 * "Play with" picker (row 192, remembered-player round):
 * the other players that can take this episode, as big
 * rows — known video players first under "Players", every
 * other handler (JioPhotos — it can play videos — and
 * other gallery/photo apps) under "Other apps", never
 * hidden; stock gallery/video packages are not offered
 * for HLS. On an HLS stream the Other apps rows say
 * plainly they may not play it. First row claims focus
 * on TV, Up/Down walks, OK/tap opens that player
 * explicitly; Back / "Watch in Xanyme" cancels.
 * Replaces the system chooser on both faces: unreliable
 * D-pad surface on TV, and its phone pick could never be
 * remembered.
 */
@Composable
internal fun ExternalPlayerPickerDialog(
    choices: List<ExternalPlayer.PlayerChoice>,
    isTv: Boolean = true,
    isHls: Boolean = false,
    onPick: (ExternalPlayer.PlayerChoice) -> Unit,
    onCancel: () -> Unit
) {
    BackHandler { onCancel() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .motionIncoming("external-picker", isTv)
            .background(Color.Black.copy(alpha = 0.82f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(32.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            Text(
                "Play with",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = androidx.compose.ui.text.font
                    .FontWeight.Bold
            )
            Text(
                "Choose the player for this episode.",
                color = Color(0xFFCCCCCC),
                fontSize = 16.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 20.dp)
            )
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                var lastKnown: Boolean? = null
                choices.forEachIndexed { index, choice ->
                    if (choice.known != lastKnown) {
                        lastKnown = choice.known
                        Text(
                            if (choice.known) {
                                "PLAYERS"
                            } else {
                                "OTHER APPS"
                            },
                            color = Color(0xFFAAAAAA),
                            fontSize = 13.sp,
                            fontWeight = androidx.compose.ui.text
                                .font.FontWeight.Bold,
                            modifier = Modifier.padding(
                                top = if (index == 0) 0.dp else 16.dp,
                                bottom = 8.dp
                            )
                        )
                    } else if (index > 0) {
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    OutlinedButton(
                        onClick = { onPick(choice) },
                        shape = androidx.compose.foundation.shape
                            .RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .then(
                                if (index == 0) {
                                    Modifier
                                        .tvClaimFocusUntilDelivered(isTv)
                                } else {
                                    Modifier
                                }
                            )
                            .tvFocus(
                                isTv,
                                androidx.compose.foundation.shape
                                    .RoundedCornerShape(12.dp),
                                focusedScale = 1.03f
                            )
                    ) {
                        Column(
                            horizontalAlignment =
                                Alignment.CenterHorizontally
                        ) {
                            Text(
                                choice.label,
                                fontSize = 18.sp,
                                color = Color.White
                            )
                            if (!choice.known && isHls) {
                                Text(
                                    "May not play this stream type",
                                    fontSize = 13.sp,
                                    color = Color(0xFFCCCCCC)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            TextButton(
                onClick = onCancel,
                modifier = Modifier.tvFocus(
                    isTv,
                    androidx.compose.foundation.shape
                        .RoundedCornerShape(12.dp),
                    focusedScale = 1.05f
                )
            ) {
                Text(
                    "Watch in Xanyme",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 16.sp
                )
            }
        }
    }
}


/**
 * Every door opens the SAME player-settings sheet
 * with SIX tabs (REA deep study §9, owner proof:
 * customize options were split across Server/Speed
 * and the gear had no home of its own):
 * Audio | Subs | Quality | Speed | Server | Player.
 * The gear (null / unknown) lands on Player — every
 * customize row lives there (playback, skip & next,
 * episode & screen, volume/boost). Speed carries
 * speed only, Server carries source + servers only,
 * Audio carries audio tracks only. A quick door
 * lands on its own tab; nothing is lost, each row
 * moved to the one tab its job belongs to.
 */
internal fun normalizePlayerSheetDoor(door: String?): String =
    when (door) {
        "audio", "subs", "quality", "speed", "server",
        "player" -> door
        else -> "player"
    }

internal fun playerSheetSectionsForDoor(
    door: String?
): List<String> = when (normalizePlayerSheetDoor(door)) {
    "audio" -> listOf("audio")
    "subs" -> listOf("subs", "sublook")
    "quality" -> listOf("quality")
    "speed" -> listOf("speed")
    "server" -> listOf("server")
    else -> listOf(
        "playback", "skipnext", "episode", "more",
        "audiolook"
    )
}

/** Six equal tabs, switcher order (REA §9). Local to
 *  the panel: the five-tab list in PlayerLogic is
 *  superseded here, never edited from this file. */
internal val PLAYER_SHEET_TABS = listOf(
    "audio" to "Audio",
    "subs" to "Subs",
    "quality" to "Quality",
    "speed" to "Speed",
    "server" to "Server",
    "player" to "Player"
)

/**
 * Plain words for a failed server, shown at its row.
 * Technical link-shape wording ("format not
 * recognised", "player can't use this link") is never
 * a dead end for the viewer: it reads as the plain
 * truth — the server didn't answer — and the row
 * always offers trying that same server again.
 */
internal fun plainServerFailureReason(reason: String?): String {
    val r = reason?.trim().orEmpty()
    if (r.isBlank()) return "Didn't answer"
    val low = r.lowercase()
    return when {
        "403" in low || "blocked" in low || "forbidden" in low ->
            "This server blocked the request"
        "timed out" in low || "timeout" in low ->
            "This server took too long to answer"
        "404" in low || "not found" in low ->
            "This server didn't have this episode"
        "recognised" in low || "recognized" in low ||
            "format" in low || "can't use" in low ||
            "cannot use" in low || "unsupported" in low ||
            "parse" in low || "extractor" in low ||
            "exception" in low || "http" in low ||
            "link" in low || "null" in low ->
            "Didn't answer this time"
        else -> r.trimEnd('.')
    }
}

/**
 * Segmented sliding-pill tabs — Six EQUAL tabs
 * (Audio / Subs / Quality / Speed / Server / Player)
 * on BOTH
 * faces, gear included. One pill track, the filled
 * pill slides to the picked tab; TV tabs are real
 * D-pad stops (Up from the rows reaches them, Left /
 * Right walks them, OK opens that tab).
 */
@Composable
internal fun PlayerSheetSwitcher(
    door: String?,
    isTv: Boolean,
    floating: Boolean,
    onDoor: (String) -> Unit
) {
    val icons = mapOf(
        "audio" to Icons.Filled.Audiotrack,
        "subs" to Icons.Filled.Subtitles,
        "quality" to Icons.Filled.HighQuality,
        "speed" to Icons.Filled.Speed,
        "server" to Icons.Filled.SwapHoriz,
        "player" to Icons.Filled.Settings
    )
    val selectedDoor = normalizePlayerSheetDoor(door)
    val selectedIndex = PLAYER_SHEET_TABS
        .indexOfFirst { it.first == selectedDoor }
        .coerceAtLeast(0)
    val pillFill = AccentStore.current.color.takeIf {
        !com.xanyme.app.ui.theme.AppearanceStore.materialYou
    } ?: Color.White
    val pillLum = 0.299f * pillFill.red +
        0.587f * pillFill.green + 0.114f * pillFill.blue
    val onPill = if (pillLum > 0.55f) {
        Color(0xFF0B0B10)
    } else {
        Color.White
    }
    val tabHeight = if (isTv) du(50f) else 54.dp
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                com.xanyme.app.ui.theme
                    .PlayerOverlayColors.PillBg
            )
            .border(
                1.dp,
                com.xanyme.app.ui.theme
                    .PlayerOverlayColors.PillBorder,
                RoundedCornerShape(20.dp)
            )
            .padding(4.dp)
    ) {
        val tabWidth = maxWidth / PLAYER_SHEET_TABS.size
        val indicatorX by animateDpAsState(
            targetValue = tabWidth * selectedIndex,
            animationSpec = tween(240),
            label = "playerSheetPill"
        )
        Box(
            modifier = Modifier
                .offset(x = indicatorX)
                .width(tabWidth)
                .height(tabHeight)
                .clip(RoundedCornerShape(16.dp))
                .background(pillFill)
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            for ((key, label) in PLAYER_SHEET_TABS) {
                val selected = selectedDoor == key
                val content = if (selected) {
                    onPill
                } else {
                    Color.White.copy(alpha = 0.82f)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(tabHeight)
                        .clip(RoundedCornerShape(16.dp))
                        .tvFocus(
                            isTv,
                            RoundedCornerShape(16.dp),
                            ringColor = if (selected) {
                                onPill
                            } else {
                                null
                            }
                        )
                        .clickable { onDoor(key) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment =
                        Alignment.CenterHorizontally,
                    verticalArrangement =
                        androidx.compose.foundation.layout
                            .Arrangement.Center
                ) {
                    Icon(
                        icons[key] ?: Icons.Filled.Settings,
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(
                            if (isTv) du(20f) else 20.dp
                        )
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        label,
                        color = content,
                        fontSize = if (isTv) su(13f) else 12.sp,
                        fontWeight =
                            androidx.compose.ui.text.font
                                .FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Step 3 speed toggle group (phone sheet). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSpeedSegmented(
    choices: List<Float>,
    speed: Float,
    onSpeed: (Float) -> Unit
) {
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        choices.forEachIndexed { index, sp ->
            SegmentedButton(
                selected = speed == sp,
                onClick = { onSpeed(sp) },
                icon = {},
                shape = SegmentedButtonDefaults.itemShape(
                    index = index, count = choices.size
                ),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor =
                        AccentStore.current.color,
                    activeContentColor = AccentStore.onColor,
                    inactiveContainerColor =
                        Color.White.copy(alpha = 0.06f),
                    inactiveContentColor = Color.White,
                    activeBorderColor =
                        AccentStore.current.color,
                    inactiveBorderColor =
                        Color.White.copy(alpha = 0.18f)
                )
            ) {
                Text(
                    if (sp == 1f) "1×" else "${sp}×",
                    fontSize = 15.sp,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Volume-boost pills, one row both faces: the choices
 * and labels come from the one shared list
 * (PlayerPrefs.BOOST_CHOICES_MB + volumeBoostLabel) —
 * the Audio sheet's old hand-written pills topped out
 * at +9 dB while the gear list offered +10 dB, so the
 * same setting read as two different ladders. Phone
 * renders this BEFORE the audio tracks (below the fold
 * it was undiscoverable); TV keeps its after-tracks
 * position so the D-pad walk is unchanged.
 */
@Composable
internal fun BoostPillRow(
    isTv: Boolean,
    boostMb: Int,
    onBoost: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement =
            androidx.compose.foundation.layout.Arrangement
                .spacedBy(8.dp)
    ) {
        PlayerPrefs.BOOST_CHOICES_MB.forEach { gainMb ->
            val active = boostMb == gainMb
            com.xanyme.app.ui.components.XanymeBadgePill(
                label = volumeBoostLabel(gainMb),
                isTv = isTv,
                containerColor = if (active) {
                    AccentStore.current.color
                } else {
                    com.xanyme.app.ui.theme
                        .PlayerOverlayColors.PillBg
                },
                contentColor = if (active) {
                    AccentStore.onColor
                } else {
                    Color.White.copy(alpha = 0.88f)
                },
                borderColor = if (active) {
                    null
                } else {
                    com.xanyme.app.ui.theme
                        .PlayerOverlayColors.PillBorder
                },
                modifier = Modifier
                    .weight(1f)
                    .height(if (isTv) 42.dp else 48.dp)
                    .tvFocus(
                        isTv,
                        RoundedCornerShape(percent = 50),
                        // Active pill is accent-filled:
                        // ring in the on-accent ink so TV
                        // focus stays visible on the fill
                        // (Common.kt accent-filled rule);
                        // inactive keeps the default ring.
                        ringColor = if (active) {
                            AccentStore.onColor
                        } else {
                            null
                        }
                    )
                    .clickable { onBoost(gainMb) }
            )
        }
    }
}

/**
 * Player settings — Option A Clean List (1.22.6, owner pick).
 * ONE grouped list, same groups/rows/order on phone and TV:
 * This episode / Subtitles / Audio / Playback / Skip & next /
 * More. Big rows, label left, current value right, chevron or
 * switch. TV is the side-panel version of the same list:
 * D-pad navigable, focus = solid white row + black text +
 * halo ring, panel traps focus, Back returns to the player
 * controls. Every door — gear included, both faces — opens the
 * same tabbed sheet (Audio / Subs / Quality / Speed /
 * Server / Player) on its own tab; customize groups
 * live in Player, never split across Server/Speed;
 * live as grouped cards inside their tab.
 * Every row is wired to a real consumer in PlayerCore; rows
 * with no honest consumer (audio delay) have no row and are
 * named deferred in the build log.
 */
@OptIn(
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    ExperimentalMaterial3Api::class
)
@Composable
internal fun PlayerSettingsPanel(
    isTv: Boolean,
    episodeLabel: String = "",
    currentAudioLabel: String,
    currentSubLabel: String,
    autoSubLabel: String = "Source default",
    tracksReady: Boolean = true,
    hasPrev: Boolean,
    onPrevEpisode: () -> Unit,
    // Step 2 typed rows (no parallel string lists).
    qualityRows: List<com.xanyme.app.data.StreamEngine.QualityPanelRow>,
    // Server group + resolution per row, and the row's
    // original link index (exact duplicates already
    // collapsed by the caller, row 126).
    // The viewer's server-type preference orders the
    // Quality groups (hard first by default — owner rule).
    qualityPreferredType: String = "hard",
    // The show's saved manual server leads its section.
    qualityPreferredServer: String = "",
    // Preferred/remembered audio (or sub) language:
    // its servers lead inside their Sub/Dub section,
    // plain Japanese/English/etc first-class.
    qualityPreferredLanguage: String = "",
    qualityPreferredResolution: Int = 1080,
    // Plain reason per failed server, keyed by its
    // row label/name: DIDN'T ANSWER rows say why.
    qualityDroppedReasons: Map<String, String> = emptyMap(),
    // Union identity (serving source + episode): a
    // source switch starts a fresh Quality union, the
    // old source's servers never ride into the new
    // source's panel.
    qualityUnionKey: String = "",
    // No dropped-servers paragraph (REA §5): failed
    // servers are tappable rows under DIDN'T ANSWER,
    // never a joined note naming them all again.
    qualityDroppedServers: List<String> = emptyList(),
    // Pending/skipped servers, tappable: a hand pick
    // extracts exactly that server and plays it.
    qualityPendingServers: List<String> = emptyList(),
    qualityPendingBusy: String? = null,
    onPendingServer: (String) -> Unit = {},
    currentQuality: Int,
    onQuality: (Int) -> Unit,
    // Resolution variants of the PLAYING stream (HLS master
    // variants inside one server link — Tadka/ToonPlay
    // shape). Auto (height 0) is the adaptive-best default;
    // a height pins that variant. One/zero options render
    // the plain only-quality note, never invented rows.
    variantOptions: List<VideoVariantOption> = emptyList(),
    variantManualHeight: Int = 0,
    onVariant: (Int) -> Unit = {},
    audioOptions: List<TrackOption>,
    onAudio: (TrackOption) -> Unit,
    subtitleOptions: List<TrackOption>,
    // What this server IS (1.22.16), so the empty-subtitle
    // note can tell built-in hard subs from a server that
    // carries none: the effective type ("hard"/"soft"/
    // "dub"/""; "local" for a downloaded file, which has
    // no Quality servers) — the one truth the player note
    // and Diagnostics read — plus whether subtitle files
    // were stated, so given-but-not-loaded is never
    // reported as carries-none (local files included).
    hardSubbed: Boolean = false,
    currentSubType: String = "",
    hasSubtitleFiles: Boolean = false,
    // Borrowed subtitle files (1.22.41): named honestly
    // in the Subtitles section; timing may differ.
    borrowedSubtitlesFrom: String = "",
    // Compact resolution · codec · fps · bitrate · audio pill
    // derived from Media3's selected formats.
    streamInfoSummary: String = "",
    // Honest summaries of device-unsupported audio/text tracks
    // so they are never silently hidden.
    unsupportedAudioNote: String = "",
    unsupportedSubtitleNote: String = "",
    // Toggleable live Stats for Nerds HUD overlay.
    statsHud: Boolean = false,
    onStatsHud: (Boolean) -> Unit = {},
    subtitleMode: String,
    onSubtitleMode: (String) -> Unit,
    secondarySubtitleLabel: String = "Off",
    onCycleSecondarySubtitle: () -> Unit = {},
    onSubtitle: (TrackOption) -> Unit,
    subSize: Int,
    onSubSize: (Int) -> Unit,
    subPos: Int,
    onSubPos: (Int) -> Unit,
    speed: Float,
    onSpeed: (Float) -> Unit,
    resizePref: Int,
    onResize: (Int) -> Unit,
    // Quick door section: "audio" / "subs" / "quality" shows
    // only that section; null (gear) shows the full list.
    initialExpanded: String? = null,
    // Phone switcher door changes (gate P1-4): the
    // panel owns the door, but the screen must hear
    // Quality/Server tab taps to upgrade the drain
    // and refresh pending rows — settingsSection
    // alone never changed on a tab tap.
    onDoorChanged: (String) -> Unit = {},
    onDismiss: () -> Unit,
    sourceName: String? = null,
    canSwitchSource: Boolean = false,
    onSwitchSource: () -> Unit = {},
    volumeLevel: Float = 1f,
    onVolume: (Float) -> Unit = {},
    skipAmountSec: Int = PlayerPrefs.SKIP_AMOUNT_DEFAULT_SEC,
    onSkipAmount: (Int) -> Unit = {},
    sleepSelection: Int = 0,
    onSleep: (Int) -> Unit = {},
    autoSkipOp: Boolean = false,
    onAutoSkipOp: (Boolean) -> Unit = {},
    autoSkipEd: Boolean = false,
    onAutoSkipEd: (Boolean) -> Unit = {},
    // Patch F3: skip mode + time display rows.
    skipMode: String = PlayerPrefs.SKIP_MODE_BUTTON,
    onSkipMode: (String) -> Unit = {},
    timeDisplay: String = PlayerPrefs.TIME_ELAPSED_TOTAL,
    onTimeDisplay: (String) -> Unit = {},
    onPictureInPicture: (() -> Unit)? = null,
    autoplayNext: Boolean = true,
    onAutoplayNext: (Boolean) -> Unit = {},
    subDelayMs: Int = 0,
    onSubDelay: (Int) -> Unit = {},
    subDelayRemember: Boolean = false,
    onSubDelayRemember: (Boolean) -> Unit = {},
    // Patch D: subtitle preset (Hard default / Boxed /
    // Shadow) replaces the old background row, and the
    // player background (Black default / Ambient /
    // Poster) sits beside Screen fit so the sides can
    // change live while watching, both faces.
    subPreset: Int = 0,
    onSubColor: (String) -> Unit = {},
    onSubPreset: (Int) -> Unit = {},
    playerBackground: Int = 0,
    onPlayerBackground: (Int) -> Unit = {},
    boostMb: Int = 0,
    onBoost: (Int) -> Unit = {},
    brightness: Int = -1,
    onBrightness: (Int) -> Unit = {},
    decoderSoftware: Boolean = false,
    onDecoder: (Boolean) -> Unit = {},
    backgroundPlay: Boolean = true,
    onBackgroundPlay: (Boolean) -> Unit = {},
    // Patch C touch gestures (phone only): rows render
    // only on the phone face; TV never sees or reads
    // them. Defaults ride PlayerPrefs (swipe brightness
    // + volume on, seek-swipe off).
    swipeBrightness: Boolean = PlayerPrefs.SWIPE_BRIGHTNESS_DEFAULT,
    onSwipeBrightness: (Boolean) -> Unit = {},
    swipeVolume: Boolean = PlayerPrefs.SWIPE_VOLUME_DEFAULT,
    onSwipeVolume: (Boolean) -> Unit = {},
    seekSwipe: Boolean = PlayerPrefs.SEEK_SWIPE_DEFAULT,
    onSeekSwipe: (Boolean) -> Unit = {},
    onLockScreen: (() -> Unit)? = null,
    fullScreen: Boolean = false,
    onToggleFullScreen: (() -> Unit)? = null,
    onDownloadEpisode: (() -> Unit)? = null,
    onExternalPlayer: (() -> Unit)? = null,
    onEpisodeList: (() -> Unit)? = null,
    onRestartEpisode: (() -> Unit)? = null,
    exiting: Boolean = false,
    onActivity: () -> Unit = {}
) {
    // Locked Quality section: later discovery updates
    // badges/details only, never drops rows under D-pad/finger.
    // Composite key prevents a new server/group/resolution at
    // a reused linkIndex from being shadowed by an older row.
    fun qualityRowIdentity(
        row: com.xanyme.app.data.StreamEngine.QualityPanelRow
    ): String = com.xanyme.app.data.StreamEngine
        .qualityContentId(row)
    val lockedQuality = remember(
        episodeLabel, initialExpanded, qualityUnionKey
    ) {
        com.xanyme.app.data.StreamEngine.LockedQualitySection(
            qualityRows,
            ::qualityRowIdentity
        )
    }
    val effectiveQualityRows = remember(lockedQuality, qualityRows) {
        if (lockedQuality.rowCount == 0 && qualityRows.isNotEmpty()) {
            lockedQuality.reopen(qualityRows)
        }
        lockedQuality.onLaterDiscovery(
            qualityRows,
            qualityRows.associate { qualityRowIdentity(it) to it.badge }
        )
    }
    // Typed rows unpacked once per list change; rendering unchanged.
    val qualities = remember(effectiveQualityRows) { effectiveQualityRows.map { it.label } }
    val qualityGroups = remember(effectiveQualityRows) { effectiveQualityRows.map { it.group } }
    val qualityDetails = remember(effectiveQualityRows) { effectiveQualityRows.map { it.detail } }
    val qualityServers = remember(effectiveQualityRows) { effectiveQualityRows.map { it.server } }
    val qualityLanguages = remember(effectiveQualityRows) { effectiveQualityRows.map { it.language } }
    val qualityResolutions = remember(effectiveQualityRows) { effectiveQualityRows.map { it.resolution } }
    val qualityIndices = remember(effectiveQualityRows) { effectiveQualityRows.map { it.linkIndex } }
    // Same server across the pending/failed lists:
    // exact label, or one side carrying the plain
    // language the other side's raw name lacks
    // ("AniDB · Japanese" vs "AniDB"), or the same
    // whole-name key (language included, so Japanese
    // and English rows never merge). The bare-vs-
    // suffixed arm is a NAME match only: hiding a
    // pending row or resolving a dropped row's retry
    // also needs [serverLanguagesAgree], so a bare
    // row of other/unknown language never merges a
    // language-stated row into itself.
    fun sameServerRow(a: String, b: String): Boolean {
        if (a.equals(b, ignoreCase = true)) return true
        // Display suffixes are not identity (gate
        // P1-7): "AniDB (2)" vs "AniDB #456" vs
        // "AniDB · cdn.example.com" match by stripped
        // whole-name key, language included.
        val policy = com.xanyme.app.data.StreamWalkPolicy
        val strippedA = policy.stripServerDisplaySuffix(a)
        val strippedB = policy.stripServerDisplaySuffix(b)
        if (strippedA.startsWith(
                "$strippedB ·", ignoreCase = true
            ) ||
            strippedB.startsWith(
                "$strippedA ·", ignoreCase = true
            )
        ) {
            return true
        }
        val keyA = policy.serverRowMatchKey(a)
        return keyA.isNotBlank() && keyA ==
            policy.serverRowMatchKey(b)
    }
    // Language agreement for server-row identity
    // (reviewer P2): stated languages must agree
    // before one row may hide or stand in for
    // another. Both unstated agrees (bare vs bare);
    // one side unstated never agrees with a stated
    // language — a bare "AniDB" dropped/working row
    // is other/unknown language, not proof the
    // "AniDB · Japanese" pending row answered or
    // failed. A multi-language row agrees with a
    // row stating one of its languages.
    fun serverLanguagesAgree(
        langsA: List<String>,
        langsB: List<String>
    ): Boolean =
        if (langsA.isEmpty() || langsB.isEmpty()) {
            langsA.isEmpty() && langsB.isEmpty()
        } else {
            langsA.containsAll(langsB) ||
                langsB.containsAll(langsA)
        }
    fun serverLanguagesAgree(a: String, b: String): Boolean =
        com.xanyme.app.data.StreamWalkPolicy
            .serverLanguagesAgree(a, b)
    fun droppedReasonFor(name: String): String? =
        qualityDroppedReasons.entries.firstOrNull {
            sameServerRow(it.key, name)
        }?.value?.takeIf { it.isNotBlank() }
    // Keep failed servers retryable under "DIDN'T ANSWER" without
    // showing the exact same server a second time under "NOT TRIED YET".
    val untriedPendingServers = remember(
        qualityPendingServers, qualityDroppedServers,
        effectiveQualityRows
    ) {
        // A pending server that answered is a working
        // row now — it leaves NOT TRIED YET (the union
        // list itself never shrinks, but showing it in
        // both places is a duplicate, not retention).
        // Language-aware: Japanese pending never hides
        // behind the same server's English — or bare,
        // language-unstated — working row, and a bare
        // pending row never hides behind a language-
        // stated working row either.
        fun alreadyWorking(pending: String): Boolean =
            effectiveQualityRows.any { row ->
                val server = row.server.trim()
                    .ifBlank { "Server" }
                val rowLangs = com.xanyme.app.data
                    .StreamWalkPolicy
                    .statedLanguages(
                        row.group + " " + row.language +
                            " " + row.detail + " " + server
                    )
                val pendingLangs = com.xanyme.app.data
                    .StreamWalkPolicy
                    .statedLanguages(pending)
                serverLanguagesAgree(
                    pendingLangs, rowLangs
                ) && sameServerRow(pending, server)
            }
        // Count-aware (gate P1-7): only the pending
        // row each dropped row's retry actually
        // resolves is hidden under DIDN'T ANSWER; a
        // second same-named pending server with no
        // dropped twin stays under NOT TRIED YET.
        val retryPicks = qualityDroppedServers.indices
            .mapNotNull { di ->
                com.xanyme.app.data.StreamWalkPolicy
                    .droppedRetryPick(
                        qualityDroppedServers, di,
                        qualityPendingServers
                    )
            }.toSet()
        qualityPendingServers.filterNot { pending ->
            pending in retryPicks || alreadyWorking(pending)
        }
    }
    // Working servers counted per language group: the
    // same server in Japanese and English is two
    // choices, counted as two.
    val workingServerCount = remember(effectiveQualityRows) {
        effectiveQualityRows
            .map {
                qualityServerKey(
                    it.group, it.server, it.language
                )
            }
            .distinct()
            .size
    }
    val serverStatusSummary = remember(
        workingServerCount,
        untriedPendingServers.size,
        qualityDroppedServers.size
    ) {
        com.xanyme.app.data.Diagnostics.serverStatusSummary(
            workingServerCount,
            untriedPendingServers.size,
            qualityDroppedServers.size
        )
    }
    fun qualityServerOf(pos: Int): String =
        qualityServers.getOrNull(pos)
            ?.takeIf { it.isNotBlank() }
            ?: "Server"
    // Frozen visible order (1.23.16, row 632): the
    // order is settled when the panel opens; drain
    // arrivals APPEND as their own contiguous block and
    // visible rows never move, re-sort or renumber.
    // Initial/arrival sorting is group-contiguous: type
    // section, preferred server, server block together
    // (language inside the row), preferred language
    // inside the block, resolution descending. Language
    // rank never interleaves server groups again.
    val frozenQualityOrder = remember(
        episodeLabel, initialExpanded, qualityUnionKey
    ) {
        com.xanyme.app.data.StreamEngine.FrozenQualityOrder(
            com.xanyme.app.data.StreamEngine
                .qualitySectionOrder(qualityPreferredType)
        )
    }
    val qualityEntries = remember(
        frozenQualityOrder, effectiveQualityRows,
        qualityPreferredType, qualityPreferredServer,
        qualityPreferredLanguage
    ) {
        fun typeRankOf(
            row: com.xanyme.app.data.StreamEngine.QualityPanelRow
        ): Int = subTypeRank(
            when {
                row.group.contains("Hard sub") -> "hard"
                row.group.contains("Soft sub") -> "soft"
                row.group.contains("Sub ·") -> "soft"
                row.group.contains("Dub") -> "dub"
                else -> ""
            },
            qualityPreferredType
        )
        fun preferredServerRank(
            row: com.xanyme.app.data.StreamEngine.QualityPanelRow
        ): Int {
            val preferred = qualityPreferredServer.trim()
            if (preferred.isBlank()) return 1
            val server = row.server.trim()
                .ifBlank { "Server" }
            val serverBase = row.serverBase.trim()
                .ifBlank { server }
            val langPart = if (preferred.startsWith(
                    server, ignoreCase = true
                )
            ) {
                preferred.substring(server.length).trim()
            } else if (preferred.startsWith(
                    serverBase, ignoreCase = true
                )
            ) {
                preferred.substring(serverBase.length).trim()
            } else {
                ""
            }
            val here = server.equals(preferred, true) ||
                serverBase.equals(preferred, true) ||
                (langPart.isNotBlank() &&
                    (row.group.contains(langPart, true) ||
                        row.language.equals(langPart, true) ||
                        langPart.contains(row.language, true) &&
                        row.language.isNotBlank()))
            return if (here) 0 else 1
        }
        // Preferred rank by whole serverBase block: if
        // any language row of the server is preferred,
        // every row of that block ranks together — the
        // block never splits around another server.
        val preferredBases = effectiveQualityRows
            .filter { preferredServerRank(it) == 0 }
            .map {
                it.serverBase.ifBlank { it.server }
                    .lowercase()
            }.toSet()
        fun blockPreferredRank(
            row: com.xanyme.app.data.StreamEngine.QualityPanelRow
        ): Int = if (
            row.serverBase.ifBlank { row.server }
                .lowercase() in preferredBases
        ) 0 else 1
        val comparator = compareBy<
            com.xanyme.app.data.StreamEngine.QualityPanelRow> {
            typeRankOf(it)
        }.thenBy { blockPreferredRank(it) }
            .thenBy {
                it.serverBase.ifBlank { it.server }
                    .lowercase()
            }
            .thenBy {
                com.xanyme.app.data.StreamWalkPolicy
                    .languageRank(
                        it.group + " " + it.server + " " +
                            it.language,
                        listOf(it.detail),
                        qualityPreferredLanguage
                    )
            }
            .thenBy { it.language.lowercase() }
            .thenBy {
                // Preferred quality inside the group
                // only (1080 default / per-show pick).
                kotlin.math.abs(
                    (it.resolution ?: 720) -
                        qualityPreferredResolution
                )
            }
            .thenByDescending { it.resolution ?: 0 }
            .thenBy { qualityRowIdentity(it) }
        val orderedIndices = frozenQualityOrder.update(
            effectiveQualityRows, comparator
        )
        com.xanyme.app.data.StreamEngine.buildQualityEntries(
            orderedIndices.map { effectiveQualityRows[it] },
            orderedIndices
        )
    }
    // Playing row inside the union list: the caller
    // indexes the fresh rows, the union may hold
    // earlier rows too — map by composite identity
    // (with linkIndex fallback) so marker/focus
    // never lands on the wrong server.
    val effectiveCurrentQuality = run {
        val cur = qualityRows.getOrNull(currentQuality)
        val curId = cur?.let(::qualityRowIdentity)
        val byId = if (curId == null) -1 else {
            effectiveQualityRows.indexOfFirst {
                qualityRowIdentity(it) == curId
            }
        }
        val byLink = if (byId >= 0 || cur == null) byId else {
            effectiveQualityRows.indexOfFirst {
                it.linkIndex == cur.linkIndex
            }
        }
        if (byLink >= 0) {
            byLink
        } else {
            currentQuality.coerceIn(
                0,
                (effectiveQualityRows.size - 1).coerceAtLeast(0)
            )
        }
    }
    val hasVariants = variantOptions.size > 1
    // Honest variants: a remembered height this stream
    // does not carry selects nothing — Auto is what is
    // actually playing, and the rows say so.
    val effectiveVariantManualHeight =
        if (variantOptions.any { it.selected }) {
            variantManualHeight
        } else {
            0
        }
    // Single guaranteed focus claimant inside Quality quick door so
    // TV D-pad always lands on a real selectable row.
    val qualityClaimantPos: Int? = when {
        hasVariants -> null
        effectiveCurrentQuality in qualities.indices -> effectiveCurrentQuality
        else -> qualityEntries.firstOrNull {
            it.contentType == "q-row"
        }?.rowIndex
    }
    val focusRestore = remember(
        episodeLabel, initialExpanded, qualityUnionKey
    ) { PanelFocusRestore() }
    val rowGates = remember(
        episodeLabel, initialExpanded, qualityUnionKey
    ) { mutableMapOf<String, FocusGate>() }
    fun gateFor(key: String): FocusGate =
        rowGates.getOrPut(key) { FocusGate() }
    val pendingKey = focusRestore.pendingKey
    LaunchedEffect(pendingKey) {
        val pending = pendingKey ?: return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        if (focusRestore.pendingKey == pending &&
            pending != PanelFocusRestore.HOME_KEY
        ) {
            focusRestore.fallbackHome()
        }
    }
    // Panel-local Back (1.22.12, row 106): registered
    // inside the panel, last, so it wins over core/nav
    // callbacks; disabled while exiting so the linger
    // never eats the next press.
    BackHandler(enabled = !exiting) { onDismiss() }
    // One sheet, every door: the gear (null) lands on
    // Player, a quick door on its tab, and the sliding
    // pill tabs move between Audio / Subs / Quality /
    // Speed / Server / Player without closing — phone
    // and TV
    // alike, playback and focus context stay put.
    var door by remember(initialExpanded) {
        mutableStateOf(normalizePlayerSheetDoor(initialExpanded))
    }
    val sections = playerSheetSectionsForDoor(door)
    // Initial-focus claims fire on open only: after a
    // tab tap focus stays on the tab (TV Left/Right
    // walk), it is never stolen by the new tab's row.
    var doorTouched by remember(initialExpanded) {
        mutableStateOf(false)
    }
    val quick = !doorTouched
    // No classification gate in this sheet: hard / soft /
    // dub is respected in the rows and notes, but the
    // audio and subtitle choices themselves are shown
    // for EVERY server — Off/Auto and every real track
    // the source gave are never hidden by type.
    // In the full list one section unfolds at a time; a quick
    // door starts with its section already open.
    // Patch 5 sweep: a dropped-server row was a
    // focusable row whose tap did literally nothing.
    // Tapping one now says plainly, at the row, that
    // it cannot play and where the working servers are.
    var droppedTapName by remember {
        mutableStateOf<String?>(null)
    }
    // Failed / not-tried servers sit collapsed in one
    // plain row below the working servers (owner:
    // Quality failed clutter) — one tap opens them,
    // every row still tappable to try that server.
    // With no working server at all they start open:
    // the retry rows are then the only choices.
    var showOtherServers by remember(door) {
        mutableStateOf(
            effectiveQualityRows.isEmpty() &&
                (qualityDroppedServers.isNotEmpty() ||
                    untriedPendingServers.isNotEmpty())
        )
    }
    // REA §5: the collapsed group follows the truth
    // until the viewer touches it — no working server
    // yet starts it open (retry rows are the only
    // choices), the first working row landing
    // auto-collapses it so playing/working rows are
    // never buried under failed clutter. A manual
    // tap wins from then on, this door visit only.
    var otherServersUserToggled by remember(door) {
        mutableStateOf(false)
    }
    LaunchedEffect(
        door, effectiveQualityRows.isEmpty(),
        qualityDroppedServers.isEmpty(),
        untriedPendingServers.isEmpty()
    ) {
        if (!otherServersUserToggled) {
            showOtherServers =
                effectiveQualityRows.isEmpty() &&
                    (qualityDroppedServers.isNotEmpty() ||
                        untriedPendingServers.isNotEmpty())
        }
    }
    // Unknown-language subtitle tracks collapse into
    // one grouped row (REA §8) until tapped open.
    var showUnknownSubs by remember(door) {
        mutableStateOf(false)
    }
    var expanded by remember(door) {
        mutableStateOf(
            when (door) {
                "audio" -> "audio"
                "subs" -> "subs"
                "quality" -> "quality"
                else -> null
            }
        )
    }
    val title = "Player settings"
    val config = LocalConfiguration.current
    val sheetLayout = playerSheetLayout(
        isTv, config.screenWidthDp, config.screenHeightDp
    )
    val bottomSheet =
        sheetLayout == PlayerSheetLayout.BOTTOM_SHEET
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .focusProperties { canFocus = false }
            // Exiting (1.22.11, row 97): the scrim stops
            // eating taps/keys the moment the panel starts
            // closing — the player behind it is live again
            // in the same frame, not after the slide-out.
            .then(
                if (exiting) {
                    Modifier
                } else {
                    Modifier.clickable { onDismiss() }
                }
            )
    ) {
        Column(
            modifier = Modifier
                .align(
                    if (bottomSheet) Alignment.BottomCenter
                    else Alignment.CenterEnd
                )
                .then(
                    if (bottomSheet) {
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.85f)
                    } else {
                        Modifier
                            .fillMaxHeight()
                            .width(
                                if (isTv) {
                                    du(420f)
                                } else if (
                                    config.screenWidthDp >= 700
                                ) {
                                    // Phone landscape:
                                    // wider drawer, rows
                                    // breathe; the video
                                    // stays visible.
                                    420.dp
                                } else {
                                    // Small landscape /
                                    // portrait gear drawer:
                                    // as wide as the screen
                                    // allows beside a video
                                    // strip, never a fixed
                                    // 360dp squeeze.
                                    minOf(
                                        400,
                                        config.screenWidthDp - 56
                                    ).coerceAtLeast(300).dp
                                }
                            )
                    }
                )
                .then(
                    if (bottomSheet) {
                        Modifier.clip(
                            RoundedCornerShape(
                                topStart = 28.dp, topEnd = 28.dp
                            )
                        )
                    } else Modifier
                )
                // Unified dark overlay surface token (stays dark even in Light theme).
                .background(com.xanyme.app.ui.theme.PlayerOverlayColors.Surface)
                .panelActivityObserver(onActivity)
                // Exit-aware containment (1.22.11, row 97):
                // open = trap; exiting = non-focusable, no
                // trap, input consumed (see panelContainment).
                .panelContainment(exiting)
                .focusProperties { canFocus = false }
                .then(
                    if (exiting) {
                        Modifier
                    } else {
                        // Tap consumer only (1.22.11 fresh
                        // review): an empty clickable here was
                        // a full-panel DEAD focus stop — D-pad
                        // could land on the panel itself and OK
                        // did nothing. pointerInput eats the
                        // tap so the scrim never sees it, and
                        // adds no focusable node; row taps are
                        // consumed by the rows first.
                        Modifier.pointerInput(Unit) {
                            detectTapGestures { }
                        }
                    }
                )
                .padding(
                    start = if (isTv) du(22f) else 20.dp,
                    end = if (isTv) {
                        maxOf(du(22f), LocalTvSafeFrame.current.insetHDp.dp)
                    } else {
                        20.dp
                    },
                    top = if (isTv) du(24f) else 22.dp,
                    bottom = if (isTv) {
                        maxOf(du(20f), LocalTvSafeFrame.current.insetVDp.dp)
                    } else {
                        20.dp
                    }
                )
        ) {
            if (bottomSheet) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(44.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.28f))
                )
                Spacer(Modifier.height(10.dp))
            }
            // Header ONE row (1.23.18): title left,
            // episode/status right, ellipsised — the
            // settings list starts right below it.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    color = Color.White,
                    fontSize = if (isTv) su(24f) else 22.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style
                        .TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    if (isTv) {
                        "$episodeLabel · Use ↑ ↓ and OK · Back closes"
                    } else {
                        episodeLabel
                    },
                    color = com.xanyme.app.ui.theme.PlayerOverlayColors.Muted,
                    fontSize = if (isTv) su(14f) else 14.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style
                        .TextOverflow.Ellipsis,
                    textAlign =
                        androidx.compose.ui.text.style
                            .TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
            // Tabs on every door, both faces.
            run {
                PlayerSheetSwitcher(
                    door = door,
                    isTv = isTv,
                    floating = bottomSheet,
                    onDoor = { picked ->
                        if (picked != door) {
                            doorTouched = true
                            focusRestore.clearPending()
                            door = picked
                            onDoorChanged(picked)
                            onActivity()
                        }
                    }
                )
                Spacer(Modifier.height(if (isTv) du(10f) else 10.dp))
            }
            val panelListState = remember(door) {
                androidx.compose.foundation.lazy.LazyListState()
            }
            val panelScope = rememberCoroutineScope()
            // Scroll settles per focus claimant identity,
            // not once per open: rows arriving later (a
            // pending server answering, variants landing)
            // move the claimant, and the list must follow
            // it; the same claimant never re-scrolls
            // under the viewer's D-pad.
            var qualityScrolledFor by remember(door, expanded) {
                mutableStateOf<String?>(null)
            }
            // Phone Quality is a choice sheet, not a
            // diagnostics readout: the codec/fps/bitrate
            // pill stays TV-only. Resolution + languages
            // on the rows are what the viewer picks by.
            // No blank reserved space (1.23.18): a
            // pill/progress row exists only when it has
            // something to say.
            val showStreamInfoSlot = isTv &&
                streamInfoSummary.isNotBlank()
            val showServerStatusSlot =
                serverStatusSummary.isNotBlank()
            val showWavySlot =
                !tracksReady || qualityPendingBusy != null
            val qualityPillSlotCount =
                (if (showStreamInfoSlot) 1 else 0) +
                    (if (showServerStatusSlot) 1 else 0)
            val qualityClaimantKey = when {
                hasVariants -> "variant:" + (
                    variantOptions.firstOrNull { it.selected }
                        ?.key ?: "auto"
                    )
                qualityClaimantPos != null ->
                    "row:" + qualityRowIdentity(
                        effectiveQualityRows[qualityClaimantPos]
                    )
                qualityDroppedServers.isNotEmpty() ->
                    "dropped:" + qualityDroppedServers.first()
                untriedPendingServers.isNotEmpty() ->
                    "pending:" + untriedPendingServers.first()
                else -> "none"
            }
            // Scroll the playing row into view on BOTH
            // faces (REA §5: phone never scrolled, so a
            // working row landing above the fold read as
            // "no working server"). Once per playing
            // row; arrivals that keep the same playing
            // row never re-scroll under the viewer.
            LaunchedEffect(door, expanded, isTv, hasVariants, qualityClaimantPos, qualityEntries.size, qualityClaimantKey) {
                if (door == "quality" && expanded == "quality" && qualityScrolledFor != qualityClaimantKey) {
                    val topPills = qualityPillSlotCount
                    val targetIdx = when {
                        hasVariants -> {
                            val selectedIdx = variantOptions.indexOfFirst { it.selected }
                            topPills + 1 + if (selectedIdx >= 0) selectedIdx + 1 else 0
                        }
                        qualityClaimantPos != null -> {
                            val beforeEntries = topPills + 1 +
                                (if (qualities.size <= 1) 1 else 0) +
                                (if (qualities.isEmpty()) 2 else 0)
                            val entryPos = qualityEntries.indexOfFirst {
                                it.rowIndex == qualityClaimantPos
                            }
                            if (entryPos >= 0) beforeEntries + entryPos else topPills
                        }
                        else -> topPills
                    }
                    // If the claimant is already near the top, scroll to 0 so
                    // the top info pills and headers stay visible on open.
                    val scrollTarget = if (targetIdx <= 4) 0 else targetIdx
                    runCatching { panelListState.scrollToItem(scrollTarget.coerceAtLeast(0)) }
                    qualityScrolledFor = qualityClaimantKey
                }
            }
            androidx.compose.foundation.lazy.LazyColumn(
                state = panelListState,
                modifier = Modifier
                    .clip(androidx.compose.ui.graphics.RectangleShape)
                    .focusRestorer()
            ) {
                // ---------- THIS EPISODE ----------
                if ("episode" in sections) {
                    item { PlayerSettingsGroupHeader("THIS EPISODE", isTv) }
                    // The Source row itself lives in the
                    // Server tab's SOURCE card below —
                    // stated once, never duplicated.
                    if (!canSwitchSource &&
                        onRestartEpisode == null
                    ) {
                        item {
                            PlayerSettingsNote(
                                "Only one source for this episode.",
                                isTv
                            )
                        }
                    }
                    onRestartEpisode?.let { restart ->
                        item {
                            PlayerSettingsRow(
                                label = "Restart episode",
                                detail = "Start over from beginning",
                                selected = false,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("ep:restart")
                                    restart()
                                },
                                focusKey = "ep:restart",
                                focusRestore = focusRestore,
                                focusGate = gateFor("ep:restart")
                            )
                        }
                    }
                }
                if ("quality" in sections) {
                    if (!quick || door == "quality") {
                        if ("episode" in sections) {
                            item {
                                PlayerSettingsSummaryRow(
                                    label = "Quality",
                                    // Summary stands alone, so it
                                    // names the type once here;
                                    // rows inside the sections
                                    // do not repeat it (row 126).
                                    value = if (!isTv) {
                                        listOfNotNull(
                                            qualityGroups
                                                .getOrNull(
                                                    effectiveCurrentQuality
                                                )?.let {
                                                    plainPhoneQualityGroup(it)
                                                },
                                            qualityResolutions
                                                .getOrNull(
                                                    effectiveCurrentQuality
                                                )?.let { "${it}p" }
                                        ).joinToString(" · ")
                                            .ifBlank { "Auto" }
                                    } else listOfNotNull(
                                        qualityGroups
                                            .getOrNull(effectiveCurrentQuality),
                                        qualities
                                            .getOrNull(effectiveCurrentQuality),
                                        // Resolution choice, when
                                        // the stream carries
                                        // variants to choose.
                                        if (variantOptions.size > 1) {
                                            if (effectiveVariantManualHeight > 0) {
                                                variantOptions
                                                    .firstOrNull {
                                                        it.selected
                                                    }?.label
                                                    ?: variantLabel(
                                                        effectiveVariantManualHeight,
                                                        0
                                                    )
                                            } else {
                                                "Auto"
                                            }
                                        } else {
                                            null
                                        }
                                    ).joinToString(" · "),
                                    expanded = expanded == "quality",
                                    isTv = isTv,
                                    claimFocus = !canSwitchSource,
                                    onClick = {
                                        focusRestore.onRowSelected("sum:quality")
                                        expanded =
                                            if (expanded == "quality") null else "quality"
                                    },
                                    focusKey = "sum:quality",
                                    focusRestore = focusRestore,
                                    focusGate = gateFor("sum:quality")
                                )
                            }
                        }
                        if (expanded == "quality") {
                            // Pills only with content
                            // (1.23.18): no blank reserved
                            // space above the rows.
                            if (showStreamInfoSlot) item(key = "q:stream-info", contentType = "q-pill") {
                                run {
                                    com.xanyme.app.ui.components.XanymeBadgePill(
                                        label = streamInfoSummary,
                                        isTv = isTv,
                                        containerColor = com.xanyme.app.ui.theme.PlayerOverlayColors.PillBg,
                                        contentColor = Color.White.copy(alpha = 0.88f),
                                        borderColor = com.xanyme.app.ui.theme.PlayerOverlayColors.PillBorder,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )
                                }
                            }
                            if (showServerStatusSlot) item(key = "q:server-status", contentType = "q-pill") {
                                run {
                                    com.xanyme.app.ui.components.XanymeBadgePill(
                                        label = serverStatusSummary,
                                        isTv = isTv,
                                        containerColor = if (qualityDroppedServers.isNotEmpty() && workingServerCount == 0) {
                                            com.xanyme.app.ui.theme.SemanticColors.ErrorBg
                                        } else {
                                            com.xanyme.app.ui.theme.PlayerOverlayColors.PillBg
                                        },
                                        contentColor = if (qualityDroppedServers.isNotEmpty() && workingServerCount == 0) {
                                            com.xanyme.app.ui.theme.SemanticColors.Error
                                        } else {
                                            Color.White.copy(alpha = 0.82f)
                                        },
                                        borderColor = com.xanyme.app.ui.theme.PlayerOverlayColors.PillBorder,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )
                                }
                            }
                            if (!isTv && showWavySlot) {
                                item(key = "q:wavy", contentType = "q-wavy") {
                                    run {
                                        LinearWavyProgressIndicator(
                                            color =
                                                AccentStore.current.color,
                                            trackColor = Color.White
                                                .copy(alpha = 0.14f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(
                                                    horizontal = 12.dp,
                                                    vertical = 6.dp
                                                )
                                        )
                                    }
                                }
                            }
                            // Resolution variants of the playing
                            // stream FIRST so TV focus lands
                            // straight on playable options rather
                            // than burying them under failed or
                            // pending servers.
                            if (hasVariants) {
                                item(key = "qv:header") {
                                    // Variants belong to the
                                    // playing row: its language
                                    // rides the header once, so
                                    // a Japanese/English choice
                                    // is never lost above bare
                                    // resolution rows.
                                    val variantLanguage =
                                        qualityLanguages
                                            .getOrNull(
                                                effectiveCurrentQuality
                                            )?.trim().orEmpty()
                                    val variantBase = if (isTv) {
                                        "RESOLUTION — THIS SERVER"
                                    } else {
                                        "RESOLUTION"
                                    }
                                    PlayerSettingsGroupHeader(
                                        if (variantLanguage
                                                .isBlank() ||
                                            variantBase.contains(
                                                variantLanguage,
                                                ignoreCase = true
                                            )
                                        ) {
                                            variantBase
                                        } else {
                                            "$variantBase · " +
                                                variantLanguage
                                        },
                                        isTv
                                    )
                                }
                                item(key = "qv:auto") {
                                    val playingLabel =
                                        variantOptions
                                            .firstOrNull {
                                                it.playingNow
                                            }?.label
                                    PlayerSettingsRow(
                                        label = "Auto",
                                        selected =
                                            effectiveVariantManualHeight <= 0,
                                        detail =
                                            "Best for your " +
                                                "connection" +
                                                (playingLabel
                                                    ?.let {
                                                        " · Playing " +
                                                            (if (isTv) {
                                                                it
                                                            } else {
                                                                plainPhoneVariantLabel(it)
                                                            }) +
                                                            " now"
                                                    } ?: ""),
                                        isTv = isTv,
                                        claimFocus = quick &&
                                            hasVariants &&
                                            variantOptions.none { it.selected },
                                        onClick = {
                                            focusRestore
                                                .onRowSelected(
                                                    "qv:auto"
                                                )
                                            onVariant(0)
                                        },
                                        focusKey = "qv:auto",
                                        focusRestore = focusRestore,
                                        focusGate = gateFor("qv:auto"),
                                        reserveDetailHeight = true,
                                        playing =
                                            effectiveVariantManualHeight <= 0,
                                        onUpKey = if (isTv && quick) {
                                            {
                                                panelScope.launch {
                                                    runCatching {
                                                        panelListState.animateScrollToItem(0)
                                                    }
                                                }
                                            }
                                        } else null
                                    )
                                }
                                items(
                                    variantOptions.size,
                                    key = { vi ->
                                        variantOptions[vi].key
                                    }
                                ) { vi ->
                                    val variant =
                                        variantOptions[vi]
                                    PlayerSettingsRow(
                                        label = if (isTv) {
                                            variant.label
                                        } else {
                                            plainPhoneVariantLabel(
                                                variant.label
                                            )
                                        },
                                        selected = variant.selected,
                                        detail = run {
                                            // Height not stated:
                                            // picking it is Auto,
                                            // said plainly instead
                                            // of a fake pin.
                                            val base = if (isTv) {
                                                variant.detail
                                                    .ifBlank { null }
                                            } else {
                                                plainPhoneVariantDetail(
                                                    variant.detail
                                                )
                                            }
                                            if (variant.height <= 0) {
                                                listOfNotNull(
                                                    base,
                                                    "Height not " +
                                                        "stated — " +
                                                        "Auto chooses"
                                                ).joinToString(" · ")
                                            } else {
                                                base
                                            }
                                        },
                                        isTv = isTv,
                                        claimFocus = quick &&
                                            hasVariants &&
                                            variant.selected,
                                        onClick = {
                                            focusRestore
                                                .onRowSelected(
                                                    variant.key
                                                )
                                            onVariant(
                                                variant.height
                                            )
                                        },
                                        focusKey = variant.key,
                                        focusRestore = focusRestore,
                                        focusGate = gateFor(
                                            variant.key
                                        ),
                                        reserveDetailHeight = true,
                                        playing = variant.playingNow
                                    )
                                }
                            } else {
                                item(key = "qv:only") {
                                    PlayerSettingsNote(
                                        when {
                                            variantOptions.size == 1 ->
                                                "Auto · only quality " +
                                                    "in this stream (" +
                                                    variantOptions[0]
                                                        .label + ")"
                                            !tracksReady ->
                                                "Loading quality " +
                                                    "options…"
                                            else ->
                                                "Auto · only quality " +
                                                    "in this stream"
                                        },
                                        isTv
                                    )
                                }
                            }
                            if (qualities.size <= 1) {
                                item {
                                    PlayerSettingsNote(
                                        if (hasVariants) {
                                            "Only one server in " +
                                                "this source."
                                        } else {
                                            "Only one choice in " +
                                                "this source."
                                        },
                                        isTv
                                    )
                                }
                            }
                            if (qualities.isEmpty()) {
                                // Non-clickable note + a real
                                // Close claimant (1.22.8): a
                                // focusable row whose OK does
                                // nothing is a dead button.
                                item {
                                    PlayerSettingsNote(
                                        "Loading servers…",
                                        isTv
                                    )
                                }
                                item {
                                    PlayerSettingsRow(
                                        label = "Close",
                                        selected = false,
                                        isTv = isTv,
                                        claimFocus = quick &&
                                            !hasVariants &&
                                            qualityDroppedServers.isEmpty() &&
                                            untriedPendingServers.isEmpty(),
                                        onClick = onDismiss,
                                        focusKey = "q:close",
                                        focusRestore = focusRestore,
                                        focusGate = gateFor("q:close")
                                    )
                                }
                            }
                            // Separate FIRST (1.22.15, row
                            // 126): Hard sub / Soft sub / Dub /
                            // Type not stated sections with
                            // counts, ordered by the viewer's
                            // server preference (hard first by
                            // default, unknown last), server
                            // groups inside each section, server
                            // named once as a header over its
                            // resolution-only rows (Patch A).
                            fun serverOf(pos: Int): String = qualityServerOf(pos)
                            // Frozen entries (1.23.16, row
                            // 632): stable content keys +
                            // contentType, no positional
                            // header sequence, reserved row
                            // heights — arrivals append and
                            // nothing on screen moves.
                            items(
                                qualityEntries.size,
                                key = { ei ->
                                    qualityEntries[ei].key
                                },
                                contentType = { ei ->
                                    qualityEntries[ei].contentType
                                }
                            ) { ei ->
                                val entry = qualityEntries[ei]
                                when (entry.contentType) {
                                    "q-group" ->
                                        PlayerSettingsGroupHeader(
                                            if (isTv) {
                                                // No count here:
                                                // server counts
                                                // are stated once,
                                                // in the status
                                                // pill above.
                                                entry.headerText
                                                    .uppercase()
                                            } else {
                                                plainPhoneQualityGroup(
                                                    entry.headerText
                                                ).uppercase()
                                            },
                                            isTv
                                        )
                                    "q-server" -> {
                                        // Header once
                                        // (1.23.18): server ·
                                        // language · type ·
                                        // N videos; phone
                                        // reads Sub for
                                        // Hard/Soft.
                                        PlayerSettingsNote(
                                            if (isTv) {
                                                entry.headerText
                                            } else {
                                                plainPhoneQualityGroup(
                                                    entry.headerText
                                                )
                                            },
                                            isTv,
                                            truncate = true
                                        )
                                    }
                                    else -> {
                                        val e = entry.rowIndex
                                        val originalIdx = qualityIndices
                                            .getOrNull(e) ?: e
                                        val rowFocusKey = entry.key
                                        PlayerSettingsRow(
                                            // Server name left,
                                            // resolution as its
                                            // chip, Playing as
                                            // its pill — the
                                            // group/server
                                            // headers above
                                            // state type once.
                                            label = run {
                                                val plain =
                                                    com.xanyme.app.data
                                                        .StreamWalkPolicy
                                                        .hosterDisplayLabel(
                                                            serverOf(e)
                                                        )
                                                val name =
                                                    if (isTv) {
                                                        plain
                                                    } else {
                                                        cleanPhoneServerName(
                                                            plain
                                                        )
                                                    }
                                                val lang =
                                                    qualityLanguages
                                                        .getOrNull(e)
                                                        ?.trim()
                                                        .orEmpty()
                                                if (lang.isBlank() ||
                                                    name.contains(
                                                        lang, true
                                                    )
                                                ) {
                                                    name
                                                } else {
                                                    "$name \u00b7 $lang"
                                                }
                                            },
                                            selected =
                                                e == effectiveCurrentQuality,
                                            detail = if (isTv) {
                                                qualityDetails
                                                    .getOrNull(e)
                                            } else {
                                                val rawDetail = plainPhoneQualityDetail(
                                                    qualityDetails.getOrNull(e)
                                                )
                                                // Phone detail never
                                                // repeats group/server:
                                                // header + label state
                                                // them once already.
                                                // Playing is the
                                                // pill now, never
                                                // repeated in
                                                // the detail line.
                                                rawDetail
                                            },
                                            isTv = isTv,
                                            claimFocus = quick &&
                                                !hasVariants &&
                                                e == qualityClaimantPos,
                                            onClick = {
                                                focusRestore
                                                    .onRowSelected(
                                                        rowFocusKey
                                                    )
                                                onQuality(originalIdx)
                                            },
                                            focusKey = rowFocusKey,
                                            focusRestore = focusRestore,
                                            focusGate = gateFor(
                                                rowFocusKey
                                            ),
                                            reserveDetailHeight = true,
                                            trailingChip =
                                                qualityResolutions
                                                    .getOrNull(e)
                                                    ?.let { "${it}p" },
                                            playing =
                                                e == effectiveCurrentQuality,
                                            onUpKey = if (isTv && quick && !hasVariants &&
                                                e == qualityEntries
                                                    .firstOrNull {
                                                        it.contentType ==
                                                            "q-row"
                                                    }?.rowIndex
                                            ) {
                                                {
                                                    panelScope.launch {
                                                        runCatching {
                                                            panelListState.animateScrollToItem(0)
                                                        }
                                                    }
                                                }
                                            } else null
                                        )
                                    }
                                }
                            }
                            // Failed / not-tried servers:
                            // collapsed in ONE plain row
                            // below the working servers —
                            // accounted for, never clutter,
                            // never silently missing. One
                            // tap opens every row; each
                            // row retries that same server.
                            val otherServerCount =
                                qualityDroppedServers.size +
                                    untriedPendingServers.size
                            if (otherServerCount > 0) {
                                item(key = "q:other-servers") {
                                    PlayerSettingsRow(
                                        label = "Other servers",
                                        // Counts live once,
                                        // in the status pill;
                                        // this row only says
                                        // what a tap does.
                                        detail =
                                            if (showOtherServers) {
                                                "Tap to hide"
                                            } else {
                                                "Tap to show"
                                            },
                                        selected = false,
                                        isTv = isTv,
                                        claimFocus = quick &&
                                            !hasVariants &&
                                            qualityClaimantPos == null &&
                                            !showOtherServers,
                                        onClick = {
                                            otherServersUserToggled = true
                                            showOtherServers =
                                                !showOtherServers
                                        },
                                        focusKey = "q:other-servers",
                                        focusRestore = focusRestore,
                                        focusGate = gateFor(
                                            "q:other-servers"
                                        ),
                                        plain = true
                                    )
                                }
                            }
                            // Pending/skipped servers stay
                            // tappable inside the same
                            // collapsed group.
                            if (showOtherServers &&
                                untriedPendingServers
                                    .isNotEmpty()
                            ) {
                                item(key = "q:pending-head") {
                                    PlayerSettingsGroupHeader(
                                        "NOT TRIED YET",
                                        isTv
                                    )
                                }
                                items(
                                    untriedPendingServers.size,
                                    key = {
                                        "q:pending:" +
                                            untriedPendingServers[it]
                                    }
                                ) { pi ->
                                    val pendingName =
                                        untriedPendingServers[pi]
                                    val busy =
                                        qualityPendingBusy ==
                                            pendingName
                                    PlayerSettingsRow(
                                        label = pendingName,
                                        selected = busy,
                                        detail = when {
                                            busy ->
                                                "Loading this " +
                                                    "server…"
                                            qualityPendingBusy !=
                                                null ->
                                                // Per-row busy
                                                // (REA §6): only
                                                // the busy row
                                                // waits; tapping
                                                // another row
                                                // supersedes it.
                                                "Tap to try this " +
                                                    "server instead"
                                            else ->
                                                "Tap to load and " +
                                                    "play this server"
                                        },
                                        isTv = isTv,
                                        claimFocus = quick &&
                                            !hasVariants &&
                                            qualityClaimantPos == null &&
                                            pi == 0,
                                        onClick = {
                                            focusRestore
                                                .onRowSelected(
                                                    "q:pending:" +
                                                        pendingName
                                                )
                                            onPendingServer(
                                                pendingName
                                            )
                                        },
                                        focusKey = "q:pending:" +
                                            pendingName,
                                        focusRestore = focusRestore,
                                        focusGate = gateFor(
                                            "q:pending:" +
                                                pendingName
                                        ),
                                        reserveDetailHeight = true,
                                        plain = true
                                    )
                                }
                            }
                            if (showOtherServers &&
                                qualityDroppedServers.isNotEmpty()) {
                                item(key = "q:dropped-head") {
                                    PlayerSettingsGroupHeader(
                                        "DIDN'T ANSWER",
                                        isTv
                                    )
                                }
                                items(
                                    qualityDroppedServers.size,
                                    key = {
                                        "q:dropped:" +
                                            qualityDroppedServers[it]
                                    }
                                ) { di ->
                                    val droppedName =
                                        qualityDroppedServers[di]
                                    val droppedLabel =
                                        com.xanyme.app.data
                                            .StreamWalkPolicy
                                            .hosterDisplayLabel(
                                                droppedName
                                            )
                                    // Retry resolves only a
                                    // language-agreeing pending
                                    // row: a bare dropped row
                                    // never extracts a stated-
                                    // language variant (that row
                                    // stays tappable itself under
                                    // NOT TRIED YET).
                                    // Identity match, Nth
                                    // duplicate to Nth
                                    // pending (gate
                                    // P1-7): "(2)" vs
                                    // "#456" display
                                    // suffixes never make
                                    // the retry untappable.
                                    val pickLabel =
                                        com.xanyme.app.data
                                            .StreamWalkPolicy
                                            .droppedRetryPick(
                                                qualityDroppedServers,
                                                di,
                                                qualityPendingServers
                                            )
                                    val plainReason =
                                        plainServerFailureReason(
                                            droppedReasonFor(
                                                droppedName
                                            )
                                        )
                                    PlayerSettingsRow(
                                        label = droppedLabel,
                                        selected =
                                            qualityPendingBusy !=
                                                null &&
                                                sameServerRow(
                                                    qualityPendingBusy,
                                                    droppedName
                                                ),
                                        detail = when {
                                            qualityPendingBusy !=
                                                null &&
                                                sameServerRow(
                                                    qualityPendingBusy,
                                                    droppedName
                                                ) ->
                                                "Loading this server\u2026"
                                            else ->
                                                "$plainReason \u00b7 " +
                                                "tap to try this " +
                                                "server again"
                                        },
                                        isTv = isTv,
                                        claimFocus = quick &&
                                            !hasVariants &&
                                            qualityClaimantPos == null &&
                                            untriedPendingServers.isEmpty() &&
                                            di == 0,
                                        onClick = {
                                            run {
                                                droppedTapName =
                                                    droppedName
                                                focusRestore
                                                    .onRowSelected(
                                                        "q:dropped:" +
                                                            droppedName
                                                    )
                                                // Retry THIS
                                                // server, always:
                                                // its exact
                                                // pending label
                                                // when one is
                                                // known (same-
                                                // named language
                                                // rows extract
                                                // exactly this
                                                // one), else its
                                                // own name —
                                                // never a dead
                                                // end.
                                                onPendingServer(
                                                    pickLabel
                                                        ?: droppedName
                                                )
                                            }
                                        },
                                        focusKey = "q:dropped:" +
                                            droppedName,
                                        focusRestore = focusRestore,
                                        focusGate = gateFor(
                                            "q:dropped:" +
                                                droppedName
                                        ),
                                        reserveDetailHeight = true,
                                        plain = true
                                    )
                                }
                            }
                            // Playback numbers live in
                            // Player (EPISODE & SCREEN)
                            // on both faces — Quality is
                            // servers only.
                        }
                    }
                }
                if ("audio" in sections) {
                    if ("episode" in sections) {
                        item {
                            PlayerSettingsSummaryRow(
                                label = "Audio",
                                value = if (isTv) {
                                    currentAudioLabel
                                } else {
                                    plainPhoneAudioLabel(
                                        currentAudioLabel
                                    )
                                },
                                expanded = expanded == "audio",
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("sum:audio")
                                    expanded =
                                        if (expanded == "audio") null else "audio"
                                },
                                focusKey = "sum:audio",
                                focusRestore = focusRestore,
                                focusGate = gateFor("sum:audio")
                            )
                        }
                    }
                    if (expanded == "audio") {
                        // Audio tab clean (owner): tracks
                        // only, playing row first and
                        // ticked — selected IS playing.
                        // Volume/boost customize lives in
                        // Player; no count/format notes
                        // above the choices.
                        val sortedAudioOptions =
                            audioOptions.sortedWith(
                                compareBy<TrackOption> {
                                    if (it.selected) 0 else 1
                                }.thenBy {
                                    plainPhoneAudioLabel(
                                        it.label
                                    ).lowercase()
                                }
                            )
                        if (unsupportedAudioNote.isNotBlank()) {
                            item(key = "aud:unsupported") {
                                PlayerSettingsNote(
                                    unsupportedAudioNote,
                                    isTv
                                )
                            }
                            if (onExternalPlayer != null) {
                                item(key = "aud:unsupported-ext") {
                                    PlayerSettingsRow(
                                        label = "Open in External player",
                                        detail = "Play this stream in another player app for unsupported audio",
                                        selected = false,
                                        isTv = isTv,
                                        claimFocus = false,
                                        onClick = {
                                            focusRestore.onRowSelected("aud:unsupported-ext")
                                            onExternalPlayer()
                                        },
                                        focusKey = "aud:unsupported-ext",
                                        focusRestore = focusRestore,
                                        focusGate = gateFor("aud:unsupported-ext")
                                    )
                                }
                            }
                        }
                        if (!isTv && expanded == "audio" &&
                            audioOptions.isNotEmpty()
                        ) {
                            item(key = "aud:head") {
                                PlayerSettingsGroupHeader(
                                    "AUDIO LANGUAGE", isTv
                                )
                            }
                        }
                        if (audioOptions.size <= 1) {
                            item {
                                PlayerSettingsNote(
                                    if (!tracksReady &&
                                        audioOptions.isEmpty()
                                    ) {
                                        "Loading audio options…"
                                    } else {
                                        "One audio track in this " +
                                            "source — no sub/dub " +
                                            "choice here."
                                    },
                                    isTv
                                )
                            }
                            if (audioOptions.isEmpty()) {
                                item {
                                    PlayerSettingsNote(
                                        currentAudioLabel,
                                        isTv
                                    )
                                }
                                item {
                                    PlayerSettingsRow(
                                        label = "Close",
                                        selected = false,
                                        isTv = isTv,
                                        claimFocus = quick,
                                        onClick = onDismiss,
                                        focusKey = "aud:close",
                                        focusRestore = focusRestore,
                                        focusGate = gateFor("aud:close")
                                    )
                                }
                            }
                        }
                        items(
                            sortedAudioOptions.size,
                            key = { sortedAudioOptions[it].key }
                        ) { i ->
                            val option = sortedAudioOptions[i]
                            PlayerSettingsRow(
                                label = if (isTv) {
                                    option.label
                                } else {
                                    plainPhoneAudioLabel(
                                        option.label
                                    )
                                },
                                detail = when {
                                    option.selected ->
                                        "Playing now"
                                    isTv -> option.format?.let {
                                        audioFormatDetail(it)
                                    }
                                    else -> null
                                },
                                selected = option.selected,
                                isTv = isTv,
                                claimFocus = quick &&
                                    (sortedAudioOptions
                                        .indexOfFirst {
                                            it.selected
                                        }.takeIf { it >= 0 }
                                        ?: 0) == i,
                                onClick = {
                                    focusRestore.onRowSelected(option.key)
                                    onAudio(option)
                                },
                                focusKey = option.key,
                                focusRestore = focusRestore,
                                focusGate = gateFor(option.key),
                                playing = option.selected
                            )
                        }
                    }
                }
                if ("subs" in sections) {
                    if ("episode" in sections) {
                        item {
                            PlayerSettingsSummaryRow(
                                label = "Subtitles",
                                value = currentSubLabel,
                                expanded = expanded == "subs",
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("sum:subs")
                                    expanded =
                                        if (expanded == "subs") null else "subs"
                                },
                                focusKey = "sum:subs",
                                focusRestore = focusRestore,
                                focusGate = gateFor("sum:subs")
                            )
                        }
                    }
                    if (expanded == "subs") {
                        if (unsupportedSubtitleNote.isNotBlank()) {
                            item(key = "sub:unsupported") {
                                PlayerSettingsNote(
                                    unsupportedSubtitleNote,
                                    isTv
                                )
                            }
                            if (onExternalPlayer != null) {
                                item(key = "sub:unsupported-ext") {
                                    PlayerSettingsRow(
                                        label = "Open in External player",
                                        detail = "Play this stream in another player app for unsupported subtitles",
                                        selected = false,
                                        isTv = isTv,
                                        claimFocus = false,
                                        onClick = {
                                            focusRestore.onRowSelected("sub:unsupported-ext")
                                            onExternalPlayer()
                                        },
                                        focusKey = "sub:unsupported-ext",
                                        focusRestore = focusRestore,
                                        focusGate = gateFor("sub:unsupported-ext")
                                    )
                                }
                            }
                        }
                        if (subtitleOptions.isEmpty()) {
                            item {
                                PlayerSettingsNote(
                                    if (!tracksReady) {
                                        "Loading subtitle options…"
                                    } else {
                                        // Honest empty note
                                        // (1.22.16; reviewer
                                        // P1): built-in only
                                        // on a hard server;
                                        // files given but
                                        // not loaded say so;
                                        // a Dub/Soft/unnamed
                                        // server with no
                                        // playable tracks
                                        // says it carries
                                        // none and names the
                                        // Soft/Hard doors.
                                        // Name a per-show
                                        // Off too, so it is
                                        // never mistaken for
                                        // a source fault —
                                        // its row stays
                                        // selectable below.
                                        // Hard subs show in
                                        // the picture either
                                        // way, so no Off line
                                        // there.
                                        (if (subtitleMode == "off"
                                        ) {
                                            "Subtitles are off. "
                                        } else {
                                            ""
                                        }) + noSubtitlePanelNote(
                                            hardSubbed,
                                            currentSubType,
                                            hasSubtitleFiles
                                        )
                                    },
                                    isTv
                                )
                            }
                        }
                        // Off/Auto below compose for
                        // every server, hard included:
                        // classification never hides the
                        // subtitle choice.
                        if (borrowedSubtitlesFrom.isNotBlank()) {
                            item {
                                PlayerSettingsNote(
                                    "This server has no " +
                                        "subtitles of its own — " +
                                        "these are from " +
                                        borrowedSubtitlesFrom +
                                        ". Timing may differ; " +
                                        "Off turns them off.",
                                    isTv
                                )
                            }
                        }
                        // Clean sorted options: the playing
                        // track first (ticked, in Auto too —
                        // it IS the source default playing),
                        // then known languages A-Z.
                        // Unknown-language tracks group into
                        // one row instead of identical
                        // repeats. No count/list note.
                        fun subLanguageKnown(
                            option: TrackOption
                        ): Boolean =
                            canonicalLanguageName(
                                option.format?.language
                            ) != null ||
                                canonicalLanguageName(
                                    option.format?.label
                                ) != null ||
                                canonicalLanguageName(
                                    option.label
                                ) != null
                        val knownSubOptions = subtitleOptions
                            .filter { subLanguageKnown(it) }
                            .sortedWith(
                                compareBy<TrackOption> {
                                    if (it.selected) 0 else 1
                                }.thenBy {
                                    it.label.lowercase()
                                }
                            )
                        val unknownSubOptions =
                            subtitleOptions.filter {
                                !subLanguageKnown(it)
                            }
                        val playingSubOption =
                            subtitleOptions.firstOrNull {
                                it.selected
                            }
                        if (!isTv) {
                            item(key = "sub:lang-head") {
                                PlayerSettingsGroupHeader(
                                    "SUBTITLE LANGUAGE", isTv
                                )
                            }
                        }
                        // Off/Auto: every server.
                        run {
                        item {
                            PlayerSettingsRow(
                                label = "Off",
                                detail = "No subtitles",
                                selected = subtitleMode == "off",
                                isTv = isTv,
                                claimFocus = quick &&
                                    subtitleMode == "off",
                                onClick = {
                                    focusRestore.onRowSelected("submode:off")
                                    onSubtitleMode("off")
                                },
                                focusKey = "submode:off",
                                focusRestore = focusRestore,
                                focusGate = gateFor("submode:off")
                            )
                        }
                        item {
                            PlayerSettingsRow(
                                label = "Auto",
                                // On an empty non-hard server
                                // Auto stays selectable (the
                                // Off-trap door) but must not
                                // promise a language this
                                // stream does not carry.
                                detail = when {
                                    tracksReady &&
                                        subtitleOptions
                                            .isEmpty() ->
                                        "None in this stream"
                                    subtitleMode == "auto" &&
                                        playingSubOption !=
                                        null ->
                                        "Playing " +
                                            playingSubOption
                                                .label +
                                            " · source default"
                                    else -> autoSubLabel
                                },
                                selected = subtitleMode == "auto",
                                isTv = isTv,
                                claimFocus = quick &&
                                    subtitleMode != "off",
                                onClick = {
                                    focusRestore.onRowSelected("submode:auto")
                                    onSubtitleMode("auto")
                                },
                                focusKey = "submode:auto",
                                focusRestore = focusRestore,
                                focusGate = gateFor("submode:auto")
                            )
                        }
                        }
                        items(
                            knownSubOptions.size,
                            key = { knownSubOptions[it].key }
                        ) { i ->
                            val option = knownSubOptions[i]
                            PlayerSettingsRow(
                                label = option.label,
                                detail = when {
                                    option.selected &&
                                        subtitleMode != "off" ->
                                        "Playing now"
                                    option.format?.id
                                        ?.startsWith("external:") == true ->
                                        "External subtitle file"
                                    option.label.contains("SDH") ->
                                        if (isTv) {
                                            "In stream · SDH"
                                        } else {
                                            "SDH"
                                        }
                                    option.label.contains("Forced") ->
                                        if (isTv) {
                                            "In stream · Forced"
                                        } else {
                                            "Forced"
                                        }
                                    isTv -> "In stream"
                                    else -> null
                                },
                                // Ticked = playing, Auto
                                // included (REA §8): Auto
                                // playing the source
                                // default ticks that row,
                                // never nothing.
                                selected = option.selected &&
                                    subtitleMode != "off",
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected(option.key)
                                    onSubtitle(option)
                                },
                                focusKey = option.key,
                                focusRestore = focusRestore,
                                focusGate = gateFor(option.key),
                                playing = option.selected &&
                                    subtitleMode != "off"
                            )
                        }
                        // Unknown-language tracks: one
                        // grouped row, tap to open; a
                        // playing unknown track ticks the
                        // group so playing is never hidden.
                        if (unknownSubOptions.isNotEmpty()) {
                            item(key = "sub:unknown-group") {
                                val unknownPlaying =
                                    unknownSubOptions.any {
                                        it.selected
                                    } && subtitleMode != "off"
                                PlayerSettingsRow(
                                    label = "Other languages",
                                    detail = when {
                                        unknownPlaying &&
                                            !showUnknownSubs ->
                                            "Playing now · " +
                                                "tap to show"
                                        showUnknownSubs ->
                                            "Tap to hide"
                                        else ->
                                            unknownSubOptions
                                                .size
                                                .toString() +
                                                " tracks · " +
                                                "tap to show"
                                    },
                                    selected = unknownPlaying,
                                    isTv = isTv,
                                    claimFocus = false,
                                    onClick = {
                                        showUnknownSubs =
                                            !showUnknownSubs
                                    },
                                    focusKey =
                                        "sub:unknown-group",
                                    focusRestore =
                                        focusRestore,
                                    focusGate = gateFor(
                                        "sub:unknown-group"
                                    ),
                                    playing = unknownPlaying
                                )
                            }
                            if (showUnknownSubs) {
                                items(
                                    unknownSubOptions.size,
                                    key = {
                                        unknownSubOptions[it]
                                            .key
                                    }
                                ) { i ->
                                    val option =
                                        unknownSubOptions[i]
                                    PlayerSettingsRow(
                                        label = option.label,
                                        detail = if (
                                            option.selected &&
                                            subtitleMode !=
                                            "off"
                                        ) {
                                            "Playing now"
                                        } else {
                                            null
                                        },
                                        selected =
                                            option.selected &&
                                                subtitleMode !=
                                                "off",
                                        isTv = isTv,
                                        claimFocus = false,
                                        onClick = {
                                            focusRestore
                                                .onRowSelected(
                                                    option.key
                                                )
                                            onSubtitle(option)
                                        },
                                        focusKey = option.key,
                                        focusRestore =
                                            focusRestore,
                                        focusGate = gateFor(
                                            option.key
                                        ),
                                        playing =
                                            option.selected &&
                                                subtitleMode !=
                                                "off"
                                    )
                                }
                            }
                        }
                        if (subtitleOptions.isNotEmpty()) {
                            item(key = "sub:secondary") {
                                PlayerSettingsRow(
                                    label = "Second subtitles",
                                    detail = secondarySubtitleLabel +
                                        " · tap to change",
                                    selected =
                                        secondarySubtitleLabel != "Off",
                                    isTv = isTv,
                                    claimFocus = false,
                                    onClick = {
                                        focusRestore
                                            .onRowSelected(
                                                "sub:secondary"
                                            )
                                        onCycleSecondarySubtitle()
                                    },
                                    focusKey = "sub:secondary",
                                    focusRestore = focusRestore,
                                    focusGate = gateFor(
                                        "sub:secondary"
                                    )
                                )
                            }
                        }
                        item(key = "sub:quick-sync-head") {
                            PlayerSettingsGroupHeader(
                                "SUBTITLE SYNC · ${formatSubDelayLabel(subDelayMs).uppercase()}",
                                isTv
                            )
                        }
                        item(key = "sub:quick-sync-row") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    "-0.5s" to { onSubDelay((subDelayMs - 500).coerceAtLeast(0)) },
                                    "+0.5s" to { onSubDelay((subDelayMs + 500).coerceAtMost(5_000)) },
                                    "Reset" to { onSubDelay(0) }
                                ).forEach { (syncLabel, action) ->
                                    val isResetActive = syncLabel == "Reset" && subDelayMs == 0
                                    com.xanyme.app.ui.components.XanymeBadgePill(
                                        label = syncLabel,
                                        isTv = isTv,
                                        containerColor = if (isResetActive) {
                                            AccentStore.current.color
                                        } else {
                                            com.xanyme.app.ui.theme.PlayerOverlayColors.PillBg
                                        },
                                        contentColor = if (isResetActive) {
                                            AccentStore.onColor
                                        } else {
                                            Color.White.copy(alpha = 0.88f)
                                        },
                                        borderColor = if (isResetActive) {
                                            null
                                        } else {
                                            com.xanyme.app.ui.theme.PlayerOverlayColors.PillBorder
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(if (isTv) 42.dp else 48.dp)
                                            .tvFocus(isTv, RoundedCornerShape(percent = 50))
                                            .clickable(onClick = action)
                                    )
                                }
                            }
                        }
                    }
                }
                // ---------- SUBTITLES (look + timing) ----------
                // External beside Quality/Audio/Subtitles
                // (Patch 2, both faces — same panel): the
                // selected stream hands over directly.
                if ("episode" in sections &&
                    onExternalPlayer != null
                ) {
                    item {
                        PlayerSettingsRow(
                            label = "External player",
                            detail = "Play this server in " +
                                "another player app",
                            selected = false,
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected(
                                    "ep:external"
                                )
                                onExternalPlayer()
                            },
                            focusKey = "ep:external",
                            focusRestore = focusRestore,
                            focusGate = gateFor("ep:external")
                        )
                    }
                }
                if ("sublook" in sections) {
                    item {
                        PlayerSettingsGroupHeader(
                            if (isTv) {
                                "SUBTITLES"
                            } else {
                                "SUBTITLE SETTINGS"
                            },
                            isTv
                        )
                    }
                    item {
                        // Live preview (Patch D): the shared
                        // preview renders the exact preset
                        // + colour the real cue wears, at a
                        // size proportional to the chosen
                        // ladder fraction (Medium = 22).
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(
                                    androidx.compose.foundation.shape
                                        .RoundedCornerShape(14.dp)
                                )
                                .background(Color.Black)
                                .padding(vertical = 18.dp, horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val previewSize =
                                PlayerPrefs
                                    .subtitleTextSizeFraction(
                                        subSize
                                    ) * 412f
                            SubtitlePreviewText(
                                text = "Subtitle preview",
                                preset = subPreset,
                                color = com.xanyme.app.ui.theme
                                    .AppearanceStore
                                    .subtitleColor(),
                                fontSize = if (isTv) {
                                    su(previewSize)
                                } else {
                                    previewSize.sp
                                }
                            )
                        }
                    }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Subtitle size",
                            value = listOf("Small", "Medium", "Large")
                                .getOrElse(subSize) { "Medium" },
                            expanded = expanded == "subsize",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:subsize")
                                expanded =
                                    if (expanded == "subsize") null else "subsize"
                            },
                            focusKey = "sum:subsize",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:subsize")
                        )
                    }
                    if (expanded == "subsize") {
                        items(3) { i ->
                            PlayerSettingsRow(
                                label = listOf("Small", "Medium", "Large")[i],
                                selected = subSize == i,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("size:$i")
                                    onSubSize(i)
                                },
                                focusKey = "size:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("size:$i")
                            )
                        }
                    }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Subtitle distance",
                            value = listOf("Low", "Normal", "Raised")
                                .getOrElse(subPos) { "Normal" },
                            expanded = expanded == "subpos",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:subpos")
                                expanded =
                                    if (expanded == "subpos") null else "subpos"
                            },
                            focusKey = "sum:subpos",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:subpos")
                        )
                    }
                    if (expanded == "subpos") {
                        items(3) { i ->
                            PlayerSettingsRow(
                                label = listOf("Low", "Normal", "Raised")[i],
                                selected = subPos == i,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("pos:$i")
                                    onSubPos(i)
                                },
                                focusKey = "pos:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("pos:$i")
                            )
                        }
                    }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Subtitle colour",
                            value = com.xanyme.app.ui.theme
                                .AppearanceStore.subtitleColorName,
                            expanded = expanded == "subcolor",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:subcolor")
                                expanded = if (expanded == "subcolor") {
                                    null
                                } else {
                                    "subcolor"
                                }
                            },
                            focusKey = "sum:subcolor",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:subcolor")
                        )
                    }
                    if (expanded == "subcolor") {
                        val colorOptions = com.xanyme.app.ui.theme
                            .AppearanceStore.subtitleColorOptions
                        items(colorOptions.size) { i ->
                            val name = colorOptions[i].first
                            PlayerSettingsRow(
                                label = name,
                                selected = com.xanyme.app.ui.theme
                                    .AppearanceStore
                                    .subtitleColorName == name,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("subcolor:$i")
                                    onSubColor(name)
                                },
                                focusKey = "subcolor:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("subcolor:$i")
                            )
                        }
                    }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Subtitle style",
                            value = com.xanyme.app.ui.theme
                                .AppearanceStore
                                .SUBTITLE_PRESET_LABELS
                                .getOrElse(subPreset) { "Hard" },
                            expanded = expanded == "subpreset",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:subpreset")
                                expanded =
                                    if (expanded == "subpreset") null else "subpreset"
                            },
                            focusKey = "sum:subpreset",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:subpreset")
                        )
                    }
                    if (expanded == "subpreset") {
                        items(3) { i ->
                            PlayerSettingsRow(
                                label = com.xanyme.app.ui.theme
                                    .AppearanceStore
                                    .SUBTITLE_PRESET_LABELS[i],
                                detail = when (i) {
                                    1 -> "Bold on a dark box"
                                    2 -> "Bold with a shadow"
                                    else -> "Bold, black outline, no box"
                                },
                                selected = subPreset == i,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("subpreset:$i")
                                    onSubPreset(i)
                                },
                                focusKey = "subpreset:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("subpreset:$i")
                            )
                        }
                    }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Subtitle timing",
                            value = subtitleTimingLabel(subDelayMs),
                            expanded = expanded == "subdelay",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:subdelay")
                                expanded = if (expanded == "subdelay") {
                                    null
                                } else {
                                    "subdelay"
                                }
                            },
                            focusKey = "sum:subdelay",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:subdelay")
                        )
                    }
                    if (expanded == "subdelay") {
                        items(PlayerPrefs.SUB_DELAY_CHOICES.size) { i ->
                            val d = PlayerPrefs.SUB_DELAY_CHOICES[i]
                            PlayerSettingsRow(
                                label = subtitleTimingLabel(d),
                                selected = subDelayMs == d,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("subdelay:$i")
                                    onSubDelay(d)
                                },
                                focusKey = "subdelay:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("subdelay:$i")
                            )
                        }
                    }
                    item {
                        // Remember timing (Patch F3): off =
                        // on-time again next episode.
                        PlayerSettingsToggleRow(
                            label = "Remember timing for this series",
                            checked = subDelayRemember,
                            isTv = isTv,
                            onClick = {
                                focusRestore.onRowSelected(
                                    "tgl:subdelayremember"
                                )
                                onSubDelayRemember(
                                    !subDelayRemember
                                )
                            },
                            focusKey = "tgl:subdelayremember",
                            focusRestore = focusRestore,
                            focusGate = gateFor(
                                "tgl:subdelayremember"
                            )
                        )
                    }
                }
                // ---------- PLAYER (volume + boost) ----------
                if ("audiolook" in sections) {
                    item { PlayerSettingsGroupHeader("VOLUME", isTv) }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Volume",
                            value = "${(volumeLevel * 100).toInt()}%",
                            expanded = expanded == "vol",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:vol")
                                expanded =
                                    if (expanded == "vol") null else "vol"
                            },
                            focusKey = "sum:vol",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:vol")
                        )
                    }
                    if (expanded == "vol") {
                        items(4) { i ->
                            val v = listOf(1f, 0.75f, 0.5f, 0.25f)[i]
                            PlayerSettingsRow(
                                label = listOf("100%", "75%", "50%", "25%")[i],
                                selected = volumeLevel == v,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("vol:$i")
                                    onVolume(v)
                                },
                                focusKey = "vol:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("vol:$i")
                            )
                        }
                    }
                    // Boost/night mode is customize:
                    // Player tab, beside Volume — the
                    // Audio tab stays tracks only.
                    item(key = "aud:boost-head") {
                        PlayerSettingsGroupHeader(
                            "AUDIO BOOST / NIGHT MODE",
                            isTv
                        )
                    }
                    item(key = "aud:boost-row") {
                        BoostPillRow(
                            isTv = isTv,
                            boostMb = boostMb,
                            onBoost = onBoost
                        )
                    }
                }
                // ---------- SPEED SHEET (step 3) ----------
                if ("speed" in sections) {
                    item {
                        PlayerSettingsGroupHeader(
                            "PLAYBACK SPEED", isTv
                        )
                    }
                    if (!isTv) {
                        // M3 segmented toggle group, two
                        // rows so labels stay big and plain.
                        item(key = "speed:seg1") {
                            PlayerSpeedSegmented(
                                choices =
                                    PLAYER_SPEED_CHOICES.take(4),
                                speed = speed,
                                onSpeed = onSpeed
                            )
                        }
                        item(key = "speed:seg2") {
                            PlayerSpeedSegmented(
                                choices =
                                    PLAYER_SPEED_CHOICES.drop(4),
                                speed = speed,
                                onSpeed = onSpeed
                            )
                        }
                        item(key = "speed:note") {
                            PlayerSettingsNote(
                                "Normal is 1×. Speed is " +
                                    "remembered for this show.",
                                isTv
                            )
                        }
                    } else {
                        // TV: plain rows, active speed
                        // claims focus, D-pad walk exact.
                        items(
                            PLAYER_SPEED_CHOICES.size,
                            key = { "speed:sheet:$it" }
                        ) { i ->
                            val sp = PLAYER_SPEED_CHOICES[i]
                            PlayerSettingsRow(
                                label = if (sp == 1f) {
                                    "Normal (1×)"
                                } else {
                                    "${sp}×"
                                },
                                selected = speed == sp,
                                isTv = isTv,
                                claimFocus = quick && speed == sp,
                                onClick = {
                                    focusRestore.onRowSelected(
                                        "speed:sheet:$i"
                                    )
                                    onSpeed(sp)
                                },
                                focusKey = "speed:sheet:$i",
                                focusRestore = focusRestore,
                                focusGate =
                                    gateFor("speed:sheet:$i")
                            )
                        }
                    }
                }
                // ---------- SERVER SHEET (step 3) ----------
                if ("server" in sections) {
                    item {
                        PlayerSettingsGroupHeader("SOURCE", isTv)
                    }
                    item(key = "server:source") {
                        PlayerSettingsSummaryRow(
                            label = "Source",
                            value = sourceName ?: "Auto",
                            expanded = false,
                            isTv = isTv,
                            claimFocus = quick && canSwitchSource,
                            showChevron = canSwitchSource,
                            enabled = canSwitchSource,
                            onClick = {
                                if (canSwitchSource) {
                                    focusRestore.onRowSelected(
                                        "server:source"
                                    )
                                    onSwitchSource()
                                }
                            },
                            focusKey = "server:source",
                            focusRestore = focusRestore,
                            focusGate = gateFor("server:source")
                        )
                    }
                    if (!canSwitchSource) {
                        item(key = "server:only") {
                            PlayerSettingsNote(
                                "Only one source for " +
                                    "this episode.",
                                isTv
                            )
                        }
                    }
                    item {
                        PlayerSettingsGroupHeader(
                            if (isTv) {
                                "SERVERS — THIS EPISODE"
                            } else {
                                "SERVERS"
                            },
                            isTv
                        )
                    }
                    if (!isTv && (!tracksReady ||
                        qualityPendingBusy != null)
                    ) {
                        item(key = "server:wavy") {
                            LinearWavyProgressIndicator(
                                color = AccentStore.current.color,
                                trackColor = Color.White
                                    .copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = 12.dp,
                                        vertical = 6.dp
                                    )
                            )
                        }
                    }
                    // Each server named once, in the same
                    // order Quality shows (preferred type/
                    // server/language first); its languages
                    // and qualities ride inside the row.
                    // Picking it plays its best-ranked
                    // link, same consumer as Quality rows.
                    if (serverStatusSummary.isNotBlank()) {
                        item(key = "server:status") {
                            PlayerSettingsNote(
                                serverStatusSummary, isTv
                            )
                        }
                    }
                    val orderedPositions =
                        qualityEntries
                            .filter { it.contentType == "q-row" }
                            .map { it.rowIndex }
                    val serverGroups = LinkedHashMap<
                        String,
                        MutableList<IndexedValue<
                            com.xanyme.app.data.StreamEngine
                                .QualityPanelRow>>
                        >()
                    fun addServerRow(pos: Int) {
                        val row = effectiveQualityRows[pos]
                        // Language in the key: same-server
                        // Japanese/English are two Server
                        // rows, never one merged choice.
                        val key = qualityServerKey(
                            row.group,
                            row.server,
                            row.language
                        )
                        serverGroups.getOrPut(key) {
                            mutableListOf()
                        } += IndexedValue(pos, row)
                    }
                    orderedPositions.forEach(::addServerRow)
                    effectiveQualityRows.indices
                        .filter { it !in orderedPositions }
                        .forEach(::addServerRow)
                    val serverFirst =
                        serverGroups.entries.toList()
                    if (serverFirst.isEmpty() &&
                        untriedPendingServers.isEmpty() &&
                        qualityDroppedServers.isEmpty()
                    ) {
                        item(key = "server:none") {
                            PlayerSettingsNote(
                                "No servers loaded yet. " +
                                    "Quality shows them " +
                                    "when they answer.",
                                isTv
                            )
                        }
                    }
                    items(
                        serverFirst.size,
                        key = { "server:row:" + serverFirst[it].key }
                    ) { si ->
                        val rows = serverFirst[si].value
                        val serverName = rows.first().value.server
                        val plainServer =
                            com.xanyme.app.data.StreamWalkPolicy
                                .hosterDisplayLabel(serverName)
                        val first = rows.maxWithOrNull(
                            compareBy(
                                { it.value.resolution },
                                { -it.index }
                            )
                        )!!.value
                        val isCurrent = rows.any {
                            it.index == effectiveCurrentQuality
                        }
                        val resolutions = rows
                            .mapNotNull { it.value.resolution }
                            .distinct().sortedDescending()
                        val rowKey = "server:row:" +
                            serverFirst[si].key
                        // Label states the language once
                        // ("AniDB · Japanese") so the two
                        // same-server rows tell apart at a
                        // glance; a name already carrying
                        // it (word/code) is cleaned first.
                        val serverLanguage = rows.first()
                            .value.language.trim()
                        val displayServer = if (isTv) {
                            plainServer
                        } else {
                            cleanPhoneServerName(plainServer)
                        }
                        val serverLabel = when {
                            serverLanguage.isBlank() ->
                                displayServer
                            else -> {
                                val bare =
                                    qualityServerWithoutLanguage(
                                        displayServer,
                                        serverLanguage
                                    )
                                if (bare.isBlank()) {
                                    serverLanguage
                                } else {
                                    "$bare · $serverLanguage"
                                }
                            }
                        }
                        PlayerSettingsRow(
                            label = serverLabel,
                            detail = listOfNotNull(
                                if (isTv) {
                                    first.group.ifBlank { null }
                                } else {
                                    plainPhoneQualityGroup(
                                        first.group
                                    ).takeIf { it.isNotBlank() }
                                },
                                resolutions.drop(1)
                                    .takeIf { it.isNotEmpty() }
                                    ?.joinToString(" \u00b7 ") {
                                        "${it}p"
                                    }
                            ).joinToString(" \u00b7 ")
                                .ifBlank { null },
                            selected = isCurrent,
                            isTv = isTv,
                            claimFocus = quick && isCurrent &&
                                !canSwitchSource,
                            onClick = {
                                focusRestore.onRowSelected(rowKey)
                                onQuality(first.linkIndex)
                            },
                            focusKey = rowKey,
                            focusRestore = focusRestore,
                            focusGate = gateFor(rowKey),
                            trailingChip = resolutions
                                .firstOrNull()?.let { "${it}p" },
                            playing = isCurrent
                        )
                    }
                    val serverOtherCount =
                        untriedPendingServers.size +
                            qualityDroppedServers.size
                    if (serverOtherCount > 0) {
                        item(key = "server:other-servers") {
                            PlayerSettingsRow(
                                label = "Other servers",
                                // Counts once, in the
                                // status note above.
                                detail =
                                    if (showOtherServers) {
                                        "Tap to hide"
                                    } else {
                                        "Tap to show"
                                    },
                                selected = false,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    otherServersUserToggled = true
                                    showOtherServers =
                                        !showOtherServers
                                },
                                focusKey = "server:other-servers",
                                focusRestore = focusRestore,
                                focusGate = gateFor(
                                    "server:other-servers"
                                ),
                                plain = true
                            )
                        }
                    }
                    if (showOtherServers &&
                        untriedPendingServers.isNotEmpty()) {
                        item(key = "server:pending-head") {
                            PlayerSettingsGroupHeader(
                                "NOT TRIED YET",
                                isTv
                            )
                        }
                        items(
                            untriedPendingServers.size,
                            key = {
                                "server:pending:" +
                                    untriedPendingServers[it]
                            }
                        ) { pi ->
                            val pendingName =
                                untriedPendingServers[pi]
                            val busy =
                                qualityPendingBusy == pendingName
                            PlayerSettingsRow(
                                // Plain unique label as-is:
                                // cleaning it would strip
                                // the stated language.
                                label = pendingName,
                                selected = busy,
                                detail = when {
                                    busy ->
                                        "Loading this server…"
                                    qualityPendingBusy != null ->
                                        "Tap to try this " +
                                            "server instead"
                                    else ->
                                        "Tap to load and play " +
                                            "this server"
                                },
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    run {
                                        focusRestore
                                            .onRowSelected(
                                                "server:pending:" +
                                                    pendingName
                                            )
                                        onPendingServer(
                                            pendingName
                                        )
                                    }
                                },
                                focusKey = "server:pending:" +
                                    pendingName,
                                focusRestore = focusRestore,
                                focusGate = gateFor(
                                    "server:pending:" +
                                        pendingName
                                ),
                                plain = true
                            )
                        }
                    }
                    // Failed servers listed with their
                    // plain reason, tappable to retry —
                    // same rows as Quality, never a joined
                    // note the viewer cannot act on.
                    if (showOtherServers &&
                        qualityDroppedServers.isNotEmpty()) {
                        item(key = "server:dropped-head") {
                            PlayerSettingsGroupHeader(
                                "DIDN'T ANSWER",
                                isTv
                            )
                        }
                        items(
                            qualityDroppedServers.size,
                            key = {
                                "server:dropped:" +
                                    qualityDroppedServers[it]
                            }
                        ) { di ->
                            val droppedName =
                                qualityDroppedServers[di]
                            // Same language gate as the
                            // Quality sheet: a bare dropped
                            // row never resolves a stated-
                            // language pending variant.
                            val pickLabel =
                                com.xanyme.app.data
                                    .StreamWalkPolicy
                                    .droppedRetryPick(
                                        qualityDroppedServers,
                                        di,
                                        qualityPendingServers
                                    )
                            val plainReason =
                                plainServerFailureReason(
                                    droppedReasonFor(droppedName)
                                )
                            PlayerSettingsRow(
                                label = com.xanyme.app.data
                                    .StreamWalkPolicy
                                    .hosterDisplayLabel(
                                        droppedName
                                    ),
                                selected =
                                    qualityPendingBusy != null &&
                                        sameServerRow(
                                            qualityPendingBusy,
                                            droppedName
                                        ),
                                detail = when {
                                    qualityPendingBusy != null &&
                                        sameServerRow(
                                            qualityPendingBusy,
                                            droppedName
                                        ) ->
                                        "Loading this server\u2026"
                                    else ->
                                        "$plainReason \u00b7 tap " +
                                            "to try this " +
                                            "server again"
                                },
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    run {
                                        droppedTapName =
                                            droppedName
                                        focusRestore
                                            .onRowSelected(
                                                "server:dropped:" +
                                                    droppedName
                                            )
                                        // Retry this same
                                        // server, always.
                                        onPendingServer(
                                            pickLabel
                                                ?: droppedName
                                        )
                                    }
                                },
                                focusKey = "server:dropped:" +
                                    droppedName,
                                focusRestore = focusRestore,
                                focusGate = gateFor(
                                    "server:dropped:" +
                                        droppedName
                                ),
                                plain = true
                            )
                        }
                    }
                }
                // ---------- PLAYBACK ----------
                if ("playback" in sections) {
                    item { PlayerSettingsGroupHeader("PLAYBACK", isTv) }
                    // Speed lives in the Speed tab only
                    // (REA §9) — no second copy here.
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Screen fit",
                            value = listOf("Fit", "Fill", "Stretch")
                                .getOrElse(resizePref) { "Fit" },
                            expanded = expanded == "fit",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:fit")
                                expanded =
                                    if (expanded == "fit") null else "fit"
                            },
                            focusKey = "sum:fit",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:fit")
                        )
                    }
                    if (expanded == "fit") {
                        items(3) { i ->
                            PlayerSettingsRow(
                                label = listOf(
                                    "Fit", "Fill — zoom to fill", "Stretch"
                                )[i],
                                selected = resizePref == i,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("resize:$i")
                                    onResize(i)
                                },
                                focusKey = "resize:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("resize:$i")
                            )
                        }
                    }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Player background",
                            value = com.xanyme.app.ui.theme
                                .AppearanceStore
                                .PLAYER_BG_LABELS
                                .getOrElse(playerBackground) {
                                    "Black"
                                },
                            expanded = expanded == "playerbg",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:playerbg")
                                expanded =
                                    if (expanded == "playerbg") null else "playerbg"
                            },
                            focusKey = "sum:playerbg",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:playerbg")
                        )
                    }
                    if (expanded == "playerbg") {
                        items(3) { i ->
                            PlayerSettingsRow(
                                label = com.xanyme.app.ui.theme
                                    .AppearanceStore
                                    .PLAYER_BG_LABELS[i],
                                detail = when (i) {
                                    1 -> "Soft poster colour wash"
                                    2 -> "Poster art on the sides"
                                    else -> "Clean black sides"
                                },
                                selected = playerBackground == i,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("playerbg:$i")
                                    onPlayerBackground(i)
                                },
                                focusKey = "playerbg:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("playerbg:$i")
                            )
                        }
                    }
                    if (!isTv) {
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Brightness",
                            value = if (brightness < 0) {
                                "System"
                            } else {
                                "$brightness%"
                            },
                            expanded = expanded == "bright",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:bright")
                                expanded =
                                    if (expanded == "bright") null else "bright"
                            },
                            focusKey = "sum:bright",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:bright")
                        )
                    }
                    if (expanded == "bright") {
                        items(5) { i ->
                            val b = listOf(-1, 25, 50, 75, 100)[i]
                            PlayerSettingsRow(
                                label = if (b < 0) "System" else "$b%",
                                selected = brightness == b,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("bright:$i")
                                    onBrightness(b)
                                },
                                focusKey = "bright:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("bright:$i")
                            )
                        }
                    }
                    }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Decoder",
                            value = if (decoderSoftware) {
                                "Software"
                            } else {
                                "Hardware"
                            },
                            expanded = expanded == "decoder",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:decoder")
                                expanded = if (expanded == "decoder") {
                                    null
                                } else {
                                    "decoder"
                                }
                            },
                            focusKey = "sum:decoder",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:decoder")
                        )
                    }
                    if (expanded == "decoder") {
                        item {
                            PlayerSettingsRow(
                                label = "Hardware (normal)",
                                selected = !decoderSoftware,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("decoder:hw")
                                    onDecoder(false)
                                },
                                focusKey = "decoder:hw",
                                focusRestore = focusRestore,
                                focusGate = gateFor("decoder:hw")
                            )
                        }
                        item {
                            PlayerSettingsRow(
                                label = "Software (fix stutter)",
                                selected = decoderSoftware,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("decoder:sw")
                                    onDecoder(true)
                                },
                                focusKey = "decoder:sw",
                                focusRestore = focusRestore,
                                focusGate = gateFor("decoder:sw")
                            )
                        }
                    }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Sleep timer",
                            value = when (sleepSelection) {
                                0 -> "Off"
                                -1 -> "End of episode"
                                else -> "$sleepSelection min"
                            },
                            expanded = expanded == "sleep",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:sleep")
                                expanded =
                                    if (expanded == "sleep") null else "sleep"
                            },
                            focusKey = "sum:sleep",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:sleep")
                        )
                    }
                    if (expanded == "sleep") {
                        items(6) { i ->
                            val sel = listOf(0, 15, 30, 45, 60, -1)[i]
                            PlayerSettingsRow(
                                label = listOf(
                                    "Off", "15 min", "30 min", "45 min",
                                    "60 min", "End of episode"
                                )[i],
                                selected = sleepSelection == sel,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("sleep:$i")
                                    onSleep(sel)
                                },
                                focusKey = "sleep:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("sleep:$i")
                            )
                        }
                    }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Skip buttons",
                            value = "$skipAmountSec seconds",
                            expanded = expanded == "skip",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:skip")
                                expanded =
                                    if (expanded == "skip") null else "skip"
                            },
                            focusKey = "sum:skip",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:skip")
                        )
                    }
                    if (expanded == "skip") {
                        items(PlayerPrefs.SKIP_AMOUNT_CHOICES.size) { i ->
                            val sec = PlayerPrefs.SKIP_AMOUNT_CHOICES[i]
                            PlayerSettingsRow(
                                label = "$sec seconds",
                                selected = skipAmountSec == sec,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("skip:$i")
                                    onSkipAmount(sec)
                                },
                                focusKey = "skip:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("skip:$i")
                            )
                        }
                    }
                    item {
                        // Time display (Patch F3).
                        PlayerSettingsSummaryRow(
                            label = "Time display",
                            value = if (timeDisplay ==
                                PlayerPrefs.TIME_REMAINING
                            ) {
                                "Remaining"
                            } else {
                                "Elapsed + total"
                            },
                            expanded = expanded == "timedisplay",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected(
                                    "sum:timedisplay"
                                )
                                expanded = if (
                                    expanded == "timedisplay"
                                ) {
                                    null
                                } else {
                                    "timedisplay"
                                }
                            },
                            focusKey = "sum:timedisplay",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:timedisplay")
                        )
                    }
                    if (expanded == "timedisplay") {
                        items(2) { i ->
                            val mode = listOf(
                                PlayerPrefs.TIME_ELAPSED_TOTAL,
                                PlayerPrefs.TIME_REMAINING
                            )[i]
                            PlayerSettingsRow(
                                label = listOf(
                                    "Elapsed + total", "Remaining"
                                )[i],
                                detail = listOf(
                                    "12:34 / 24:00", "-11:26 left"
                                )[i],
                                selected = timeDisplay == mode,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected(
                                        "timedisplay:$i"
                                    )
                                    onTimeDisplay(mode)
                                },
                                focusKey = "timedisplay:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor(
                                    "timedisplay:$i"
                                )
                            )
                        }
                    }
                    // Patch C: touch gesture toggles,
                    // phone only — the TV panel is
                    // untouched (no rows, no focus stops).
                    if (!isTv) {
                        item {
                            PlayerSettingsGroupHeader(
                                "TOUCH", isTv
                            )
                        }
                        item {
                            PlayerSettingsToggleRow(
                                label = "Swipe left for brightness",
                                checked = swipeBrightness,
                                isTv = isTv,
                                onClick = {
                                    focusRestore.onRowSelected(
                                        "tgl:swipebright"
                                    )
                                    onSwipeBrightness(
                                        !swipeBrightness
                                    )
                                },
                                focusKey = "tgl:swipebright",
                                focusRestore = focusRestore,
                                focusGate = gateFor(
                                    "tgl:swipebright"
                                )
                            )
                        }
                        item {
                            PlayerSettingsToggleRow(
                                label = "Swipe right for volume",
                                checked = swipeVolume,
                                isTv = isTv,
                                onClick = {
                                    focusRestore.onRowSelected(
                                        "tgl:swipevol"
                                    )
                                    onSwipeVolume(!swipeVolume)
                                },
                                focusKey = "tgl:swipevol",
                                focusRestore = focusRestore,
                                focusGate = gateFor("tgl:swipevol")
                            )
                        }
                        item {
                            PlayerSettingsToggleRow(
                                label = "Swipe sideways to seek",
                                checked = seekSwipe,
                                isTv = isTv,
                                onClick = {
                                    focusRestore.onRowSelected(
                                        "tgl:seekswipe"
                                    )
                                    onSeekSwipe(!seekSwipe)
                                },
                                focusKey = "tgl:seekswipe",
                                focusRestore = focusRestore,
                                focusGate = gateFor(
                                    "tgl:seekswipe"
                                )
                            )
                        }
                    }
                }
                // ---------- SKIP & NEXT ----------
                if ("skipnext" in sections) {
                    item { PlayerSettingsGroupHeader("SKIP & NEXT", isTv) }
                    item {
                        // Skip mode (Patch F3): how opening/
                        // ending segments are handled; the
                        // two switches below choose which.
                        PlayerSettingsSummaryRow(
                            label = "Skip Intro/Outro",
                            value = PlayerPrefs.SKIP_MODE_LABELS[
                                PlayerPrefs.SKIP_MODE_CHOICES
                                    .indexOf(skipMode)
                                    .coerceAtLeast(0)
                            ],
                            expanded = expanded == "skipmode",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected(
                                    "sum:skipmode"
                                )
                                expanded = if (
                                    expanded == "skipmode"
                                ) {
                                    null
                                } else {
                                    "skipmode"
                                }
                            },
                            focusKey = "sum:skipmode",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:skipmode")
                        )
                    }
                    if (expanded == "skipmode") {
                        items(
                            PlayerPrefs.SKIP_MODE_CHOICES.size
                        ) { i ->
                            val mode =
                                PlayerPrefs.SKIP_MODE_CHOICES[i]
                            PlayerSettingsRow(
                                label = PlayerPrefs
                                    .SKIP_MODE_LABELS[i],
                                detail = listOf(
                                    "Show the Skip button",
                                    "Skip every time",
                                    "Skip the first time each episode",
                                    "No Skip button"
                                )[i],
                                selected = skipMode == mode,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected(
                                        "skipmode:$i"
                                    )
                                    onSkipMode(mode)
                                },
                                focusKey = "skipmode:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("skipmode:$i")
                            )
                        }
                    }
                    item {
                        PlayerSettingsToggleRow(
                            label = "Skip opening",
                            checked = autoSkipOp,
                            isTv = isTv,
                            onClick = {
                                focusRestore.onRowSelected("tgl:autoskipop")
                                onAutoSkipOp(!autoSkipOp)
                            },
                            focusKey = "tgl:autoskipop",
                            focusRestore = focusRestore,
                            focusGate = gateFor("tgl:autoskipop")
                        )
                    }
                    item {
                        PlayerSettingsToggleRow(
                            label = "Skip ending",
                            checked = autoSkipEd,
                            isTv = isTv,
                            onClick = {
                                focusRestore.onRowSelected("tgl:autoskiped")
                                onAutoSkipEd(!autoSkipEd)
                            },
                            focusKey = "tgl:autoskiped",
                            focusRestore = focusRestore,
                            focusGate = gateFor("tgl:autoskiped")
                        )
                    }
                    item {
                        PlayerSettingsToggleRow(
                            label = "Play next automatically",
                            checked = autoplayNext,
                            isTv = isTv,
                            onClick = {
                                focusRestore.onRowSelected("tgl:autoplay")
                                onAutoplayNext(!autoplayNext)
                            },
                            focusKey = "tgl:autoplay",
                            focusRestore = focusRestore,
                            focusGate = gateFor("tgl:autoplay")
                        )
                    }
                }
                // ---------- MORE ----------
                if ("more" in sections) {
                    item {
                        PlayerSettingsGroupHeader(
                            "EPISODE & SCREEN", isTv
                        )
                    }
                    if (onEpisodeList != null) {
                        item {
                            PlayerSettingsRow(
                                label = "Episode list",
                                selected = false,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("more:episodes")
                                    onEpisodeList()
                                },
                                focusKey = "more:episodes",
                                focusRestore = focusRestore,
                                focusGate = gateFor("more:episodes")
                            )
                        }
                    }
                    if (hasPrev) {
                        item {
                            PlayerSettingsRow(
                                label = "Prev",
                                selected = false,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("ep:prev")
                                    onPrevEpisode()
                                },
                                focusKey = "ep:prev",
                                focusRestore = focusRestore,
                                focusGate = gateFor("ep:prev")
                            )
                        }
                    }
                    if (onToggleFullScreen != null) {
                        item {
                            PlayerSettingsToggleRow(
                                label = "Full screen",
                                checked = fullScreen,
                                isTv = isTv,
                                onClick = {
                                    focusRestore
                                        .onRowSelected("tgl:fullscreen")
                                    onToggleFullScreen()
                                },
                                focusKey = "tgl:fullscreen",
                                focusRestore = focusRestore,
                                focusGate = gateFor("tgl:fullscreen")
                            )
                        }
                    }
                    if (onDownloadEpisode != null) {
                        item {
                            PlayerSettingsRow(
                                label = "Download this episode",
                                selected = false,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("more:download")
                                    onDownloadEpisode()
                                },
                                focusKey = "more:download",
                                focusRestore = focusRestore,
                                focusGate = gateFor("more:download")
                            )
                        }
                    }
                    if (onPictureInPicture != null) {
                        item {
                            PlayerSettingsRow(
                                label = "Picture in picture",
                                selected = false,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = { onPictureInPicture() },
                                focusKey = "more:pip",
                                focusRestore = focusRestore,
                                focusGate = gateFor("more:pip")
                            )
                        }
                    }
                    if (onLockScreen != null) {
                        item {
                            PlayerSettingsRow(
                                label = "Lock screen",
                                selected = false,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("more:lock")
                                    onLockScreen()
                                },
                                focusKey = "more:lock",
                                focusRestore = focusRestore,
                                focusGate = gateFor("more:lock")
                            )
                        }
                    }
                    run {
                        item(key = "more:stats-hud") {
                            PlayerSettingsRow(
                                label = "Playback numbers",
                                detail = if (statsHud) {
                                    "On — showing on the video"
                                } else {
                                    "Show speed and buffer " +
                                        "numbers on the video"
                                },
                                selected = statsHud,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore
                                        .onRowSelected(
                                            "more:stats-hud"
                                        )
                                    onStatsHud(!statsHud)
                                },
                                focusKey = "more:stats-hud",
                                focusRestore = focusRestore,
                                focusGate = gateFor(
                                    "more:stats-hud"
                                )
                            )
                        }
                    }
                    item {
                        PlayerSettingsToggleRow(
                            label = "Keep playing in background",
                            checked = backgroundPlay,
                            isTv = isTv,
                            onClick = {
                                focusRestore.onRowSelected("tgl:background")
                                onBackgroundPlay(!backgroundPlay)
                            },
                            focusKey = "tgl:background",
                            focusRestore = focusRestore,
                            focusGate = gateFor("tgl:background")
                        )
                    }
                }
                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
        if (exiting) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .inputDisabled(true)
            )
        }
    }
}

@Composable
internal fun PlayerSettingsNote(
    text: String,
    isTv: Boolean,
    // Only server headers truncate (stable height);
    // ordinary notes wrap fully, never ellipsised.
    truncate: Boolean = false
) {
    Text(
        text,
        color = Color(0xFFAAAAAA),
        fontSize = if (isTv) su(14f) else 14.sp,
        lineHeight = if (isTv) su(19f) else 20.sp,
        // Phone server headers wrap to two lines
        // inside a reserved height instead of
        // ellipsising the language away; TV keeps
        // its one-line header exact.
        maxLines = if (truncate) 1 else Int.MAX_VALUE,
        overflow = if (truncate) {
            androidx.compose.ui.text.style
                .TextOverflow.Ellipsis
        } else {
            androidx.compose.ui.text.style
                .TextOverflow.Clip
        },
        modifier = Modifier
            .heightIn(
                min = if (truncate) {
                    if (isTv) du(32f) else 40.dp
                } else {
                    0.dp
                }
            )
            .padding(
                horizontal = 14.dp,
                vertical = if (isTv) 4.dp else 6.dp
            )
    )
}

/** Row icon tile, picked from the row's own label so
 *  every grouped-card row carries an icon without a
 *  hundred call sites naming one. */
internal fun playerSettingsRowIcon(label: String): ImageVector {
    val l = label.lowercase()
    return when {
        "subtitle" in l || "second" in l ->
            Icons.Filled.Subtitles
        "audio" in l || "volume" in l || "boost" in l ->
            Icons.Filled.VolumeUp
        "quality" in l || "resolution" in l ||
            "auto" == l || l.endsWith("p") &&
            l.dropLast(1).all { it.isDigit() } ->
            Icons.Filled.HighQuality
        "server" in l || "source" in l ->
            Icons.Filled.SwapHoriz
        "speed" in l || l.endsWith("\u00d7") ->
            Icons.Filled.Speed
        "skip" in l || "opening" in l || "ending" in l ->
            Icons.Filled.FastForward
        "restart" in l -> Icons.Filled.FastRewind
        "prev" in l -> Icons.Filled.SkipPrevious
        "episode" in l -> Icons.Filled.List
        "external" in l || "download" in l ->
            Icons.Filled.OpenInNew
        "picture" in l -> Icons.Filled.PictureInPictureAlt
        "lock" in l -> Icons.Filled.Lock
        "full screen" in l || "screen fit" in l ||
            "fit" == l || "fill" in l || "stretch" in l ->
            Icons.Filled.Fullscreen
        "brightness" in l || "background" in l ->
            Icons.Filled.LightMode
        "play next" in l || "keep playing" in l ->
            Icons.Filled.PlayArrow
        "off" == l -> Icons.Filled.Subtitles
        else -> Icons.Filled.Settings
    }
}

@Composable
internal fun PlayerSettingsIconTile(
    label: String,
    isTv: Boolean,
    focused: Boolean,
    plain: Boolean = false
) {
    Box(
        modifier = Modifier
            .size(if (isTv) du(38f) else 38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    isTv && focused ->
                        AccentStore.onColor.copy(alpha = 0.16f)
                    plain -> Color.White.copy(alpha = 0.04f)
                    else -> AccentStore.current.color
                        .copy(alpha = 0.16f)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            playerSettingsRowIcon(label),
            contentDescription = null,
            tint = when {
                isTv && focused -> AccentStore.onColor
                plain -> Color.White.copy(alpha = 0.55f)
                else -> AccentStore.current.color
            },
            modifier = Modifier.size(
                if (isTv) du(20f) else 20.dp
            )
        )
    }
}

/** Grouped-card summary row: icon tile, label, value
 *  pill, chevron. TV focus = accent row + halo ring. */
@Composable
internal fun PlayerSettingsSummaryRow(
    label: String,
    value: String,
    expanded: Boolean,
    isTv: Boolean,
    claimFocus: Boolean,
    onClick: () -> Unit,
    focusKey: String? = null,
    focusRestore: PanelFocusRestore? = null,
    focusGate: FocusGate? = null,
    showChevron: Boolean = true,
    enabled: Boolean = true
) {
    if (focusKey != null && focusRestore != null && focusGate != null) {
        val pending = focusRestore.pendingKey
        LaunchedEffect(pending) {
            if (pending == focusKey) {
                focusGate.claim()
                focusRestore.onRowFocused(focusKey)
            }
        }
    }
    var focused by remember(focusKey, label) { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .then(
                if (isTv) {
                    Modifier.height(du(56f))
                } else {
                    Modifier.heightIn(min = 56.dp)
                }
            )
            .then(
                if (claimFocus) {
                    Modifier.tvClaimFocusUntilDelivered(isTv)
                } else {
                    Modifier
                }
            )
            .then(
                if (focusGate != null) Modifier.focusGate(focusGate)
                else Modifier
            )
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused && focusKey != null) {
                    focusRestore?.onRowFocused(focusKey)
                }
            }
            .clip(shape)
            .background(
                if (isTv && focused) {
                    AccentStore.current.color
                } else {
                    Color.White.copy(alpha = 0.055f)
                }
            )
            .border(
                1.dp,
                if (isTv && focused) {
                    AccentStore.onColor
                } else {
                    Color.White.copy(alpha = 0.08f)
                },
                shape
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(
                horizontal = if (isTv) du(12f) else 12.dp,
                vertical = if (isTv) 0.dp else 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val main = if (isTv && focused) {
            AccentStore.onColor
        } else {
            Color.White
        }
        PlayerSettingsIconTile(label, isTv, focused)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            label,
            color = main,
            fontSize = if (isTv) su(17f) else 17.sp,
            fontWeight = androidx.compose.ui.text.font
                .FontWeight.Medium,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style
                .TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (value.isNotBlank()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(
                        if (isTv && focused) {
                            AccentStore.onColor
                                .copy(alpha = 0.16f)
                        } else {
                            Color.White.copy(alpha = 0.08f)
                        }
                    )
                    .padding(
                        horizontal = 10.dp, vertical = 5.dp
                    )
            ) {
                Text(
                    value,
                    color = if (isTv && focused) {
                        AccentStore.onColor
                    } else {
                        Color(0xFFC9C9D2)
                    },
                    fontSize = if (isTv) su(14f) else 14.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style
                        .TextOverflow.Ellipsis
                )
            }
        }
        if (showChevron) {
            Text(
                if (expanded) "\u25be" else "\u203a",
                color = if (isTv && focused) {
                    AccentStore.onColor
                } else {
                    Color(0xFF8F8F9A)
                },
                fontSize = if (isTv) su(18f) else 18.sp,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

/** Grouped-card header: accent bar + small caps. */
@Composable
internal fun PlayerSettingsGroupHeader(text: String, isTv: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = if (isTv) du(32f) else 36.dp)
            .padding(
                start = if (isTv) du(4f) else 4.dp,
                top = if (isTv) du(12f) else 14.dp,
                bottom = if (isTv) du(4f) else 6.dp
            )
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(if (isTv) du(16f) else 16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(AccentStore.current.color)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text,
            color = Color(0xFFB9B9C4),
            fontSize = if (isTv) su(12f) else 12.sp,
            fontWeight = androidx.compose.ui.text.font
                .FontWeight.Bold,
            letterSpacing = if (isTv) su(1.6f) else 1.6.sp,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style
                .TextOverflow.Ellipsis
        )
    }
}

/** Grouped-card toggle row: icon tile, label, switch. */
@Composable
internal fun PlayerSettingsToggleRow(
    label: String,
    checked: Boolean,
    isTv: Boolean,
    onClick: () -> Unit,
    focusKey: String? = null,
    focusRestore: PanelFocusRestore? = null,
    focusGate: FocusGate? = null
) {
    if (focusKey != null && focusRestore != null && focusGate != null) {
        val pending = focusRestore.pendingKey
        LaunchedEffect(pending) {
            if (pending == focusKey) {
                focusGate.claim()
                focusRestore.onRowFocused(focusKey)
            }
        }
    }
    var focused by remember(focusKey, label) { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .then(
                if (isTv) {
                    Modifier.height(du(56f))
                } else {
                    Modifier.heightIn(min = 56.dp)
                }
            )
            .then(
                if (focusGate != null) Modifier.focusGate(focusGate)
                else Modifier
            )
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused && focusKey != null) {
                    focusRestore?.onRowFocused(focusKey)
                }
            }
            .clip(shape)
            .background(
                if (isTv && focused) {
                    AccentStore.current.color
                } else {
                    Color.White.copy(alpha = 0.055f)
                }
            )
            .border(
                1.dp,
                if (isTv && focused) {
                    AccentStore.onColor
                } else {
                    Color.White.copy(alpha = 0.08f)
                },
                shape
            )
            .clickable { onClick() }
            .padding(
                horizontal = if (isTv) du(12f) else 12.dp,
                vertical = if (isTv) 0.dp else 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlayerSettingsIconTile(label, isTv, focused)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            label,
            color = if (isTv && focused) {
                AccentStore.onColor
            } else {
                Color.White
            },
            fontSize = if (isTv) su(17f) else 17.sp,
            fontWeight = androidx.compose.ui.text.font
                .FontWeight.Medium,
            maxLines = if (isTv) 1 else 2,
            overflow = androidx.compose.ui.text.style
                .TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .width(if (isTv) du(52f) else 52.dp)
                .height(if (isTv) du(30f) else 30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(
                    if (checked) {
                        AccentStore.current.color
                    } else {
                        Color(0xFF3A3A42)
                    }
                )
                .padding(3.dp),
            contentAlignment = if (checked) {
                Alignment.CenterEnd
            } else {
                Alignment.CenterStart
            }
        ) {
            Box(
                modifier = Modifier
                    .size(if (isTv) du(24f) else 24.dp)
                    .clip(
                        androidx.compose.foundation.shape
                            .CircleShape
                    )
                    .background(
                        if (checked) {
                            AccentStore.onColor
                        } else {
                            Color.White
                        }
                    )
            )
        }
    }
}

/** Grouped-card choice row: 56dp icon row, label +
 *  detail, resolution/count chip, Playing pill, check
 *  when selected. [plain] rows (failed / not-tried
 *  servers inside the collapsed group) drop the card
 *  fill so working servers stay the loud ones. TV
 *  focus = accent row + halo ring, exact as before. */
@Composable
internal fun PlayerSettingsRow(
    label: String,
    selected: Boolean,
    detail: String? = null,
    isTv: Boolean,
    claimFocus: Boolean,
    onClick: () -> Unit,
    focusKey: String? = null,
    focusRestore: PanelFocusRestore? = null,
    focusGate: FocusGate? = null,
    onUpKey: (() -> Unit)? = null,
    reserveDetailHeight: Boolean = false,
    trailingChip: String? = null,
    playing: Boolean = false,
    plain: Boolean = false
) {
    if (focusKey != null && focusRestore != null && focusGate != null) {
        val pending = focusRestore.pendingKey
        LaunchedEffect(pending) {
            if (pending == focusKey) {
                focusGate.claim()
                focusRestore.onRowFocused(focusKey)
            }
        }
    }
    var focused by remember(focusKey, label) { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (plain) 2.dp else 6.dp)
            .then(
                if (reserveDetailHeight) {
                    // Compact fixed height: phone 64dp,
                    // TV 56 — detail one line, rows
                    // never move when detail lands.
                    Modifier.height(
                        if (isTv) du(56f) else 64.dp
                    )
                } else {
                    Modifier.heightIn(
                        min = if (isTv) du(56f) else 56.dp
                    )
                }
            )
            .then(
                if (claimFocus) {
                    Modifier.tvClaimFocusUntilDelivered(isTv)
                } else {
                    Modifier
                }
            )
            .then(
                if (focusGate != null) Modifier.focusGate(focusGate)
                else Modifier
            )
            .then(
                if (onUpKey != null) {
                    Modifier.onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            event.key == Key.DirectionUp
                        ) {
                            onUpKey()
                        }
                        false
                    }
                } else {
                    Modifier
                }
            )
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused && focusKey != null) {
                    focusRestore?.onRowFocused(focusKey)
                }
            }
            .clip(shape)
            .background(
                when {
                    isTv && focused ->
                        AccentStore.current.color
                    plain -> Color.Transparent
                    selected -> AccentStore.current.color
                        .copy(alpha = 0.14f)
                    else -> Color.White.copy(alpha = 0.055f)
                }
            )
            .border(
                1.dp,
                when {
                    isTv && focused -> AccentStore.onColor
                    plain -> Color.Transparent
                    selected -> AccentStore.current.color
                        .copy(alpha = 0.55f)
                    else -> Color.White.copy(alpha = 0.08f)
                },
                shape
            )
            .clickable { onClick() }
            .padding(
                horizontal = if (isTv) du(12f) else 12.dp,
                vertical = if (isTv) 0.dp else 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlayerSettingsIconTile(label, isTv, focused, plain)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                color = when {
                    isTv && focused -> AccentStore.onColor
                    plain -> Color.White.copy(alpha = 0.78f)
                    else -> Color.White
                },
                fontSize = if (isTv) su(17f) else 17.sp,
                fontWeight = if (selected || playing) {
                    androidx.compose.ui.text.font
                        .FontWeight.Bold
                } else {
                    androidx.compose.ui.text.font
                        .FontWeight.Medium
                },
                maxLines = if (reserveDetailHeight) 1 else 2,
                overflow = androidx.compose.ui.text.style
                    .TextOverflow.Ellipsis
            )
            if (detail != null) {
                Text(
                    detail,
                    color = if (isTv && focused) {
                        AccentStore.onColor.copy(alpha = 0.75f)
                    } else {
                        Color(0xFF9A9AA5)
                    },
                    fontSize = if (isTv) su(13f) else 14.sp,
                    lineHeight = if (isTv) su(17f) else 19.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style
                        .TextOverflow.Ellipsis,
                    modifier = if (isTv) {
                        Modifier
                    } else {
                        Modifier.padding(top = 2.dp)
                    }
                )
            }
        }
        if (trailingChip != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isTv && focused) {
                            AccentStore.onColor
                                .copy(alpha = 0.16f)
                        } else {
                            Color.White.copy(alpha = 0.09f)
                        }
                    )
                    .padding(
                        horizontal = 8.dp, vertical = 4.dp
                    )
            ) {
                Text(
                    trailingChip,
                    color = if (isTv && focused) {
                        AccentStore.onColor
                    } else {
                        Color(0xFFD8D8E0)
                    },
                    fontSize = if (isTv) su(13f) else 13.sp,
                    fontWeight = androidx.compose.ui.text.font
                        .FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
        if (playing) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(
                        if (isTv && focused) {
                            AccentStore.onColor
                        } else {
                            AccentStore.current.color
                        }
                    )
                    .padding(
                        horizontal = 10.dp, vertical = 5.dp
                    )
            ) {
                Text(
                    "Playing",
                    color = if (isTv && focused) {
                        AccentStore.current.color
                    } else {
                        AccentStore.onColor
                    },
                    fontSize = if (isTv) su(13f) else 13.sp,
                    fontWeight = androidx.compose.ui.text.font
                        .FontWeight.Bold,
                    maxLines = 1
                )
            }
        } else if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                Icons.Filled.Check,
                contentDescription = "Selected",
                tint = if (isTv && focused) {
                    AccentStore.onColor
                } else {
                    AccentStore.current.color
                },
                modifier = Modifier.size(
                    if (isTv) du(20f) else 20.dp
                )
            )
        }
    }
}



/**
 * The TV player's ONE chrome (1.15.0, spec §3.7 as corrected by
 * C-N8), split for the transitions pack (1.16.0): the top scrim
 * (title / episode / FILLER badge / the sleep timer's line) is
 * [TvChromeTopBar], the bottom scrim (seek row + the centred
 * Episodes · Audio & subs · Next episode pill row) is
 * [TvChromeBottomBar], and the paused centre mark rides the
 * pack TvPlayerChrome's scrim slot at the call site. The pack
 * wrapper owns the show/hide animation; these two are the
 * chrome's contents, unchanged. Speed, Quality, Sources and
 * Fit are NOT a second overlay — they are pages of the
 * track/settings menu this chrome opens. All metrics are design
 * units via the TV foundation (du/su); the player is fullscreen,
 * so paddings measure from the screen edge.
 *
 * 1.17.9: the "No play/pause button: OK toggles" rule above
 * is RETIRED — it was the convicted root of the owner's
 * "I can't pause the video": OK's toggle only flipped the
 * controls' visibility and never touched the player. The
 * bottom bar now leads its pill row with a real Pause/Play
 * pill, the seek bar's own OK toggles play/pause, and the
 * root anchor's click (TV) pauses/plays while showing the
 * bar. Remote media keys work too (PlayerRootBox).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun TvChromeTopBar(
    title: String,
    episodeLabel: String,
    isFillerEpisode: Boolean,
    sleepLabel: String?,
    // Essentials top row (1.22.9, rows 81-82, owner Option
    // A): Lock / Screen fit / Speed, reached by Up from the
    // seek bar, Down returns to it. They hide with the
    // chrome (this bar only composes inside TvPlayerChrome).
    seekGate: FocusGate? = null,
    topRowRequester: FocusRequester? = null,
    speedLabel: String = "1×",
    fitLabel: String = "Fit",
    onLock: () -> Unit = {},
    onCycleFit: () -> Unit = {},
    onCycleSpeed: () -> Unit = {},
    onSettings: () -> Unit = {},
    // Optional buttons (Patch F3): Settings/Source may
    // hide; Lock/Fit/Speed/Prev are essential, no flags.
    showSettingsButton: Boolean = true,
    showSourceButton: Boolean = true,
    sourceLabel: String? = null,
    onSource: (() -> Unit)? = null,
    onPrevEpisode: (() -> Unit)? = null,
    onPillRowFocusChanged: (Boolean) -> Unit = {}
) {
    val accent = AccentStore.current.color
        // Top scrim: black 87% → 0, padding L48/T36/R48/B56u.
        // 1.17.1 (Defect 1): every edge is at least the safe
        // frame's inset — at the reference scale the design's
        // top (36) and the sides' 48 in design units can
        // under-run a real-dp overscan margin.
        val safeFrame = LocalTvSafeFrame.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.87f), Color.Transparent)
                    )
                )
                .padding(
                    start = maxOf(du(48f), safeFrame.insetHDp.dp),
                    top = maxOf(du(36f), safeFrame.insetVDp.dp),
                    end = maxOf(du(48f), safeFrame.insetHDp.dp),
                    bottom = du(56f)
                ),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title.ifBlank { episodeLabel },
                    // Over the black top scrim in both themes.
                    color = Color.White,
                    fontSize = su(26f),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(du(4f)))
                Text(
                    episodeLabel,
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = su(16f)
                )
                // Sleep timer (1.16.0): the remaining time sits
                // under the episode label, in the title column —
                // it never shares a line with the title or the
                // episode name, so nothing can collide with it.
                if (sleepLabel != null) {
                    Spacer(modifier = Modifier.height(du(4f)))
                    Text(
                        sleepLabel,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = su(13f)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .then(
                        if (topRowRequester != null) {
                            Modifier.focusRequester(topRowRequester)
                        } else {
                            Modifier
                        }
                    )
                    .focusGroup()
                    .focusRestorer()
                    .onFocusChanged {
                        onPillRowFocusChanged(it.hasFocus)
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvControlPill(
                    label = "Lock",
                    icon = Icons.Filled.Lock,
                    onClick = onLock,
                    seekGate = seekGate,
                    isFirst = true,
                    downToSeek = true
                )
                TvControlPill(
                    label = fitLabel,
                    icon = Icons.Filled.AspectRatio,
                    onClick = onCycleFit,
                    seekGate = seekGate,
                    downToSeek = true
                )
                TvControlPill(
                    label = speedLabel,
                    icon = Icons.Filled.Speed,
                    onClick = onCycleSpeed,
                    seekGate = seekGate,
                    downToSeek = true
                )
                // isLast rides the last VISIBLE pill so
                // Right always stops at the row's end.
                val sourceShown = onSource != null &&
                    showSourceButton
                if (onPrevEpisode != null) {
                    TvControlPill(
                        label = "Prev",
                        icon = Icons.Filled.SkipPrevious,
                        onClick = onPrevEpisode,
                        seekGate = seekGate,
                        isLast = !sourceShown &&
                            !showSettingsButton,
                        downToSeek = true
                    )
                }
                if (sourceShown) {
                    TvControlPill(
                        label = sourceLabel ?: "Source",
                        icon = Icons.Filled.SwapHoriz,
                        onClick = onSource,
                        seekGate = seekGate,
                        isLast = !showSettingsButton,
                        downToSeek = true
                    )
                }
                if (showSettingsButton) {
                    TvControlPill(
                        label = "Settings",
                        icon = Icons.Filled.Settings,
                        onClick = onSettings,
                        seekGate = seekGate,
                        isLast = true,
                        downToSeek = true
                    )
                }
            }
            if (isFillerEpisode) {
                Box(
                    modifier = Modifier
                        .padding(start = du(12f), top = du(4f))
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(du(6f)))
                        .background(accent.copy(alpha = 0.22f))
                        .padding(horizontal = du(8f), vertical = du(3f))
                ) {
                    Text(
                        "FILLER",
                        color = accent,
                        fontSize = su(12f),
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                }
            }
        }
}

/**
 * The TV chrome's bottom scrim (spec §3.7): seek row + the
 * centred Episodes · Audio & subs · Next episode pill row. The
 * seek bar's played / buffered segments mirror real positions
 * and are NOT animated (the pack is explicit) — this slot only
 * rides the wrapper's rise/fade.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun TvChromeBottomBar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    seekGate: FocusGate,
    onSeekBy: (Long) -> Unit,
    onEpisodes: () -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onQuality: () -> Unit,
    onExternal: () -> Unit = {},
    externalPreparing: Boolean = false,
    onSettings: (() -> Unit)? = null,
    onNextEpisode: (() -> Unit)?,
    // 1.17.9: the bar finally carries transport — a
    // Pause/Play pill leads the pill row (the bar's KDoc
    // below records why it had none), and the seek bar's
    // Left/Right step is the viewer's skip-amount setting,
    // passed through to TvSeekBar.
    isPlaying: Boolean = false,
    skipAmountSec: Int = PlayerPrefs.SKIP_AMOUNT_DEFAULT_SEC,
    // Time display (Patch F3) + optional Episodes pill.
    timeRemaining: Boolean = false,
    showEpisodesButton: Boolean = true,
    onTogglePlayPause: () -> Unit = {},
    // 1.22.10 consolidation moved Settings/Source/Prev to
    // the top row; their dead bottom-bar params are gone
    // (fresh review). Seek-Up target = top row restorer —
    // or Skip while its interval is active (1.22.11,
    // row 99: seek Up -> Skip -> Up -> top row; Down/Back
    // escape back to the seek bar).
    topRowRequester: FocusRequester? = null,
    skipGate: FocusGate? = null,
    skipActive: Boolean = false,
    onPillRowFocusChanged: (Boolean) -> Unit = {}
) {
    val accent = AccentStore.current.color
    // Seek Down lands on the pill row through its restorer
    // (last-used pill), never geometric search.
    val pillRowRequester = remember { FocusRequester() }
    fun fmt(ms: Long): String {
        if (ms <= 0) return "0:00"
        val sec = (ms / 1000).toInt()
        return "%d:%02d".format(sec / 60, sec % 60)
    }
        // Bottom scrim: black 0 → 87%, padding L48/T44/R48/B34u;
        // seek row, gap 18u, centred control row.
        // 1.17.1 (Defect 1): edges floored at the safe
        // frame's insets, as on the top bar.
        val safeFrame = LocalTvSafeFrame.current
        // Player-controls size (Aperture adapt):
        // scale the design units, focus law unchanged.
        androidx.compose.runtime.CompositionLocalProvider(
            com.xanyme.app.ui.tv.LocalTvScale provides
                com.xanyme.app.ui.tv.LocalTvScale.current *
                com.xanyme.app.ui.theme.AppearanceStore
                    .controlsScale(isTv = true)
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.87f))
                    )
                )
                .padding(
                    start = maxOf(du(48f), safeFrame.insetHDp.dp),
                    top = du(44f),
                    end = maxOf(du(48f), safeFrame.insetHDp.dp),
                    bottom = maxOf(du(34f), safeFrame.insetVDp.dp)
                )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    fmt(positionMs),
                    color = Color.White,
                    fontSize = su(14f),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.width(du(8f)))
                TvSeekBar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    bufferedMs = bufferedMs,
                    accent = accent,
                    focusGate = seekGate,
                    downTarget = pillRowRequester,
                    upTarget = if (skipActive && skipGate != null) {
                        // Raw requester, not requesterOrDefault
                        // (1.22.11 fresh review): attachment is
                        // a StateFlow, not snapshot state, so
                        // the pill attaching does not recompose
                        // this bar — a bar composed before the
                        // pill (paused in the intro, no ticker)
                        // kept Cancel and seek-Up was dead.
                        // The raw link goes live the moment
                        // the pill attaches; while it is
                        // genuinely absent the focus search
                        // simply stays, as Cancel would.
                        skipGate.requester
                    } else {
                        topRowRequester
                    },
                    onSeekBy = onSeekBy,
                    skipAmountSec = skipAmountSec,
                    onTogglePlayPause = onTogglePlayPause,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(du(8f)))
                Text(
                    // Remaining (Patch F3): -m:ss left;
                    // unknown length keeps the total slot.
                    if (timeRemaining && durationMs > 0) {
                        "-" + fmt(
                            (durationMs - positionMs)
                                .coerceAtLeast(0L)
                        )
                    } else {
                        fmt(durationMs)
                    },
                    color = Color.White,
                    fontSize = su(14f),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(du(18f)))
            Row(
                // 1.22.10: six stops max, all visible at
                // 960dp, NO horizontal scroll.
                modifier = Modifier.fillMaxWidth()
                    .focusRequester(pillRowRequester)
                    .focusGroup()
                    .focusRestorer()
                    .onFocusChanged {
                        onPillRowFocusChanged(it.hasFocus)
                    },
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1.17.9: Pause/Play leads the row — the
                // first control, in the focus order the eye
                // reads (the seek bar above hands Down to
                // the row; the row starts here).
                TvControlPill(
                    label = if (isPlaying) "Pause" else "Play",
                    icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    onClick = onTogglePlayPause,
                    seekGate = seekGate, isFirst = true
                )
                if (showEpisodesButton) {
                    TvControlPill(label = "Episodes", icon = Icons.Filled.List, onClick = onEpisodes, seekGate = seekGate)
                }
                TvControlPill(label = "Audio", icon = Icons.Filled.Audiotrack, onClick = onAudio, seekGate = seekGate)
                TvControlPill(label = "Subs", icon = Icons.Filled.Subtitles, onClick = onSubtitles, seekGate = seekGate)
                TvControlPill(label = "Quality", icon = Icons.Filled.HighQuality, onClick = onQuality, seekGate = seekGate)
                if (onSettings != null) {
                    TvControlPill(label = "Settings", icon = Icons.Filled.Settings, onClick = onSettings, seekGate = seekGate)
                }
                TvControlPill(label = if (externalPreparing) "Opening…" else "External", icon = Icons.Filled.OpenInNew, onClick = onExternal, seekGate = seekGate, isLast = onNextEpisode == null)
                if (onNextEpisode != null) {
                    TvControlPill(label = "Next", icon = Icons.Filled.SkipNext, onClick = onNextEpisode, seekGate = seekGate, isLast = true)
                }
            }
        }
        }
}

/**
 * The TV seek bar (spec §3.7 + C-B8): track 6u, thumb r8u, focus
 * overlay r14u, and THREE segments — played = accent;
 * buffered-ahead = white 45% from the playhead to
 * bufferedPosition; remainder = white 24%. It is the controls'
 * focus home (the shared seekFocusRequester, so the skip
 * pill's focus hand-off lands here exactly as on the phone
 * slider).
 *
 * 1.17.9: D-pad Left/Right seek by the viewer's SKIP-AMOUNT
 * SETTING ([skipAmountSec], 5–90 s) — the step was hardcoded
 * ±10 s and the setting was never passed in, which is why
 * the owner's "Can't skip" sat beside a working-looking bar
 * (and beside phone skip buttons that did honour it). The
 * bar's own OK now toggles play/pause (it was an empty
 * clickable). Focus reads bigger: the ring turns WHITE and
 * thickens (3u, r16u), the track thickens (10u) and the
 * thumb grows (r10u) while focused — one glance at TV
 * distance says where focus is.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun TvSeekBar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    accent: Color,
    focusGate: FocusGate,
    onSeekBy: (Long) -> Unit,
    skipAmountSec: Int = PlayerPrefs.SKIP_AMOUNT_DEFAULT_SEC,
    onTogglePlayPause: () -> Unit = {},
    downTarget: FocusRequester? = null,
    upTarget: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val trackH = if (focused) du(8f) else du(6f)
    val thumbR = if (focused) du(9f) else du(8f)
    val overlayR = if (focused) du(14f) else du(12f)
    val ringW = if (focused) du(4.5f) else du(2f)
    Box(
        modifier = modifier
            .height(du(28f))
            // Fixed path: Up steps to the essentials top
            // row's restorer (1.22.9; Cancel when absent),
            // Down steps to the pill row's restorer.
            .focusProperties {
                up = upTarget ?: FocusRequester.Cancel
                if (downTarget != null) down = downTarget
            }
            .focusGate(focusGate)
            .tvClaimFocusUntilDelivered(true)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionLeft -> {
                            onSeekBy(-skipAmountSec * 1000L)
                            true
                        }
                        Key.DirectionRight -> {
                            onSeekBy(skipAmountSec * 1000L)
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            // One focus node only: clickable is focusable;
            // the extra focusable() stacked a second target
            // on the same bounds (1.22.2 focus audit).
            .clickable { onTogglePlayPause() }
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val cy = size.height / 2f
            val trackPx = trackH.toPx()
            val playedFrac = if (durationMs > 0) {
                (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            } else {
                0f
            }
            val bufferedFrac = if (durationMs > 0) {
                (bufferedMs.toFloat() / durationMs).coerceIn(playedFrac, 1f)
            } else {
                playedFrac
            }
            val corner = androidx.compose.ui.geometry.CornerRadius(trackPx / 2f, trackPx / 2f)
            // Remainder (white 24%).
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = androidx.compose.ui.geometry.Offset(0f, cy - trackPx / 2f),
                size = androidx.compose.ui.geometry.Size(w, trackPx),
                cornerRadius = corner
            )
            // Buffered-ahead (white 45%), playhead → bufferedPosition.
            if (bufferedFrac > playedFrac) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.45f),
                    topLeft = androidx.compose.ui.geometry.Offset(playedFrac * w, cy - trackPx / 2f),
                    size = androidx.compose.ui.geometry.Size((bufferedFrac - playedFrac) * w, trackPx),
                    cornerRadius = corner
                )
            }
            // Played (accent).
            if (playedFrac > 0f) {
                drawRoundRect(
                    color = accent,
                    topLeft = androidx.compose.ui.geometry.Offset(0f, cy - trackPx / 2f),
                    size = androidx.compose.ui.geometry.Size(playedFrac * w, trackPx),
                    cornerRadius = corner
                )
            }
            // Focus overlay ring then the thumb. 1.17.9: the
            // ring is WHITE (not the accent — on a violet
            // accent over dark video it was the "invisible
            // focus" the owner reported) and thicker/larger
            // while focused (see the KDoc).
            val thumbX = playedFrac * w
            if (focused) {
                // 1.17.11 (focus visibility): a soft white
                // glow disc behind the ring, so the focused
                // playhead reads as a lit spot at TV
                // distance, not a hairline circle.
                drawCircle(
                    color = Color.White.copy(alpha = 0.22f),
                    radius = (overlayR * 1.3f).toPx(),
                    center = androidx.compose.ui.geometry.Offset(thumbX, cy)
                )
                drawCircle(
                    color = Color.White,
                    radius = overlayR.toPx(),
                    center = androidx.compose.ui.geometry.Offset(thumbX, cy),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = ringW.toPx())
                )
            }
            drawCircle(
                color = accent,
                radius = thumbR.toPx(),
                center = androidx.compose.ui.geometry.Offset(thumbX, cy)
            )
        }
    }
}

/**
 * One TV control-row pill (spec §3.7): padding H18/V11u, margin
 * H6u, radius 24u, icon 20u, label 15u/600; focused = solid accent
 * fill with near-black content, rest = white 14%; 120 ms colour
 * change.
 *
 * 1.17.9: the focused pill additionally takes a 2u WHITE
 * border and a 1.06 scale (house focus spec) — fill alone
 * was the "can't see what I'm selecting" complaint inside
 * the player too; border + scale read at TV distance even
 * where the accent sits close to the video's colours.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun TvControlPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    seekGate: FocusGate? = null,
    isFirst: Boolean = false,
    isLast: Boolean = false,
    // Top-row pills (1.22.9): Down returns to the seek bar,
    // Up stays. No seekGate at all = the locked Unlock
    // pill: every direction stays, focus is claimed.
    downToSeek: Boolean = false,
    claimFocus: Boolean = false
) {
    var focused by remember(label) { mutableStateOf(false) }
    val accent = AccentStore.current.color
    val content = if (focused) AccentStore.onColor else Color.White
    val focusScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (focused && com.xanyme.app.ui.theme.XMotion.isOn) 1.15f else 1f,
        animationSpec = com.xanyme.app.ui.tv.TvMotion.FocusIn,
        label = "controlPillFocusScale"
    )
    val pillShape = androidx.compose.foundation.shape.RoundedCornerShape(du(12f))
    Row(
        modifier = Modifier
            .padding(horizontal = du(6f))
            .graphicsLayer {
                scaleX = focusScale
                scaleY = focusScale
            }
            .clip(pillShape)
            .background(if (focused) accent else Color.White.copy(alpha = 0.14f))
            .then(
                if (focused) {
                    // 1.17.11 (focus visibility): a 3u
                    // NEAR-BLACK ring, not white - on the
                    // default white accent the white ring
                    // vanished into the pill's own fill.
                    // Dark ring + 1.15 scale + bold label
                    // are three separate channels.
                    Modifier.border(du(3f), Color(0xFF0B0B10), pillShape)
                } else {
                    Modifier
                }
            )
            // Fixed paths (1.22.4; top row 1.22.9): bottom
            // pills Up to the seek bar, top pills Down to
            // it, the other vertical stays, row ends stay —
            // no geometric jump to nav/pill/other regions.
            // No seekGate (Unlock) traps every direction.
            .focusProperties {
                when {
                    seekGate == null -> {
                        up = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                    }
                    downToSeek -> {
                        up = FocusRequester.Cancel
                        // Raw requester (1.22.11 fresh
                        // review, as seek-Up/Skip): attachment
                        // is not snapshot state, so a pill
                        // composed before the seek bar kept
                        // Cancel while paused — Down dead.
                        down = seekGate.requester
                    }
                    else -> {
                        up = seekGate.requester
                        down = FocusRequester.Cancel
                    }
                }
                if (isFirst) left = FocusRequester.Cancel
                if (isLast) right = FocusRequester.Cancel
            }
            .then(
                if (claimFocus) {
                    Modifier.tvClaimFocusUntilDelivered(true)
                } else {
                    Modifier
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable { onClick() }
            .padding(horizontal = du(18f), vertical = du(11f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(du(20f)))
        Spacer(modifier = Modifier.width(du(8f)))
        Text(
            label,
            color = content,
            fontSize = su(15f),
            fontWeight = if (focused) {
                androidx.compose.ui.text.font.FontWeight.Bold
            } else {
                androidx.compose.ui.text.font.FontWeight.SemiBold
            },
            // Long source names ellipsize inside the pill
            // instead of pushing Settings/title off-row.
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = du(200f))
        )
    }
}

/**
 * The TV episodes panel (spec §3.7): right-docked, width 520u,
 * black 66%, padding 30/34u; header 24u/700; range chips in
 * blocks of 50; rows padding H20/V14u, radius 10u, margin-b 8u;
 * the current episode = accent 22% fill + accent 1.5u border +
 * glyph 20u; text 16u (700 current / 500 else).
 */
@Composable
internal fun TvEpisodesPanel(
    episodeNumbers: List<Int>,
    currentEpisode: Int,
    mediaId: Int? = null,
    coverUrl: String? = null,
    rangeIndex: Int,
    onRange: (Int) -> Unit,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit = {},
    onActivity: () -> Unit = {}
) {
    BackHandler { onDismiss() }
    val accent = AccentStore.current.color
    // AniZip thumb/synopsis per episode (1.22.10); empty
    // map = poster fallback + plain episode rows.
    var zipEpisodes by remember(mediaId) {
        mutableStateOf<Map<Int, com.xanyme.app.data.AniZipEpisode>>(emptyMap())
    }
    LaunchedEffect(mediaId) {
        val id = mediaId ?: return@LaunchedEffect
        if (id > 0) {
            zipEpisodes = com.xanyme.app.data.AniZip.load(id)
        }
    }
    val ranges = remember(episodeNumbers) { episodeNumbers.chunked(50) }
    val safeRange = rangeIndex.coerceIn(0, (ranges.size - 1).coerceAtLeast(0))
    // Initial claim fires ONCE per panel open (1.22.8):
    // switching range chips must not let a re-composed
    // current/first row steal focus back from the chip.
    var initialClaimDone by remember { mutableStateOf(false) }
    // Claimant below the fold (fresh-review HIGH): the
    // current episode can sit deep in its 50-block, where
    // the LazyColumn never composes it and the claim modifier
    // never attaches — focus stranded under the panel. The
    // list opens scrolled to the claimant and the claim is
    // armed only after that scroll, so the claimant row is
    // composed when it claims.
    val initialChunk = ranges.getOrNull(safeRange) ?: emptyList()
    val claimantIndex = initialChunk.indexOf(currentEpisode)
        .takeIf { it >= 0 } ?: 0
    val listState = androidx.compose.foundation.lazy
        .rememberLazyListState(
            initialFirstVisibleItemIndex =
                if (initialChunk.isEmpty()) 0 else claimantIndex
        )
    var claimArmed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (initialChunk.isNotEmpty()) {
            listState.scrollToItem(claimantIndex)
        }
        claimArmed = true
    }
    // A range-chip switch shows the new block from its top,
    // not from the claimant's depth in the old block.
    var rangeSeen by remember { mutableStateOf(safeRange) }
    LaunchedEffect(safeRange) {
        if (safeRange != rangeSeen) {
            rangeSeen = safeRange
            listState.scrollToItem(0)
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(du(620f))
                .background(Color.Black)
                .panelActivityObserver(onActivity)
                .focusTrap()
                // 1.17.1 (Defect 1): the panel's right and
                // bottom edges floor at the safe frame —
                // du(30)/du(34) under-run a 48dp crop.
                .padding(
                    start = du(30f),
                    end = maxOf(du(30f), LocalTvSafeFrame.current.insetHDp.dp),
                    top = du(34f),
                    bottom = maxOf(du(34f), LocalTvSafeFrame.current.insetVDp.dp)
                )
        ) {
            Text(
                "Episodes",
                // Panel is black in both themes.
                color = Color.White,
                fontSize = su(24f),
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            if (ranges.size > 1) {
                androidx.compose.foundation.lazy.LazyRow(
                    modifier = Modifier.padding(top = du(16f)),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(du(8f))
                ) {
                    items(ranges.size, key = { i -> "range-$i" }) { i ->
                        val chunk = ranges[i]
                        var chipFocused by remember { mutableStateOf(false) }
                        val selected = i == safeRange
                        Box(
                            modifier = Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(du(12f)))
                                .background(
                                    when {
                                        chipFocused -> accent
                                        selected -> accent.copy(alpha = 0.22f)
                                        else -> Color.White.copy(alpha = 0.14f)
                                    }
                                )
                                .then(
                                    if (chipFocused) {
                                        // 1.17.11 (focus visibility).
                                        Modifier.border(
                                            du(2.5f), Color.White,
                                            androidx.compose.foundation.shape.RoundedCornerShape(du(12f))
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .onFocusChanged { chipFocused = it.isFocused }
                                .clickable { onRange(i) }
                                .padding(horizontal = du(14f), vertical = du(7f))
                        ) {
                            Text(
                                "${chunk.first()}–${chunk.last()}",
                                color = if (chipFocused) AccentStore.onColor else Color.White,
                                fontSize = su(14f),
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            val chunk = ranges.getOrNull(safeRange) ?: emptyList()
            androidx.compose.foundation.lazy.LazyColumn(
                state = listState,
                modifier = Modifier.padding(top = du(18f))
            ) {
                if (chunk.isEmpty()) {
                    // No claimant row exists: Close is the
                    // focusable landing, never a dead panel.
                    item(key = "ep:close") {
                        var closeFocused by remember {
                            mutableStateOf(false)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = du(8f))
                                .clip(
                                    androidx.compose.foundation.shape
                                        .RoundedCornerShape(du(10f))
                                )
                                .background(
                                    if (closeFocused) {
                                        Color.White
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .onFocusChanged {
                                    closeFocused = it.isFocused
                                }
                                .then(
                                    if (claimArmed &&
                                        !initialClaimDone
                                    ) {
                                        Modifier
                                            .tvClaimFocusUntilDelivered(
                                                true
                                            )
                                    } else {
                                        Modifier
                                    }
                                )
                                .onFocusChanged { state ->
                                    if (state.isFocused) {
                                        initialClaimDone = true
                                    }
                                }
                                .clickable { onDismiss() }
                                .padding(
                                    horizontal = du(20f),
                                    vertical = du(14f)
                                ),
                            verticalAlignment =
                                Alignment.CenterVertically
                        ) {
                            Text(
                                "Close",
                                color = if (closeFocused) {
                                    Color(0xFF0B0B10)
                                } else {
                                    Color.White
                                },
                                fontSize = su(16f),
                                fontWeight = androidx.compose.ui.text
                                    .font.FontWeight.Medium
                            )
                        }
                    }
                }
                items(chunk.size, key = { i -> "ep-$i-${chunk[i]}" }) { i ->
                    val n = chunk[i]
                    val current = n == currentEpisode
                    var rowFocused by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = du(8f))
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(du(10f)))
                            .background(
                                when {
                                    // 1.17.11 (focus visibility): a
                                    // focused row is a solid white
                                    // bar with dark text - the 14%
                                    // wash was invisible in
                                    // practice, same complaint as
                                    // the hero source pill.
                                    rowFocused -> Color.White
                                    current -> accent.copy(alpha = 0.22f)
                                    else -> Color.Transparent
                                }
                            )
                            .then(
                                when {
                                    rowFocused -> Modifier.border(
                                        du(2.5f), Color(0xFF0B0B10),
                                        androidx.compose.foundation.shape.RoundedCornerShape(du(10f))
                                    )
                                    current -> Modifier.border(
                                        du(1.5f), accent,
                                        androidx.compose.foundation.shape.RoundedCornerShape(du(10f))
                                    )
                                    else -> Modifier
                                }
                            )
                            .onFocusChanged { rowFocused = it.isFocused }
                            // 1.17.1 (Item 8): the panel's
                            // landing claim retries until
                            // delivered — the single-shot
                            // claim could lose the race and
                            // leave focus on the chrome
                            // UNDER the panel. 1.22.8: when
                            // the current episode is in NO
                            // block (special numbering), the
                            // first row of the open block is
                            // the fallback claimant — focus
                            // always lands inside the panel.
                            .then(
                                if (claimArmed && !initialClaimDone &&
                                    (current ||
                                        (currentEpisode !in episodeNumbers &&
                                            i == 0))
                                ) {
                                    Modifier.tvClaimFocusUntilDelivered(true)
                                } else {
                                    Modifier
                                }
                            )
                            .onFocusChanged { state ->
                                if (state.isFocused) {
                                    initialClaimDone = true
                                }
                            }
                            .clickable { onSelect(n) }
                            .padding(horizontal = du(20f), vertical = du(14f)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Thumbnail (AniZip still, poster
                        // fallback) + title + synopsis;
                        // focused row expands the synopsis
                        // readable (1.22.10).
                        val zip = zipEpisodes[n]
                        val thumb = zip?.image ?: coverUrl
                        Box(
                            modifier = Modifier
                                .size(width = du(112f), height = du(63f))
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(du(8f)))
                                .background(Color.White.copy(alpha = 0.12f))
                        ) {
                            if (!thumb.isNullOrBlank()) {
                                coil.compose.AsyncImage(
                                    // Sized EXACT request + size key
                                    // (2x the 112x63 slot), the same
                                    // decode discipline as the Details
                                    // episode rows — a bare URL decoded
                                    // full-size and shared Coil's
                                    // URL-only cache key with other
                                    // sizes of the same art.
                                    model = coil.request.ImageRequest.Builder(
                                        LocalContext.current
                                    ).data(thumb).size(224, 126)
                                        .precision(coil.size.Precision.EXACT)
                                        .memoryCacheKey("$thumb@224x126")
                                        .crossfade(false).build(),
                                    contentDescription = null,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            if (current) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = "Playing",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(du(28f))
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(du(14f)))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (zip?.title.isNullOrBlank()) {
                                    "Episode $n"
                                } else {
                                    "Episode $n · ${zip?.title}"
                                },
                                color = if (rowFocused) Color(0xFF0B0B10) else Color.White,
                                fontSize = su(16f),
                                fontWeight = if (current || rowFocused) {
                                    androidx.compose.ui.text.font.FontWeight.Bold
                                } else {
                                    androidx.compose.ui.text.font.FontWeight.Medium
                                },
                                maxLines = if (rowFocused) 2 else 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            val synopsis = zip?.synopsis
                            if (!synopsis.isNullOrBlank()) {
                                Text(
                                    synopsis,
                                    color = if (rowFocused) {
                                        Color(0xFF0B0B10).copy(alpha = 0.85f)
                                    } else {
                                        Color.White.copy(alpha = 0.72f)
                                    },
                                    fontSize = su(if (rowFocused) 14.5f else 13f),
                                    lineHeight = su(if (rowFocused) 20f else 17f),
                                    maxLines = if (rowFocused) 6 else 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = du(4f))
                                )
                            } else if (rowFocused) {
                                Text(
                                    "No synopsis for this episode.",
                                    color = Color(0xFF0B0B10).copy(alpha = 0.7f),
                                    fontSize = su(13f),
                                    modifier = Modifier.padding(top = du(4f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The TV source panel (1.17.0, spec §4): the TvEpisodesPanel
 * pattern — right-docked, width 520u, black 66%, padding
 * 30/34u, header 24u/700, rows padding H20/V14u, radius 10u,
 * margin-b 8u. Each row names a source and its note; the ACTIVE
 * key's row carries the episodes panel's current-episode
 * treatment (accent 22% fill + accent 1.5u border + play glyph)
 * plus a "Playing" tag, and it claims initial focus — focus
 * lands on the active option. Unavailable options render
 * dimmed and untappable. Back closes to the bar (the core's
 * BackHandler owns that).
 */
@Composable
internal fun TvSourcesPanel(
    options: List<PlayerSourceOption>,
    activeKey: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit = {},
    onActivity: () -> Unit = {}
) {
    BackHandler { onDismiss() }
    val accent = AccentStore.current.color
    val activeIndex = options.indexOfFirst { it.key == activeKey }
    // Claimant (1.22.8): the active row when it can take
    // focus, else the first AVAILABLE row — never an
    // unavailable (non-clickable) row.
    val claimantIndex = when {
        activeIndex >= 0 && options[activeIndex].available ->
            activeIndex
        else -> options.indexOfFirst { it.available }
    }
    // Claimant below the fold (fresh-review HIGH): with many
    // sources the active row can sit past the first screenful,
    // uncomposed, its claim never attaching. Open scrolled to
    // the claimant; arm the claim after the scroll. When NO
    // source is available claimantIndex is -1 and the Close
    // row below is the claimant instead.
    val listState = androidx.compose.foundation.lazy
        .rememberLazyListState(
            initialFirstVisibleItemIndex =
                claimantIndex.coerceAtLeast(0)
        )
    var claimArmed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (claimantIndex > 0) {
            listState.scrollToItem(claimantIndex)
        }
        claimArmed = true
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(du(520f))
                .background(Color.Black)
                .panelActivityObserver(onActivity)
                .focusTrap()
                // 1.17.1 (Defect 1): the panel's right and
                // bottom edges floor at the safe frame —
                // du(30)/du(34) under-run a 48dp crop.
                .padding(
                    start = du(30f),
                    end = maxOf(du(30f), LocalTvSafeFrame.current.insetHDp.dp),
                    top = du(34f),
                    bottom = maxOf(du(34f), LocalTvSafeFrame.current.insetVDp.dp)
                )
        ) {
            Text(
                "Source",
                // Panel is black in both themes.
                color = Color.White,
                fontSize = su(24f),
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            androidx.compose.foundation.lazy.LazyColumn(
                state = listState,
                modifier = Modifier.padding(top = du(18f))
            ) {
                if (claimantIndex < 0) {
                    // All unavailable (or none): Close is the
                    // first, focusable claimant row — the
                    // D-pad always lands inside the panel.
                    item(key = "src:close") {
                        var closeFocused by remember {
                            mutableStateOf(false)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = du(8f))
                                .clip(
                                    androidx.compose.foundation.shape
                                        .RoundedCornerShape(du(10f))
                                )
                                .background(
                                    if (closeFocused) {
                                        Color.White
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .onFocusChanged {
                                    closeFocused = it.isFocused
                                }
                                .then(
                                    if (claimArmed) {
                                        Modifier
                                            .tvClaimFocusUntilDelivered(
                                                true
                                            )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { onDismiss() }
                                .padding(
                                    horizontal = du(20f),
                                    vertical = du(14f)
                                ),
                            verticalAlignment =
                                Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    "Close",
                                    color = if (closeFocused) {
                                        Color(0xFF0B0B10)
                                    } else {
                                        Color.White
                                    },
                                    fontSize = su(16f),
                                    fontWeight = androidx.compose.ui
                                        .text.font.FontWeight.Medium
                                )
                                Text(
                                    "No source is available for " +
                                        "this episode.",
                                    color = if (closeFocused) {
                                        Color(0xFF0B0B10)
                                            .copy(alpha = 0.7f)
                                    } else {
                                        Color.White
                                            .copy(alpha = 0.6f)
                                    },
                                    fontSize = su(13f),
                                    modifier = Modifier
                                        .padding(top = du(2f))
                                )
                            }
                        }
                    }
                }
                items(options.size, key = { i -> "src-$i-${options[i].key}" }) { i ->
                    val option = options[i]
                    val active = option.key == activeKey
                    var rowFocused by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = du(8f))
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(du(10f)))
                            .background(
                                when {
                                    // 1.17.11 (focus visibility):
                                    // same full inversion as the
                                    // Episodes panel rows.
                                    rowFocused -> Color.White
                                    active -> accent.copy(alpha = 0.22f)
                                    else -> Color.Transparent
                                }
                            )
                            .then(
                                when {
                                    rowFocused -> Modifier.border(
                                        du(2.5f), Color(0xFF0B0B10),
                                        androidx.compose.foundation.shape.RoundedCornerShape(du(10f))
                                    )
                                    active -> Modifier.border(
                                        du(1.5f), accent,
                                        androidx.compose.foundation.shape.RoundedCornerShape(du(10f))
                                    )
                                    else -> Modifier
                                }
                            )
                            .onFocusChanged { rowFocused = it.isFocused }
                            .then(
                                if (claimArmed && i == claimantIndex) {
                                    // 1.17.1 (Item 8): retrying
                                    // claim, same reason as the
                                    // Episodes panel above —
                                    // armed after the open scroll
                                    // so this row is composed.
                                    Modifier.tvClaimFocusUntilDelivered(true)
                                } else {
                                    Modifier
                                }
                            )
                            .then(
                                if (option.available) {
                                    Modifier.clickable { onSelect(option.key) }
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = du(20f), vertical = du(14f)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (active) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = "Playing",
                                tint = if (rowFocused) Color(0xFF0B0B10) else accent,
                                modifier = Modifier.size(du(20f))
                            )
                            Spacer(modifier = Modifier.width(du(10f)))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                option.name,
                                color = when {
                                    rowFocused && option.available -> Color(0xFF0B0B10)
                                    option.available -> Color.White
                                    else -> Color.White.copy(alpha = 0.45f)
                                },
                                fontSize = su(16f),
                                fontWeight = if (active) {
                                    androidx.compose.ui.text.font.FontWeight.Bold
                                } else {
                                    androidx.compose.ui.text.font.FontWeight.Medium
                                }
                            )
                            if (option.note != null) {
                                Text(
                                    option.note,
                                    color = if (rowFocused) {
                                        Color(0xFF0B0B10).copy(alpha = 0.7f)
                                    } else {
                                        Color.White.copy(alpha = 0.6f)
                                    },
                                    fontSize = su(13f),
                                    modifier = Modifier.padding(top = du(2f))
                                )
                            }
                        }
                        if (active) {
                            Text(
                                "Playing",
                                color = if (rowFocused) Color(0xFF0B0B10) else accent,
                                fontSize = su(14f),
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The phone source panel (1.17.0): the same option list as
 * [TvSourcesPanel] in a phone-sized right-side panel over a
 * dismiss scrim (the settings panel's shape). The active key
 * is marked "Playing"; a tap switches, the scrim dismisses.
 */
/** Phone episode list (1.22.6): the MORE row's door on phone;
 *  TV keeps TvEpisodesPanel. Same data, phone-sized panel. */
@Composable
internal fun PhoneEpisodesPanel(
    episodeNumbers: List<Int>,
    currentEpisode: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    onActivity: () -> Unit = {}
) {
    BackHandler { onDismiss() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .focusProperties { canFocus = false }
            .clickable { onDismiss() }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(340.dp)
                .background(com.xanyme.app.ui.theme.PlayerOverlayColors.Surface)
                .panelActivityObserver(onActivity)
                .focusTrap()
                // Tap consumer, not a dead clickable focus
                // stop (1.22.11 fresh review, as settings).
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 22.dp, vertical = 20.dp)
        ) {
            Text(
                "Episodes",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            androidx.compose.foundation.lazy.LazyColumn(
                // Open at the playing episode, not episode 1
                // (the TV panel's claimant scroll, touch form).
                state = androidx.compose.foundation.lazy
                    .rememberLazyListState(
                        initialFirstVisibleItemIndex =
                            episodeNumbers
                                .indexOf(currentEpisode)
                                .coerceAtLeast(0)
                    ),
                modifier = Modifier.padding(top = 8.dp)
            ) {
                items(episodeNumbers.size, key = { i -> "ep-$i-${episodeNumbers[i]}" }) { i ->
                    val n = episodeNumbers[i]
                    val current = n == currentEpisode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(
                                androidx.compose.foundation.shape
                                    .RoundedCornerShape(12.dp)
                            )
                            .background(
                                if (current) {
                                    Color.White.copy(alpha = 0.12f)
                                } else {
                                    Color.Transparent
                                }
                            )
                            .clickable { onSelect(n) }
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Episode $n",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = if (current) {
                                androidx.compose.ui.text.font.FontWeight.Bold
                            } else {
                                androidx.compose.ui.text.font.FontWeight.Medium
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (current) {
                            Text(
                                "Playing",
                                color = Color(0xFFAAAAAA),
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PhoneSourcesPanel(
    options: List<PlayerSourceOption>,
    activeKey: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    onActivity: () -> Unit = {}
) {
    BackHandler { onDismiss() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            // The scrim is a tap target, never a focus stop
            // (1.22.11 fresh review: its siblings already
            // carried this; this one could take D-pad focus
            // full-screen with no visible cue).
            .focusProperties { canFocus = false }
            .clickable { onDismiss() }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(340.dp)
                .background(com.xanyme.app.ui.theme.SurfaceDark)
                .panelActivityObserver(onActivity)
                .focusTrap()
                // Tap consumer, not a dead clickable focus
                // stop (1.22.11 fresh review, as settings).
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            Text(
                "Source",
                color = com.xanyme.app.ui.theme.TextPrimary,
                fontSize = 22.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            androidx.compose.foundation.lazy.LazyColumn(
                state = androidx.compose.foundation.lazy
                    .rememberLazyListState(
                        initialFirstVisibleItemIndex = options
                            .indexOfFirst { it.key == activeKey }
                            .coerceAtLeast(0)
                    ),
                modifier = Modifier.padding(top = 8.dp)
            ) {
                items(options.size, key = { i -> "src-$i-${options[i].key}" }) { i ->
                    val option = options[i]
                    val active = option.key == activeKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                            .background(
                                if (active) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                } else {
                                    Color.Transparent
                                }
                            )
                            .then(
                                if (option.available) {
                                    Modifier.clickable { onSelect(option.key) }
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                option.name,
                                color = if (option.available) {
                                    com.xanyme.app.ui.theme.TextPrimary
                                } else {
                                    com.xanyme.app.ui.theme.TextPrimary
                                        .copy(alpha = 0.45f)
                                },
                                fontSize = 16.sp,
                                fontWeight = if (active) {
                                    androidx.compose.ui.text.font.FontWeight.Bold
                                } else {
                                    androidx.compose.ui.text.font.FontWeight.Medium
                                }
                            )
                            if (option.note != null) {
                                Text(
                                    option.note,
                                    color = com.xanyme.app.ui.theme.TextPrimary
                                        .copy(alpha = 0.6f),
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                        if (active) {
                            Text(
                                "Playing",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 14.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The TV song-skip pill: padding H18/V10u, radius 24u,
 * black 70% fill, border — white 38% at rest, accent 3u
 * focused (1.17.9: thicker, plus a small scale, so a
 * deliberate landing reads at TV distance); label 15u.
 * (Until 1.17.1 a second, MegaSkip pill shared this shape;
 * it is removed — see the skip layer.)
 *
 * 1.17.9: the pill NO LONGER CLAIMS focus when it appears.
 * It used to (the caller passed claimFocus = !controlsVisible
 * into tvClaimFocusUntilDelivered): the moment an ending
 * song started, the pill seized focus, and the owner's
 * centre press — meant as PAUSE — fired Skip song instead
 * (his live report during the 1.17.8 test). A transient
 * prompt must never take focus uninvited: the pill now
 * appears quietly, fires only when the viewer deliberately
 * navigates onto it and presses, and the interval-end
 * hand-off (PlayerCore) still returns focus to the seek
 * bar if the pill genuinely holds it when the song ends.
 */
@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun TvSkipPill(
    label: String,
    onFocusChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    gate: FocusGate? = null,
    seekGate: FocusGate? = null,
    anchorGate: FocusGate? = null,
    // 1.22.11 (row 99): seek Up lands here while the
    // interval is active; Up again continues to the top
    // row, Down/Back escape to the seek bar (Back is the
    // core handler's skipPillFocused leg).
    topRowRequester: FocusRequester? = null,
    controlsVisible: Boolean = true
) {
    var focused by remember(label) { mutableStateOf(false) }
    val accent = AccentStore.current.color
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(du(12f))
    val focusScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (focused && com.xanyme.app.ui.theme.XMotion.isOn) 1.12f else 1f,
        animationSpec = com.xanyme.app.ui.tv.TvMotion.FocusIn,
        label = "skipPillFocusScale"
    )
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = focusScale
                scaleY = focusScale
            }
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.70f))
            .border(
                if (focused) du(3.5f) else du(2f),
                if (focused) Color.White else Color.White.copy(alpha = 0.38f),
                shape
            )
            .then(if (gate != null) Modifier.focusGate(gate) else Modifier)
            .focusProperties {
                // Down escapes to seek (controls up) or the
                // anchor (fullscreen window); Up continues
                // to the top row when the controls are up
                // (row 99 chain), else back to the anchor.
                // No trap either way.
                val back = if (controlsVisible) seekGate else anchorGate
                down = back?.requesterOrDefault()
                    ?: FocusRequester.Cancel
                up = if (controlsVisible) {
                    topRowRequester
                        ?: seekGate?.requesterOrDefault()
                        ?: FocusRequester.Cancel
                } else {
                    anchorGate?.requesterOrDefault()
                        ?: FocusRequester.Cancel
                }
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
            }
            .onFocusChanged {
                focused = it.isFocused
                onFocusChange(it.isFocused || it.hasFocus)
            }
            .clickable { onClick() }
            .padding(horizontal = du(18f), vertical = du(10f))
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = su(15f),
            fontWeight = if (focused) {
                androidx.compose.ui.text.font.FontWeight.Bold
            } else {
                androidx.compose.ui.text.font.FontWeight.SemiBold
            }
        )
    }
}

/**
 * The player's root container — extracted in the 1.2.1
 * player-focus fix so the PRODUCTION scaffold itself is what
 * the focus-delivery test composes. Its modifier chain IS the
 * player's remote contract:
 *
 *  - It is always composed and FOCUSABLE (clickable): the focus
 *    anchor. When the controls auto-hide after 5 s, the focused
 *    seek bar leaves composition and focus dies with it; the
 *    anchor is the node the remote's next D-pad focus search
 *    finds, and OK on it toggles the controls (touch taps
 *    toggle too, as they did pre-1.2.0).
 *  - [anchorParked] parks focus on the anchor through its
 *    requester whenever the viewer sits in the controls-hidden,
 *    no-overlay state, so the landing does not depend on
 *    search order.
 *  - The preview key handler ONLY stops the next-episode
 *    countdown (via [onAnyKeyDown]). A preview handler is
 *    visited exactly when a descendant holds focus — which is
 *    the card's state, since its Cancel button holds first
 *    focus. It must never carry the wake-the-controls job: in
 *    ui 1.7.6 (this app's Compose BOM 2024.12.01),
 *    FocusOwnerImpl.dispatchKeyEvent builds the preview path
 *    from the FOCUSED node's ancestors, and when no node holds
 *    focus the ancestor walk starts at the root focus node
 *    alone — an intermediate preview handler is unreachable in
 *    precisely the state a wake handler exists for. That was
 *    the 1.2.0 regression (owner: "can't pause or see
 *    settings; tapped Back, it exited"): 1.2.0 removed this
 *    anchor chasing a focus-trap theory the owner's 1.1.9 box
 *    use had already disproven — with the clickable root in
 *    place he reached the gear and made selections; focus died
 *    only after a selection rebuilt the panel.
 */
@Composable
internal fun PlayerRootBox(
    anchorGate: FocusGate,
    anchorParked: Boolean,
    onToggleControls: () -> Unit,
    onAnyKeyDown: () -> Unit,
    // Remote media keys (1.17.9): handled in the preview
    // handler below, ahead of the parked-anchor swallow, so
    // a media Pause works even while the controls are
    // hidden — before this round no media-key handling
    // existed anywhere in the player.
    onMediaPlayPause: (() -> Unit)? = null,
    onMediaPlay: (() -> Unit)? = null,
    onMediaPause: (() -> Unit)? = null,
    // Back + TV direction routing (1.22.12, rows 106-107):
    // preview runs BEFORE focused-node dispatch, so Back
    // closes the top layer even if a panel node would have
    // eaten it, and hidden-controls Left/Right seek before
    // focus search can spend the press waking chrome.
    // Back never calls onAnyKeyDown (no timer reset).
    onBackKey: (() -> Unit)? = null,
    onDirectionKey: ((Key) -> Boolean)? = null,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    val anchorParkedNow by rememberUpdatedState(anchorParked)
    LaunchedEffect(anchorParked) {
        if (anchorParked) {
            // Verified (1.22.11, row 97): a panel closing
            // into the controls-hidden state must park
            // focus here even if its exit refused the
            // first claim.
            claimFocusVerified(anchorGate) { anchorParkedNow }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    if (event.key == Key.Back && onBackKey != null) {
                        if (event.nativeKeyEvent.repeatCount == 0) {
                            onBackKey.invoke()
                        }
                        return@onPreviewKeyEvent true
                    }
                    if ((event.key == Key.DirectionLeft ||
                            event.key == Key.DirectionRight ||
                            event.key == Key.DirectionUp ||
                            event.key == Key.DirectionDown) &&
                        onDirectionKey?.invoke(event.key) == true
                    ) {
                        return@onPreviewKeyEvent true
                    }
                    onAnyKeyDown()
                    // Media keys (1.17.9): act on the player
                    // itself and consume the press, so it can
                    // never fall through to whatever control
                    // happens to hold focus.
                    when (event.key) {
                        Key.MediaPlayPause -> {
                            onMediaPlayPause?.invoke()
                            onMediaPlayPause != null
                        }
                        Key.MediaPlay -> {
                            onMediaPlay?.invoke()
                            onMediaPlay != null
                        }
                        Key.MediaPause -> {
                            onMediaPause?.invoke()
                            onMediaPause != null
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .focusGate(anchorGate)
            // Clickable ONLY as the TV focus anchor / OK
            // toggle. Phone touch gestures deliberately do
            // NOT ride this node any more (see
            // PlayerGestureOverlay): a detectTapGestures
            // chained after clickable consumed the up-event
            // and cancelled the click, so tap did nothing,
            // and the PlayerView child covered this node
            // anyway. The overlay above the surface owns
            // touch; this anchor owns the remote.
            .clickable { onToggleControls() },
        content = content
    )
}

/**
 * Player root with content in slices (1.23.17 crash
 * fix). The old single content lambda captured 254
 * variables, so its dex invoke needed 257 argument
 * words — over the 255 one-byte limit — and ART
 * rejected the class with VerifyError on every play
 * tap. Each part lambda is built in PlayerCore and
 * captures only its slice's variables; there is NO
 * outer lambda capturing the union (that was the
 * fresh-review P1 on the first attempt). Parts
 * compose in order inside the same Box, so layers,
 * focus and hit-testing are unchanged.
 */
@Composable
internal fun PlayerRootBoxParts(
    anchorGate: FocusGate,
    anchorParked: Boolean,
    onToggleControls: () -> Unit,
    onAnyKeyDown: () -> Unit,
    onMediaPlayPause: (() -> Unit)? = null,
    onMediaPlay: (() -> Unit)? = null,
    onMediaPause: (() -> Unit)? = null,
    onBackKey: (() -> Unit)? = null,
    onDirectionKey: ((Key) -> Boolean)? = null,
    parts: List<@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit>
) {
    PlayerRootBox(
        anchorGate = anchorGate,
        anchorParked = anchorParked,
        onToggleControls = onToggleControls,
        onAnyKeyDown = onAnyKeyDown,
        onMediaPlayPause = onMediaPlayPause,
        onMediaPlay = onMediaPlay,
        onMediaPause = onMediaPause,
        onBackKey = onBackKey,
        onDirectionKey = onDirectionKey
    ) {
        // Explicit order, same layers as the old single
        // content lambda.
        if (parts.size > 0) parts[0]()
        if (parts.size > 1) parts[1]()
        if (parts.size > 2) parts[2]()
        if (parts.size > 3) parts[3]()
        if (parts.size > 4) parts[4]()
        if (parts.size > 5) parts[5]()
    }
}

/**
 * The phone gesture layer (Patch C), composed by the
 * player core directly above the video surface and
 * below every control layer (resume, chrome, panels,
 * skip pill, next-episode card — later siblings win
 * the hit test, so buttons stay tappable and only
 * empty picture reaches here).
 *
 * One custom pointer loop owns every touch gesture so
 * they can never consume each other's events:
 *  - single tap toggles the controls IMMEDIATELY on
 *    release (no double-tap wait — the old
 *    detectTapGestures delayed every tap ~300ms);
 *  - a second tap inside the double-tap window is a
 *    double-tap, not a toggle: the chrome returns to
 *    exactly where it was before the first tap (no
 *    chrome left flashing), then left 35% seeks back /
 *    centre 30% play-pause (owner locked) / right 35%
 *    seeks forward. Further quick taps keep adding
 *    (+10s, +20s, …) with a small ripple pill;
 *  - press-and-hold boosts to 2x until release, and a
 *    cancelled press always restores the chosen speed;
 *  - vertical swipe past 24dp: left half brightness,
 *    right half volume (both on by default, toggles in
 *    player settings), HUD pill showing the level;
 *  - horizontal seek-swipe only when its setting is on
 *    (off by default): preview HUD while swiping, seek
 *    commits on release.
 * TV never composes this layer; D-pad paths untouched.
 */
@Composable
internal fun PlayerGestureOverlay(
    controlsVisible: Boolean,
    onSetControls: (Boolean) -> Unit,
    doubleTapEnabled: Boolean,
    skipAmountSec: Int,
    isPlaying: Boolean,
    onDoubleTapSeek: (Boolean) -> Unit,
    onDoubleTapCentre: () -> Unit,
    onHoldBoost: (Boolean) -> Unit,
    swipeBrightnessEnabled: Boolean,
    swipeVolumeEnabled: Boolean,
    seekSwipeEnabled: Boolean,
    brightnessStartPercent: Int,
    volumeStartFraction: Float,
    positionMs: Long,
    durationMs: Long,
    onBrightnessSwipe: (Int, Boolean) -> Unit,
    onVolumeSwipe: (Float, Boolean) -> Unit,
    onSeekSwipeCommit: (Long) -> Unit
) {
    // Live values for the long-lived pointer loop: the
    // loop is keyed Unit so a chrome toggle mid-press
    // never restarts it and loses the double-tap memory.
    val controlsNow by rememberUpdatedState(controlsVisible)
    val setControlsNow by rememberUpdatedState(onSetControls)
    val doubleTapNow by rememberUpdatedState(doubleTapEnabled)
    val skipSecNow by rememberUpdatedState(skipAmountSec)
    val playingNow by rememberUpdatedState(isPlaying)
    val seekNow by rememberUpdatedState(onDoubleTapSeek)
    val centreNow by rememberUpdatedState(onDoubleTapCentre)
    val boostNow by rememberUpdatedState(onHoldBoost)
    val swipeBrightNow by rememberUpdatedState(
        swipeBrightnessEnabled
    )
    val swipeVolNow by rememberUpdatedState(swipeVolumeEnabled)
    val seekSwipeNow by rememberUpdatedState(seekSwipeEnabled)
    val brightStartNow by rememberUpdatedState(
        brightnessStartPercent
    )
    val volStartNow by rememberUpdatedState(volumeStartFraction)
    val positionNow by rememberUpdatedState(positionMs)
    val durationNow by rememberUpdatedState(durationMs)
    val onBrightNow by rememberUpdatedState(onBrightnessSwipe)
    val onVolNow by rememberUpdatedState(onVolumeSwipe)
    val onSeekCommitNow by rememberUpdatedState(onSeekSwipeCommit)

    var boosting by remember { mutableStateOf(false) }
    // Hold-2x timer lives OUTSIDE the pointer loop:
    // awaitPointerEventScope is a restricted-suspension
    // scope, so withTimeoutOrNull cannot race the next
    // event inside it (compile error, 1.22.68 CI). The
    // loop arms this timer on a still press and disarms
    // it on slop/release; the timer firing boosts, and
    // the loop reads holdFired on the next event/release
    // to enter hold mode and restore on the way out.
    var holdArmed by remember { mutableStateOf(false) }
    var holdFired by remember { mutableStateOf(false) }
    var holdArmTick by remember { mutableStateOf(0) }
    val holdTimeoutMs = androidx.compose.ui.platform
        .LocalViewConfiguration.current
        .longPressTimeoutMillis
    LaunchedEffect(holdArmTick) {
        if (holdArmTick > 0) {
            kotlinx.coroutines.delay(holdTimeoutMs)
            if (holdArmed) {
                holdFired = true
                boosting = true
                boostNow(true)
            }
        }
    }
    // Ripple pill: zone + label ("+20s" / centre icon).
    var rippleZone by remember {
        mutableStateOf<PlayerTapZone?>(null)
    }
    var rippleLabel by remember { mutableStateOf("") }
    var rippleCentrePlaying by remember {
        mutableStateOf<Boolean?>(null)
    }
    var rippleTick by remember { mutableStateOf(0) }
    // HUD pill for swipes: label + level fraction for
    // the little bar (null fraction = seek preview).
    var hudLabel by remember { mutableStateOf<String?>(null) }
    var hudFraction by remember { mutableStateOf<Float?>(null) }
    var hudIsBrightness by remember { mutableStateOf(true) }
    var hudTick by remember { mutableStateOf(0) }
    var hudPinned by remember { mutableStateOf(false) }

    LaunchedEffect(rippleTick) {
        if (rippleTick > 0) {
            kotlinx.coroutines.delay(650)
            rippleZone = null
            rippleCentrePlaying = null
        }
    }
    LaunchedEffect(hudTick) {
        if (hudTick > 0) {
            kotlinx.coroutines.delay(700)
            if (!hudPinned) {
                hudLabel = null
                hudFraction = null
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                val longPressMs =
                    viewConfiguration.longPressTimeoutMillis
                val swipeThresholdPx =
                    PLAYER_SWIPE_THRESHOLD_DP.dp.toPx()
                // Double-tap memory across presses.
                var lastTapUpMs = 0L
                var preFirstTapVisible = false
                var inDoubleSequence = false
                var accumSec = 0
                var accumForward: Boolean? = null
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent()
                        val down = downEvent.changes
                            .firstOrNull { it.pressed }
                            ?: continue
                        if (down.isConsumed) {
                            // A door/slider above us owns
                            // this press (later siblings
                            // win Main pass): wait it out
                            // so its release is never read
                            // as our tap.
                            var owned = true
                            while (owned) {
                                val e = awaitPointerEvent()
                                val c = e.changes.firstOrNull {
                                    it.id == down.id
                                }
                                if (c == null || !c.pressed) {
                                    owned = false
                                }
                            }
                            continue
                        }
                        val downPos = down.position
                        val downMs = down.uptimeMillis
                        holdFired = false
                        holdArmed = true
                        holdArmTick++
                        var mode = 0 // 0 undecided, 1 bright,
                        // 2 volume, 3 seek, 4 ignored drag,
                        // 5 hold-boost
                        var movedBeyondSlop = false
                        var startBright = brightStartNow
                        var startVol = volStartNow
                        var startPosMs = positionNow
                        var lastBright = startBright
                        var lastVol = startVol
                        var seekTargetMs = startPosMs
                        var released = false
                        var cancelled = false
                        var upMs = downMs
                        var lastEventMs = downMs
                        try {
                            while (!released && !cancelled) {
                                val event = awaitPointerEvent()
                                if (mode == 0 && holdFired) {
                                    // Held still past the
                                    // long-press deadline;
                                    // the timer above has
                                    // already boosted.
                                    mode = 5
                                }
                                val change = event.changes
                                    .firstOrNull {
                                        it.id == down.id
                                    } ?: continue
                                if (!change.pressed) {
                                    released = true
                                    upMs = change.uptimeMillis
                                    change.consume()
                                    break
                                }
                                lastEventMs =
                                    change.uptimeMillis
                                val dx =
                                    change.position.x - downPos.x
                                val dy =
                                    change.position.y - downPos.y
                                val dist = kotlin.math.hypot(
                                    dx.toDouble(), dy.toDouble()
                                ).toFloat()
                                if (dist > touchSlop) {
                                    movedBeyondSlop = true
                                    if (mode == 0) {
                                        holdArmed = false
                                    }
                                }
                                if (mode == 0 &&
                                    dist > swipeThresholdPx
                                ) {
                                    mode = if (
                                        kotlin.math.abs(dy) >=
                                        kotlin.math.abs(dx)
                                    ) {
                                        if (downPos.x <
                                            size.width / 2f
                                        ) {
                                            if (swipeBrightNow) 1
                                            else 4
                                        } else {
                                            if (swipeVolNow) 2
                                            else 4
                                        }
                                    } else {
                                        if (seekSwipeNow &&
                                            durationNow > 0
                                        ) 3 else 4
                                    }
                                    startBright = brightStartNow
                                    startVol = volStartNow
                                    startPosMs = positionNow
                                    lastBright = startBright
                                    lastVol = startVol
                                    seekTargetMs = startPosMs
                                }
                                if (mode in 1..4) {
                                    change.consume()
                                    if (mode in 1..3) {
                                        hudPinned = true
                                    }
                                }
                                when (mode) {
                                    1 -> {
                                        lastBright =
                                            swipeBrightnessPercent(
                                                startBright, dy,
                                                size.height.toFloat()
                                            )
                                        onBrightNow(
                                            lastBright, false
                                        )
                                        hudIsBrightness = true
                                        hudLabel =
                                            "Brightness " +
                                                "$lastBright%"
                                        hudFraction =
                                            lastBright / 100f
                                    }
                                    2 -> {
                                        lastVol =
                                            swipeLevelFraction(
                                                startVol, dy,
                                                size.height.toFloat()
                                            )
                                        onVolNow(lastVol, false)
                                        hudIsBrightness = false
                                        hudLabel = "Volume " +
                                            "${(lastVol * 100)
                                                .toInt()}%"
                                        hudFraction = lastVol
                                    }
                                    3 -> {
                                        seekTargetMs =
                                            seekSwipeTargetMs(
                                                startPosMs, dx,
                                                size.width.toFloat(),
                                                durationNow
                                            )
                                        val deltaSec =
                                            (seekTargetMs -
                                                startPosMs) / 1000
                                        hudLabel =
                                            playerTimeLabel(
                                                seekTargetMs
                                            ) + " / " +
                                            playerTimeLabel(
                                                durationNow
                                            ) + "  (" +
                                            (if (deltaSec >= 0) {
                                                "+"
                                            } else {
                                                ""
                                            }) + deltaSec + "s)"
                                        hudFraction = null
                                    }
                                }
                            }
                        } catch (
                            e: kotlinx.coroutines
                                .CancellationException
                        ) {
                            cancelled = true
                            holdArmed = false
                            if (mode == 5 || holdFired) {
                                boosting = false
                                boostNow(false)
                            }
                            holdFired = false
                            throw e
                        }
                        holdArmed = false
                        if (mode == 0 && holdFired) {
                            // Released after the hold
                            // deadline with no event in
                            // between: still a hold, and
                            // the mode-5 arm below
                            // restores the speed.
                            mode = 5
                        }
                        holdFired = false
                        if (mode != 0) {
                            // A drag/hold between taps
                            // breaks any double-tap chain.
                            lastTapUpMs = 0L
                            inDoubleSequence = false
                            accumSec = 0
                            accumForward = null
                        }
                        when (mode) {
                            5 -> {
                                boosting = false
                                boostNow(false)
                            }
                            1 -> {
                                onBrightNow(lastBright, true)
                                hudPinned = false
                                hudTick++
                            }
                            2 -> {
                                onVolNow(lastVol, true)
                                hudPinned = false
                                hudTick++
                            }
                            3 -> {
                                if (!cancelled) {
                                    onSeekCommitNow(
                                        seekTargetMs
                                    )
                                }
                                hudPinned = false
                                hudTick++
                            }
                            4 -> Unit // ignored drag
                            else -> {
                                // Tap: short, still press.
                                if (!movedBeyondSlop &&
                                    upMs - downMs < longPressMs
                                ) {
                                    val zone = playerTapZone(
                                        if (size.width > 0) {
                                            downPos.x / size.width
                                        } else {
                                            0.5f
                                        }
                                    )
                                    val isDouble =
                                        doubleTapNow &&
                                            lastTapUpMs > 0 &&
                                            upMs - lastTapUpMs <=
                                            PLAYER_DOUBLE_TAP_WINDOW_MS
                                    if (isDouble) {
                                        if (!inDoubleSequence) {
                                            // Undo the first
                                            // tap's toggle:
                                            // chrome ends
                                            // exactly where
                                            // it started.
                                            setControlsNow(
                                                preFirstTapVisible
                                            )
                                            inDoubleSequence =
                                                true
                                        }
                                        var acted = true
                                        when (zone) {
                                            PlayerTapZone.CENTRE -> {
                                                rippleCentrePlaying =
                                                    !playingNow
                                                rippleLabel = ""
                                                accumSec = 0
                                                accumForward = null
                                                centreNow()
                                            }
                                            else -> {
                                                // Double-tap
                                                // Off (Patch
                                                // F4): side
                                                // taps do
                                                // nothing, no
                                                // ripple; centre
                                                // play/pause
                                                // above stays.
                                                if (skipSecNow <= 0) {
                                                    acted = false
                                                } else {
                                                val forward =
                                                    zone ==
                                                        PlayerTapZone
                                                            .RIGHT
                                                accumSec =
                                                    nextAccumulatedSeekSec(
                                                        accumSec,
                                                        accumForward,
                                                        forward,
                                                        skipSecNow
                                                    )
                                                accumForward =
                                                    forward
                                                rippleCentrePlaying =
                                                    null
                                                rippleLabel =
                                                    (if (forward) {
                                                        "+"
                                                    } else {
                                                        "-"
                                                    }) +
                                                        accumSec + "s"
                                                seekNow(forward)
                                                }
                                            }
                                        }
                                        if (acted) {
                                            rippleZone = zone
                                            rippleTick++
                                        }
                                    } else {
                                        // Single tap: act
                                        // now, no waiting to
                                        // see if a second
                                        // tap comes.
                                        preFirstTapVisible =
                                            controlsNow
                                        inDoubleSequence = false
                                        accumSec = 0
                                        accumForward = null
                                        setControlsNow(
                                            !controlsNow
                                        )
                                    }
                                    lastTapUpMs = upMs
                                } else {
                                    lastTapUpMs = 0L
                                }
                            }
                        }
                    }
                }
            }
    ) {
        if (boosting) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    "2x",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = androidx.compose.ui.text
                        .font.FontWeight.Bold
                )
            }
        }
        // Double-tap ripple pill on the tapped third.
        rippleZone?.let { zone ->
            Box(
                modifier = Modifier
                    .align(
                        when (zone) {
                            PlayerTapZone.LEFT ->
                                Alignment.CenterStart
                            PlayerTapZone.RIGHT ->
                                Alignment.CenterEnd
                            PlayerTapZone.CENTRE ->
                                Alignment.Center
                        }
                    )
                    .padding(horizontal = 48.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                val centrePlaying = rippleCentrePlaying
                if (centrePlaying != null) {
                    Icon(
                        if (centrePlaying) {
                            Icons.Filled.PlayArrow
                        } else {
                            Icons.Filled.Pause
                        },
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                } else {
                    Row(
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {
                        Icon(
                            if (zone == PlayerTapZone.RIGHT) {
                                Icons.Filled.FastForward
                            } else {
                                Icons.Filled.FastRewind
                            },
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            rippleLabel,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = androidx.compose.ui
                                .text.font.FontWeight.Bold
                        )
                    }
                }
            }
        }
        // Swipe HUD pill (brightness / volume / seek).
        hudLabel?.let { label ->
            Column(
                horizontalAlignment =
                    Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    // Patch D HUD fade (80 ms Reduced, snap
                    // Off); the level itself updates at once.
                    .motionIncoming(
                        "hud", isTv = false, riseDp = 0.dp
                    )
                    .padding(top = 64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment =
                        Alignment.CenterVertically
                ) {
                    if (hudFraction != null) {
                        Icon(
                            if (hudIsBrightness) {
                                Icons.Filled.LightMode
                            } else {
                                Icons.Filled.VolumeUp
                            },
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        label,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = androidx.compose.ui.text
                            .font.FontWeight.SemiBold
                    )
                }
                hudFraction?.let { fraction ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(140.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                Color.White.copy(alpha = 0.30f)
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(
                                    fraction.coerceIn(0f, 1f)
                                )
                                .fillMaxHeight()
                                .background(Color.White)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Servers tappable DURING black loading (1.23.19):
 * a slow walk must never hide its servers. Rows come
 * from ExtensionBridge.pendingServersFlow keyed
 * "sourceId|episodeUrl"; the serving key wins, else
 * the entry for this episode, else a single live
 * entry. Tap extracts exactly that server (plain
 * retry when it already failed).
 */
@Composable
internal fun LoadingPendingServers(
    pending: Map<String, List<com.xanyme.app.data.ExtensionBridge.PendingServerRow>>,
    servingKey: String,
    identityEpisodeUrl: String,
    busyName: String?,
    isTv: Boolean = false,
    onPick: (Long, String, String) -> Unit
) {
    val entry = pending.entries.firstOrNull { it.key == servingKey }
        ?: pending.entries.firstOrNull {
            identityEpisodeUrl.isNotBlank() &&
                it.key.substringAfter('|', "") == identityEpisodeUrl
        }
        ?: pending.entries.singleOrNull()
        ?: return
    val sourceId = entry.key.substringBefore('|').toLongOrNull() ?: return
    val episodeUrl = entry.key.substringAfter('|', "")
    if (episodeUrl.isBlank() || entry.value.isEmpty()) return
    // Pending before failed (REA §5/§6), source order
    // kept inside each group.
    val rows = entry.value.sortedBy { it.failed }
    Column(
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        modifier = Modifier.padding(top = 16.dp)
    ) {
        Text(
            "Tap a server to try it now",
            color = Color(0xFFCCCCCC),
            fontSize = 13.sp
        )
        Column(
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            modifier = Modifier
                .heightIn(max = 280.dp)
                .verticalScroll(rememberScrollState())
        ) {
        rows.forEachIndexed { index, row ->
            // Per-row busy (REA §6): every row stays
            // tappable while one loads — tapping another
            // supersedes, it never dead-ends. On TV the
            // first row claims focus so D-pad/OK land on
            // a real server, not the parked anchor.
            Button(
                onClick = { onPick(sourceId, episodeUrl, row.name) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .padding(top = 8.dp)
                    .then(
                        if (index == 0) {
                            Modifier
                                .tvClaimFocusUntilDelivered(
                                    isTv
                                )
                        } else {
                            Modifier
                        }
                    )
                    .tvFocus(isTv, RoundedCornerShape(12.dp))
            ) {
                Text(
                    when {
                        busyName == row.name ->
                            "${row.name} — trying…"
                        busyName != null ->
                            "${row.name} — tap to try instead"
                        row.failed ->
                            "${row.name} — tap to try again"
                        else -> row.name
                    },
                    maxLines = 1
                )
            }
        }
    }
}
}
