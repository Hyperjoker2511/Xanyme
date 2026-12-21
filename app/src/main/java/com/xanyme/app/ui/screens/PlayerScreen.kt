package com.xanyme.app.ui.screens

// ===== File map (big file, Patch 5 sweep) =====
// 1. Pure helpers: track/subtitle typing, link
//    building (toLink/toLinks), skip landing.
// 2. Entry doors: PlayerScreen / SessionPlayerScreen
//    / LocalPlayerScreen -> PlayerCore (resolve,
//    playback, external handoff, panels wiring).
// 3. PlayerSettingsPanel: Source/Quality/Audio/
//    Subtitles + every settings row; chrome pills
//    (lock/fit/speed/prev/next/external) below it.
// Split candidate: settings panel + chrome into
// their own files. Not split in Patch 5.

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
        val episodeUrl: String = ""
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
private data class SessionResolve(
    val videos: List<VideoLink>,
    val sourceName: String,
    val sourceId: Long,
    val dropped: List<ExtensionBridge.DroppedHoster>,
    val request: com.xanyme.app.data.PlaybackRequest?,
    val episodeUrl: String = "",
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
    // Caller side effects, applied by PlayerCore only when
    // this load is still the current generation.
    val commit: (() -> Unit)? = null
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
private const val STALL_THRESHOLD_MS = 20_000L

/** Cue-heal watch window (1.22.15, row 128; reviewer P1-2):
 *  45 s of accumulated PLAYING (episode) time with a
 *  selected text track and zero cues before the
 *  twin/next-language swap. 10 s false-healed silent
 *  openings/OPs and quiet resume scenes — a healthy track
 *  was swapped away before its first line. 45 s of actual
 *  playback, restarted by any seek, is the evidence bar;
 *  a truly dead track still heals inside the first scene
 *  or so, and the cap/tried set bound the cost. */
private const val CUE_HEAL_WINDOW_MS = 45_000L

/** Position jump (reviewer P1-2) that restarts the cue-heal
 *  watch: the ticker runs every 500 ms, so honest playback
 *  (even 2x hold-boost, speed changes mid-tick) moves the
 *  position within ~1 s of the expected advance; a seek
 *  (±10 s skip, slider, resume jump) lands far outside it.
 *  A sub-2.5 s nudge does not restart — the silent stretch
 *  it crosses is too small to change the evidence. */
private const val CUE_HEAL_SEEK_JUMP_MS = 2_500L

/** No-subtitle note settle window (1.22.16): a text
 *  rendition can land in a later Tracks update than the
 *  video/audio groups (the 1.22.13 dub case), so "this
 *  server carries no subtitles" is only said after the
 *  stream has actually PLAYED this long with zero text
 *  tracks reported. Buffering/paused time does not count;
 *  a track arriving inside the window cancels the note. */
private const val NO_SUB_NOTE_SETTLE_MS = 5_000L

/** Early honest subtitle note: a selected track with zero
 *  cues this long into actual playback (and past the opening
 *  window) earns a "haven't appeared yet — checking" note
 *  once, instead of silence until the 45 s heal. The heal
 *  bar itself is unchanged; this only speaks sooner. */
private const val SUBTITLE_CHECKING_NOTE_MS = 15_000L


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
    intent: String?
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
            return originalAudioPickIndex(trackLangs)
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
        "soft", "hard" -> "original"
        else -> null
    }

/** Language names a dub audio track may carry (lowercase,
 *  Locale English display names, Japanese excluded). */
private val DUB_LANGUAGE_NAMES: Set<String> by lazy {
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
private val DUB_LANGUAGE_CODES: Set<String> = setOf(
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
    if (Regex("""\bsub(titles?|bed|s)?\b""").containsMatchIn(s)) {
        // Kwik-shape honesty (reviewer P1): a
        // generic "Sub" with NO subtitle files/tracks
        // proves nothing about soft vs burned-in —
        // type not stated until embedded tracks
        // prove it at play time. The row still reads
        // "Sub" (qualityGroupLabel), never "Soft sub".
        val kwikShape = "kwik" in s ||
            "kwik" in urlEvidence.lowercase() ||
            "animepahe" in s ||
            "animepahe" in urlEvidence.lowercase()
        if (kwikShape && !hasSubtitleFiles &&
            subtitleTrackLangs.isEmpty()
        ) {
            return ""
        }
        return "soft"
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
        it in setOf("softsub", "multisub", "sub", "subs", "subbed")
    } || "soft sub" in pairs || "multi sub" in pairs
    val urlKinds = listOf(urlHard, urlDub, urlSoft).count { it }
    if (urlKinds == 1) {
        return when {
            urlHard -> "hard"
            urlDub -> "dub"
            else -> "soft"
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
internal fun effectiveSubType(
    link: VideoLink,
    embeddedTextTracks: Boolean = false,
    embeddedAudioLangs: List<String> = emptyList(),
    remembered: String = ""
): String = when {
    link.subType.isNotEmpty() -> link.subType
    // Borrowed subtitle files (1.22.41) are another
    // server's — they never prove THIS server is Soft.
    link.subtitleUrls.isNotEmpty() &&
        link.borrowedSubtitlesFrom.isBlank() -> "soft"
    link.audioUrls.any { audioTrackIsDub(it.first) } -> "dub"
    embeddedTextTracks -> "soft"
    embeddedAudioLangs.any { audioTrackIsDub(it) } &&
        originalAudioPickIndex(embeddedAudioLangs) < 0 -> "dub"
    remembered in setOf("hard", "soft", "dub") -> remembered
    else -> ""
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
            parts.last() in setOf("hard", "soft", "dub")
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

private fun intentClean(v: String): String =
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
        type = if (type in setOf("hard", "soft", "dub")) type else "",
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
    preferredSubtitleLang: String = "English",
    preferredAudioLang: String = ""
): List<Int> {
    fun typeOf(idx: Int): String {
        val stated = types?.getOrNull(idx)
            ?: effectiveSubType(links[idx])
        // A generic "Sub" server (Kwik shape,
        // type unproven) still ranks with the sub
        // side for the Hard/Soft/Dub default — the
        // LABEL stays "Sub · type not stated", the
        // ordering honours the viewer's default
        // instead of sinking it below Dub.
        return if (stated.isEmpty() &&
            genericSubLabel(links[idx]) != null
        ) {
            "soft"
        } else {
            stated
        }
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
            var global = subTypeRank(type, preferredSubType) *
                100_000 - (res ?: 720)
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
        var total = subTypeRank(
            type, intent.type.ifBlank { preferredSubType }
        ) * 100_000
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
            val server = videoLinkServerName(link, type)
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
            wantedRes == null -> -(res ?: 720) / 10
            // Unstated may be adaptive at the wanted height:
            // near, behind exact, ahead of a stated lower row.
            res == null -> 100
            res == wantedRes -> 0
            res > wantedRes ->
                minOf(2_000, (res - wantedRes) / 2)
            else -> minOf(4_000, wantedRes - res)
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
    preferredSubtitleLang: String = "English",
    preferredAudioLang: String = ""
): Int? = rankLinkIndices(
    links, intent, preferredSubType, sourceName, types,
    subtitleProof, preferredSubtitleLang, preferredAudioLang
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
    val server = videoLinkServerName(chosen, chosenType)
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
private fun ExoPlayer.seekToSkipLanding(endMs: Long) {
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
    else -> "Type not stated"
}

/** The source's own generic "Sub" word, type unproven
 *  (Kwik shape): the label says Sub and
 *  plainly that the kind is not stated — the same
 *  words in the group header, the row label and
 *  Diagnostics (Quality consistent, reviewer P1). */
internal fun genericSubLabel(link: VideoLink): String? =
    if (Regex(
            """\bsub(titles?|bed|s)?\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(link.quality) &&
        !Regex(
            """\b(h-?sub|hard\s?-?sub|soft\s?-?sub|multi\s?-?sub)\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(link.quality)
    ) {
        "Sub · type not stated"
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
    hasSubtitleFiles: Boolean = false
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
            "a playable track — nothing for the app to " +
            "show. Try a Soft sub or Hard sub server " +
            "in Quality."
    subType == "local" ->
        "This file carries no subtitles — " +
            "nothing for the app to show."
    subType == "dub" ->
        "No subtitles on this Dub server. " +
            "Change server in Quality for subtitles."
    subType == "soft" ->
        "No subtitles on this server. " +
            "Change server in Quality for subtitles."
    else ->
        "No subtitles on this server. " +
            "Change server in Quality for subtitles."
}

/**
 * The once-per-link player note when the playing stream
 * reports ZERO text tracks (1.22.16) — the viewer is
 * told on the picture, without opening any panel,
 * whether the source or the load is at fault. A server
 * that stated subtitle files but produced no text track
 * is a load failure, never "source carries none".
 */
internal fun noSubtitlePlayerNote(
    subType: String,
    localMode: Boolean,
    hasSubtitleFiles: Boolean
): String = when {
    // Files given but not loaded outranks the local/stream
    // split: a downloaded file whose subtitle files failed
    // to load must not be reported as carrying none.
    hasSubtitleFiles && localMode ->
        "Subtitle files didn't load in this file."
    hasSubtitleFiles ->
        "Subtitles didn't load in this stream — " +
            "try Soft sub or Hard sub in Quality."
    localMode -> "This file carries no subtitles."
    subType == "dub" ->
        "This Dub server has no subtitles — " +
            "try Soft sub or Hard sub in Quality."
    subType == "soft" ->
        "No subtitles in this stream — try another " +
            "Soft sub or Hard sub in Quality."
    else ->
        "This server has no subtitles — " +
            "try Soft sub or Hard sub in Quality."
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

/** Resolution a link states, in its field or its title. */
internal fun videoLinkResolution(link: VideoLink): Int? =
    link.resolution
        ?: Regex("""\d{3,4}\s?x\s?(\d{3,4})\b""")
            .find(link.quality)?.groupValues?.get(1)?.toIntOrNull()
        ?: Regex("""(\d{3,4})\s?p\b""", RegexOption.IGNORE_CASE)
            .find(link.quality)?.groupValues?.get(1)?.toIntOrNull()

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
    var server = link.quality
        .replace(
            if (effectiveType.isNotEmpty()) {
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
    // The title's language belongs to the Quality group
    // header ("Dub · Hindi"), not the server name — strip
    // it when a real server name remains ("VidStream Hindi"
    // → "VidStream"; a server named only "Hindi" keeps it).
    val titleLang = titleLanguageOf(link)
    if (titleLang != null) {
        val stripped = server.replace(
            Regex("\\b" + titleLang + "\\b", RegexOption.IGNORE_CASE), " "
        ).replace(Regex("\\s+"), " ").trim()
        if (stripped.isNotBlank()) server = stripped
    }
    return server.trim(' ', '-', '·', '|')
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
    return if (res != null) "$server · ${res}p" else server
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
    titleLanguageOf(link)?.let { parts += it }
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
internal fun qualityGroupLabel(
    link: VideoLink,
    effectiveType: String = effectiveSubType(link)
): String {
    val titleLang = titleLanguageOf(link)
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
                    "jpn", "eng", "chi", "zho", "kor",
                    "hin", "tam", "tel", "spa", "por",
                    "fra", "deu", "ita", "rus", "ara",
                    "ind", "tha", "vie"
                )
            }
    val audioLang = explicitAudio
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
    val typeWords = if (effectiveType.isEmpty()) {
        genericSubLabel(link) ?: subTypeLabel(effectiveType)
    } else {
        subTypeLabel(effectiveType)
    }
    return when {
        audioLang != null -> "$audioLang · $typeWords"
        titleLang != null &&
            (effectiveType == "soft" ||
                effectiveType == "hard") ->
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
internal fun qualityRowIndices(
    links: List<VideoLink>,
    types: List<String>,
    currentIndex: Int
): List<Int> {
    // Stated languages as a normalised SET: order and
    // duplicate same-language files do not make a new
    // choice; a different language on offer does.
    fun langSet(pairs: List<Pair<String, String>>): String =
        pairs.map { (raw, _) ->
            (canonicalLanguageName(cleanSubtitleLabel(raw))
                ?: cleanSubtitleLabel(raw)).lowercase()
        }.filter { it.isNotBlank() }
            .toSortedSet().joinToString(",")
    // Host only (no path/query): mirror URLs of one server
    // on one host are duplicates; another host is another
    // link even when the source named neither. Parsed by
    // hand so this stays a pure, JVM-testable function.
    fun hostOf(url: String): String =
        Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#]+)""")
            .find(url.trim())?.groupValues?.get(1)
            ?.substringAfterLast('@')
            ?.substringBefore(':')
            ?.lowercase() ?: ""
    val groups = linkedMapOf<String, MutableList<Int>>()
    links.forEachIndexed { idx, link ->
        val type = types.getOrNull(idx)
            ?: effectiveSubType(link)
        val server = videoLinkServerName(link, type).lowercase()
        val res = videoLinkResolution(link)?.toString() ?: "auto"
        val key = listOf(
            type, server, res,
            // Title-stated language (reviewer P1): "Hindi
            // Dub · VidStream" and "English Dub · VidStream"
            // strip to the same server name — without this
            // they collapsed into one Quality row and one
            // language was unreachable by hand.
            titleLanguageOf(link)?.lowercase() ?: "",
            langSet(link.subtitleUrls),
            langSet(link.audioUrls),
            hostOf(link.url)
        ).joinToString("|")
        groups.getOrPut(key) { mutableListOf() } += idx
    }
    return groups.values.map { dupes ->
        if (currentIndex in dupes) currentIndex else dupes.first()
    }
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
            if (effectiveType == "soft" || effectiveType == "hard") {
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
    // 1.22.8 (row 77): the audio tracks' own lang words ride
    // into the parse, so a dub carried as separate audio is
    // grouped/labelled Dub, never Soft sub by fallback.
    val subType = parseSubType(
        videoTitle,
        subtitleTracks.isNotEmpty(),
        audioTracks.map { it.lang },
        urlEvidence = url,
        subtitleTrackLangs = subtitleTracks.map { it.lang }
    )
    return VideoLink(
        url = url,
        quality = videoTitle.ifBlank { resolution?.let { "${it}p" } ?: "Auto" },
        headers = headers,
        // Hard subs are burned into the picture: separate soft
        // files on that server would double-subtitle it (and
        // made the hard server look like a soft one). Dropped.
        subtitleUrls = if (subType == "hard") {
            emptyList()
        } else {
            subtitleTracks.mapNotNull { t ->
                eu.kanade.tachiyomi.network.normalizeUrlForHttp(t.url, baseUrl)
                    ?.let { t.lang to it }
            }.distinctBy { (lang, u) ->
                (canonicalLanguageName(lang) ?: lang.lowercase()) + "|" + u
            }
        },
        // The source's separate audio files (usually the dub) ride
        // along too — up to 1.1.5 they were dropped here, so a source
        // could offer a dub the viewer could never hear.
        audioUrls = audioTracks.mapNotNull { t ->
            eu.kanade.tachiyomi.network.normalizeUrlForHttp(t.url, baseUrl)
                ?.let { t.lang to it }
        }.distinctBy { (lang, u) ->
            (canonicalLanguageName(lang) ?: lang.lowercase()) + "|" + u
        },
        hardSubbed = subType == "hard",
        subType = subType,
        resolution = resolution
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
            "hard" -> 1
            "dub" -> 2
            else -> 3
        }
        "dub" -> when (subType) {
            "dub" -> 0
            "soft" -> 1
            "hard" -> 2
            else -> 3
        }
        else -> when (subType) { // "hard", the default
            "hard" -> 0
            "soft" -> 1
            "dub" -> 2
            else -> 3
        }
    }

/** Next failover link (1.22.9 fresh review): the first
 *  UNTRIED link after [current], wrapping to the earlier
 *  untried links before giving up on this source. A manual
 *  pick mid-list used to strand every earlier unplayed
 *  server — the ladder walked to the end and jumped source.
 *  Null = every link has been tried; only then does the
 *  next source get its turn. */
internal fun nextUntriedLinkIndex(
    current: Int,
    count: Int,
    tried: Set<Int>
): Int? {
    if (count <= 0) return null
    for (i in current + 1 until count) {
        if (i !in tried) return i
    }
    for (i in 0 until minOf(current, count)) {
        if (i !in tried) return i
    }
    return null
}

/**
 * Universal subtitle borrowing (1.22.41, owner rule:
 * dub must offer the same subtitle languages as sub,
 * all sources). A server whose own subtitle files are
 * empty — AniDB's English dub server is the proved
 * shape, its Japanese server carries every language —
 * borrows the files of a sibling server of the SAME
 * episode, preferring a Soft sub / Japanese-audio
 * donor, then the donor with the most languages.
 * Hard-sub servers never borrow (burned-in text plus a
 * file would double-subtitle), a server with its own
 * files never borrows, and borrowed files are labelled
 * ([VideoLink.borrowedSubtitlesFrom]) in Quality, the
 * Subtitles panel and Diagnostics. The files ride the
 * normal roads from here: internal subtitle tracks,
 * the remembered language choice, and the external
 * handoff (downloaded chosen file + VLC renditions).
 * Pure, contract-tested.
 */
internal fun borrowSiblingSubtitles(
    links: List<VideoLink>
): List<VideoLink> {
    // Soft donors only (1.22.42): a hard-sub sibling
    // has no subtitle files to lend (AniDB Japanese
    // hard / English dub), and a dub donor's files
    // are not the sub server's set. Unknown type
    // WITH files is soft by construction.
    val donors = links.filter {
        it.subtitleUrls.isNotEmpty() &&
            it.borrowedSubtitlesFrom.isBlank() &&
            !it.hardSubbed && it.subType != "hard" &&
            effectiveSubType(it) != "dub"
    }
    if (donors.isEmpty()) return links
    fun languageCount(link: VideoLink): Int =
        link.subtitleUrls.map { sub ->
            (canonicalLanguageName(sub.first)
                ?: sub.first).lowercase()
        }.distinct().size
    // Donor choice (reviewer fix): a Soft donor first,
    // then the MOST subtitle languages (the owner rule
    // is the same languages as sub — a 1-language
    // Japanese-audio donor must not beat an 8-language
    // Soft donor), Japanese audio only as tie-break.
    fun donorTypeRank(link: VideoLink): Int =
        when (effectiveSubType(link)) {
            "soft" -> 0
            "" -> 1
            else -> 2
        }
    fun donorJapanese(link: VideoLink): Boolean =
        titleLanguageOf(link) == "Japanese" ||
            link.audioUrls.any {
                languageMatches("Japanese", it.first)
            }
    val donor = donors.sortedWith(
        compareBy<VideoLink> { donorTypeRank(it) }
            .thenByDescending { languageCount(it) }
            .thenBy { if (donorJapanese(it)) 0 else 1 }
    ).first()
    val donorName = videoLinkLabel(donor).ifBlank {
        "the sub server"
    }
    return links.map { link ->
        // Recipients (reviewer fix): ONLY a server with
        // Dub evidence borrows. A Soft/unknown server
        // with no files usually carries its subtitles
        // embedded in the stream — borrowing files on
        // top doubles them. A remembered-hard server
        // (type unknown here) likewise never borrows;
        // prepare/external also strip borrowed files
        // when the remembered type proves hard.
        val dubEvidence = link.subType == "dub" ||
            link.audioUrls.any { audioTrackIsDub(it.first) } ||
            Regex(
                """\b(dub|dubbed)\b""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(link.quality)
        if (link.subtitleUrls.isNotEmpty() ||
            link.hardSubbed || link.subType == "hard" ||
            !dubEvidence ||
            link.url == donor.url
        ) {
            link
        } else {
            link.copy(
                subtitleUrls = donor.subtitleUrls,
                borrowedSubtitlesFrom = donorName,
                // Donor headers ride with the files: the
                // subtitle host may refuse the recipient
                // server's Referer/Origin.
                borrowedSubtitleHeaders = donor.headers
            )
        }
    }
}

private fun List<Video>.toLinks(
    baseUrl: String?,
    preferredSubType: String = PlaybackSettings.DEFAULT_SUB_TYPE
): List<VideoLink> {
    // Validated declared base (Patch 4): a
    // placeholder baseUrl must never resolve
    // relative video/subtitle URLs onto a CDN.
    val siteBase = com.xanyme.app.data.SourceDomain
        .validatedSiteBase(baseUrl)
    val rawLinks = mapNotNull { v ->
        runCatching { v.toLink(siteBase) }.getOrNull()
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
                videoLinkServerName(other).equals(
                    videoLinkServerName(link), ignoreCase = true
                )
        }
        link.copy(
            audioUrls = if (link.audioUrls.isEmpty()) {
                siblings.flatMap { it.audioUrls }
                    .distinctBy { it.first.lowercase() + "|" + it.second }
            } else link.audioUrls,
            subtitleUrls = if (link.subtitleUrls.isEmpty() && !link.hardSubbed) {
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
    return rankLinkIndices(withBorrowed, null, preferredSubType)
        .map { withBorrowed[it] }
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
    // Server + language named on both sides ("Dub · Hindi ·
    // VidStream wouldn't play — trying Dub · English · …"):
    // type alone hid WHICH dub died and which replaced it.
    val toPart = if (fromType.isNotEmpty() &&
        fromType == toType &&
        titleLanguageOf(from) == titleLanguageOf(to)
    ) {
        "another ${videoLinkLabel(to, toType)} server"
    } else {
        videoLinkLabel(to, toType)
    }
    return "${videoLinkLabel(from, fromType)} $verb — trying $toPart"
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
    val server = videoLinkServerName(playing, playingType).trim()
    val res = videoLinkResolution(playing)
    val parts = listOfNotNull(
        server.takeIf { it.isNotBlank() },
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
            note = "Checking if it has this anime…",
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
                }
            )
        return order.map { sources[it] }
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
        recordDoor: Boolean = false
    ): ResolveOutcome = withContext(Dispatchers.IO) {
        if (manual) {
            com.xanyme.app.data.ExtensionBridge
                .beginManualResolve()
        }
        try {
        val media = AniListApi.mediaById(mediaId)
            ?: return@withContext ResolveOutcome.Failure(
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
        }
        val stageRank = mapOf("Finding the show" to 0, "Loading episodes" to 1, "Loading videos" to 2)
        var furthestStage = "Finding the show"
        val failures = mutableListOf<String>()
        val failureDetails = mutableListOf<String>()
        // Total resolve deadline across sources
        // (1.22.45): title match + videos per source no
        // longer stack without a cap.
        val resolveStartedAt = System.currentTimeMillis()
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
            var stage = "Finding the show"
            ExtensionBridge.setResolveStage(
                "Finding the show on ${source.name}…", manual
            )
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
                    ).coerceAtLeast(1_000L)
                val match = when (val out = withTimeoutOrNull(matchTimeout) {
                    com.xanyme.app.data.TitleMatcher.match(
                        source, media, db,
                        manual = manual && !alternative
                    )
                } ?: throw java.util.concurrent.TimeoutException()) {
                    is com.xanyme.app.data.TitleMatcher.Outcome.Found -> out
                    is com.xanyme.app.data.TitleMatcher.Outcome.NotFound ->
                        throw StageException(stage, "Couldn't find it on ${source.name}")
                    is com.xanyme.app.data.TitleMatcher.Outcome.Errored ->
                        throw out.error
                }
                stage = "Loading episodes"
                ExtensionBridge.setResolveStage(
                    "Loading episodes from ${source.name}…",
                    manual
                )
                val ep = match.episodes.firstOrNull { it.episode_number.toInt() == episode }
                    ?: match.episodes.getOrNull(episode - 1)
                    ?: throw StageException(stage, "Episode $episode is not in this source's list")
                stage = "Loading videos"
                ExtensionBridge.setResolveStage(
                    com.xanyme.app.data.StreamWalkPolicy
                        .stageFetchingServers(source.name),
                    manual
                )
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
                    )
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
                        recordDoor = recordDoor,
                        doorMediaId = mediaId,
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
                val links = videos.toLinks(
                    (source as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl,
                    preferredSubType
                )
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
                                .drainAttemptTimingNotes())
                            .joinToString("\n")
                    )
                }
                return@withContext ResolveOutcome.Success(
                    links, source.name, source.id, dropped,
                    episodeUrl = ep.url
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
    headers: Map<String, String>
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
    return if (first.second == 416) {
        request(withRange = false)
    } else {
        first
    }
}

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
internal fun buildVideoMediaItem(
    link: VideoLink,
    override: com.xanyme.app.data.StreamTyping.MimeOverride =
        com.xanyme.app.data.StreamTyping.MimeOverride.AUTO,
    // Sniffed/corrected subtitle formats by subtitle index:
    // the file's own content outranks its URL extension.
    subtitleMimeOverrides: Map<Int, String> = emptyMap(),
    // The viewer's subtitle language ("" = English
    // first; "off" = none): exactly that one file is
    // flagged DEFAULT so the selector itself starts
    // on it (1.22.42 soft-sub auto-select — the
    // override in applySubtitlePref then confirms
    // the same track; flagging every file, or none,
    // left the pick to tie-breaking/manual).
    preferredSubLang: String = ""
): MediaItem {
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
                if (!preferredSubLang.equals("off", true) &&
                    languageMatches(
                        preferredSubLang.ifBlank { "English" },
                        lang
                    ) &&
                    externalSubs.indexOfFirst {
                        languageMatches(
                            preferredSubLang.ifBlank { "English" },
                            it.first
                        )
                    } == idx
                ) {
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
    com.xanyme.app.data.StreamTyping.mimeFor(link.url, override)?.let { builder.setMimeType(it) }
    return builder.build()
}

/** The MediaItem for a separate audio file, typed the same way. */
internal fun buildAudioMediaItem(
    url: String,
    override: com.xanyme.app.data.StreamTyping.MimeOverride =
        com.xanyme.app.data.StreamTyping.MimeOverride.AUTO
): MediaItem {
    val builder = MediaItem.Builder().setUri(url)
    com.xanyme.app.data.StreamTyping.mimeFor(url, override)?.let { builder.setMimeType(it) }
    return builder.build()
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
    const val KEY_SUB_DELAY_MS = "player_sub_delay_ms" // 0/500/1000/2000, cues shown later
    const val KEY_VOLUME_BOOST_MB = "player_volume_boost_mb" // LoudnessEnhancer gain
    const val KEY_BRIGHTNESS = "player_brightness" // -1 system, else 25/50/75/100
    const val KEY_DECODER_SOFTWARE = "player_decoder_software" // Boolean
    const val KEY_BACKGROUND_PLAY = "player_background_play" // Boolean, absent = true (shipped behaviour)
    // Player choice (external player): "internal" (default) |
    // "external" | "ask" — Settings writes it, PlayerCore
    // reads it when an episode opens. The values and the
    // intent building live in ExternalPlayer (data package).
    const val KEY_PLAYER_CHOICE = ExternalPlayer.KEY_MODE
    val SUB_DELAY_CHOICES = listOf(0, 500, 1000, 2000)
    val BOOST_CHOICES_MB = listOf(0, 300, 600, 1000)

    /** Caption text height as a fraction of the video view height
     *  (SubtitleView's own default is 0.0533 — our Medium). */
    // 1.22.2 owner correction: subtitle SIZE is okay —
    // ladder unchanged; only the bottom cut is fixed
    // (position ladder + embedded styles below).
    fun subtitleTextSizeFraction(size: Int): Float = when (size) {
        0 -> 0.042f
        2 -> 0.068f
        else -> 0.0533f
    }

    /**
     * ONE bottom-offset budget (1.22.15, row 127). The old
     * ladder (Low 0.14 / Raised 0.22 / High 0.30) PLUS a
     * separate chrome lift (+104dp TV / +84dp phone) stacked
     * to ~41% of screen height with controls up — subtitles
     * in the middle of the video. Now the TOTAL distance
     * from the bottom edge is the budget, controls up or
     * down: Low 10%→12%, Raised (default) 12%→14%,
     * High 14%→15%. The chrome value REPLACES the base
     * (capped at 15%), never adds to it. Every value sits
     * above a TV overscan crop (safe inset 32/540 ≈ 6%), so
     * a two-line cue's bottom line stays inside the frame.
     * The stored preference is the position INDEX — an
     * existing pick keeps its name at the new height.
     */
    fun subtitleBottomPaddingFraction(position: Int): Float = when (position) {
        0 -> 0.10f
        2 -> 0.14f
        else -> 0.12f
    }

    /** Total bottom offset while the controls are up. */
    fun subtitleChromeBottomFraction(position: Int): Float = when (position) {
        0 -> 0.12f
        2 -> 0.15f
        else -> 0.14f
    }

    /** The one budget the SubtitleView padding reads. */
    fun subtitleBottomBudgetFraction(
        position: Int,
        chromeUp: Boolean
    ): Float = if (chromeUp) {
        maxOf(
            subtitleBottomPaddingFraction(position),
            subtitleChromeBottomFraction(position)
        ).coerceAtMost(0.15f)
    } else {
        subtitleBottomPaddingFraction(position)
    }

    /** Phone bottom chrome height the cue must clear while
     *  it is up (reviewer P2): 6dp pad + 28dp seek + 40dp
     *  icon row + 6dp pad = 80dp, plus a 12dp gap — the
     *  same 92dp the player note already parks at. */
    const val PHONE_CHROME_CLEAR_DP = 92f

    /** Sensible cap for the phone floor below: cues clear
     *  the bar, they never climb to the middle (row 127). */
    const val PHONE_CHROME_BUDGET_CAP = 0.30f

    /**
     * Budget with the phone chrome floor (reviewer P2).
     * A pure fraction cannot clear a fixed-height bar on a
     * short landscape phone: 14% of a 360dp-tall screen is
     * ~50dp, under the 80dp bottom bar, so cues sat ON the
     * seek/doors. Chrome-up on phone therefore takes
     * max(fraction, 92dp as a fraction of the view height),
     * capped at 30% — view heights from ~307dp up clear the
     * bar fully (360dp -> ~25.6%, 411dp -> ~22.4%); below
     * that the cap wins over clearance by design, so cues
     * stay in the bottom area. TV is untouched and stays
     * <=15% exactly as row 127 pinned it, and chrome-down
     * keeps the plain position fraction on both faces.
     * [viewHeightDp] <= 0 (unknown yet) falls back to the
     * plain fraction rather than guessing a height.
     */
    fun subtitleBottomBudgetFraction(
        position: Int,
        chromeUp: Boolean,
        viewHeightDp: Float,
        isTv: Boolean
    ): Float {
        val budget = subtitleBottomBudgetFraction(position, chromeUp)
        if (!chromeUp || isTv || viewHeightDp <= 0f) return budget
        val floor = PHONE_CHROME_CLEAR_DP / viewHeightDp
        return maxOf(budget, floor)
            .coerceAtMost(PHONE_CHROME_BUDGET_CAP)
    }

    fun resizeMode(mode: Int): Int = when (mode) {
        1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
}

/** 1.22.6: which panel sections compose. Null = the gear's full
 *  Option A list; a quick door ("audio"/"subs"/"quality") shows
 *  ONLY its section — no two doors land on the same screen. */
internal fun playerPanelSections(quick: String?): List<String> = when (quick) {
    "audio" -> listOf("audio")
    "subs" -> listOf("subs", "sublook")
    "quality" -> listOf("quality")
    else -> listOf(
        "episode", "sublook", "audiolook", "playback", "skipnext", "more"
    )
}

internal fun subtitleTimingLabel(delayMs: Int): String = when {
    delayMs <= 0 -> "On time"
    delayMs % 1000 == 0 -> "${delayMs / 1000}s later"
    else -> "${delayMs / 1000.0}s later"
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
        "tha" to "Thai", "vie" to "Vietnamese"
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
    val titleLang = titleLanguageOf(link) ?: return false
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
internal fun canonicalLanguageName(raw: String?): String? {
    val t = raw?.trim()?.lowercase().orEmpty()
    if (t.isEmpty() || t == "und") return null
    if (t in setOf("cc", "closed captions", "closed caption", "default")) {
        return null
    }
    val base = t.substringBefore('(').trim()
    val tokens = base.split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
    // First named language by position, not table order.
    for (token in tokens) {
        when (token) {
            "english" -> return "English"
            "hindi" -> return "Hindi"
            "telugu" -> return "Telugu"
            "tamil" -> return "Tamil"
            "japanese" -> return "Japanese"
            else -> {
                TITLE_LANGUAGES.firstOrNull {
                    it.lowercase() == token
                }?.let { return it }
            }
        }
    }
    val primary = base.substringBefore('-').substringBefore('_').substringBefore(' ')
    when (primary) {
        "hi", "hin", "hindi" -> return "Hindi"
        "te", "tel", "telugu" -> return "Telugu"
        "ta", "tam", "tamil" -> return "Tamil"
        "en", "eng", "english" -> return "English"
        "ja", "jpn", "japanese" -> return "Japanese"
    }
    // A full name the source wrote out ("spanish", "portuguese"):
    // keep it as the name it is (from the normalised form, so the
    // capitalisation is canonical too).
    if (base.length > 3 && base.all { it.isLetter() || it == ' ' }) {
        return base.replaceFirstChar { it.uppercase() }
    }
    // A BCP-47 primary subtag Locale knows ("fr", "deu" is not
    // BCP-47 — forLanguageTag handles the 2-letter forms).
    val viaLocale = runCatching {
        java.util.Locale.forLanguageTag(primary).getDisplayLanguage(java.util.Locale.ENGLISH)
    }.getOrNull()
    if (!viaLocale.isNullOrBlank() && !viaLocale.equals(primary, ignoreCase = true)) {
        return viaLocale.replaceFirstChar { it.uppercase() }
    }
    return null
}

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

private fun trackKey(format: Format): String =
    // 1.22.14: language intent, never a fragile id — the
    // same English choice must land on the dub server's
    // English track too. Old language|id keys migrate by
    // reading the part before '|' as the language.
    canonicalLanguageName(format.language)
        ?: canonicalLanguageName(format.label)
        ?: cleanSubtitleLabel(format.label ?: format.language ?: "Subtitles")

private fun audioTrackLabel(format: Format): String {
    val base = format.label?.takeIf { it.isNotBlank() }
        ?: format.language?.let { displayLanguageName(it) }
        ?: "One audio track (language not stated)"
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
    // Plain language words only (1.22.7): "English soft sub"
    // and bare codes both read "English".
    val base = format.language?.let { canonicalLanguageName(it) }
        ?: format.label?.takeIf { it.isNotBlank() }
            ?.let { cleanSubtitleLabel(it) }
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
    val byHeight = facts.groupBy { (_, _, format) ->
        if (format.height > 0) {
            "h:${format.height}"
        } else {
            "b:${format.bitrate}"
        }
    }.values.map { dupes ->
        dupes.sortedWith(
            compareByDescending<Triple<Tracks.Group, Int, Format>> {
                it.third.bitrate
            }.thenByDescending { (g, i, _) ->
                g.isTrackSelected(i)
            }
        ).first()
    }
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
            key = "qv:$height:$bitrate"
        )
    }.sortedWith(
        compareByDescending<VideoVariantOption> { it.height }
            .thenByDescending { it.bitrate }
    )
}

/** One audio row per language (1.22.41, Aniyomi-clear,
 *  same rule subtitles already had): same-language
 *  twins are one choice — the selected one wins, else
 *  the first. A track naming no language keeps its
 *  exact identity and is never deleted. At most one
 *  row stays selected. */
private fun dedupeTrackOptions(options: List<TrackOption>): List<TrackOption> {
    val deduped = options.groupBy { option ->
        val f = option.format
        val lang = canonicalLanguageName(f?.language)
            ?: canonicalLanguageName(f?.label)
        if (lang != null) {
            "lang:" + lang.lowercase()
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
internal fun subtitleLanguageCode(name: String): String? =
    when (canonicalLanguageName(name)) {
        "English" -> "en"
        "Hindi" -> "hi"
        "Japanese" -> "ja"
        "Tamil" -> "ta"
        "Telugu" -> "te"
        "Malayalam" -> "ml"
        "Kannada" -> "kn"
        "Bengali" -> "bn"
        "Korean" -> "ko"
        "Chinese" -> "zh"
        "Spanish" -> "es"
        "Portuguese" -> "pt"
        "French" -> "fr"
        "German" -> "de"
        "Italian" -> "it"
        "Russian" -> "ru"
        "Arabic" -> "ar"
        "Indonesian" -> "id"
        "Thai" -> "th"
        "Vietnamese" -> "vi"
        else -> name.trim().lowercase()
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
                    key = "$gi:$i:${fmt.id}|${fmt.language}|${fmt.label}",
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
private fun Modifier.inputDisabled(disabled: Boolean): Modifier =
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
private fun Modifier.focusTrap(): Modifier =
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
private fun Modifier.panelContainment(exiting: Boolean): Modifier =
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
private suspend fun claimFocusVerified(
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
private fun Modifier.panelActivityObserver(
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
private object PlayerFullscreenOwner {
    @Volatile var token: Any? = null
}

/** True while a player core owns the activity orientation
 *  (MainActivity's portrait return must not fight it). */
internal fun playerOwnsOrientation(): Boolean =
    PlayerFullscreenOwner.token != null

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
private suspend fun refineSourceOptionsDeferred(
    media: com.xanyme.app.data.Media,
    db: AppDatabase,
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
        com.xanyme.app.data.StreamWalkPolicy
            .MATCHER_FANOUT_CONCURRENCY
    )
    coroutineScope {
        LoadedExtensions.enabled().map { source ->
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
                            .match(source, media, db)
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
    LaunchedEffect(mediaId) {
        val m = AniListApi.mediaById(mediaId)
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
    LaunchedEffect(mediaId) {
        val m = AniListApi.mediaById(mediaId) ?: return@LaunchedEffect
        refineSourceOptionsDeferred(m, db) { updated ->
            sourceOptions = sourceOptions.map {
                if (it.key == updated.key) updated else it
            }
        }
    }
    val isAutoPick = sourceId == null && (savedPick == null || savedPick == "auto")
    PlayerCore(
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
                preferredSubType = PlaybackSettings.preferredSubType(context),
                preferredLanguage = preferredHosterLanguage(
                    context,
                    PlaybackSettings.preferredSubType(context)
                ),
                recordDoor = true
            )) {
                is ResolveOutcome.Success -> LoadedLinks(
                    out.videos, out.dropped,
                    out.sourceName, out.sourceId,
                    episodeUrl = out.episodeUrl,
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
                preferredSubType = PlaybackSettings.preferredSubType(context),
                preferredLanguage = preferredHosterLanguage(
                    context,
                    PlaybackSettings.preferredSubType(context)
                ),
                recordDoor = true
            )) {
                is ResolveOutcome.Success -> LoadedLinks(
                    out.videos, out.dropped,
                    out.sourceName, out.sourceId,
                    episodeUrl = out.episodeUrl,
                    commit = {
                        triedSourceIds = triedSourceIds + out.sourceId
                        currentSourceName = out.sourceName
                        activeKey = out.sourceId.toString()
                    }
                )
                is ResolveOutcome.Failure -> null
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
                    ?: PlaybackSettings.preferredSubType(context),
                preferredLanguage = preferredHosterLanguage(
                    context,
                    unlockPreferredType
                        ?: PlaybackSettings
                            .preferredSubType(context)
                ),
                // Manual pick is EXCLUSIVE: only the picked
                // source may serve, or the switch fails
                // plainly and playback stays where it was.
                exclusive = key != "auto",
                recordDoor = true
            )) {
                is ResolveOutcome.Success -> SourceSwitchOutcome.Success(
                    out.videos, out.sourceName, out.dropped,
                    sourceId = out.sourceId,
                    episodeUrl = out.episodeUrl,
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
                    preferredSubType = PlaybackSettings.preferredSubType(context),
                    preferredLanguage = preferredHosterLanguage(
                        context,
                        PlaybackSettings.preferredSubType(context)
                    )
                )) {
                    is ResolveOutcome.Success -> LoadedLinks(
                        out.videos, out.dropped,
                        out.sourceName, out.sourceId,
                        episodeUrl = out.episodeUrl
                    )
                    is ResolveOutcome.Failure -> LoadedLinks(emptyList())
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
        episodeDurationMins = episodeDurationMins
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
    LaunchedEffect(sessionMediaId) {
        val mid = sessionMediaId ?: return@LaunchedEffect
        runCatching { db.source().pick(mid)?.sourceId }.getOrNull()
            ?.let { sessionActiveKey = it }
        val m = AniListApi.mediaById(mid) ?: return@LaunchedEffect
        sessionEpisodeDurationMins = m.duration
        refineSourceOptionsDeferred(m, db) { updated ->
            sessionSourceOptions = sessionSourceOptions.map {
                if (it.key == updated.key) updated else it
            }
        }
    }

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
        preferredTypeOverride: String? = null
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
            if (legMs(if (probe) 6_000L else 60_000L) < 1_000L) {
                return fail(
                    "${source.name} took too long to answer"
                )
            }
            withTimeoutOrNull(legMs(if (probe) 6_000L else 60_000L)) {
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
        fun norm(v: String): String = v.lowercase()
            .replace(Regex("[^a-z0-9]+"), " ").trim()
        val wanted = norm(req.title)
        val anime = results.minByOrNull { candidate ->
            val got = norm(candidate.title)
            when {
                got == wanted -> 0
                got.contains(wanted) || wanted.contains(got) -> 1
                else -> 2 + wanted.split(" ")
                    .count { it.isNotBlank() && it !in got.split(" ") }
            }
        } ?: return fail("Couldn't find it on ${source.name}")
        // No shared title words at all: not this show.
        val wantedWords = wanted.split(" ").filter { it.length > 2 }
        if (wantedWords.isNotEmpty() &&
            wantedWords.none { it in norm(anime.title).split(" ") }
        ) {
            return fail("Couldn't find it on ${source.name}")
        }
        val episodes = try {
            if (legMs(if (probe) 6_000L else 60_000L) < 1_000L) {
                return fail(
                    "${source.name} took too long to answer"
                )
            }
            withTimeoutOrNull(legMs(if (probe) 6_000L else 60_000L)) {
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
            ?: PlaybackSettings.preferredSubType(context)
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
                        context, preferredType
                    ).ifBlank { null },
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
        )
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
                    ?: PlaybackSettings
                        .preferredSubType(context),
                preferredLanguage = preferredHosterLanguage(
                    context,
                    preferredTypeOverride
                        ?: PlaybackSettings
                            .preferredSubType(context)
                ),
                exclusive = key != null && key != "auto",
                recordDoor = true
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
            // Carry: match the serving source's own entry so
            // Next/Prev/prefetch re-point at it on commit.
            val pickedSource = LoadedExtensions.byId(out.sourceId)
            val carried = pickedSource?.let { src ->
                AniListApi.mediaById(mid)?.let { m ->
                    com.xanyme.app.data.TitleMatcher.match(src, m, db)
                }
            }
            val request = if (
                carried is com.xanyme.app.data.TitleMatcher.Outcome.Found &&
                pickedSource != null
            ) {
                com.xanyme.app.data.PlaybackRequest(
                    source = pickedSource,
                    anime = carried.anime,
                    episodes = carried.episodes,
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
                episodeUrl = out.episodeUrl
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
                candidate, deadlineAtMs,
                autoTypeGate = !exclusivePick,
                probe = alternative,
                preferredTypeOverride = preferredTypeOverride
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
                    commit = { commitSessionResolve(resolved, key) }
                )
            }
        }
    // Session failover (was absent: a dead session source
    // ended on the error view even with other sources
    // installed). Excludes every source already tried.
    val sessionNextSourceLoader: suspend () -> LoadedLinks? = {
        val resolved = resolveSession(null, sessionTriedIds)
        resolved?.takeIf { it.videos.isNotEmpty() }?.let {
            LoadedLinks(
                it.videos, it.dropped, it.sourceName, it.sourceId,
                episodeUrl = it.episodeUrl,
                commit = { commitSessionResolve(it, null) }
            )
        }
    }
    PlayerCore(
        episodeLabel = "Episode $episodeNumber",
        title = req.title,
        sourceName = req.source.name,
        loader = {
            val stage = "Loading videos from ${req.source.name}"
            val videos = try {
                ExtensionBridge.videos(
                    req.source, ep,
                    preferredType =
                        PlaybackSettings.preferredSubType(context),
                    preferredLanguage = preferredHosterLanguage(
                        context,
                        PlaybackSettings.preferredSubType(context)
                    ).ifBlank { null },
                    recordDoor = true,
                    doorMediaId = sessionMediaId
                )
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
            )
            if (links.isEmpty()) throw StageException(stage, "No usable video links came back")
            LoadedLinks(
                links, dropped, req.source.name, req.source.id,
                episodeUrl = ep.url,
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
                            PlaybackSettings.preferredSubType(context),
                        preferredLanguage =
                            preferredHosterLanguage(
                                context,
                                PlaybackSettings
                                    .preferredSubType(context)
                            ).ifBlank { null }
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
                        ),
                        dropped, navSource.name, navSource.id,
                        episodeUrl = nObj.url
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    LoadedLinks(emptyList())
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
        episodeDurationMins = sessionEpisodeDurationMins
    )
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
        PlayerCore(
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
        )
    }
}

@Composable
private fun PlayerErrorView(
    stage: String,
    reason: String,
    onRetry: (() -> Unit)?,
    onBack: () -> Unit,
    onOpenSources: (() -> Unit)? = null,
    onOpenDiagnostics: (() -> Unit)? = null,
    // Second-domain Unlock door, when the stream
    // failure named a video-server host: the plain
    // label carries that host, and passing it retries
    // the same episode on the same source.
    unlockDoorLabel: String? = null,
    onUnlockDoor: (() -> Unit)? = null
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
            Text(stage, color = Color(0xFFCCCCCC), fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
            // The reason is plain words (1.1.9) — the full technical
            // text lives in Diagnostics, one tap below. Selectable
            // + scrollable stays: a multi-source failure line can
            // still be long.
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
            if (unlockDoorLabel != null && onUnlockDoor != null) {
                // The door on its own row: a long host label
                // must never squeeze Back/Retry off a phone
                // or a TV safe margin. It takes first focus
                // — it is the recovery this failure named.
                Row(modifier = Modifier.padding(top = 24.dp)) {
                    Button(
                        onClick = onUnlockDoor,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .tvClaimFocusUntilDelivered(isTvLocal)
                            .tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text(
                            unlockDoorLabel,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            maxLines = 1, softWrap = false
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.padding(
                    top = if (unlockDoorLabel != null) 12.dp else 24.dp
                )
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
                            .tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text("Retry") }
                }
                if (onOpenSources != null && sourceRelated) {
                    Spacer(modifier = Modifier.padding(8.dp))
                    Button(
                        onClick = onOpenSources,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .then(
                                if (unlockDoorLabel == null) {
                                    Modifier.tvClaimFocusUntilDelivered(isTvLocal)
                                } else {
                                    Modifier
                                }
                            )
                            .tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text("Go to Sources", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                }
                if (onOpenDiagnostics != null) {
                    Spacer(modifier = Modifier.padding(8.dp))
                    OutlinedButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.tvFocus(isTvLocal, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) { Text("See Diagnostics", color = Color.White) }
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
 * The one shared player core. [loader] resolves the playable videos
 * (best-first) or throws a [StageException]. Handles resume,
 * progress/history/library persistence, watched-state, next/prev,
 * quality + speed selection, and honest staged errors with a Retry
 * that really re-runs the loader.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun PlayerCore(
    episodeLabel: String,
    title: String,
    loader: suspend () -> LoadedLinks,
    mediaId: Int?,
    episodeNumber: Int,
    coverUrl: String?,
    totalEpisodes: Int?,
    db: AppDatabase,
    onBack: () -> Unit,
    onNext: (() -> Unit)?,
    onPrev: (() -> Unit)?,
    onOpenSources: () -> Unit = {},
    // The source currently feeding playback (notes + diagnostics).
    sourceName: String? = null,
    // Cross-source failover (1.1.9): resolves the SAME episode from
    // the next untried source, or null when none is left.
    // 1.17.1 (Defect 5): the switch is AUTOMATIC whenever a next
    // source exists — announced by the on-screen note, never
    // silent — for Auto and picked plays alike; [autoFailover]
    // is kept for signature compatibility and no longer gates
    // the switch (the owner's standing rule: Auto fails over on
    // its own and says so; his source-page play proved the gate
    // left manual launches dead).
    nextSourceLoader: (suspend () -> LoadedLinks?)? = null,
    autoFailover: Boolean = false,
    onOpenDiagnostics: () -> Unit = {},


    // Next-episode prefetch (1.15.0, C-B8): [nextLoader] resolves
    // the NEXT episode's links (parameterised by episode at the
    // call sites); the result is held in NextLinkHolder under
    // [nextPrefetchKey]. This episode first checks the holder
    // under [currentPrefetchKey] before calling [loader].
    nextLoader: (suspend () -> LoadedLinks)? = null,
    currentPrefetchKey: String? = null,
    nextPrefetchKey: String? = null,
    // Episodes panel (spec §3.7): the episode numbers this show
    // offers here, and the door to an arbitrary one.
    episodeNumbers: List<Int> = emptyList(),
    onSelectEpisode: ((Int) -> Unit)? = null,
    // Local mode (1.16.0, Downloads): the loader hands over a file
    // on this device instead of resolved links. Stage 2 reads it
    // through a plain local data source (no OkHttp, no playback
    // cache), the prefetch holder is never consulted, and a
    // playback failure goes straight to the plain error view —
    // no HLS/untyped retries, no decoder retry, no link walk, no
    // source failover: there is nothing to fail over TO. Resume,
    // progress and watched marking are untouched: they key off
    // mediaId + episodeNumber exactly as on the streamed roads.
    localMode: Boolean = false,
    // Verified AniList total (1.22.21): ONLY the AniList
    // road passes it, and only with no next episode
    // airing. Source/download episode counts are aired
    // counts — auto-completing on them pushed COMPLETED
    // at ep 21 of 24 and the tracker inflated progress
    // to the full total, ticking every episode.
    verifiedTotalEpisodes: Int? = null,
    // In-player source switching (1.17.0, spec §4): the options
    // the Source pill offers, the key currently playing, and the
    // loader that resolves the SAME episode from a picked key.
    // All three default to "no switcher" — LocalPlayerScreen
    // passes nothing and gets no Source pill.
    sourceOptions: List<PlayerSourceOption> = emptyList(),
    activeSourceKey: String? = null,
    // Second argument: the Unlock door's own side on
    // the post-unlock retry (null on an ordinary pick,
    // which rides the Settings default).
    switchLoader: (suspend (String, String?) -> SourceSwitchOutcome)? = null,
    // This player's own episode URL when the road
    // knows it upfront (session road): Unlock-door
    // identity for source-only plays (reviewer P1).
    identityEpisodeUrl: String = "",
    // Stable per-show identity for the manual Quality intent:
    // "anilist:<id>", or "source:<source id>:<show url>" for
    // source-only plays with no AniList identity. Null falls
    // back to mediaId/title inside the core.
    intentIdentityOverride: String? = null,
    // AniList per-episode duration in minutes, when the
    // road knows it: ONLY a handoff metadata fallback
    // (VLC/external duration extra) — never threshold math.
    episodeDurationMins: Int? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val prefs = remember {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context)
    }
    var videos by remember { mutableStateOf<List<VideoLink>>(emptyList()) }
    var currentIndex by remember { mutableStateOf(0) }
    // Local-proxy session end: leaving this core (Back, next
    // episode, episode pick) releases the CURRENT link set's
    // proxy claim, stopping its server. A prefetched next
    // episode holds its own claim/port, so advancing never
    // stops the links about to play; direct-URL sets name no
    // lease and release nothing.
    val videosNow by rememberUpdatedState(videos)
    DisposableEffect(Unit) {
        onDispose {
            LocalProxyServers.releaseForLinks(videosNow)
            // Row 191: leaving the player ends any external
            // handoff proxy — it must not outlive the screen
            // that handed its token out.
            ExternalPlayer.stopStreamProxy(context)
        }
    }
    // Links already played from the CURRENT link set
    // (1.22.9 fresh review): the failover ladder walks the
    // untried ones — forward first, then wrapping to the
    // earlier ones a manual mid-list pick skipped — and
    // only then the next source. Reset whenever the link
    // set is replaced (Stage 2 / source failover / switch);
    // prepare() marks the link it actually plays.
    var triedLinkIndices by remember {
        mutableStateOf<Set<Int>>(emptySet())
    }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<StageException?>(null) }
    var streamError by remember { mutableStateOf<String?>(null) }
    // Stall watchdog state (1.17.3): the last position the
    // ticker saw, when progress last ADVANCED
    // (elapsedRealtime), and whether the watchdog already
    // fired for the current stall — it fires once per stall
    // and re-arms when progress resumes or a fresh link is
    // prepared.
    var stallLastPositionMs by remember { mutableLongStateOf(-1L) }
    var stallLastAdvanceAtMs by remember { mutableLongStateOf(0L) }
    var stallFired by remember { mutableStateOf(false) }
    var retryTick by remember { mutableStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    // Exact duration from saved progress (a previous watch
    // of this episode), when the live player has not
    // reported one yet — external handoff fallback.
    var savedDurationMs by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    val inPip by PipState.inPip.collectAsState()
    // 1.22.2: any remote key is interaction — it restarts
    // the 5 s auto-hide clock (navigating the pills used
    // to hide the chrome mid-travel).
    var controlsTick by remember { mutableStateOf(0) }
    // Panel activity (1.22.8): any key (root preview) or
    // touch inside an open panel restarts the 15 s panel
    // auto-close — browsing a panel must not close it
    // mid-choice on either face.
    var panelActivityTick by remember { mutableStateOf(0) }
    // Per-show playback speed (Round 1): a speed chosen while
    // watching a show is remembered FOR THAT SHOW (the
    // player_sub_pref_$mediaId precedent) and restored when it
    // plays again; shows never set ride the global player_speed.
    val showSpeedKey = mediaId?.let { "player_speed_$it" }
    var speed by remember {
        mutableStateOf(
            if (showSpeedKey != null && prefs.contains(showSpeedKey)) {
                prefs.getFloat(showSpeedKey, 1f)
            } else {
                prefs.getFloat(PlayerPrefs.KEY_SPEED, 1f)
            }
        )
    }
    var settingsOpen by remember { mutableStateOf(false) }
    // Which panel section a quick door asked to open expanded
    // (1.5.0): "audio" / "subs" from the bottom bar's quick
    // doors; null from the gear (the panel's resting shape).
    var settingsSection by remember { mutableStateOf<String?>(null) }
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
    var fullScreen by remember(mediaId, episodeNumber) {
        mutableStateOf(!context.isTv())
    }
    // Player settings + tracks (1.1.6): the stream's real track
    // list, refreshed on every onTracksChanged; the separate-file
    // audio pick (-1 = the video's own audio, >= 0 = an index into
    // the current link's audioUrls); and the persisted appearance /
    // resize / subtitle choices from PlayerPrefs.
    var tracks by remember { mutableStateOf<Tracks?>(null) }
    var audioPick by remember { mutableStateOf(-1) }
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
    var serverAudioIntent by remember { mutableStateOf<String?>(null) }
    var manualAudioThisSession by remember { mutableStateOf(false) }
    var manualAudioLang by remember { mutableStateOf<String?>(null) }
    var subSize by remember { mutableStateOf(prefs.getInt(PlayerPrefs.KEY_SUB_SIZE, 1)) }
    // Read in composition (1.22.7): a subtitle colour/background
    // pick recomposes the core so the AndroidView update
    // re-applies the caption style at once, even while paused.
    val subColorName =
        com.xanyme.app.ui.theme.AppearanceStore.subtitleColorName
    val subBgValue = com.xanyme.app.ui.theme.AppearanceStore.subtitleBg
    var subPos by remember { mutableStateOf(prefs.getInt(PlayerPrefs.KEY_SUB_POSITION, 1)) }
    var resizePref by remember { mutableStateOf(prefs.getInt(PlayerPrefs.KEY_RESIZE, 0)) }
    // Per-show track memory (1.2.0, hygiene R5): a subtitle or
    // audio choice made while watching a show is remembered FOR
    // THAT SHOW (keyed by its AniList id) and re-applied when the
    // show plays again; the global PlayerPrefs value remains the
    // default for shows without a memory. Source-only plays
    // (mediaId null) ride the global value.
    val showSubKey = mediaId?.let { "player_sub_pref_$it" }
    val showAudioKey = mediaId?.let { "player_audio_pref_$it" }
    var subPref by remember {
        mutableStateOf(
            (showSubKey?.let { prefs.getString(it, null) }
                ?: prefs.getString(PlayerPrefs.KEY_SUB_PREF, "auto")) ?: "auto"
        )
    }
    var appliedSubPrefKey by remember { mutableStateOf<String?>(null) }
    var subTwinAttempt by remember { mutableStateOf(0) }
    var subHealAttempts by remember { mutableStateOf(0) }
    // Cue heal (1.22.15, row 128): selection is not cues. A
    // selected text track that produces ZERO cues while the
    // video actually plays for the watch window is swapped
    // for its twin / next language, capped per prepared
    // item; tried tracks never repeat. Reset in prepare()
    // and on a manual subtitle pick; Off and hard-sub
    // servers never heal (text stays disabled there).
    var cueHealAttempts by remember { mutableStateOf(0) }
    var cueTriedTrackKeys by remember {
        mutableStateOf<Set<String>>(emptySet())
    }
    var cueSeenTrackKey by remember { mutableStateOf<String?>(null) }
    var cueWatchTrackKey by remember { mutableStateOf<String?>(null) }
    // Accumulated PLAYING (episode) time with zero cues for
    // the watched track (reviewer P1-2), the last ticker
    // instant it was accumulated at, and the position then —
    // together they tell honest playback from a seek, which
    // restarts the accumulation. Paused/buffering ticks
    // accumulate nothing.
    var cueWatchAccumMs by remember { mutableLongStateOf(0L) }
    var cueWatchLastTickMs by remember { mutableLongStateOf(0L) }
    var cueWatchLastPositionMs by remember { mutableLongStateOf(-1L) }
    // Diagnostics text-track record de-dupe (row 128): one
    // record per link + track set + selection, so a heal or
    // manual switch records its new selection as evidence.
    var textTrackDiagKey by remember { mutableStateOf<String?>(null) }
    // No-subtitle player note (1.22.16): shown once per
    // link (episode + url + index) after the settle window
    // of actual playing with zero text tracks; the watch
    // pair is the settle clock. Off/hard never consume the
    // once-key, so turning subtitles on later on the same
    // link still earns the note. Re-preparing the same
    // link (audio pick) does not repeat it.
    var noSubNoteLinkKey by remember { mutableStateOf<String?>(null) }
    var noSubWatchLinkKey by remember { mutableStateOf<String?>(null) }
    var noSubWatchSinceMs by remember { mutableLongStateOf(0L) }
    // Dead-track player note (1.22.16): once per selected
    // track key when the cue heal finds no alternate (or
    // its cap is spent) — the heal's Diagnostics line
    // alone left the viewer staring at a silent picture.
    var cueDeadNoteTrackKey by remember {
        mutableStateOf<String?>(null)
    }
    // Deferred subtitle note (reviewer P1): a no-subtitle /
    // dead-track / cue-heal note earned while a panel, the
    // lock, PiP, loading, an error or the resume prompt
    // covers the picture must not fire into the cover and
    // consume its once-key unseen. It waits here (key to
    // text; the key names its kind for delivery checks)
    // and shows when the picture is clear. A fresh prepare
    // or a manual subtitle pick supersedes it.
    var pendingSubtitleNote by remember {
        mutableStateOf<Pair<String, String>?>(null)
    }
    // Tracks-ready settle (reviewer P1): an early Tracks
    // update can carry NO groups at all — that is "not
    // reported yet", never "this stream has no subtitles".
    // The panel may only claim an empty list once groups
    // exist, or once the stream has PLAYED the settle
    // window with groups still empty (the no-subtitle
    // note's own evidence bar). Keyed per link; prepare()
    // resets it, so a re-prepare never inherits readiness.
    var tracksSettledLinkKey by remember {
        mutableStateOf<String?>(null)
    }
    var tracksSettleWatchKey by remember {
        mutableStateOf<String?>(null)
    }
    var tracksSettleSinceMs by remember { mutableLongStateOf(0L) }
    var appliedAudioKey by remember { mutableStateOf<String?>(null) }
    // Preferred track languages (1.3.0, C5): the Settings-level
    // defaults, consulted at episode start under the per-show
    // memory (a per-show track/off choice wins outright; under
    // Auto the subtitle preference still picks the language,
    // 1.22.13). Read once per player open.
    val prefSubLang = remember { prefs.getString(PlayerPrefs.KEY_SUB_LANG, "") ?: "" }
    val prefAudioLang = remember { prefs.getString(PlayerPrefs.KEY_AUDIO_LANG, "") ?: "" }
    // Autoplay next episode (Settings switch, 1.6.0): read once
    // per player open, like the language prefs above. Default
    // TRUE is the shipped behaviour — the up-next card counts
    // down and auto-advances. When off, the card is shown with
    // its countdown already stopped (see the STATE_ENDED site),
    // so it stays as a manual Play-now door and never advances
    // on its own.
    var prefAutoplayNext by remember { mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, true)) }
    // Auto-skip (Round 1): read once per player open, like the
    // autoplay switch above. Default off = manual pill only.
    // Separate OP/ED auto-skip (1.22.5); each defaults to
    // the legacy combined switch so existing viewers keep
    // their behaviour until they split it.
    var prefAutoSkipOp by remember { mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_AUTO_SKIP_OP, prefs.getBoolean(PlayerPrefs.KEY_AUTO_SKIP, false))) }
    var prefAutoSkipEd by remember { mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_AUTO_SKIP_ED, prefs.getBoolean(PlayerPrefs.KEY_AUTO_SKIP, false))) }
    // Picture in picture (1.22.5): the action itself is
    // built after exoPlayer exists (aspect from the real
    // video size); see pipAction below.
    fun autoSkipFor(type: String?): Boolean = when (type) {
        "op", "mixed-op" -> prefAutoSkipOp
        "ed", "mixed-ed" -> prefAutoSkipEd
        else -> prefAutoSkipOp && prefAutoSkipEd
    }
    // Skip times (1.3.0, Part B): the episode's raw AniSkip
    // results; length-matching against the real duration happens
    // where the intervals are read (the duration is only known
    // once the stream reports it).
    var skipRaw by remember { mutableStateOf<List<com.xanyme.app.data.RawSkip>>(emptyList()) }
    // Whether the skip pill held focus when its interval ended —
    // its exit then hands focus to the seek bar explicitly
    // instead of letting it die with the pill (the focus-death
    // family the 1.2.1 anchor repair closed for the controls).
    var skipPillFocused by remember { mutableStateOf(false) }
    // The last interval the pill showed: its exit animation
    // keeps rendering it after the play head leaves the
    // interval (the live value is already null by then).
    var lastSkip by remember { mutableStateOf<com.xanyme.app.data.SkipInterval?>(null) }
    // 1.22.10 skip auto window (10 s from segment start).
    var skipAutoWindow by remember { mutableStateOf(false) }
    var skipWindowKey by remember { mutableStateOf<String?>(null) }
    val skipGate = remember { FocusGate() }
    val seekGate = remember { FocusGate() }
    // TV top row (1.22.9): Lock/Fit/Speed live above the
    // seek bar, reached by Up from it (Option A layout);
    // the requester is shared so seek-Up and the top row's
    // restorer name the same node.
    val topRowRequester = remember { FocusRequester() }
    // Stream failover (1.1.7): when a merged separate-audio playback
    // dies, it gets ONE automatic retry as the plain video before
    // anything is shown as an error; when a video link itself dies,
    // the player walks to the next link the source returned. A
    // transient note over the picture says what it did.
    var mergeFallbackUsed by remember { mutableStateOf(false) }
    var playerNote by remember { mutableStateOf<String?>(null) }
    // Second-domain Unlock door for THIS episode: set
    // when a stream failure's marker named a video-server
    // host (the bridge records it; an effect below adopts
    // it). Non-blocking by design — failover playback
    // continues beside it, the error views carry it as a
    // button, and ignoring it costs nothing. Cleared
    // when its unlock finishes and the same-source retry
    // starts; a fresh marker failure records a fresh
    // door, but the panel never reopens by itself.
    var unlockDoor by remember {
        mutableStateOf<
            com.xanyme.app.data.SourceWebUnlock.VideoServerDoor?
        >(null)
    }
    // True when the door was adopted while its own
    // source was already playing (the Dub-drain door
    // beside working Sub playback): that door stands
    // until tapped — playing success clears a door
    // only when the source STARTS playing after the
    // failure that earned it (reviewer P1).
    var unlockDoorBesidePlayback by remember {
        mutableStateOf(false)
    }
    // Brief seek note (1.22.12, row 107): hidden-controls
    // Left/Right seek shows "-10s  12:34" for ~1.4 s while
    // the controls stay hidden. Tick-keyed so repeat
    // presses restart the brief window.
    var seekNote by remember { mutableStateOf<String?>(null) }
    var seekNoteTick by remember { mutableStateOf(0) }
    // Stream-typing recovery (1.1.9): per-link retry bookkeeping.
    // A link whose bytes defeat the extractors gets ONE retry typed
    // as HLS; a link that DECLARED a format (its URL names .m3u8 /
    // .mpd) and still fails gets ONE retry untyped — then the walk
    // moves on. Indices reset whenever the link set changes.
    var hlsRetriedIndex by remember { mutableStateOf(-1) }
    var untypedRetriedIndex by remember { mutableStateOf(-1) }
    // Cross-source failover state (1.1.9): the source name to
    // credit in notes/diagnostics (seeded from the caller, then
    // tracked locally as failovers land), and whether the error
    // view should offer a manual switch. Repeat failovers need no
    // gate flag: the caller's loader excludes every source already
    // tried, so each attempt moves forward and the well runs dry
    // exactly when no source is left.
    var activeSourceName by remember { mutableStateOf(sourceName) }
    // The serving source/episode identity of the CURRENT
    // link set (reviewer P1): late hoster arrivals merge
    // into Quality only when both match — a download or
    // another episode's background answer never lands in
    // this episode's list.
    var servingSourceId by remember { mutableStateOf(0L) }
    var servingEpisodeUrl by remember { mutableStateOf("") }
    // Remembered quality types (1.22.11, row 98): types
    // the embedded tracks proved at play time, per
    // source+server, so a later episode's unmarked rows
    // can still say Soft/Dub honestly. Written below,
    // only from embedded evidence.
    var rememberedQualityTypes by remember {
        mutableStateOf(
            parseQualityTypeMemory(
                prefs.getString("player_quality_type_memory", null)
            )
        )
    }
    // Per-show playback intent (manual Quality choice) and
    // subtitle proof memory. Intent identity is stable per
    // show (AniList id, or source+show for source-only
    // plays); a show with no intent rides the global
    // preferred type, hard-sub by default.
    val intentIdentity = playbackIntentIdentity(
        mediaId, intentIdentityOverride, title
    )
    val intentPrefsKey = remember(intentIdentity) {
        playbackIntentPrefsKey(intentIdentity)
    }
    var playbackIntent by remember(intentPrefsKey) {
        mutableStateOf(
            parsePlaybackIntent(prefs.getString(intentPrefsKey, null))
        )
    }
    var subtitleProofMemory by remember {
        mutableStateOf(
            parseSubtitleProofMemory(
                prefs.getString("player_subtitle_proof_memory", null),
                System.currentTimeMillis()
            )
        )
    }
    // Subtitle format hardening state: sniffed MIME
    // corrections per link+subtitle index, files already
    // sniffed, formats proved by sniff/cues, alternate-parser
    // attempts, and the per-episode subtitle server-fallback
    // cap. None of this writes the viewer's intent.
    var subtitleMimeOverrides by remember {
        mutableStateOf<Map<String, String>>(emptyMap())
    }
    var subtitleSniffedKeys by remember {
        mutableStateOf<Set<String>>(emptySet())
    }
    var subtitleFormatProvedKeys by remember {
        mutableStateOf<Set<String>>(emptySet())
    }
    var subtitleParserRetryCounts by remember {
        mutableStateOf<Map<String, Int>>(emptyMap())
    }
    var subtitleServerFallbacks by remember { mutableStateOf(0) }
    var subtitleCheckingNoteKey by remember {
        mutableStateOf<String?>(null)
    }
    var showSourceOffer by remember { mutableStateOf(false) }
    var pendingSeekMs by remember { mutableLongStateOf(0L) }
    // The carried place (1.22.42): prepare() records
    // the start it was handed, so a server/audio/
    // subtitle change buffering toward the middle can
    // never hand External (or the next change) the
    // 0–4 s live head of the new stream.
    var carriedPlaceMs by remember { mutableLongStateOf(0L) }
    var externalResumeAtLaunchMs by remember {
        mutableLongStateOf(0L)
    }
    var historyLogged by remember { mutableStateOf(false) }
    var watchedMarked by remember { mutableStateOf(false) }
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
    val playerChoice = remember {
        if (ExternalPlayer.consumeContinueExternal(mediaId)) {
            ExternalPlayer.MODE_EXTERNAL
        } else {
            ExternalPlayer.mode(prefs)
        }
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
    var variantManualHeight by remember {
        mutableStateOf(
            prefs.getInt("player_variant_height", 0)
                .coerceAtLeast(0)
        )
    }
    var appliedVariantLinkKey by remember {
        mutableStateOf<String?>(null)
    }
    // Saveable: if the process dies while the other player
    // is in front (a real risk on a 2 GB TV box), the return
    // must still land — and Stage 2 must not launch the
    // other player again in a loop.
    var externalDecisionMade by rememberSaveable {
        mutableStateOf(false)
    }
    // Patch 2: Ask is ONE ask (the player picker, which
    // also offers Watch in Xanyme) and the dead
    // pre-launch Hard/Soft/Dub dialog is removed — it
    // was never opened. External hands over the
    // Details/Quality-selected stream directly.
    var externalReturnAskOpen by remember { mutableStateOf(false) }
    var externalMessage by remember { mutableStateOf<String?>(null) }
    var externalMessagePlaysInternal by remember {
        mutableStateOf(false)
    }
    var externalAwaitingReturn by rememberSaveable {
        mutableStateOf(false)
    }
    // Set by the resolve-stage failover (which runs before
    // launchExternalPlayer is declared) when the first
    // source fails and the external choice is still owed;
    // an effect below performs the launch.
    var externalLaunchPending by remember { mutableStateOf(false) }
    var externalLaunchedAtMs by rememberSaveable {
        mutableLongStateOf(0L)
    }
    var externalDroppedHeaders by rememberSaveable {
        mutableStateOf(false)
    }
    // Row 184: subtitle download for the handoff is in
    // flight (double-tap must not launch twice), and the
    // internal player was STOPPED for the handoff (pause
    // alone kept buffering/decoding behind VLC — the lag),
    // so a return/blocked road must re-prepare the link.
    var externalPreparing by remember { mutableStateOf(false) }
    // Prepare token: a source switch (or a newer handoff)
    // invalidates an in-flight external prepare, so a stale
    // launch can never fire for a link no longer playing.
    var externalPrepareToken by remember { mutableStateOf(0) }
    var externalStoppedInternal by rememberSaveable {
        mutableStateOf(false)
    }
    // Back from the other player parks PAUSED (owner
    // 1.22.39 regression: internal continued playing).
    // While parked, no prepare() may autoplay — error /
    // stall / audio-intent retries all prepare(play=true)
    // and would resurrect playback behind the note. An
    // explicit Play (isPlaying true) clears the park.
    var externalParked by remember { mutableStateOf(false) }
    // The External button/door was used for THIS
    // episode, whatever the Settings mode: an external
    // finish then auto-advances when auto-next is on
    // (P1, 1.22.40), not only in External mode.
    var externalUsedThisEpisode by rememberSaveable {
        mutableStateOf(false)
    }
    // TV player picker (row 192): Xanyme's own D-pad list of
    // the other players that can take this episode, shown
    // instead of the system chooser (unreliable/absent as a
    // D-pad surface on TV boxes). The pending handoff rides
    // beside it so a pick launches exactly that app, and a
    // cancel restores internal playback with no error.
    var externalPickerChoices by remember {
        mutableStateOf<List<ExternalPlayer.PlayerChoice>?>(null)
    }
    // Pick-before-prepare: the picker holds the pending
    // link/subtitle/title, and prepare runs only for the
    // CHOSEN player (proxy vs direct depends on it; no
    // proxy/subtitle download is held while picking).
    var externalPendingLink by remember {
        mutableStateOf<com.xanyme.app.data.VideoLink?>(null)
    }
    var externalPendingSubLang by remember { mutableStateOf("") }
    var externalPendingTitle by remember { mutableStateOf("") }
    var externalPendingRememberPick by remember {
        mutableStateOf(false)
    }
    var externalPendingSourceKey by remember {
        mutableStateOf("")
    }
    var externalPendingResumeMs by remember { mutableLongStateOf(0L) }
    var externalPendingPlaysInternal by remember {
        mutableStateOf(false)
    }
    // Back-chain cancel request for the picker: the back
    // handler is declared before the picker functions, so
    // it asks via this tick and an effect beside those
    // functions performs the restore.
    var externalPickerCancelTick by remember { mutableStateOf(0) }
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
    var externalLaunchedPackage by rememberSaveable {
        mutableStateOf<String?>(null)
    }
    var externalLaunchedLabel by rememberSaveable {
        mutableStateOf<String?>(null)
    }
    var externalLaunchedActivity by rememberSaveable {
        mutableStateOf<String?>(null)
    }
    var externalLaunchedRoad by rememberSaveable {
        mutableStateOf("")
    }
    var externalLaunchedSourceKey by rememberSaveable {
        mutableStateOf("")
    }
    // Segments the proxy had served when the other
    // player launched (preflight included): a return
    // with no NEW segment never played, however long
    // its loading screen sat (1.22.41 bounce evidence).
    var externalSegmentBaseline by remember {
        mutableStateOf(0)
    }
    var externalBounceOpen by remember { mutableStateOf(false) }
    var externalBounceResumeMs by remember {
        mutableLongStateOf(0L)
    }
    // Whether the open picker may show "Other apps" detail
    // (HLS stream: stock/gallery players may not play it).
    var externalPickerIsHls by remember { mutableStateOf(false) }
    // Buffered-ahead position for the seek bar's middle segment
    // (1.15.0, C-B8): the ticker keeps it beside positionMs.
    var bufferedMs by remember { mutableLongStateOf(0L) }
    // Self-healing decoder retry (1.15.0, C-B7): one software-
    // preferring retry per link set; reset whenever the link set
    // changes (Stage 2 / cross-source failover).
    var softwareRetryUsed by remember { mutableStateOf(false) }
    // Row 334 reviewer-fixed: signed stream URL
    // 401/403 re-extracts ONCE per episode+source
    // (keyed, so a new episode or source gets its
    // own once; the old bare boolean spent it for
    // the whole player session). Signed CDN URL
    // itself is never rewritten.
    var signedReextractKey by remember {
        mutableStateOf("")
    }
    // Resolve-stage failover (1.17.1, Defect 5): one automatic
    // next-source attempt when the loader itself fails, per
    // load — Stage 2 resets it beside softwareRetryUsed.
    var resolveFailoverUsed by remember { mutableStateOf(false) }
    // Prefetch runs once per episode open (1.15.0, C-B8).
    var prefetchLaunched by remember { mutableStateOf(false) }
    // Sleep timer (1.16.0): a duration pick stores an ABSOLUTE
    // end time; the remaining whole minutes ride along for the
    // TV chrome's "Sleep in N min" line. "End of episode" is a
    // flag the STATE_ENDED choke point reads instead of the
    // clock. All three die with the player screen — nothing is
    // persisted, by design.
    var sleepEndAtMs by remember { mutableStateOf<Long?>(null) }
    var sleepMinutes by remember { mutableStateOf(0) }
    var sleepRemainingMin by remember { mutableStateOf<Int?>(null) }
    var sleepAtEpisodeEnd by remember { mutableStateOf(false) }
    // In-player source switching (1.17.0, spec §4): the options
    // panel's open flag, and the switching flag — while a switch
    // resolves, the loading spinner shows OVER the still-playing
    // picture; the current link set is never torn down until a
    // Success replaces it.
    var sourcesOpen by remember { mutableStateOf(false) }
    var sourceSwitching by remember { mutableStateOf(false) }
    // The switch TARGET's name, so the spinner/bar say
    // "Switching to AnimeX…" instead of a bare "Switching…".
    var switchingTargetName by remember { mutableStateOf<String?>(null) }
    // The resolve job currently owning the screen; a newer
    // pick cancels it outright instead of letting it burn
    // the source's limit behind the generation guard.
    var resolveJob by remember { mutableStateOf<Job?>(null) }
    var resolveJobKind by remember { mutableStateOf("") }
    // A stream error that landed while a switch was
    // resolving: held, then walked if the switch fails —
    // never allowed to fight the switch mid-flight.
    var deferredStreamError by remember { mutableStateOf<String?>(null) }
    // Dropped hosters of the CURRENT link set, named in the
    // Quality header (not only in a fading note).
    var currentDroppedHosters by remember {
        mutableStateOf<List<ExtensionBridge.DroppedHoster>>(emptyList())
    }
    // Servers the walk skipped/left untried, still
    // pending in the bridge: Quality shows them as
    // tappable rows (a hand pick extracts exactly that
    // server, bypassing the walk gates). Busy name =
    // the pick in flight; closing the panel stops the
    // drain, never the pick.
    var pendingServerNames by remember {
        mutableStateOf<List<String>>(emptyList())
    }
    var pendingPickBusy by remember {
        mutableStateOf<String?>(null)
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
    var sourceGeneration by remember { mutableStateOf(0) }
    // The generation whose resolve road is actually running
    // (0 = none). A generation bump with no road behind it —
    // re-picking the playing source to cancel a switch — or
    // a newer road that already finished must not leave
    // loading/sourceSwitching stranded true with nobody
    // left to clear them (reviewer P1).
    var currentResolveGeneration by remember { mutableStateOf(0) }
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
        if (currentResolveGeneration == sourceGeneration) return
        sourceSwitching = false
        loading = false
        if (videos.isEmpty() && !localMode &&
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
        if (videos.isEmpty() && !localMode &&
            loadError == null && streamError == null
        ) {
            retryTick++
        }
    }
    // TV episodes panel + volume + the seek skip amount
    // (1.17.1: MegaSkip's replacement — see PlayerPrefs).
    var episodesOpen by remember { mutableStateOf(false) }
    var episodeRange by remember { mutableStateOf(0) }
    var volumeLevel by remember {
        mutableStateOf(prefs.getFloat(PlayerPrefs.KEY_VOLUME, 1f))
    }
    var skipAmountSec by remember {
        mutableStateOf(PlayerPrefs.skipAmountSec(prefs))
    }
    // 1.22.6 Option A rows' state. Each has a consumer below:
    // subDelayMs -> onCues delay; boostMb -> LoudnessEnhancer;
    // brightness -> window attribute; decoderSoftware -> player
    // rebuild; backgroundPlay -> lifecycle pause gate; locked ->
    // gesture/chrome lock overlay (phone).
    var subDelayMs by remember {
        mutableStateOf(prefs.getInt(PlayerPrefs.KEY_SUB_DELAY_MS, 0))
    }
    var boostMb by remember {
        mutableStateOf(prefs.getInt(PlayerPrefs.KEY_VOLUME_BOOST_MB, 0))
    }
    var brightness by remember {
        mutableStateOf(prefs.getInt(PlayerPrefs.KEY_BRIGHTNESS, -1))
    }
    var decoderSoftware by remember {
        mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_DECODER_SOFTWARE, false))
    }
    var backgroundPlay by remember {
        mutableStateOf(prefs.getBoolean(PlayerPrefs.KEY_BACKGROUND_PLAY, true))
    }
    var screenLocked by remember { mutableStateOf(false) }
    // TV pill-row focus (1.22.9): Back from either pill row
    // returns to the seek bar instead of leaving the player
    // (row 82 check); Back on the seek bar itself exits.
    var tvPillFocused by remember { mutableStateOf(false) }
    // The source key ACTUALLY playing (1.22.6 root-cause fix):
    // the caller's activeSourceKey never updated after a switch,
    // so switching BACK to the first source compared equal and
    // silently did nothing. Local truth, updated on success.
    var activeSourceKeyState by remember { mutableStateOf(activeSourceKey) }
    var lastCallerSourceKey by remember { mutableStateOf(activeSourceKey) }
    LaunchedEffect(activeSourceKey) {
        // Adopt a caller-side change (failover landed, or this
        // core was reused for another episode/source); a switch
        // made here updates both sides to the same key, so this
        // never fights the local truth.
        if (activeSourceKey != lastCallerSourceKey) {
            lastCallerSourceKey = activeSourceKey
            if (activeSourceKey != null) {
                activeSourceKeyState = activeSourceKey
            }
        } else if (activeSourceKeyState == null) {
            activeSourceKeyState = activeSourceKey
        }
    }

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
    val playerOpenedAtMs = remember { System.currentTimeMillis() }
    LaunchedEffect(Unit) {
        var lastSeq = 0L
        ExtensionBridge.lateArrivals.collect { arrival ->
            if (arrival.seq <= lastSeq) return@collect
            lastSeq = arrival.seq
            if (arrival.atMs < playerOpenedAtMs - 1_000L) {
                return@collect
            }
            // Arrival a breath before Stage 2 applies the
            // link set: wait briefly for the serving
            // identity instead of dropping it live (the
            // parked copy still merges on a re-resolve).
            var waits = 0
            while ((loading || videos.isEmpty()) && waits < 5) {
                kotlinx.coroutines.delay(2_000L)
                waits++
            }
            if (localMode || videos.isEmpty() || loading) {
                return@collect
            }
            if (servingSourceId == 0L ||
                arrival.sourceId != servingSourceId
            ) {
                return@collect
            }
            if (servingEpisodeUrl.isNotBlank() &&
                arrival.episodeUrl != servingEpisodeUrl
            ) {
                return@collect
            }
            if (arrival.videos.isNotEmpty()) {
                val baseUrl = (LoadedExtensions.byId(arrival.sourceId)
                    as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)
                    ?.baseUrl
                val incoming = arrival.videos.toLinks(
                    baseUrl,
                    PlaybackSettings.preferredSubType(context)
                )
                fun linkKey(link: VideoLink): String =
                    link.url + "|" + link.quality + "|sub:" +
                        link.subtitleUrls.map {
                            it.first.lowercase() + "=" + it.second
                        }.sorted().joinToString(",") + "|aud:" +
                        link.audioUrls.map {
                            it.first.lowercase() + "=" + it.second
                        }.sorted().joinToString(",")
                val known = videos.map { linkKey(it) }.toSet()
                val fresh = incoming.filter { linkKey(it) !in known }
                if (fresh.isNotEmpty()) {
                    videos = videos + fresh
                    // This hoster answered: it is no longer
                    // a dropped server in the Quality header.
                    currentDroppedHosters =
                        currentDroppedHosters.filter {
                            !it.hosterName.equals(
                                arrival.hosterName, ignoreCase = true
                            )
                        }
                    // No toast for late servers (owner,
                    // 1.22.27): they are in the Quality
                    // panel when the viewer opens it.
                }
            }
            if (arrival.dropped.isNotEmpty() &&
                arrival.videos.isEmpty()
            ) {
                val knownNames = currentDroppedHosters
                    .map { it.hosterName.lowercase() }.toSet()
                currentDroppedHosters = currentDroppedHosters +
                    arrival.dropped.filter {
                        it.hosterName.lowercase() !in knownNames
                    }
            }
        }
    }
    // Pending-server rows refresh: panel open, drain
    // arrivals (videos/dropped change) and pick
    // completion all re-read the bridge's pending set.
    LaunchedEffect(
        settingsOpen, settingsSection,
        servingSourceId, servingEpisodeUrl,
        videos.size, currentDroppedHosters, pendingPickBusy
    ) {
        pendingServerNames =
            if (servingSourceId != 0L &&
                servingEpisodeUrl.isNotBlank()
            ) {
                ExtensionBridge.pendingServerNames(
                    servingSourceId, servingEpisodeUrl
                )
            } else {
                emptyList()
            }
    }
    // Quality-on-open (serial lazy extraction): the resolve
    // extracted only the first answering server; the rest
    // wait pending in the bridge. Opening Quality is the
    // ask — extract them one by one behind the panel and
    // merge each live through lateArrivals above. No-op
    // when nothing is pending or a drain already runs.
    LaunchedEffect(
        settingsOpen, settingsSection,
        servingSourceId, servingEpisodeUrl
    ) {
        if (settingsOpen && settingsSection == "quality" &&
            servingSourceId != 0L &&
            servingEpisodeUrl.isNotBlank()
        ) {
            ExtensionBridge.fetchRemaining(
                servingSourceId, servingEpisodeUrl,
                preferredType =
                    PlaybackSettings.preferredSubType(context),
                mediaId = mediaId,
                // Quality-open is the viewer's hand:
                // a background-origin breaker does not
                // block this drain (1.22.54).
                manualOpen = true
            )
        }
        // Panel closed: the bounded drain CONTINUES
        // behind playback (1.22.54) so Quality is
        // complete on next open; it stops on switch/
        // new resolve (epoch + one-drain rule), never
        // extracts unbounded.
    }
    // FILLER badge for the TV top scrim (spec §3.7): the verified
    // FillerGuide set for this show, when AniList identity exists.
    var isFillerEpisode by remember { mutableStateOf(false) }
    LaunchedEffect(mediaId, episodeNumber) {
        isFillerEpisode = false
        val mid = mediaId ?: return@LaunchedEffect
        if (mid <= 0) return@LaunchedEffect
        val media = try {
            AniListApi.mediaById(mid)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        } ?: return@LaunchedEffect
        val fillers = com.xanyme.app.data.FillerGuide.load(context, media)
        isFillerEpisode = episodeNumber in fillers
    }
    // Resume choice (1.1.1): when this episode has a real saved
    // position, playback waits behind two big choices — Resume from
    // mm:ss / Start over — instead of silently seeking. [startAtMs]
    // stays null until the viewer has decided (or there is nothing
    // worth asking about).
    var resumePrompt by remember { mutableStateOf<WatchProgress?>(null) }
    var startAtMs by remember { mutableStateOf<Long?>(null) }
    val isTv = remember { context.isTv() }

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

    /** This show's manual intent says subtitles Off. It
     *  outranks the global subtitle preference (which a
     *  pick on another show may have turned back on —
     *  source-only plays have no per-show subPref store):
     *  apply/sniff/heal/external all honour it, and a
     *  manual subtitle pick in this player updates the
     *  intent first, so turning subtitles on still works. */
    fun subtitleIntentOff(): Boolean =
        playbackIntent?.subtitleMode == "off"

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
        if (localMode || language.isBlank()) return
        val key = subtitleProofKey(
            activeSourceName ?: sourceName, link, type, language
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
        if (links.size <= 1 || localMode) return links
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
                playbackIntent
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
            preferredSubtitleLang = if (subPref == "off") {
                ""
            } else {
                prefSubLang.ifBlank { "English" }
            },
            preferredAudioLang = doorLang.ifBlank {
                prefAudioLang
            }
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
            intent = playbackIntent,
            preferredSubType =
                PlaybackSettings.preferredSubType(context),
            sourceName = activeSourceName,
            types = types,
            subtitleProof = subtitleProofMemory,
            preferredSubtitleLang = if (subPref == "off") {
                ""
            } else {
                prefSubLang.ifBlank { "English" }
            },
            preferredAudioLang = prefAudioLang
        )
    }

    /**
     * A manual Quality pick becomes this show's intent:
     * type/server/resolution from the picked row, audio and
     * subtitle mode/language as they stand for that row
     * (call AFTER applyServerAudioIntent so a Dub row's dub
     * audio language is the one recorded). Off stays Off.
     */
    fun recordManualQualityIntent(link: VideoLink, type: String) {
        if (localMode) return
        val memoryLang = showAudioKey
            ?.let { prefs.getString(it, null) }
            ?.removePrefix("ext:")?.removePrefix("lang:")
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
            type == "soft" || type == "hard" -> "orig"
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
                    ?: prefSubLang.ifBlank { "English" }
                )
        }
        persistPlaybackIntent(
            PlaybackIntent(
                sourceName = activeSourceName ?: sourceName ?: "",
                type = type,
                server = videoLinkServerName(link, type),
                resolution = videoLinkResolution(link),
                audioLang = audioLang,
                subtitleMode = subMode,
                subtitleLang = subLang
            )
        )
    }

    /** Manual audio pick updates an existing intent's audio
     *  field only; it never creates an intent by itself. */
    fun updateIntentAudio(lang: String?) {
        val intent = playbackIntent ?: return
        if (localMode) return
        // An unnamed embedded track proves no language:
        // it must not erase the intent's recorded one.
        if (lang.isNullOrBlank()) return
        persistPlaybackIntent(intent.copy(audioLang = lang))
    }

    /** Manual subtitle pick updates an existing intent's
     *  subtitle fields only; Off is recorded as Off. */
    fun updateIntentSubtitle(mode: String) {
        val intent = playbackIntent ?: return
        if (localMode) return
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
                    ?: prefSubLang.ifBlank { "English" }
                )
        }
        persistPlaybackIntent(
            intent.copy(
                subtitleMode = subMode, subtitleLang = subLang
            )
        )
    }

    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(context, isTv)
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
    val fullscreenToken = remember { Any() }
    LaunchedEffect(fullScreen) {
        if (isTv) return@LaunchedEffect
        PlayerFullscreenOwner.token = fullscreenToken
        val activity = context.findActivity() ?: return@LaunchedEffect
        // 1.18.3 (owner regression): 1.18.2's plain SENSOR
        // never turned the phone — held in portrait it stayed
        // portrait, the video a strip over the poster art,
        // and the toggle could not fix it (both states were
        // portrait). Fullscreen IS sensor landscape (both
        // landscape sides); entering again goes landscape
        // again, every time.
        playerOrientation(isTv, fullScreen)?.let {
            activity.requestedOrientation = it
        }
        val controller = WindowInsetsControllerCompat(activity.window, view)
        if (fullScreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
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
    DisposableEffect(Unit) {
        onDispose {
            if (!isTv &&
                PlayerFullscreenOwner.token === fullscreenToken
            ) {
                PlayerFullscreenOwner.token = null
                val activity = context.findActivity()
                if (activity != null) {
                    playerOrientation(
                        isTv, fullScreen = false
                    )?.let { activity.requestedOrientation = it }
                    WindowInsetsControllerCompat(activity.window, view)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }
    // Settings-panel focus discipline (1.2.0, hygiene item 1):
    // closing the panel returns focus to the gear that opened it.
    val gearGate = remember { FocusGate() }
    // The root anchor's requester (1.2.1 player-focus fix): the
    // player root is always composed and focusable, and focus is
    // parked on it whenever the controls hide, so the remote
    // always has a live node to start from. See PlayerRootBox.
    val controlsAnchorGate = remember { FocusGate() }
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
    var nextCardVisible by remember { mutableStateOf(false) }
    var nextCardStopped by remember { mutableStateOf(false) }
    var nextCountdown by remember { mutableStateOf(10) }
    val nextPlayGate = remember { FocusGate() }
    val nextCancelGate = remember { FocusGate() }
    var nextFired by remember { mutableStateOf(false) }
    // The card is hidden AND its countdown paused while
    // settings/episodes/sources is open — one Next surface
    // at a time, and no auto-play firing under a panel.
    val nextCardEffective = nextCardVisible && !screenLocked && !inPip && !settingsOpen &&
        !episodesOpen && !sourcesOpen
    // 1.22.10 Up Next fix: countdown is deadline-based and
    // fires ONCE. D-pad selection between Play/Cancel does
    // NOT stop it (the old any-key stop + controls wake
    // stole focus to the seek bar, stranding the card and
    // killing autoplay when the viewer tried to select).
    // Back/Cancel cancel; Play plays now.
    // Countdown clock: exactly 10 s of card-effective
    // time. Panel/lock/PiP pauses it (nextCardEffective
    // false); the focus claim runs beside the clock,
    // never awaited in front of it.
    val nextEffectiveNow by rememberUpdatedState(nextCardEffective)
    val nextVisibleNow by rememberUpdatedState(nextCardVisible)
    val nextStoppedNow by rememberUpdatedState(nextCardStopped)
    LaunchedEffect(nextCardVisible, nextCardStopped) {
        if (!nextCardVisible || nextCardStopped) return@LaunchedEffect
        nextFired = false
        var remainingMs = 10_000L
        var lastTick = android.os.SystemClock.uptimeMillis()
        while (nextVisibleNow && !nextStoppedNow && remainingMs > 0L) {
            kotlinx.coroutines.delay(100L)
            val now = android.os.SystemClock.uptimeMillis()
            if (nextEffectiveNow) remainingMs -= (now - lastTick)
            lastTick = now
            nextCountdown =
                ((remainingMs.coerceAtLeast(0L) + 999L) / 1000L).toInt()
        }
        if (nextVisibleNow && !nextStoppedNow &&
            remainingMs <= 0L && !nextFired
        ) {
            nextFired = true
            nextCardVisible = false
            playerNote = "Next episode"
            onNext?.invoke()
        }
    }
    // Focus guarantee: whenever the card becomes
    // effective — first show AND after a panel closes
    // over it — Play holds focus (fresh review: panel
    // close used to claim the seek bar under the card).
    LaunchedEffect(nextCardEffective) {
        if (isTv && nextCardEffective) nextPlayGate.claim(2_000L)
    }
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

    // One Back ladder (1.22.12, rows 106-107), reached by
    // THREE routes so no single swallowed path can strand
    // the viewer: panel-local BackHandlers (registered
    // last, win LIFO), the root preview key handler
    // (before focused-node dispatch), and this core
    // BackHandler (dispatcher, when focus is lost).
    // Back NEVER touches panelActivityTick/controlsTick
    // while a panel is open — a press meant to close must
    // not extend the 15 s auto-close it is escaping.
    fun closePanelToControls() {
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
        if (resumePrompt != null) {
            // Explicit branch (was fall-through to EXIT):
            // same as the prompt's own visible Back door.
            onBack()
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
            else -> onBack()
        }
    }

    BackHandler { handlePlayerBack() }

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
            .build().apply {
                volume = prefs.getFloat(PlayerPrefs.KEY_VOLUME, 1f)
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

    var exoPlayer by remember { mutableStateOf(buildPlayer(softwareDecoders = decoderSoftware)) }
    // The one player listener, kept so a decoder swap can move
    // it to the rebuilt instance (1.22.6).
    var playerListenerRef by remember {
        mutableStateOf<Player.Listener?>(null)
    }
    // The PlayerView's subtitle view, captured for the subtitle
    // timing consumer (1.22.6).
    var subtitleViewRef by remember {
        mutableStateOf<androidx.media3.ui.SubtitleView?>(null)
    }

    // Picture in picture lifecycle (1.22.5 doubt-review):
    // phone-only row (never on TV, even where a box declares
    // the feature), panels closed + chrome hidden on enter,
    // aspect from the actual video when known, and a plain
    // line when the phone refuses. Mode changes arrive via
    // MainActivity.onPictureInPictureModeChanged -> PipState.
    LaunchedEffect(inPip) {
        if (inPip) {
            settingsOpen = false
            sourcesOpen = false
            episodesOpen = false
            controlsVisible = false
        } else {
            // Back from PiP: controls up, panels stay closed.
            controlsVisible = true
        }
    }
    val pipContext = androidx.compose.ui.platform.LocalContext.current
    val pipAction: (() -> Unit)? = if (
        pipContext.isTv() ||
        !pipContext.packageManager.hasSystemFeature(
            android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE
        )
    ) {
        null
    } else {
        {
            val activity = pipContext as? android.app.Activity
            // Close everything first so no panel/chrome is
            // frozen into the small window.
            settingsOpen = false
            sourcesOpen = false
            episodesOpen = false
            controlsVisible = false
            val videoSize = runCatching { exoPlayer.videoSize }.getOrNull()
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
                controlsVisible = true
                playerNote =
                    "Picture in picture couldn't start on this phone."
            }
            Unit
        }
    }

    // Brightness consumer (1.22.6): window attribute, restored
    // to system when the player leaves. -1 = system brightness.
    LaunchedEffect(brightness) {
        val activity = context.findActivity() ?: return@LaunchedEffect
        val attrs = activity.window.attributes
        attrs.screenBrightness = if (brightness < 0) {
            android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            brightness / 100f
        }
        activity.window.attributes = attrs
    }
    DisposableEffect(Unit) {
        onDispose {
            val activity = context.findActivity()
            if (activity != null) {
                val attrs = activity.window.attributes
                attrs.screenBrightness =
                    android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                activity.window.attributes = attrs
            }
        }
    }
    // Volume boost consumer (1.22.6): LoudnessEnhancer on the
    // player's audio session. Recreated per player instance /
    // gain; released on dispose. A device that refuses the
    // effect simply plays at normal volume.
    DisposableEffect(exoPlayer, boostMb) {
        var enhancer: android.media.audiofx.LoudnessEnhancer? = null
        if (boostMb > 0) {
            enhancer = runCatching {
                android.media.audiofx.LoudnessEnhancer(
                    exoPlayer.audioSessionId
                ).apply {
                    setTargetGain(boostMb)
                    enabled = true
                }
            }.getOrNull()
        }
        onDispose {
            runCatching { enhancer?.enabled = false }
            runCatching { enhancer?.release() }
        }
    }
    // Background play consumer (1.22.6): ON (default, shipped
    // behaviour) keeps audio going when the app leaves the
    // screen; OFF pauses on stop. PiP never pauses.
    DisposableEffect(backgroundPlay, inPip) {
        val activity = context.findActivity()
            as? androidx.activity.ComponentActivity
        if (activity == null) {
            onDispose {}
        } else {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP &&
                    !backgroundPlay && !inPip
                ) {
                    exoPlayer.pause()
                }
            }
            activity.lifecycle.addObserver(observer)
            onDispose { activity.lifecycle.removeObserver(observer) }
        }
    }
    // Subtitle timing consumer (1.22.6): cues are shown LATER
    // by the chosen delay. PlayerView's own cue listener runs
    // first (added when the view takes the player); this one
    // runs after, clears the instant cues and re-shows them
    // after the delay. Earlier-than-voice is not offered: the
    // player never hands over future cues, so that direction
    // is deferred named rather than faked.
    DisposableEffect(exoPlayer, subDelayMs) {
        if (subDelayMs <= 0) {
            onDispose {}
        } else {
            val handler = android.os.Handler(
                android.os.Looper.getMainLooper()
            )
            val listener = object : Player.Listener {
                override fun onCues(
                    cueGroup: androidx.media3.common.text.CueGroup
                ) {
                    val cues = cueGroup.cues
                    handler.removeCallbacksAndMessages(null)
                    subtitleViewRef?.setCues(emptyList())
                    if (cues.isNotEmpty()) {
                        handler.postDelayed(
                            { subtitleViewRef?.setCues(cues) },
                            subDelayMs.toLong()
                        )
                    }
                }
            }
            exoPlayer.addListener(listener)
            onDispose {
                handler.removeCallbacksAndMessages(null)
                exoPlayer.removeListener(listener)
                // Switching timing back to On time (or to a new
                // delay) must not leave the view cleared until
                // the next cue group: re-show the current cues.
                runCatching {
                    subtitleViewRef?.setCues(exoPlayer.currentCues.cues)
                }
            }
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

    // Sleep timer expiry (1.16.0): while an end time is set, a
    // once-a-second loop keeps the chrome's remaining-minutes
    // line fresh; at zero it pauses playback, raises the plain
    // note and brings the controls up so the paused state is
    // never a silent black screen. Re-picking a duration restarts
    // this effect on the new end time; Off nulls it and the loop
    // simply never runs.
    LaunchedEffect(sleepEndAtMs) {
        val end = sleepEndAtMs ?: return@LaunchedEffect
        while (true) {
            val remaining = end - System.currentTimeMillis()
            if (remaining <= 0L) {
                exoPlayer.pause()
                playerNote = "Sleep timer — playback paused"
                controlsVisible = true
                sleepEndAtMs = null
                sleepRemainingMin = null
                break
            }
            sleepRemainingMin = ((remaining + 59_999L) / 60_000L).toInt()
            delay(1000L)
        }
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
    fun applyServerAudioIntent(link: VideoLink, prevDubLang: String?) {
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
        if ((userDefault == "hard" || userDefault == "soft") &&
            manualAudioLang == null
        ) {
            serverAudioIntent = "original"
        }
        if (userDefault == "dub" && manualAudioLang == null &&
            link.audioUrls.isNotEmpty()
        ) {
            serverAudioIntent = "dub"
        }
        val memoryLang = showAudioKey
            ?.let { prefs.getString(it, null) }
            ?.removePrefix("ext:")?.removePrefix("lang:")
            ?.takeIf { it.isNotBlank() && it != "orig" }
        audioPick = separateAudioPickIndex(
            link.audioUrls.map { it.first },
            if ((userDefault == "hard" || userDefault == "soft") &&
                manualAudioLang == null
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
        if (audioPick >= 0) mergeFallbackUsed = false
    }

    fun prepare(
        link: VideoLink,
        startAtMs: Long,
        play: Boolean,
        mimeOverride: com.xanyme.app.data.StreamTyping.MimeOverride =
            com.xanyme.app.data.StreamTyping.MimeOverride.AUTO
    ) {
        // Carried place truth (1.22.42): every prepare
        // records where this stream is meant to start.
        // First load hands 0 with the resume place in
        // pendingSeekMs — that place is the carried
        // one. A deliberate restart hands 0 with no
        // pending place and clears it.
        carriedPlaceMs = when {
            startAtMs > 0L -> startAtMs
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
        val playLink = if (
            link.borrowedSubtitlesFrom.isNotBlank() &&
            effectiveTypeForLink(link) == "hard"
        ) {
            link.copy(
                subtitleUrls = emptyList(),
                borrowedSubtitlesFrom = "",
                borrowedSubtitleHeaders = emptyMap()
            )
        } else {
            link
        }
        // Borrowed subtitle files fetch with the DONOR
        // server's Referer/Origin/User-Agent (the
        // subtitle host may refuse the recipient's);
        // every other header stays the link's own.
        val playHeaders = if (
            playLink.borrowedSubtitleHeaders.isEmpty()
        ) {
            playLink.headers
        } else {
            playLink.headers + playLink
                .borrowedSubtitleHeaders.filterKeys { name ->
                    name.equals("Referer", true) ||
                        name.equals("Origin", true) ||
                        name.equals("User-Agent", true)
                }
        }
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
        val sourceFactory = if (localMode) {
            DefaultMediaSourceFactory(context)
                .setDataSourceFactory(DefaultDataSource.Factory(context))
        } else {
            val httpFactory = OkHttpDataSource.Factory(
                eu.kanade.tachiyomi.network.NetworkHelper.get().client
            ).setDefaultRequestProperties(
                // App-road marker (stripped by the
                // shared interceptor): playback HTTP
                // is never deadline-cancelled by a
                // resolving candidate (1.22.54).
                playHeaders +
                    ("X-Xanyme-App-Road" to "1")
            )
            // Playback cache (1.15.0, C-B8): the factory above is
            // wrapped at the DataSource.Factory level in a
            // CacheDataSource over the shared SimpleCache, so the
            // link's per-source headers/cookies ride the upstream
            // factory untouched and only the bytes are cached.
            DefaultMediaSourceFactory(context)
                .setDataSourceFactory(
                    PlaybackCache.factory(context, DefaultDataSource.Factory(context, httpFactory))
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
                    effectiveTypeForLink(playLink) == "hard" ->
                    "off"
                subPref.startsWith("track:") -> subPref
                    .removePrefix("track:")
                    .substringBefore("|")
                playbackIntent?.subtitleLang
                    ?.takeIf { it.isNotBlank() } != null ->
                    playbackIntent?.subtitleLang ?: ""
                else -> prefSubLang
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
            val audioItem = buildAudioMediaItem(audioEntry.second, mimeOverride)
            MergingMediaSource(mainSource, sourceFactory.createMediaSource(audioItem))
        } else {
            mainSource
        }
        tracks = null
        appliedSubPrefKey = null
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
            effectiveTypeForLink(playLink) == "hard"
        exoPlayer.trackSelectionParameters =
            exoPlayer.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(
                    C.TRACK_TYPE_TEXT, subOffNow
                )
                // Preferred text language on the
                // selector itself (1.22.42): embedded
                // soft renditions auto-select the
                // remembered language (English first)
                // even before applySubtitlePref pins
                // the same track. Off/hard: no
                // preference, text disabled above.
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
                                            .ifBlank { "English" }
                            }
                        )
                    }
                )
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                // Resolution variant override likewise: it
                // names the OLD stream's track group. The
                // remembered height re-applies on the new
                // stream's own variants (effect by the
                // options); Auto needs nothing.
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .build()
        appliedVariantLinkKey = null
        // 1.22.6: start position rides setMediaSource atomically.
        // The old prepare()+seekTo() pair could land the seek
        // before the item was ready on a fresh source/quality/
        // audio switch and restart from zero (owner: source and
        // sub/dub switches lose the place / cut the video).
        exoPlayer.setMediaSource(playSource, startAtMs.coerceAtLeast(0L))
        exoPlayer.setPlaybackSpeed(speed)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = play && !externalParked
        streamError = null
        nextFired = false
        // A fresh link restarts the stall watchdog's grace
        // window (1.17.3).
        stallLastPositionMs = -1L
        stallFired = false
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
                db, servingSource ?: activeSourceName ?: "Unknown source",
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
     * link set over, keeping the viewer's place. The note names
     * both sources ("X couldn't play — trying Y"). When no source
     * is left, the error view says so in plain words.
     */
    fun tryNextSource() {
        val loaderFn = nextSourceLoader ?: return
        // Row 193: a manual pick in flight outranks automatic
        // failover — the old stream erroring/stalling while
        // the viewer's chosen source resolves must not bump
        // the generation and drop their pick.
        if (sourceSwitching) return
        // Row 193: automatic failover is a generation too —
        // a manual pick made while it resolves supersedes it.
        val generation = ++sourceGeneration
        currentResolveGeneration = generation
        // Cancel a superseded failover/switch job (never the
        // Stage-2 load that may be calling us from its catch).
        if (resolveJobKind != "load") resolveJob?.cancel()
        resolveJobKind = "failover"
        loading = true
        resolveJob = scope.launch {
            val next = try {
                loaderFn()
            } catch (e: CancellationException) {
                // Scope itself cancelled = leaving the
                // player; nothing to settle. A loader-side
                // cancellation must not strand loading.
                if (isActive) settleCancelledResolve(generation)
                throw e
            } catch (t: Throwable) {
                null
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
                // panel, never toasted; here just what is
                // playing, or the source being tried.
                // Failover named, never silent (Patch 2):
                // when an external handoff is owed, the
                // note names the failed selected source
                // AND the source/server actually handed
                // over, before the other player opens.
                val externalOwed =
                    (playerChoice !=
                        ExternalPlayer.MODE_INTERNAL &&
                        !externalDecisionMade) ||
                        externalUsedThisEpisode
                playerNote = if (externalOwed) {
                    ExternalPlayer.externalFailoverNote(
                        from, nextName,
                        videoLinkLabel(ranked[0])
                    ) ?: playingNote(ranked[0])
                        ?: "Trying $nextName"
                } else if (
                    next.dropped.isNotEmpty() ||
                    intentDivergenceNote(ranked, next.sourceName) != null
                ) {
                    playingNote(ranked[0]) ?: "Trying $nextName"
                } else if (from != null && from != nextName) {
                    "$from couldn't play — trying $nextName"
                } else {
                    "Trying $nextName"
                }
                val prevDubLang = videos
                    .getOrNull(currentIndex)
                    ?.audioUrls?.map { it.first }
                    ?.elementAtOrNull(audioPick)
                val replacedLinks = videos
                videos = ranked
                servingSourceId = next.sourceId
                servingEpisodeUrl = next.episodeUrl
                currentIndex = 0
                triedLinkIndices = emptySet()
                softwareRetryUsed = false
                hlsRetriedIndex = -1
                untypedRetriedIndex = -1
                mergeFallbackUsed = false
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
                // source is handed over too — named in the
                // note above, never a silent internal swap.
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
                streamError = "No other source could play this episode either."
                showSourceOffer = false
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
    fun handleStall() {
        // A stall of the OLD stream while a switch/load is
        // resolving must not walk the ladder against the
        // incoming source; re-arm and let the switch land.
        if (sourceSwitching || loading) {
            stallFired = false
            return
        }
        scope.launch {
            com.xanyme.app.data.Diagnostics.record(
                db, activeSourceName ?: "Unknown source", "",
                "Playing the stream",
                "Playback stalled",
                "No progress for ${STALL_THRESHOLD_MS / 1000} seconds " +
                    "at ${positionMs}ms into the episode."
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
                mergeFallbackUsed = false
                applyServerAudioIntent(videos[currentIndex], prevDubLang)
                val baseNote = failoverNote(
                    fromLink, videos[currentIndex], stall = true,
                    fromType = effectiveTypeForLink(fromLink),
                    toType = effectiveTypeForLink(videos[currentIndex])
                )
                playerNote = baseNote
                prepare(videos[currentIndex], positionMs, true)
            }
            nextSourceLoader != null -> {
                // tryNextSource announces the switch itself
                // ("X couldn't play — trying Y") and lands on
                // the error view when no source is left.
                tryNextSource()
            }
            else -> {
                streamError = "The video stopped loading, and there is nothing else to try."
                showSourceOffer = false
            }
        }
    }

    /** Walk a stream error that was deferred during a
     *  switch, once the switch has failed and the old
     *  (dead) stream is what remains: next link, then next
     *  source, then the error view. */
    fun walkDeferredStreamError() {
        val chain = deferredStreamError ?: return
        deferredStreamError = null
        val nextIdx = nextFailoverIndex()
        when {
            nextIdx != null && videos.isNotEmpty() -> {
                val fromLink = videos[currentIndex]
                val prevDubLang = fromLink.audioUrls
                    .map { it.first }.elementAtOrNull(audioPick)
                currentIndex = nextIdx
                mergeFallbackUsed = false
                applyServerAudioIntent(videos[currentIndex], prevDubLang)
                playerNote = failoverNote(
                    fromLink, videos[currentIndex],
                    fromType = effectiveTypeForLink(fromLink),
                    toType = effectiveTypeForLink(videos[currentIndex])
                )
                prepare(videos[currentIndex], positionMs, true)
            }
            nextSourceLoader != null -> tryNextSource()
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
        val loaderFn = switchLoader ?: return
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
            resolveJob?.cancel()
            resolveJob = null
            resolveJobKind = ""
            switchingTargetName = null
            sourceSwitching = false
            controlsVisible = true
            if (videos.isEmpty() && !localMode) {
                playerNote = "Staying on " +
                    (activeSourceName ?: "this source") +
                    ". Trying the first source again."
                retryTick++
            } else {
                loading = false
                playerNote = "Staying on " +
                    (activeSourceName ?: "this source")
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
        switchingTargetName = sourceOptions
            .firstOrNull { it.key == key }?.name
            ?: if (key == "auto") "Auto" else key
        playerNote = "Switching to $switchingTargetName…"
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
                        if (videos.isEmpty() && !localMode &&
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
                        } else if (videos.isEmpty() && !localMode) {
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
                        currentIndex = 0
                        triedLinkIndices = emptySet()
                        softwareRetryUsed = false
                        hlsRetriedIndex = -1
                        untypedRetriedIndex = -1
                        mergeFallbackUsed = false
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
                        playerNote =
                            "Switched to ${outcome.sourceName}"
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
                    if (videos.isEmpty() && !localMode &&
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
                    } else if (videos.isEmpty() && !localMode) {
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
     * this episode earned. Playback pauses first — the
     * verification can take a minute, and the failover
     * picture must not play on unseen behind the panel.
     * Cancelling leaves the door standing and the place
     * kept; finishing retries the same episode on the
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
        runCatching { exoPlayer.pause() }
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
            return when {
                forced -> 4
                sdh && external -> 3
                sdh -> 2
                external -> 1
                else -> 0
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
            override = representatives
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
                // 1.22.14 (row 121): no language preference
                // set still means English first — the soft
                // server's English file was DEFAULT-flagged
                // and showed, the dub's embedded English was
                // not and a Hindi-first rendition order
                // could win Auto instead. The show's manual
                // intent language outranks the global one.
                playbackIntent?.subtitleLang
                    ?.takeIf {
                        it.isNotBlank() &&
                            playbackIntent?.subtitleMode != "off"
                    }
                    ?: prefSubLang.ifBlank { "English" }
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
                        ?: prefSubLang.ifBlank { "English" }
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
                db, activeSourceName ?: "Unknown source", "",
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
        val key = "$mediaId:$episodeNumber|${link.url}#$currentIndex"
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
        val key = "$mediaId:$episodeNumber"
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
        noSubNoteLinkKey = key
        clearWatch()
        showSubtitleNote(
            "nosub:$key",
            noSubtitlePlayerNote(
                subType = effectiveType,
                localMode = localMode,
                hasSubtitleFiles =
                    link.subtitleUrls.isNotEmpty()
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
        if (localMode || subtitleServerFallbacks >= 2) return false
        val types = videos.map { effectiveTypeForLink(it) }
        val ranked = rankLinkIndices(
            links = videos,
            intent = playbackIntent,
            preferredSubType =
                PlaybackSettings.preferredSubType(context),
            sourceName = activeSourceName,
            types = types,
            subtitleProof = subtitleProofMemory,
            preferredSubtitleLang = if (subPref == "off") {
                ""
            } else {
                prefSubLang.ifBlank { "English" }
            },
            preferredAudioLang = prefAudioLang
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
        mergeFallbackUsed = false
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
        }.ifBlank { "English" }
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
        val headers = link.headers
        scope.launch {
            val fetched = withContext(Dispatchers.IO) {
                runCatching {
                    fetchSubtitleHead(subUrl, headers)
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
                        db, activeSourceName ?: "Unknown source",
                        "", "Playing the stream",
                        "Verdict: stated subtitle file is dead " +
                            "($displayLang, HTTP $httpCode)",
                        "Subtitle file for $displayLang on " +
                            "${videoLinkLabel(nowLink, type)} " +
                            "answered HTTP $httpCode with " +
                            "non-subtitle content. Headers were " +
                            "carried; dead proof recorded."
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
            val sniffed = sniffSubtitleMime(head, contentType)
                ?: return@launch
            subtitleFormatProvedKeys =
                subtitleFormatProvedKeys + formatKey
            val currentMime = subtitleMimeOverrides[formatKey]
                ?: subtitleMime(subUrl)
            if (sniffed != currentMime) {
                subtitleMimeOverrides =
                    subtitleMimeOverrides + (formatKey to sniffed)
                showSubtitleNote(
                    "subformat:$formatKey",
                    "Subtitles: $displayLang file was " +
                        "actually ${subtitleFormatName(sniffed)}" +
                        " — reloading it"
                )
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
                preferredLang = prefSubLang.ifBlank { "English" }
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
                        localMode && capReached ->
                            "Subtitles: $deadName gave none " +
                                "in this file."
                        localMode ->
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
                        db, activeSourceName ?: "Unknown source", "",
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
                db, activeSourceName ?: "Unknown source", "",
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
        val mid = mediaId ?: return
        if (watchedMarked) return
        watchedMarked = true
        val now = System.currentTimeMillis()
        val existing = db.library().get(mid)
        // Preserve REPEATING while episodes remain: marking
        // an episode watched must not flatten a rewatch to
        // WATCHING (sync then pushes the flattening to both
        // trackers). Finishing the last episode completes it.
        val newWatched = maxOf(existing?.watchedEpisode ?: 0, episodeNumber)
        val status = when {
            verifiedTotalEpisodes != null &&
                newWatched >= verifiedTotalEpisodes -> "COMPLETED"
            existing?.status == "REPEATING" -> "REPEATING"
            // Partial COMPLETED heals to Watching.
            existing?.status == "COMPLETED" &&
                (existing.totalEpisodes ?: verifiedTotalEpisodes ?: 0) >
                newWatched -> "WATCHING"
            existing?.status == "COMPLETED" -> "COMPLETED"
            else -> "WATCHING"
        }
        if (existing != null) {
            LibraryStore(db).upsert(
                existing.copy(
                    watchedEpisode = newWatched,
                    status = status,
                    lastWatched = now
                )
            )
        }
        // Library explicit only: watching never adds.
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
        }
        if (dur > 0 && pos.toDouble() / dur.toDouble() >= 0.92) markWatched()
    }

    // ---- External player ----
    // Hand this episode to another player app and take the
    // result back. The intent building (headers filtered,
    // subtitles, resume place, FileProvider grants for
    // downloads, HLS refusal) lives in ExternalPlayer; here
    // is only the wiring: launch, return, progress/watched
    // through the SAME persist()/markWatched() the internal
    // player uses, so the 92% watched threshold and the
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
            ?: episodeDurationMins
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
            val mid = mediaId
            if (!historyLogged && mid != null) {
                historyLogged = true
                db.history().insert(
                    HistoryEntry(
                        mediaId = mid, title = title,
                        coverUrl = coverUrl, episode = episodeNumber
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
                db,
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
                val controller = WindowInsetsControllerCompat(
                    activity.window, view
                )
                if (fullScreen) {
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat
                            .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(
                        WindowInsetsCompat.Type.systemBars()
                    )
                } else {
                    controller.show(
                        WindowInsetsCompat.Type.systemBars()
                    )
                }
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
        // >=92% finished is judged inside returnVerdict
        // with elapsed sanity (reviewer P1) — a bounce
        // reporting near the end seconds after a
        // mid-episode handoff is not a finish.
        val verdict = ExternalPlayer.returnVerdict(
            elapsedMs = elapsedMs,
            returnedPosMs = returned?.positionMs,
            resumeMs = externalResumeAtLaunchMs,
            completed = returned?.completed == true,
            durationMs = extDur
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
                val autoNext = prefAutoplayNext && onNext != null &&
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
                                .continueExternalNext(mediaId)
                        }
                        onNext?.invoke()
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

    val externalLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // Result code is deliberately ignored: several
        // players report CANCELED even after a full watch,
        // and some report OK with no place. The extras are
        // the evidence; no extras takes the ask path.
        handleExternalReturn(result.data)
    }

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
                if (localMode) {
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
                        localFile = localMode,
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
        val displayTitle = if (title.isNotBlank()) {
            "$title — $episodeLabel"
        } else {
            episodeLabel
        }
        val externalLink = if (subPref == "off" ||
            subtitleIntentOff() ||
            (link.borrowedSubtitlesFrom.isNotBlank() &&
                effectiveTypeForLink(link) == "hard")
        ) {
            link.copy(
                subtitleUrls = emptyList(),
                borrowedSubtitlesFrom = "",
                borrowedSubtitleHeaders = emptyMap()
            )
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
                    ?: prefSubLang.ifBlank { "English" }
            else -> prefSubLang.ifBlank { "English" }
        }
        val sourceKey = activeSourceName ?: sourceName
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
        val probe = if (localMode) {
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
        val isHls = !localMode &&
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

    // Resolve-stage failover owed an external launch (see
    // tryNextSource): perform it now that the launcher and
    // the new link set both exist.
    LaunchedEffect(externalLaunchPending) {
        if (externalLaunchPending) {
            externalLaunchPending = false
            launchExternalPlayer(fromStart = true)
        }
    }

    // Picker cancel asked from the back chain (declared
    // before the picker functions): perform the restore.
    LaunchedEffect(externalPickerCancelTick) {
        if (externalPickerCancelTick > 0) {
            cancelExternalPicker()
        }
    }

    // The caller's source name arrives asynchronously (the AniList
    // road learns it when the loader resolves); adopt it until a
    // failover replaces it locally.
    LaunchedEffect(sourceName) {
        if (sourceName != null && activeSourceName == null) {
            activeSourceName = sourceName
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
    var skipMalId by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(mediaId, title) {
        skipMalId = null
        val mid = mediaId
        if (mid != null && mid > 0) {
            skipMalId = try {
                AniListApi.mediaById(mid)?.idMal
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
        }
        if (skipMalId == null) {
            val t = title.trim()
            if (t.isNotEmpty()) {
                val results = try {
                    AniListApi.search(t, 1, 10).first
                } catch (e: CancellationException) {
                    throw e
                } catch (t2: Throwable) {
                    emptyList()
                }
                skipMalId = results.firstOrNull {
                    it.title?.english.equals(t, ignoreCase = true) ||
                        it.title?.romaji.equals(t, ignoreCase = true) ||
                        it.title?.native.equals(t, ignoreCase = true)
                }?.idMal
            }
        }
    }
    var skipFetchedKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(skipMalId, episodeNumber, durationMs) {
        val malId = skipMalId ?: return@LaunchedEffect
        // The duration gate (break 1): no fetch until the real
        // duration exists. durationMs lands once per stream, so
        // this fires the fetch exactly when it first becomes
        // known; the key guard keeps later ticks from refiring.
        if (durationMs <= 0L) return@LaunchedEffect
        // 1.22.13: the key carries a 5-second duration bucket.
        // A source/quality switch can change the cut (preview
        // or not) and its duration; the old mal:episode key
        // never refetched, so the first cut's timestamps were
        // matched against the new cut and Skip landed mid-song.
        // The old raw stays until the new answer lands (the
        // match gate re-checks it against the new duration).
        val key = "$malId:$episodeNumber:${durationMs / 5000L}"
        if (skipFetchedKey == key) return@LaunchedEffect
        skipFetchedKey = key
        when (val out = com.xanyme.app.data.SkipTimes.fetch(malId, episodeNumber, durationMs / 1000.0)) {
            is com.xanyme.app.data.SkipTimes.Fetch.Found -> {
                skipRaw = out.raw
                com.xanyme.app.data.Diagnostics.record(
                    db, "AniSkip", malId.toString(), "Skip times",
                    "Skip times: found ${out.raw.size} for episode $episodeNumber",
                    "AniSkip returned ${out.raw.size} interval(s) for MAL $malId episode $episodeNumber; " +
                        "each is length-matched against the real stream duration before any button shows."
                )
            }
            com.xanyme.app.data.SkipTimes.Fetch.None -> {
                skipRaw = emptyList()
                com.xanyme.app.data.Diagnostics.record(
                    db, "AniSkip", malId.toString(), "Skip times",
                    "Skip times: none for episode $episodeNumber",
                    "AniSkip has no community skip times for MAL $malId episode $episodeNumber."
                )
            }
            com.xanyme.app.data.SkipTimes.Fetch.Unreachable ->
                com.xanyme.app.data.Diagnostics.record(
                    db, "AniSkip", malId.toString(), "Skip times",
                    "Skip times: couldn't reach the service",
                    "The AniSkip lookup for MAL $malId episode $episodeNumber failed or timed out; playback is unaffected."
                )
        }
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) externalParked = false
                if (!playing) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
                    scope.launch { persist(pos, dur) }
                }
            }

            override fun onCues(
                cueGroup: androidx.media3.common.text.CueGroup
            ) {
                // Cue proof (1.22.15, row 128): any real cue
                // clears the selected track forever — the
                // heal only ever fires on zero cues.
                if (cueGroup.cues.isNotEmpty()) {
                    playerTextTracks(tracks)
                        .firstOrNull { it.selected }
                        ?.let { selectedTrack ->
                            if (cueSeenTrackKey != selectedTrack.key) {
                                cueSeenTrackKey = selectedTrack.key
                                // Proven proof: this server's
                                // language actually produced
                                // cues — Quality may say so.
                                videos.getOrNull(currentIndex)
                                    ?.let { link ->
                                        recordSubtitleProof(
                                            link,
                                            currentEffectiveSubType(
                                                link, tracks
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
                                                subtitleFormatProvedKeys =
                                                    subtitleFormatProvedKeys +
                                                        "${link.url}|$extIdx"
                                            }
                                        }
                                    }
                            }
                        }
                }
            }

            override fun onTracksChanged(newTracks: Tracks) {
                tracks = newTracks
                // The persisted subtitle choice applies once per
                // prepared item AND per text-track set
                // (prepare() resets the key; 1.22.13: a dub
                // stream whose text rendition lands in a later
                // Tracks update re-applies instead of staying
                // subtitle-less — see subtitleApplyKey).
                val link = videos.getOrNull(currentIndex)
                val itemKey = link?.let { "${it.url}#$currentIndex" }
                val subKey = subtitleApplyKey(link, currentIndex, newTracks)
                val noTextSelected = newTracks.groups
                    .filter { it.type == C.TRACK_TYPE_TEXT }
                    .none { g ->
                        (0 until g.length).any { g.isTrackSelected(it) }
                    }
                if (subKey != null && (appliedSubPrefKey != subKey ||
                    (noTextSelected && subPref != "off" &&
                        // Effective-hard suppression, the
                        // same truth applySubtitlePref reads.
                        (link == null ||
                            currentEffectiveSubType(
                                link, newTracks
                            ) != "hard") &&
                        newTracks.groups.any { g ->
                            g.type == C.TRACK_TYPE_TEXT &&
                                (0 until g.length).any {
                                    g.isTrackSupported(it)
                                }
                        }))
                ) {
                    if (appliedSubPrefKey == subKey) {
                        subHealAttempts++
                    } else {
                        subHealAttempts = 0
                    }
                    appliedSubPrefKey = subKey
                    applySubtitlePref(newTracks)
                }
                // Text tracks per play in Diagnostics (row
                // 128): recorded from the stream's own list,
                // before and after the preference lands.
                recordTextTracks(newTracks, link)
                // Fast stated-subtitle-file check (content
                // sniff / dead-file fallback); once per file,
                // Off/hard never check.
                link?.let { maybeSniffSubtitleFile(it, newTracks) }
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
                    // Per-show audio memory (1.2.0, hygiene R5)
                    // applies before the pin-first heuristic: the
                    // viewer's remembered choice for THIS show wins.
                    // "ext:<lang>" re-picks the separate-file audio
                    // by language; "lang:<code>" overrides to the
                    // embedded track of that language; "orig" is
                    // the video's own audio (nothing to do).
                    val audioMemory = showAudioKey?.let { prefs.getString(it, null) }
                    var memoryApplied = false
                    var memorySelectedLang: String? = null
                    if (audioMemory != null && audioMemory != "orig") {
                        if (audioMemory.startsWith("ext:") && link != null) {
                            val lang = audioMemory.removePrefix("ext:")
                            val idx = link.audioUrls.indexOfFirst { it.first == lang }
                            if (idx >= 0 && audioPick != idx) {
                                audioPick = idx
                                mergeFallbackUsed = false
                                prepare(link, maxOf(exoPlayer.currentPosition.coerceAtLeast(0L), pendingSeekMs), exoPlayer.playWhenReady)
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
                                    if (fmt.language != null && fmt.language.equals(lang, ignoreCase = true)) {
                                        hit = t
                                        break
                                    }
                                }
                                if (hit >= 0) {
                                    exoPlayer.trackSelectionParameters =
                                        exoPlayer.trackSelectionParameters.buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                            .setOverrideForType(
                                                TrackSelectionOverride(g.mediaTrackGroup, listOf(hit))
                                            )
                                            .build()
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
                    if (!memoryApplied && audioMemory == null &&
                        prefAudioLang.isNotBlank() && link != null
                    ) {
                        val extIdx = link.audioUrls
                            .indexOfFirst { languageMatches(prefAudioLang, it.first) }
                        if (extIdx >= 0) {
                            if (audioPick != extIdx) {
                                audioPick = extIdx
                                mergeFallbackUsed = false
                                prepare(link, maxOf(exoPlayer.currentPosition.coerceAtLeast(0L), pendingSeekMs), exoPlayer.playWhenReady)
                            }
                            prefApplied = true
                            prefSelectedLang =
                                link.audioUrls[extIdx].first
                        } else {
                            for (g in audioGroups) {
                                var hit = -1
                                for (t in 0 until g.length) {
                                    val fmt = g.getTrackFormat(t)
                                    if (languageMatches(prefAudioLang, fmt.language) ||
                                        languageMatches(prefAudioLang, fmt.label)
                                    ) {
                                        hit = t
                                        break
                                    }
                                }
                                if (hit >= 0) {
                                    exoPlayer.trackSelectionParameters =
                                        exoPlayer.trackSelectionParameters.buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                            .setOverrideForType(
                                                TrackSelectionOverride(g.mediaTrackGroup, listOf(hit))
                                            )
                                            .build()
                                    prefApplied = true
                                    prefSelectedLang =
                                        g.getTrackFormat(hit).language
                                            ?: g.getTrackFormat(hit).label
                                    break
                                }
                            }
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
                    val intent = serverAudioIntent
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
                            exoPlayer.trackSelectionParameters =
                                exoPlayer.trackSelectionParameters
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
                            manualAudioLang?.takeIf { it != "orig" },
                            audioMemory
                                ?.removePrefix("ext:")
                                ?.removePrefix("lang:")
                                ?.takeIf {
                                    it.isNotBlank() && it != "orig"
                                },
                            prefAudioLang.takeIf { it.isNotBlank() }
                        )
                        val memoryOrPrefLang =
                            memorySelectedLang ?: prefSelectedLang
                        val memoryOrPrefIsDub = memoryOrPrefLang
                            ?.let { audioTrackIsDub(it) } == true
                        when (intent) {
                            "dub" -> {
                                val extDubPlaying = audioPick >= 0 &&
                                    link.audioUrls
                                        .getOrNull(audioPick)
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
                                        if (audioPick != extIdx) {
                                            audioPick = extIdx
                                            mergeFallbackUsed = false
                                            serverAudioIntent = null
                                            prepare(
                                                link,
                                                maxOf(
                                                    exoPlayer
                                                        .currentPosition
                                                        .coerceAtLeast(0L),
                                                    pendingSeekMs
                                                ),
                                                exoPlayer.playWhenReady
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
                                manualAudioThisSession -> {
                                    val manual = manualAudioLang
                                    if (manual != null &&
                                        manual != "orig" &&
                                        audioPick < 0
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
                                        intentApplied = audioPick >= 0
                                    }
                                }
                                memoryApplied || prefApplied -> {
                                    // Per-show memory / preferred
                                    // language wins over the
                                    // Soft/Hard return.
                                    intentApplied = true
                                }
                                audioPick >= 0 && embedded.size > 1 -> {
                                    audioPick = -1
                                    serverAudioIntent = null
                                    prepare(
                                        link,
                                        maxOf(
                                            exoPlayer.currentPosition
                                                .coerceAtLeast(0L),
                                            pendingSeekMs
                                        ),
                                        exoPlayer.playWhenReady
                                    )
                                    intentApplied = true
                                }
                                audioPick >= 0 -> {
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
                        if (serverAudioIntent == intent) {
                            serverAudioIntent = null
                        }
                    }
                    if (!memoryApplied && !prefApplied &&
                        !intentApplied
                    ) {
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
                    if (pendingSeekMs > 0L &&
                        kotlin.math.abs(
                            newPosition.positionMs -
                                pendingSeekMs
                        ) > 2_000L
                    ) {
                        pendingSeekMs = 0L
                    }
                    carriedPlaceMs =
                        newPosition.positionMs
                            .coerceAtLeast(0L)
                    positionMs = carriedPlaceMs
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    // Clear ALWAYS at ready (reviewer
                    // fix): a <=5 s pending place used
                    // to survive and later win over the
                    // live head in external handoff /
                    // source-switch capture.
                    val target = pendingSeekMs
                    pendingSeekMs = 0L
                    if (target > 5_000) {
                        val dur = exoPlayer.duration
                        if (dur == C.TIME_UNSET ||
                            target < dur - 30_000
                        ) {
                            exoPlayer.seekTo(target)
                        }
                    }
                }
                if (state == Player.STATE_ENDED) {
                    scope.launch {
                        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: pos
                        persist(pos, dur)
                        markWatched()
                        // Delete watched downloads (Round 1): at
                        // episode END — never at the 92% mark,
                        // which would break the last stretch of
                        // a downloaded file still playing.
                        mediaId?.let { mid ->
                            com.xanyme.app.data.DownloadEngine
                                .deleteWatchedIfEnabled(context, mid, episodeNumber)
                        }
                    }
                    // Sleep timer (1.16.0): "End of episode" is
                    // honoured at this same choke point — pause
                    // here instead of offering or auto-playing
                    // the next episode, say so in the plain note,
                    // and clear the flag.
                    if (sleepAtEpisodeEnd) {
                        sleepAtEpisodeEnd = false
                        exoPlayer.pause()
                        playerNote = "Sleep timer — playback paused"
                        controlsVisible = true
                    } else if (prefAutoplayNext &&
                        onNext != null
                    ) {
                        // Auto-next ON = direct play (owner
                        // 1.22.39: the card asked Play-next-
                        // or-Back despite auto-next on).
                        // No prompt, no countdown — a clear
                        // note, then the next episode. The
                        // persist above already launched;
                        // NonCancellable keeps watched/
                        // history safe across navigation.
                        if (!nextFired) {
                            nextFired = true
                            playerNote =
                                "Next episode — playing now"
                            scope.launch {
                                kotlinx.coroutines
                                    .withContext(
                                        kotlinx.coroutines
                                            .NonCancellable
                                    ) {
                                        val pos = exoPlayer
                                            .currentPosition
                                            .coerceAtLeast(0L)
                                        val dur = exoPlayer
                                            .duration
                                            .takeIf {
                                                it != C.TIME_UNSET
                                            }
                                            ?.coerceAtLeast(0L)
                                            ?: pos
                                        persist(pos, dur)
                                        markWatched()
                                    }
                                onNext?.invoke()
                            }
                        }
                    } else if (onNext != null && !settingsOpen) {
                        // Auto-next OFF: the card is a plain
                        // stopped offer (Play now / Back),
                        // never advances on its own.
                        nextCardStopped = true
                        nextCountdown = 10
                        nextCardVisible = true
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
                if (sourceSwitching) {
                    // The OLD stream died while the viewer's
                    // pick resolves: hold the error; the
                    // switch's success discards it, its
                    // failure walks it (walkDeferredStreamError).
                    deferredStreamError = chain
                    return
                }
                val failedLink = videos.getOrNull(currentIndex)
                val containerUnsupported =
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                        chain.contains("UnrecognizedInputFormat")
                when {
                    // Local mode (1.16.0): a downloaded file that
                    // fails has no ladder to climb — no other
                    // link, no other source, nothing a retry
                    // chain could change. The failure is saved to
                    // Diagnostics and the plain error view shows,
                    // with its own Retry re-preparing the file.
                    localMode -> {
                        scope.launch {
                            com.xanyme.app.data.Diagnostics.record(
                                db, activeSourceName ?: "Downloads", "",
                                "Playing the downloaded file",
                                com.xanyme.app.data.plainStreamHeadline(chain), chain
                            )
                        }
                        streamError = com.xanyme.app.data.plainStreamHeadline(chain)
                        showSourceOffer = false
                    }
                    // A merged separate-audio item that dies retries
                    // ONCE as the plain video — a bad dub file (dead
                    // host, unusable URL) must never kill the whole
                    // episode (the 1.1.6 breakage).
                    audioPick >= 0 && !mergeFallbackUsed && !containerUnsupported && error.errorCode != PlaybackException.ERROR_CODE_DECODER_INIT_FAILED && error.errorCode != PlaybackException.ERROR_CODE_DECODING_FAILED -> {
                        mergeFallbackUsed = true
                        val nextAudio = failedLink?.audioUrls?.indices
                            ?.firstOrNull { it != audioPick }
                        if (nextAudio != null && failedLink != null) {
                            audioPick = nextAudio
                            playerNote = "That audio track wouldn't play — trying another audio track."
                            prepare(failedLink, exoPlayer.currentPosition.coerceAtLeast(0L), true)
                        } else {
                        serverAudioIntent = null
                        audioPick = -1
                        playerNote = "Those audio tracks wouldn't play — trying the video's own audio."
                        if (failedLink != null) {
                            prepare(failedLink, exoPlayer.currentPosition.coerceAtLeast(0L), true)
                        } else {
                            scope.launch {
                                com.xanyme.app.data.Diagnostics.record(
                                    db, activeSourceName ?: "Unknown source", "",
                                    "Playing the stream",
                                    com.xanyme.app.data.plainStreamHeadline(chain), chain
                                )
                            }
                            streamError = com.xanyme.app.data.plainStreamHeadline(chain)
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
                        hlsRetriedIndex != currentIndex &&
                        com.xanyme.app.data.StreamTyping.mimeFor(
                            failedLink.url,
                            com.xanyme.app.data.StreamTyping.MimeOverride.AUTO
                        ) != MimeTypes.APPLICATION_M3U8 -> {
                        hlsRetriedIndex = currentIndex
                        playerNote = "That link's format wasn't recognised — retrying it as a stream."
                        prepare(
                            failedLink, positionMs, true,
                            com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_HLS
                        )
                    }
                    // The reverse: the link DECLARED a format (its
                    // URL names .m3u8/.mpd) and the typed source
                    // still couldn't read it — retry once untyped,
                    // in case the declaration was the lie.
                    containerUnsupported && failedLink != null &&
                        untypedRetriedIndex != currentIndex &&
                        com.xanyme.app.data.StreamTyping.explicitMime(failedLink.url) != null -> {
                        untypedRetriedIndex = currentIndex
                        playerNote = "That link's format wasn't recognised — retrying it another way."
                        prepare(
                            failedLink, positionMs, true,
                            com.xanyme.app.data.StreamTyping.MimeOverride.FORCE_UNTYPED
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
                    isDecoderPlaybackError(error) && !softwareRetryUsed && failedLink != null -> {
                        softwareRetryUsed = true
                        playerNote = "Playback hit a decoder problem — retrying with the software decoder."
                        val oldPlayer = exoPlayer
                        val resumePos = oldPlayer.currentPosition.coerceAtLeast(0L)
                        val resumePlay = oldPlayer.playWhenReady
                        val newPlayer = buildPlayer(softwareDecoders = true)
                        oldPlayer.removeListener(this)
                        newPlayer.addListener(this)
                        exoPlayer = newPlayer
                        prepare(failedLink, resumePos, resumePlay)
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
                        switchLoader != null &&
                        activeSourceKeyState != null &&
                        signedReextractKey !=
                        "$mediaId:$episodeNumber:" +
                        activeSourceKeyState &&
                        com.xanyme.app.data.SourceDomain
                            .looksSigned(failedLink.url) &&
                        com.xanyme.app.data.Diagnostics
                            .isHttpAuthFailureText(chain) -> {
                        signedReextractKey =
                            "$mediaId:$episodeNumber:" +
                            activeSourceKeyState
                        playerNote = "Stream link expired " +
                            "— re-extracting once…"
                        switchSource(
                            activeSourceKeyState!!,
                            force = true,
                            unlockPreferredType =
                                effectiveTypeForLink(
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
                    nextFailoverIndex() != null -> {
                        val fromLink = videos[currentIndex]
                        val prevDubLang = fromLink.audioUrls
                            .map { it.first }
                            .elementAtOrNull(audioPick)
                        // Nearest untried to the show's intent;
                        // failover never overwrites it.
                        currentIndex = nextFailoverIndex()!!
                        mergeFallbackUsed = false
                        applyServerAudioIntent(
                            videos[currentIndex], prevDubLang
                        )
                        val baseNote = failoverNote(
                            fromLink, videos[currentIndex],
                            fromType =
                                effectiveTypeForLink(fromLink),
                            toType = effectiveTypeForLink(
                                videos[currentIndex]
                            )
                        )
                        playerNote = baseNote
                        prepare(videos[currentIndex], positionMs, true)
                    }
                    // Every link from this source is dead. The
                    // failure is saved to Diagnostics with its full
                    // text; then the player switches sources on
                    // its own (1.17.1: every launch, announced by
                    // the note — see the branch below).
                    else -> {
                        scope.launch {
                            com.xanyme.app.data.Diagnostics.record(
                                db, activeSourceName ?: "Unknown source", "",
                                "Playing the stream",
                                com.xanyme.app.data.plainStreamHeadline(chain), chain
                            )
                        }
                        if (nextSourceLoader != null) {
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
                            tryNextSource()
                        } else {
                            streamError = com.xanyme.app.data.plainStreamHeadline(chain)
                            showSourceOffer = false
                        }
                    }
                }
            }
        }
        playerListenerRef = listener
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
            // Delete watched downloads (Round 1): leaving the
            // player — Back, advancing to the next episode, an
            // episode pick — after the watched mark (92%+) also
            // removes the download. The persist above runs
            // first, so a final position past 92% marks watched
            // before this reads it. Not watched → nothing goes.
            if (watchedMarked && mediaId != null) {
                com.xanyme.app.data.DownloadEngine
                    .deleteWatchedIfEnabled(context, mediaId, episodeNumber)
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
        savedDurationMs = saved?.durationMs?.takeIf { it > 0L } ?: 0L
        // 1.22.36 owner: Resume always resumes directly.
        // Only a FINISHED episode may ask Resume/Start over.
        val worthAsking = saved != null && saved.durationMs > 0 &&
            saved.durationMs > 0 && saved.positionMs >= saved.durationMs * 92 / 100 &&
            saved.positionMs > 10_000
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
        var failoverStarted = false
        // Row 193: first load is a generation. A manual
        // Source pick made while it resolves bumps the
        // token and wins; this load landing later is
        // dropped instead of overwriting the pick.
        val generation = ++sourceGeneration
        currentResolveGeneration = generation
        resolveJob = coroutineContext[Job]
        resolveJobKind = "load"
        // A (re)load supersedes any switch flag a dropped
        // pick left behind; this road owns the spinner now.
        sourceSwitching = false
        loading = true
        loadError = null
        streamError = null
        try {
            pendingSeekMs = start
            softwareRetryUsed = false
            resolveFailoverUsed = false
            // Prefetch holder first (1.15.0, C-B8): if the
            // previous episode prefetched THIS episode's links,
            // they play without re-resolving. Local mode never
            // consults it (1.16.0): the loader IS the file.
            val loaded = if (localMode) {
                loader()
            } else {
                currentPrefetchKey?.let { NextLinkHolder.take(it) }
                    ?.takeIf { it.videos.isNotEmpty() }
                    ?: loader()
            }
            // Rank for THIS show: manual intent nearest
            // first (re-ranking prefetched links too, so a
            // Quality pick made after prefetch still wins),
            // else the global preferred type + resolution.
            if (generation != sourceGeneration) {
                // Manual pick won during loading: release
                // this set's proxy claim and stand down —
                // no prepare, no note. Flags settle only
                // if no current resolve owns them.
                LocalProxyServers.releaseForLinks(loaded.videos)
                settleSupersededResolve()
                return@LaunchedEffect
            }
            // Commit after prepare succeeds (below).
            currentDroppedHosters = loaded.dropped
            val vids = rankedLinks(loaded.videos, loaded.sourceName)
            if (vids.isEmpty()) throw StageException("Loading videos", "No playable videos came back")
            val replacedLinks = videos
            videos = vids
            servingSourceId = loaded.sourceId
            servingEpisodeUrl = loaded.episodeUrl
            currentIndex = 0
            triedLinkIndices = emptySet()
            // Credit the source that actually served these
            // links (1.22.9): on the prefetch road the loader
            // never ran, so the caller's name still names the
            // previous episode's source.
            loaded.sourceName?.let { activeSourceName = it }
            mergeFallbackUsed = false
            hlsRetriedIndex = -1
            untypedRetriedIndex = -1
            showSourceOffer = false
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
            applyServerAudioIntent(vids[0], null)
            if (!localMode) {
                recordLinkList(vids, loaded.dropped, loaded.sourceName)
                // A dropped server / nearest-match choice
                // toasts only as simple "Playing X 1080p"
                // (owner, 1.22.27); the didn't-answer list
                // itself is in the Quality panel only. A
                // clean start toasts nothing.
                playerNote = if (
                    loaded.dropped.isNotEmpty() ||
                    intentDivergenceNote(vids, loaded.sourceName) != null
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
                playerChoice != ExternalPlayer.MODE_INTERNAL &&
                    !externalDecisionMade
            prepare(vids[0], 0L, !holdForExternal)
            loaded.commit?.invoke()
            // A retry replaced the link set: the old set's
            // proxy claim ends (first load replaces nothing).
            LocalProxyServers.releaseForLinks(replacedLinks)
            if (holdForExternal) {
                externalDecisionMade = true
                launchExternalPlayer(fromStart = true)
            }
        } catch (e: StageException) {
            if (generation != sourceGeneration) {
                // Superseded while resolving: the manual
                // pick owns the screen; no failover, no
                // error view, no Diagnostics row from the
                // stale load. (This guard used to sit
                // inside VideoResolver, where neither the
                // token nor LaunchedEffect exists.)
                settleSupersededResolve()
                return@LaunchedEffect
            }
            // The failure is saved with its full detail (1.1.9) —
            // the view shows the plain reason only.
            com.xanyme.app.data.Diagnostics.record(
                db, activeSourceName ?: "Unknown source", "", e.stage, e.reason, e.detail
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
            if (!localMode && !resolveFailoverUsed && nextSourceLoader != null) {
                resolveFailoverUsed = true
                failoverStarted = true
                tryNextSource()
            } else {
                loadError = e
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (generation != sourceGeneration) {
                settleSupersededResolve()
                return@LaunchedEffect
            }
            loadError = StageException("Loading videos", t.plainUserReason(), t.fullReason())
            com.xanyme.app.data.Diagnostics.record(
                db, activeSourceName ?: "Unknown source", "", "Loading videos", t
            )
        }
        if (!failoverStarted && generation == sourceGeneration) {
            finishResolve(generation)
            loading = false
        }
    }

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
        if (localMode ||
            !com.xanyme.app.data.UnlockHostMarker.doorBelongs(
                doorMediaId = door.mediaId,
                doorEpisodeUrl = door.episodeUrl,
                doorEpisodeNumber = door.episodeNumber,
                mediaId = mediaId,
                episodeNumber = episodeNumber,
                knownEpisodeUrls = setOf(
                    identityEpisodeUrl, servingEpisodeUrl
                ).filter { it.isNotBlank() }.toSet()
            )
        ) {
            return@LaunchedEffect
        }
        // Adopted beside its own source already playing
        // (Dub drain beside Sub): the door stands until
        // tapped; playing success must not clear it.
        unlockDoorBesidePlayback = isPlaying &&
            servingSourceId == door.sourceId
        unlockDoor = door
        playerNote = if (door.sessionDoor) {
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
        val door = unlockDoor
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
        unlockDoor = null
        unlockDoorBesidePlayback = false
        loadError = null
        streamError = null
        showSourceOffer = false
        playerNote = "Retrying ${door.sourceName}…"
        if (switchLoader != null) {
            switchSource(
                door.sourceId.toString(),
                force = true,
                fromUnlockRetry = true,
                unlockPreferredType = door.hosterType
                    .takeIf { it.isNotBlank() },
                unlockLanguage = door.hosterLanguage,
                unlockResolution = door.resolution
            )
        } else {
            retryTick++
        }
    }

    // Menus hide at 15 s (spec §3.7): an open panel left alone
    // closes itself; the episodes panel rides the same rule.
    LaunchedEffect(
        settingsOpen, episodesOpen, sourcesOpen,
        controlsTick, panelActivityTick
    ) {
        if (settingsOpen || episodesOpen || sourcesOpen) {
            delay(15_000)
            settingsOpen = false
            episodesOpen = false
            sourcesOpen = false
        }
    }

    // Episodes panel opens on the playing episode's block
    // (1.22.8): sync on every open, so the current row —
    // the panel's focus claimant — is always composed.
    LaunchedEffect(episodesOpen) {
        if (episodesOpen) {
            episodeRange = episodeRangeFor(
                episodeNumbers, episodeNumber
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
        isPlaying, activeSourceKeyState, servingSourceId
    ) {
        if (!isPlaying) return@LaunchedEffect
        // That source is playing successfully now: its
        // Unlock door is spent — tapping it would clear
        // a clearance that just proved itself (reviewer
        // P1). Serving identity, not the pick key: an
        // Auto play's key names no source. A door
        // adopted beside this source's already-working
        // playback (Dub drain beside Sub) is the
        // exception: it stands until tapped.
        if (!unlockDoorBesidePlayback &&
            servingSourceId != 0L &&
            unlockDoor?.sourceId == servingSourceId
        ) {
            unlockDoor = null
        }
        val sid = activeSourceKeyState?.toLongOrNull()
            ?: return@LaunchedEffect
        scope.launch {
            com.xanyme.app.data.SourceHealth.markPlayedWorking(
                sid, activeSourceName ?: "Source", db
            )
        }
    }

    LaunchedEffect(isPlaying) {
        if (!isPlaying || prefetchLaunched) return@LaunchedEffect
        val nl = nextLoader ?: return@LaunchedEffect
        val nk = nextPrefetchKey ?: return@LaunchedEffect
        prefetchLaunched = true
        scope.launch {
            try {
                val prefetched = nl()
                if (prefetched.videos.isNotEmpty()) {
                    // Prefetch ranks by the show's intent too;
                    // Stage 2 re-ranks on arrival regardless.
                    NextLinkHolder.put(
                        nk,
                        prefetched.copy(
                            videos = rankedLinks(
                                prefetched.videos,
                                prefetched.sourceName
                            )
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                com.xanyme.app.data.Diagnostics.record(
                    db, activeSourceName ?: "Unknown source", "", "Prefetching the next episode",
                    "Next-episode prefetch didn't finish; the next episode will load when it's opened.",
                    t.fullReason()
                )
            }
        }
    }

    // Controls auto-hide while playing (DESIGN-V1 Player: 5s);
    // they stay while paused, buffering or choosing in a menu.
    LaunchedEffect(
        controlsVisible, isPlaying, settingsOpen, sourcesOpen,
        episodesOpen, controlsTick,
        com.xanyme.app.ui.theme.AppearanceStore.controlsAutoHideSec
    ) {
        if (controlsVisible && isPlaying && !settingsOpen && !sourcesOpen &&
            !episodesOpen
        ) {
            delay(
                com.xanyme.app.ui.theme.AppearanceStore
                    .controlsAutoHideSec * 1000L
            )
            controlsVisible = false
        }
    }
    LaunchedEffect(seekNoteTick) {
        if (seekNoteTick > 0) {
            delay(1400)
            seekNote = null
        }
    }

    // The failover note (1.1.7) fades on its own.
    LaunchedEffect(playerNote) {
        if (playerNote != null) {
            delay(3500)
            playerNote = null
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
    val subtitleCoverUp = subtitleNotesBlocked()
    LaunchedEffect(pendingSubtitleNote, subtitleCoverUp) {
        val pending = pendingSubtitleNote ?: return@LaunchedEffect
        if (subtitleCoverUp) return@LaunchedEffect
        pendingSubtitleNote = null
        val (key, text) = pending
        val link = videos.getOrNull(currentIndex)
        val stillTrue = subPref != "off" &&
            (link == null ||
                currentEffectiveSubType(link, tracks) != "hard") &&
            when {
                key.startsWith("nosub:") ->
                    playerTextTracks(tracks).isEmpty()
                key.startsWith("dead:") ->
                    cueSeenTrackKey !=
                        key.removePrefix("dead:")
                else -> true
            }
        if (stillTrue) {
            playerNote = text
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
            val livePos =
                exoPlayer.currentPosition.coerceAtLeast(0L)
            if (exoPlayer.isPlaying &&
                livePos > carriedPlaceMs
            ) {
                carriedPlaceMs = livePos
            }
            // Paused display is the LIVE place (P0):
            // the carried place shows only while the
            // stream is still buffering toward it —
            // a deliberate seek back while paused
            // must read where the viewer put it.
            positionMs = if (
                carriedPlaceMs > livePos + 2_000L &&
                !exoPlayer.isPlaying &&
                (buffering || loading)
            ) {
                carriedPlaceMs
            } else {
                livePos
            }
            bufferedMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
            ticks++
            if (ticks % 10 == 0 && exoPlayer.isPlaying) {
                persist(positionMs, durationMs)
            }
            // Stall watchdog (1.17.3): progress is the
            // position MOVING while the player should be
            // playing — playWhenReady set, not ended or
            // idle, no error up, no resolve in flight, no
            // resume choice holding playback. Anything else
            // (paused, ended, held) resets the clock, so
            // the watchdog can only fire on a stream that
            // owes the viewer motion and gives none.
            val shouldBePlaying = exoPlayer.playWhenReady &&
                exoPlayer.playbackState != Player.STATE_ENDED &&
                exoPlayer.playbackState != Player.STATE_IDLE &&
                streamError == null && !loading && resumePrompt == null &&
                videos.isNotEmpty()
            val nowMs = android.os.SystemClock.elapsedRealtime()
            when {
                !shouldBePlaying -> {
                    stallLastPositionMs = positionMs
                    stallLastAdvanceAtMs = nowMs
                    stallFired = false
                }
                stallLastPositionMs < 0L -> {
                    stallLastPositionMs = positionMs
                    stallLastAdvanceAtMs = nowMs
                }
                kotlin.math.abs(positionMs - stallLastPositionMs) > 250L -> {
                    stallLastPositionMs = positionMs
                    stallLastAdvanceAtMs = nowMs
                    stallFired = false
                }
                !stallFired && nowMs - stallLastAdvanceAtMs >= STALL_THRESHOLD_MS -> {
                    stallFired = true
                    handleStall()
                }
            }
            // Tracks-ready settle (reviewer P1): empty
            // groups become settled-empty only after the
            // playing settle window.
            checkTracksSettle()
            // Cue heal (row 128): selected-but-dead text
            // track check, same half-second heartbeat.
            checkSubtitleCueHeal()
            // No-subtitle note (1.22.16): zero text tracks
            // after the settle window, same heartbeat.
            checkNoSubtitleNote()
        }
    }

    fun fmt(ms: Long): String {
        if (ms <= 0) return "0:00"
        val s = (ms / 1000).toInt()
        val m = s / 60
        val sec = s % 60
        return "%d:%02d".format(m, sec)
    }

    // Sleep timer (1.16.0): the settings panel speaks in
    // selections — 0 = Off, >0 = minutes, -1 = end of episode —
    // and the chrome speaks in one line of text. A duration pick
    // sets a fresh absolute end time (re-picking resets the
    // clock); Off clears both shapes in one press.
    val sleepSelection = when {
        sleepAtEpisodeEnd -> -1
        sleepEndAtMs != null -> sleepMinutes
        else -> 0
    }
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
    val sleepLabel = when {
        sleepAtEpisodeEnd -> "Sleep at end of episode"
        sleepEndAtMs != null -> sleepRemainingMin?.let { "Sleep in $it min" } ?: "Sleep timer on"
        else -> null
    }

    // Track sheet data (1.1.6) — derived from the stream's REAL
    // track list plus the current link's separate audio files.
    // Nothing is offered that is not actually there.
    val currentLink = videos.getOrNull(currentIndex)
    // The playing server's effective type (the one type
    // truth): summary, panel note, hard suppression and
    // the player note / Diagnostics all read this
    // derivation. Local files have no server type — the
    // panel keeps its "local" token for them.
    val currentEffectiveType = if (localMode) {
        ""
    } else {
        currentLink?.let { currentEffectiveSubType(it, tracks) }
            ?: ""
    }
    // Tracks ready (reviewer P1): groups reported, or the
    // empty-groups settle elapsed for THIS link. A bare
    // non-null Tracks with no groups is not evidence of
    // an empty subtitle list.
    val currentTracksKey = currentLink?.let {
        "$mediaId:$episodeNumber|${it.url}#$currentIndex"
    }
    val tracksReady = tracks?.groups?.isNotEmpty() == true ||
        (currentTracksKey != null &&
            tracksSettledLinkKey == currentTracksKey)
    // 1.22.4: one row per subtitle choice. Streams often carry
    // the same language in several groups/renditions, which
    // listed "English" two/three times (owner proof). Dedupe
    // by label, keeping the selected track when one is.
    val subtitleOptions = dedupeSubtitleOptions(
        tracks?.groups
            ?.filter { it.type == C.TRACK_TYPE_TEXT }
            ?.flatMapIndexed { gi, g ->
                (0 until g.length)
                    .filter { g.isTrackSupported(it) }
                    .map { i ->
                        val format = g.getTrackFormat(i)
                        TrackOption(
                            subtitleTrackLabel(format), g.isTrackSelected(i),
                            g, i, format, key = "sub:$gi:$i:${format.id ?: ""}"
                        )
                    }
            } ?: emptyList()
    )
    // While a separate audio file is merged in, IT is the audio —
    // listing the embedded tracks would just describe that same
    // file back, so the embedded list only shows for native audio.
    val embeddedAudioOptions = if (audioPick >= 0) {
        emptyList()
    } else {
        dedupeTrackOptions(
            tracks?.groups
                ?.filter { it.type == C.TRACK_TYPE_AUDIO }
                ?.flatMapIndexed { gi, g ->
                    (0 until g.length)
                        .filter { g.isTrackSupported(it) }
                        .map { i ->
                            val format = g.getTrackFormat(i)
                            TrackOption(
                                audioTrackLabel(format), g.isTrackSelected(i),
                                g, i, format, key = "aud:$gi:$i:${format.id ?: ""}"
                            )
                        }
                } ?: emptyList()
        )
    }
    // External audio: dedupe only the exact same file (same
    // URL); same-language distinct files stay, disambiguated.
    val externalAudioOptions = run {
        val all = currentLink?.audioUrls?.mapIndexed { idx, entry ->
            TrackOption(
                label = separateAudioLabel(entry.first),
                selected = audioPick == idx,
                externalAudioIndex = idx,
                key = "ext:$idx:${entry.first}"
            ) to entry.second
        } ?: emptyList()
        // One row per language (1.22.41): same-language
        // separate files are one choice, selected wins.
        all.groupBy { (option, url) ->
            canonicalLanguageName(option.label)?.lowercase()
                ?: url
        }.values.map { dupes ->
            (dupes.firstOrNull { it.first.selected }
                ?: dupes.first()).first
        }
    }
    // Resolution variants of the playing stream (Quality
    // panel): from Media3's track list only — no extra
    // fetch for any server, playing or not.
    val variantOptions = videoVariantOptions(
        tracks, variantManualHeight
    )
    // Re-apply a remembered manual height once per link,
    // when the new stream's variants land. Single-variant
    // streams need no override (nothing to pin); the key
    // is only claimed once a real choice existed, so a
    // late-arriving variant list still gets its pick.
    LaunchedEffect(tracks, currentIndex, variantManualHeight) {
        if (variantManualHeight <= 0) return@LaunchedEffect
        val linkKey = currentTracksKey
            ?: return@LaunchedEffect
        if (appliedVariantLinkKey == linkKey) {
            return@LaunchedEffect
        }
        val options = videoVariantOptions(
            tracks, variantManualHeight
        )
        if (options.size <= 1) return@LaunchedEffect
        val target = options.firstOrNull { it.selected }
            ?: return@LaunchedEffect
        val group = target.group ?: return@LaunchedEffect
        appliedVariantLinkKey = linkKey
        exoPlayer.trackSelectionParameters =
            exoPlayer.trackSelectionParameters.buildUpon()
                .setOverrideForType(
                    TrackSelectionOverride(
                        group.mediaTrackGroup,
                        listOf(target.trackIndex)
                    )
                )
                .build()
    }
    val audioOptions = buildList {
        if (currentLink?.audioUrls?.isNotEmpty() == true) {
            // One row per language (reviewer fix):
            // embedded rows ARE the video's own audio,
            // so no synthetic Original row beside them;
            // Original appears only while a separate
            // file is merged in (embedded list hidden)
            // as the way back. A separate file whose
            // language the stream already carries
            // embedded is the same choice — the
            // in-stream track wins, no twin row.
            if (audioPick >= 0) {
                add(
                    TrackOption(
                        label = "Original audio (in the video)",
                        selected = false,
                        externalAudioIndex = -1,
                        key = "ext:-1:original"
                    )
                )
            }
            val embeddedLangs = embeddedAudioOptions
                .mapNotNull { option ->
                    canonicalLanguageName(
                        option.format?.language
                    ) ?: canonicalLanguageName(
                        option.format?.label
                    )
                }.map { it.lowercase() }.toSet()
            addAll(
                externalAudioOptions.filter { option ->
                    val lang = canonicalLanguageName(
                        option.label
                    )?.lowercase()
                    lang == null || lang !in embeddedLangs ||
                        option.selected
                }
            )
        }
        addAll(embeddedAudioOptions)
    }

    // The settings sheet's two summary rows (study A12, 1.1.9):
    // "Audio — {what's playing}" and "Subtitles — {what's chosen}",
    // each naming its current value before it is opened.
    val currentAudioLabel = when {
        audioPick >= 0 -> externalAudioOptions
            .firstOrNull { it.externalAudioIndex == audioPick }?.label
            ?: "Separate audio file"
        else -> embeddedAudioOptions.firstOrNull { it.selected }?.label
            ?: currentLink?.audioUrls?.singleOrNull()?.first
                ?.takeIf { it.isNotBlank() }
            ?: if (currentLink?.audioUrls?.isNotEmpty() == true) {
                "Audio track"
            } else if (tracksReady && embeddedAudioOptions.size == 1) {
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
    val currentSubLabel = when {
        currentEffectiveType == "hard" -> "Hard subs (in video)"
        subPref == "off" -> "Off"
        tracksReady && subtitleOptions.isEmpty() ->
            "None in this stream"
        subPref == "auto" -> subtitleOptions
            .firstOrNull { it.selected }?.label
            ?.let { "Auto · $it" }
            ?: if (subtitleOptions.isEmpty()) {
                "Auto"
            } else {
                "Auto · none selected"
            }
        else -> subtitleOptions.firstOrNull { it.selected }?.label
            ?: if (tracksReady) {
                "Auto (chosen track not in this source)"
            } else {
                "Chosen track"
            }
    }

    // Effective quality types (1.22.11, row 98): parsed
    // type, else the link's own files, else — current
    // link only — the embedded tracks this stream
    // reported, else the remembered type for this
    // source+server. Embedded evidence is read only while
    // the video's OWN audio plays (audioPick < 0): a
    // merged separate dub file would otherwise "prove"
    // Dub for a soft-sub server.
    val embeddedAudioLangs = if (audioPick < 0) {
        tracks?.groups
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
    val qualityTypes = videos.mapIndexed { idx, link ->
        effectiveSubType(
            link = link,
            embeddedTextTracks = idx == currentIndex &&
                audioPick < 0 && subtitleOptions.isNotEmpty(),
            embeddedAudioLangs = if (idx == currentIndex) {
                embeddedAudioLangs
            } else {
                emptyList()
            },
            remembered = rememberedQualityTypes[
                qualityTypeMemoryKey(
                    activeSourceName, link.quality, link.url
                )
            ] ?: ""
        )
    }
    // Learn from embedded proof (row 98): when the playing
    // link's type was unknown to the source's words but
    // its own tracks proved it, remember it for this
    // source+server. Never from a manual pick.
    val currentQualityType = qualityTypes.getOrNull(currentIndex)
    LaunchedEffect(
        currentQualityType, currentLink?.quality,
        activeSourceName, currentIndex
    ) {
        val link = currentLink ?: return@LaunchedEffect
        val type = currentQualityType ?: return@LaunchedEffect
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
        // unstated learns the proved type for its own row.
        playbackIntent?.takeIf { intent ->
            intent.type.isEmpty() &&
                intent.server.isNotBlank() &&
                intent.server.equals(
                    videoLinkServerName(link, type),
                    ignoreCase = true
                ) &&
                intent.resolution == videoLinkResolution(link)
        }?.let { persistPlaybackIntent(it.copy(type = type)) }
        val key = qualityTypeMemoryKey(
            activeSourceName, link.quality, link.url
        )
        if (rememberedQualityTypes[key] == type) {
            return@LaunchedEffect
        }
        val updated = (rememberedQualityTypes + (key to type))
            .entries.toList().takeLast(200)
            .associate { it.key to it.value }
        rememberedQualityTypes = updated
        prefs.edit()
            .putString(
                "player_quality_type_memory",
                encodeQualityTypeMemory(updated)
            )
            .apply()
    }

    /**
     * Resolution pick from the Quality panel: [height] 0 =
     * Auto (clear the video override; adaptive best, the
     * default), else pin that variant of the playing
     * stream. Audio/text overrides are untouched
     * (setOverrideForType replaces only the video type),
     * so hard/soft/dub and Dub intent ride through. The
     * height is remembered for later episodes/servers.
     */
    fun selectVariant(height: Int) {
        variantManualHeight = height.coerceAtLeast(0)
        prefs.edit()
            .putInt(
                "player_variant_height", variantManualHeight
            )
            .apply()
        if (height <= 0) {
            exoPlayer.trackSelectionParameters =
                exoPlayer.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .build()
            playerNote = "Quality: Auto (best for connection)"
            return
        }
        val target = videoVariantOptions(tracks, height)
            .firstOrNull { it.selected }
        val group = target?.group
        if (target == null || group == null) {
            // Variants not landed yet: the remembered
            // height applies when they do (effect above).
            playerNote =
                "Quality: ${variantLabel(height, 0)}"
            return
        }
        appliedVariantLinkKey = currentTracksKey
        exoPlayer.trackSelectionParameters =
            exoPlayer.trackSelectionParameters.buildUpon()
                .setOverrideForType(
                    TrackSelectionOverride(
                        group.mediaTrackGroup,
                        listOf(target.trackIndex)
                    )
                )
                .build()
        playerNote = "Quality: ${target.label}"
    }

    fun selectAudio(option: TrackOption) {
        // A deliberate Audio-menu pick outranks server-label
        // intent for the rest of this session (fresh-review
        // fix): Soft/Hard switch-back keeps it, a Dub pick
        // prefers its language. Any pending intent is done.
        manualAudioThisSession = true
        serverAudioIntent = null
        manualAudioLang = when {
            option.externalAudioIndex >= 0 -> currentLink
                ?.audioUrls?.map { it.first }
                ?.elementAtOrNull(option.externalAudioIndex)
            option.externalAudioIndex == -1 -> "orig"
            else -> option.format?.language ?: option.format?.label
        }
        // Existing manual Quality intent follows the audio
        // pick; an audio pick alone creates no intent.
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
                mergeFallbackUsed = false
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
                val group = option.group ?: return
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
        // Existing manual Quality intent follows the
        // subtitle pick (Off included).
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
        val mid = mediaId
        if (mid == null || mid <= 0 || localMode) {
            playerNote = "Download this episode from its show page."
            return
        }
        com.xanyme.app.data.DownloadEngine.enqueueAniList(
            context = context,
            mediaId = mid,
            title = title,
            coverUrl = coverUrl,
            episodeNumber = episodeNumber,
            episodeTitle = episodeLabel,
            preferredSourceId = activeSourceKeyState
        )
        playerNote = "Downloading $episodeLabel — see Downloads"
        settingsOpen = false
    }

    // Skip intervals, length-matched against the stream's real
    // duration (1.3.0, Part B): until the duration is known the
    // raw results match NOTHING — an unverifiable timestamp is
    // never acted on. The active interval is the one the play
    // head sits inside right now.
    val skipMatched = remember(skipRaw, durationMs) {
        if (durationMs > 0) {
            com.xanyme.app.data.SkipTimes.match(skipRaw, durationMs / 1000.0)
        } else {
            emptyList()
        }
    }
    // 1.17.1 (Defect 5 corrected): the pill serves the
    // OPENING and ENDING songs only — recap intervals stay
    // matched (the seek bar still marks them) but never
    // raise the pill; the owner's rule is Skip OP / Skip ED.
    val activeSkip = com.xanyme.app.data.SkipTimes.activeAt(
        skipMatched.filter { it.type != "recap" },
        positionMs / 1000.0
    )
    // When the pill's interval ends while the pill holds focus,
    // focus goes home to the seek bar — it never dies with the
    // pill (see skipPillFocused). 1.22.8 (row 78): the pill
    // only exists while the controls show, so the seek bar is
    // claimed only then; with controls hidden the anchor
    // already holds focus (anchorParked) and a claim here
    // would target a disposed seek bar.
    LaunchedEffect(activeSkip) {
        if (activeSkip != null) lastSkip = activeSkip
        if (activeSkip == null && skipPillFocused) {
            skipPillFocused = false
            if (controlsVisible) seekGate.claim()
        }
    }
    // Auto window: starts once per segment, exactly
    // 10 s of PLAYING time (fresh review: the old clock
    // ran while paused, and the awaited focus claim
    // stretched it to ~11.5 s), then the pill only rides
    // the controls. Focus guarantee is the separate
    // effect below; window end hands focus back to the
    // anchor so it never dies with the pill.
    val isPlayingNow by rememberUpdatedState(isPlaying)
    val controlsVisibleNow by rememberUpdatedState(controlsVisible)
    LaunchedEffect(activeSkip?.let { "${it.type}:${it.startSec}:${it.endSec}" }) {
        val iv = activeSkip
        if (iv == null) {
            skipAutoWindow = false
            skipWindowKey = null
            return@LaunchedEffect
        }
        val key = "${iv.type}:${iv.startSec}:${iv.endSec}"
        if (key == skipWindowKey) return@LaunchedEffect
        skipWindowKey = key
        if (autoSkipFor(iv.type)) return@LaunchedEffect
        skipAutoWindow = true
        var remainingMs = 10_000L
        var lastTick = android.os.SystemClock.uptimeMillis()
        while (remainingMs > 0L) {
            kotlinx.coroutines.delay(50L)
            val now = android.os.SystemClock.uptimeMillis()
            if (isPlayingNow) remainingMs -= (now - lastTick)
            lastTick = now
        }
        skipAutoWindow = false
        if (skipPillFocused && !controlsVisibleNow) {
            skipPillFocused = false
            if (isTv) controlsAnchorGate.claim()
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
        skipAutoWindow, controlsVisible, settingsOpen,
        sourcesOpen, episodesOpen, nextCardVisible, screenLocked
    ) {
        if (isTv && skipAutoWindow && !controlsVisible &&
            !screenLocked && !settingsOpen && !sourcesOpen &&
            !episodesOpen && !nextCardVisible &&
            !skipGate.isFocused
        ) {
            skipGate.claim(1_500L)
        }
    }
    // Auto-skip (Round 1): with the Settings switch on, entering
    // a matched opening/ending segment seeks straight to its end
    // — once per segment per episode open, only while actually
    // playing (a pause inside the segment is the viewer's), and
    // never touching focus: no pill is composed in this mode
    // (see the pill layer's visibility), so nothing can steal
    // or strand the remote. Off (the default), the manual pill
    // behaves exactly as shipped.
    var autoSkippedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(activeSkip, prefAutoSkipOp, prefAutoSkipEd, isPlaying) {
        val iv = activeSkip ?: return@LaunchedEffect
        if (!autoSkipFor(iv.type) || !isPlaying) return@LaunchedEffect
        val key = "${iv.type}:${iv.startSec}:${iv.endSec}"
        if (key in autoSkippedKeys) return@LaunchedEffect
        autoSkippedKeys = autoSkippedKeys + key
        // Landing pad + clamp in one place (SkipTimes.landingMs).
        val endMs = com.xanyme.app.data.SkipTimes.landingMs(iv, durationMs)
        exoPlayer.seekToSkipLanding(endMs)
        positionMs = endMs
        playerNote = when (iv.type) {
            "op", "mixed-op" -> "Skipped intro"
            "ed", "mixed-ed" -> "Skipped ending"
            else -> "Skipped"
        }
    }

    // Lights-down (Crunchyroll study A7, 1.1.9): the player comes
    // up FROM black — a 250 ms fade that runs concurrently with
    // buffering and never delays the first frame; it only covers
    // the surface while the stream spins up.
    var lightsUp by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { lightsUp = true }
    val lightsAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (lightsUp) 0f else 1f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 250),
        label = "lightsDown"
    )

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
    val chromeWanted = controlsVisible && !nextCardVisible && !screenLocked && !inPip && !loading && streamError == null && resumePrompt == null && !externalReturnAskOpen && !externalBounceOpen && !externalBounceOpen && externalMessage == null && externalPickerChoices == null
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
    val chromeWantedNow by rememberUpdatedState(chromeWanted)
    val settingsOpenNow by rememberUpdatedState(settingsOpen)
    val sourcesOpenNow by rememberUpdatedState(sourcesOpen)
    val episodesOpenNow by rememberUpdatedState(episodesOpen)
    val nextCardNow by rememberUpdatedState(nextCardVisible)
    val skipWindowNow by rememberUpdatedState(skipAutoWindow)
    val skipFocusedNow by rememberUpdatedState(skipPillFocused)
    val pillFocusedNow by rememberUpdatedState(tvPillFocused)
    LaunchedEffect(chromeWanted, settingsOpen, sourcesOpen, episodesOpen, isTv) {
        if (isTv && chromeWanted && !settingsOpen &&
            !sourcesOpen && !episodesOpen && !nextCardVisible &&
            // Key-wake during the skip window must not
            // steal focus off Skip (fresh review).
            !(skipAutoWindow && skipPillFocused)
        ) {
            // Verified + bounded retry (row 97): covers
            // EVERY panel close — settings (exit linger),
            // quality/audio/subs (settings sections),
            // episodes and sources (same-frame unmount) —
            // manual, Back and the 15 s auto-close alike,
            // because all of them flip these same flags.
            claimFocusVerified(seekGate) {
                chromeWantedNow && !settingsOpenNow &&
                    !sourcesOpenNow && !episodesOpenNow &&
                    !nextCardNow && !pillFocusedNow &&
                    !(skipWindowNow && skipFocusedNow)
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
    LaunchedEffect(chromeWanted) {
        if (!chromeWanted) tvPillFocused = false
    }
    LaunchedEffect(chromeWanted) {
        if (!chromeWanted && skipPillFocused && !skipAutoWindow) {
            skipPillFocused = false
            if (isTv && !settingsOpen && !sourcesOpen &&
                !episodesOpen && !nextCardVisible &&
                resumePrompt == null
            ) {
                controlsAnchorGate.claim()
            }
        }
    }
    var chromeMounted by remember { mutableStateOf(false) }
    LaunchedEffect(chromeWanted) {
        if (chromeWanted) {
            chromeMounted = true
        } else if (!isTv) {
            // Phone one-visibility truth (1.22.34): no
            // lingering invisible-but-tappable chrome —
            // Back/Source/Settings/transport show and
            // hide together with the tap, stable shape.
            chromeMounted = false
        } else {
            delay(240)
            chromeMounted = false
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
        targetValue = if (playerNote != null && !screenLocked &&
            !inPip && !loading && streamError == null &&
            resumePrompt == null &&
            !externalReturnAskOpen && !externalBounceOpen && externalMessage == null &&
            externalPickerChoices == null
        ) {
            1f
        } else {
            0f
        },
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 250,
            easing = M3EmphasizedDecelerate
        ),
        label = "playerNote"
    )
    val chromeProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (chromeWanted) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = if (chromeWanted) 300 else 200,
            easing = if (chromeWanted) M3EmphasizedDecelerate else M3EmphasizedAccelerate
        ),
        label = "playerChrome"
    )
    // The settings panel gets the same treatment: mounted for
    // its exit, sliding in from the end edge as it fades.
    var panelMounted by remember { mutableStateOf(false) }
    LaunchedEffect(settingsOpen) {
        if (settingsOpen) {
            panelMounted = true
        } else {
            delay(240)
            panelMounted = false
        }
    }
    val panelProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (settingsOpen) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = if (settingsOpen) 300 else 200,
            easing = if (settingsOpen) M3EmphasizedDecelerate else M3EmphasizedAccelerate
        ),
        label = "playerPanel"
    )

    if (loadError != null) {
        PlayerErrorView(
            stage = loadError!!.stage,
            reason = loadError!!.reason,
            onRetry = { retryTick++ },
            onBack = onBack,
            onOpenSources = onOpenSources,
            onOpenDiagnostics = onOpenDiagnostics,
            unlockDoorLabel = unlockDoor?.let { door ->
                if (door.sessionDoor) {
                    com.xanyme.app.data.UnlockHostMarker
                        .sessionDoorLabel(door.sourceName)
                } else {
                    com.xanyme.app.data.UnlockHostMarker
                        .doorLabel(door.host)
                }
            },
            onUnlockDoor = if (unlockDoor != null) {
                { openUnlockDoor() }
            } else {
                null
            }
        )
        return
    }

    PlayerRootBox(
        anchorGate = controlsAnchorGate,
        // Park focus on the anchor whenever nothing else should
        // hold it: the controls are hidden (the 5 s auto-hide has
        // disposed the focused seek bar) and no overlay is up.
        // 1.22.8 (row 78): no skip-interval term here any more.
        // The pill used to stay visible/focusable with controls
        // hidden, so the anchor yielded during a manual skip
        // interval; the pill now hides WITH the controls, so
        // the anchor parks (and takes focus off the exiting
        // pill) even inside an intro/outro.
        anchorParked = !controlsVisible && !skipAutoWindow && !screenLocked && !settingsOpen && !sourcesOpen && !episodesOpen &&
            !nextCardVisible &&
            // Buffering: the Back/Source door bar owns TV
            // focus (see claimDoor) — the anchor parking
            // here fought it and stranded the doors.
            !buffering &&
            resumePrompt == null && streamError == null,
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
            if (screenLocked) {
                // TV locked: OK is one of the two unlock keys
                // (Back is the other); it never pauses.
                unlockScreen()
            } else if (isTv) {
                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                controlsVisible = true
            } else {
                controlsVisible = !controlsVisible
            }
        },
        onMediaPlayPause = {
            if (!screenLocked) {
                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
            }
        },
        onMediaPlay = { if (!screenLocked) exoPlayer.play() },
        onMediaPause = { if (!screenLocked) exoPlayer.pause() },
        onBackKey = { handlePlayerBack() },
        onDirectionKey = { key ->
            // TV remote model (1.22.12, row 107), controls
            // HIDDEN only: Left/Right seek immediately
            // (repeat presses keep seeking, brief note,
            // controls stay hidden); Up/Down open controls
            // onto the seek bar. Panel open / card / resume
            // / locked / loading: NOT consumed here, so
            // Left/Right navigates the panel and never
            // seeks behind it.
            val hiddenSeekState = isTv && !controlsVisible &&
                !screenLocked && !settingsOpen && !sourcesOpen &&
                !episodesOpen && !nextCardVisible &&
                resumePrompt == null && !loading &&
                streamError == null &&
                !(skipAutoWindow && skipPillFocused)
            if (!hiddenSeekState) {
                false
            } else when (key) {
                Key.DirectionLeft, Key.DirectionRight -> {
                    val delta = skipAmountSec * 1000L *
                        if (key == Key.DirectionRight) 1 else -1
                    val target = (exoPlayer.currentPosition + delta)
                        .coerceIn(
                            0L,
                            if (durationMs > 0) durationMs
                            else Long.MAX_VALUE
                        )
                    exoPlayer.seekTo(target)
                    positionMs = target
                    seekNote = (if (delta > 0) "+" else "-") +
                        "${skipAmountSec}s  ${fmt(target)}"
                    seekNoteTick++
                    true
                }
                Key.DirectionUp, Key.DirectionDown -> {
                    controlsVisible = true
                    controlsTick++
                    scope.launch { seekGate.claim() }
                    true
                }
                else -> false
            }
        },
        onAnyKeyDown = {
            // Locked (1.22.9): every key but OK/Back does
            // nothing — no chrome wake, no countdown stop,
            // no auto-hide clock to restart.
            if (screenLocked) return@PlayerRootBox
            // Up Next card owns D-pad selection; keys do not
            // stop its countdown or wake the chrome under it.
            if (nextCardVisible) return@PlayerRootBox
            if (settingsOpen || sourcesOpen || episodesOpen) {
                panelActivityTick++
            }
            if (isTv) {
                controlsTick++
                // 1.22.2 CRITICAL focus fix: an arrow press
                // while the chrome is hidden wakes it. Focus
                // was parked on the full-screen root anchor,
                // whose bounds contain every control — D-pad
                // geometric search from it finds nothing in
                // any direction, so arrows did nothing and
                // only OK (pause) worked. Waking + the seek
                // claim below puts focus on a real control.
                if (!controlsVisible && !settingsOpen &&
                    !sourcesOpen && !episodesOpen
                ) {
                    controlsVisible = true
                }
            }
        }
    ) {
        // Artwork backdrop (1.5.0 — the owner's "background
        // fix"): PlayerCore has always received the episode's
        // coverUrl and never drawn it, so the player's
        // background was one flat void-black box — while the
        // stream loads, while it buffers, and in the FIT
        // letterbox bars, the screen was dead black. The
        // Material 3 player frame (ContentFrame) carries the
        // artwork as part of the frame; this layer is that: the
        // show's art, sized like the Home backdrop (1280x720),
        // centre-cropped, under a heavy scrim-role veil so it
        // reads as a tonal background and never competes with
        // the video. The video surface draws over it; where the
        // video doesn't reach, the art does.
        if (!coverUrl.isNullOrBlank()) {
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current)
                    .data(coverUrl)
                    .size(1280, 720)
                    .precision(coil.size.Precision.EXACT)
                    .memoryCacheKey("$coverUrl@1280x720")
                    .crossfade(false)
                    .build(),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.80f))
            )
        }
        if (loading) {
            // Stage message (1.22.44): what it is waiting
            // on, never silent Loading. A resolving stage
            // older than the clearance fast-bail reads as
            // verifying security — the host cannot see
            // inside a source's WebView check, so the
            // words say "may be", honestly.
            val resolveStage by ExtensionBridge.resolveStage
                .collectAsState()
            var verifying by remember(resolveStage) {
                mutableStateOf(false)
            }
            LaunchedEffect(resolveStage) {
                if (resolveStage?.startsWith("Resolving") == true) {
                    kotlinx.coroutines.delay(
                        com.xanyme.app.data.StreamWalkPolicy
                            .CLEARANCE_FAST_BAIL_MS
                    )
                    verifying = true
                }
            }
            val stageLine = when {
                verifying && resolveStage != null ->
                    com.xanyme.app.data.StreamWalkPolicy
                        .stageVerifying(
                            resolveStage!!
                                .removePrefix("Resolving ")
                                .removeSuffix("…")
                        )
                resolveStage != null -> resolveStage!!
                else -> "Loading…"
            }
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isTv) {
                    CircularProgressIndicator(
                        color = AccentStore.current.color,
                        modifier = Modifier.size(du(52f))
                    )
                    Text(
                        stageLine,
                        color = Color.White,
                        fontSize = su(16f),
                        modifier = Modifier.padding(top = du(14f))
                    )
                    Text(
                        if (title.isNotBlank()) title else episodeLabel,
                        color = Color(0xFFCCCCCC),
                        fontSize = su(14f),
                        modifier = Modifier.padding(top = du(6f))
                    )
                } else {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(stageLine, color = Color.White, modifier = Modifier.padding(top = 16.dp))
                    Text(
                        if (title.isNotBlank()) "$title — $episodeLabel" else episodeLabel,
                        color = Color(0xFFCCCCCC),
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        } else if (streamError != null) {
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
                    .then(if (isTv) Modifier.fillMaxWidth(0.78f) else Modifier.fillMaxWidth())
                    .padding(horizontal = sidePad, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Couldn't play this episode.",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                )
                Text(
                    "Playing the stream",
                    color = Color(0xFFCCCCCC),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 12.dp)
                )
                Text(
                    streamError!!,
                    color = Color.White,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    "The full details of this failure are saved in Settings → Diagnostics.",
                    color = Color(0xFFCCCCCC),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                unlockDoor?.let { door ->
                    // Same door, own row, first focus —
                    // as on the load-error view.
                    Row(modifier = Modifier.padding(top = 24.dp)) {
                        Button(
                            onClick = { openUnlockDoor() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .tvClaimFocusUntilDelivered(isTv)
                                .tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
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
                Row(
                    modifier = Modifier.padding(
                        top = if (unlockDoor != null) 12.dp else 24.dp
                    )
                ) {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) { Text("Back", color = Color.White) }
                    Spacer(modifier = Modifier.padding(8.dp))
                    Button(
                        onClick = {
                            val link = videos.getOrNull(currentIndex)
                            if (link != null) {
                                hlsRetriedIndex = -1
                                untypedRetriedIndex = -1
                                streamError = null
                                prepare(link, positionMs, true)
                            } else {
                                retryTick++
                            }
                        },
                        // When no source switch is on offer, Retry
                        // is where a remote user lands (1.2.0 sweep:
                        // this view previously composed with NO
                        // initial focus at all).
                        modifier = Modifier
                            .then(
                                if (!showSourceOffer &&
                                    unlockDoor == null
                                ) {
                                    // 1.17.1 (Defect 5): claim until
                                    // delivered, as in PlayerErrorView.
                                    // The Unlock door claims
                                    // first when present.
                                    Modifier.tvClaimFocusUntilDelivered(isTv)
                                } else {
                                    Modifier
                                }
                            )
                            .tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) { Text("Retry") }
                    if (showSourceOffer) {
                        Spacer(modifier = Modifier.padding(8.dp))
                        Button(
                            onClick = { tryNextSource() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .then(
                                    if (unlockDoor == null) {
                                        Modifier.tvClaimFocusUntilDelivered(isTv)
                                    } else {
                                        Modifier
                                    }
                                )
                                .tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                        ) { Text("Try another source", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                    }
                    Spacer(modifier = Modifier.padding(8.dp))
                    OutlinedButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) { Text("See Diagnostics", color = Color.White) }
                }
            }
        } else {
            // ONE bottom-offset budget (1.22.15, row 127):
            // the animated TOTAL fraction of view height,
            // controls up or down (Raised 12%→14%, capped
            // 15%). The old base fraction PLUS a dp chrome
            // lift stacked to the middle of the video.
            // Phone chrome floor (reviewer P2): the budget
            // needs the view height to turn the fixed 92dp
            // bar clearance into a fraction on short
            // landscape; configuration height is the
            // fullscreen player height. TV ignores it.
            val subViewHeightDp = androidx.compose.ui.platform
                .LocalConfiguration.current.screenHeightDp.toFloat()
            val subBottomFraction by androidx.compose.animation.core
                .animateFloatAsState(
                    targetValue = PlayerPrefs
                        .subtitleBottomBudgetFraction(
                            subPos, chromeWanted,
                            subViewHeightDp, isTv
                        ),
                    animationSpec = androidx.compose.animation.core
                        .tween(durationMillis = 220),
                    label = "subBottomBudget"
                )
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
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
                        resizeMode = PlayerPrefs.resizeMode(resizePref)
                        // The shutter (what the surface shows
                        // before the first frame and between
                        // items) is the theme's black explicitly,
                        // never a library-default grey flash
                        // (1.5.0 background fix).
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { view ->
                    // The C-B7 decoder retry swaps the player
                    // instance; the view must follow the swap or it
                    // keeps showing the released first instance.
                    if (view.player !== exoPlayer) view.player = exoPlayer
                    // The viewer's resize + caption choices apply
                    // live, at the persisted text size and the
                    // one bottom-offset budget (row 127).
                    view.resizeMode = PlayerPrefs.resizeMode(resizePref)
                    subtitleViewRef = view.subtitleView
                    view.subtitleView?.apply {
                        // 1.22.2: embedded (ASS) font sizes /
                        // positioning overrode the viewer's
                        // position setting — cues pinned to
                        // the bottom edge, second line cut.
                        // The viewer's offset now always wins;
                        // plain white on a translucent black
                        // backing reads on any scene.
                        // Embedded font SIZES stay (owner:
                        // size is okay); embedded styles /
                        // positioning go, so cues cannot pin
                        // themselves to the bottom edge past
                        // the viewer's offset setting.
                        setApplyEmbeddedStyles(false)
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
                                    subStore.subtitleBgAlpha(), 0, 0, 0
                                ),
                                android.graphics.Color.TRANSPARENT,
                                when (
                                    com.xanyme.app.ui.theme
                                        .AppearanceStore.subtitleEdge
                                ) {
                                    1 -> androidx.media3.ui
                                        .CaptionStyleCompat.EDGE_TYPE_NONE
                                    2 -> androidx.media3.ui
                                        .CaptionStyleCompat
                                        .EDGE_TYPE_DROP_SHADOW
                                    else -> androidx.media3.ui
                                        .CaptionStyleCompat.EDGE_TYPE_OUTLINE
                                },
                                android.graphics.Color.BLACK,
                                null
                            )
                        )
                        // 1.22.2: bottomPaddingFraction only
                        // applies to UNPOSITIONED cues — ASS
                        // cues with their own line position
                        // pinned to the edge past it. Inset
                        // the whole SubtitleView by bottom
                        // padding instead: positioned and
                        // plain cues both land inside the
                        // safe frame. Size ladder unchanged.
                        setBottomPaddingFraction(0f)
                        // The budget IS the padding (row 127):
                        // chrome up replaces the base offset
                        // inside the same 12-15% total, both
                        // faces — nothing stacks on top.
                        val bottomFrac = subBottomFraction
                        post {
                            setPadding(
                                0, 0, 0,
                                (height * bottomFrac).toInt()
                            )
                        }
                        setFractionalTextSize(PlayerPrefs.subtitleTextSizeFraction(subSize))
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            if (buffering) {
                if (isTv) {
                    CircularProgressIndicator(
                        color = AccentStore.current.color,
                        strokeWidth = du(3f),
                        modifier = Modifier.align(Alignment.Center).size(du(48f))
                    )
                } else {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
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
        if (!isTv && streamError == null && !screenLocked &&
            !settingsOpen && !sourcesOpen && !episodesOpen &&
            !nextCardVisible && resumePrompt == null
        ) {
            PlayerGestureOverlay(
                onTap = { controlsVisible = !controlsVisible },
                onDoubleTapSeek = { forward ->
                    if (loading) {
                        controlsVisible = true
                    } else {
                        val delta = skipAmountSec * 1000L *
                            if (forward) 1 else -1
                        val target = (positionMs + delta)
                            .coerceIn(
                                0L,
                                if (durationMs > 0) durationMs
                                else Long.MAX_VALUE
                            )
                        exoPlayer.seekTo(target)
                        positionMs = target
                        controlsVisible = true
                    }
                },
                onHoldBoost = { boosting ->
                    exoPlayer.setPlaybackSpeed(if (boosting) 2f else speed)
                }
            )
        }

        // Source-switch spinner (1.17.0): the existing loading
        // affordance over the STILL-PLAYING picture — the switch
        // never tears the current stream down while it resolves.
        if (sourceSwitching && !loading) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.Center)
            ) {
                if (isTv) {
                    CircularProgressIndicator(
                        color = AccentStore.current.color,
                        strokeWidth = du(3f),
                        modifier = Modifier.size(du(48f))
                    )
                } else {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                switchingTargetName?.let { target ->
                    Text(
                        "Switching to $target…",
                        color = Color.White,
                        fontSize = if (isTv) su(16f) else 15.sp,
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .clip(
                                androidx.compose.foundation.shape
                                    .RoundedCornerShape(16.dp)
                            )
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Resume choice — shown before playback starts when this
        // episode has a saved position. Two big focusable choices;
        // Resume takes first focus on TV.
        resumePrompt?.let { saved ->
            BackHandler { onBack() }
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
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(56.dp)
                            // 1.17.1 (Item 8): retrying claim —
                            // this prompt is the first thing the
                            // player shows; a lost single-shot
                            // race left the remote nowhere.
                            .then(if (isTv) Modifier.tvClaimFocusUntilDelivered(true) else Modifier)
                            .tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), focusedScale = 1.05f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text("Resume from ${fmt(saved.positionMs)}", fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            startAtMs = 0L
                            resumePrompt = null
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        modifier = Modifier.height(56.dp).tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), focusedScale = 1.05f)
                    ) {
                        Text("Start over", fontSize = 18.sp, color = Color.White)
                    }
                    TextButton(shape = RoundedCornerShape(12.dp), onClick = onBack) {
                        Text("Back", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
                    }
                }
            }
        }

        // External player: came back with no reported place
        // after a real watch. Ask — never guess watched.
        if (externalReturnAskOpen) {
            ExternalPlayerDialog(
                isTv = isTv,
                title = if (title.isNotBlank()) {
                    "$title — $episodeLabel"
                } else {
                    episodeLabel
                },
                message = "The other player didn't tell " +
                    "Xanyme where you stopped. Did you finish " +
                    "this episode?",
                primaryLabel = "Yes — mark watched",
                onPrimary = {
                    externalReturnAskOpen = false
                    scope.launch { markWatchedFromExternal() }
                    playerNote = "Marked watched."
                    controlsVisible = true
                },
                secondaryLabel = "Not yet",
                onSecondary = {
                    externalReturnAskOpen = false
                    playerNote = "Your saved place was kept. " +
                        "Press play to continue here."
                    controlsVisible = true
                },
                onBack = {
                    externalReturnAskOpen = false
                    controlsVisible = true
                }
            )
        }

        // External player: the handoff cannot happen (HLS
        // download, no player app, unshareable file). Plain
        // message, then play here — never a dead screen.
        externalMessage?.let { message ->
            ExternalPlayerDialog(
                isTv = isTv,
                title = if (title.isNotBlank()) {
                    "$title — $episodeLabel"
                } else {
                    episodeLabel
                },
                message = message,
                primaryLabel = if (externalMessagePlaysInternal) {
                    "Play in Xanyme"
                } else {
                    "OK"
                },
                onPrimary = {
                    externalMessage = null
                    controlsVisible = true
                    if (externalMessagePlaysInternal) {
                        exoPlayer.play()
                    }
                },
                secondaryLabel = null,
                onSecondary = null,
                onBack = {
                    externalMessage = null
                    controlsVisible = true
                    if (externalMessagePlaysInternal) {
                        exoPlayer.play()
                    }
                }
            )
        }

        // TV player picker (row 192): Xanyme's own D-pad
        // list instead of the system chooser. A pick opens
        // exactly that player; Back / "Watch in Xanyme"
        // cancels with no error and no auto-play.
        externalPickerChoices?.let { choices ->
            ExternalPlayerPickerDialog(
                choices = choices,
                isTv = isTv,
                isHls = externalPickerIsHls,
                onPick = { choice ->
                    externalPickerChoices = null
                    val pendingLink = externalPendingLink
                    externalPendingLink = null
                    if (pendingLink != null) {
                        playerNote =
                            "Preparing for the other player…"
                        // Prepare for THIS player; remembering
                        // follows the mode rules decided at
                        // picker open (Ask/bounce picks never
                        // overwrite the remembered player).
                        prepareAndLaunchExternal(
                            choice = choice,
                            rememberPick =
                                externalPendingRememberPick,
                            link = pendingLink,
                            displayTitle = externalPendingTitle,
                            subLang = externalPendingSubLang,
                            resumeMs = externalPendingResumeMs,
                            playsInternal =
                                externalPendingPlaysInternal,
                            sourceKey = externalPendingSourceKey
                        )
                    }
                },
                onCancel = { cancelExternalPicker() }
            )
        }

        // Quick bounce: the other player came back in under
        // 5 s with no place — it did not play. Plain
        // fallback: play here in Xanyme, or choose another
        // player for this source (remembered player kept).
        if (externalBounceOpen) {
            ExternalPlayerDialog(
                isTv = isTv,
                title = if (title.isNotBlank()) {
                    "$title — $episodeLabel"
                } else {
                    episodeLabel
                },
                message = (externalLaunchedLabel
                    ?.let { "$it came back without playing. " }
                    ?: "The other player came back without " +
                    "playing. ") +
                    "Your place is kept. Play here in Xanyme, " +
                    "or choose another player for this " +
                    "source. Your remembered player is kept.",
                primaryLabel = "Play in Xanyme",
                onPrimary = {
                    externalBounceOpen = false
                    controlsVisible = true
                    exoPlayer.play()
                },
                secondaryLabel = "Choose another player",
                onSecondary = {
                    externalBounceOpen = false
                    launchExternalPlayer(
                        fromStart = false,
                        forcePicker = true,
                        resumeOverrideMs =
                            externalBounceResumeMs
                    )
                },
                onBack = {
                    externalBounceOpen = false
                    controlsVisible = true
                }
            )
        }

        // Prev/Next live IN the phone bottom bar now
        // (1.22.11): no floating corner row to overlap
        // Skip or the note.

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
        if (isTv) {
            TvPlayerChrome(
                visible = chromeWanted,
                scrim = {
                    // The paused centre mark rides the scrim
                    // slot: it is the TV chrome's play glyph, and
                    // its swap as play state flips goes through
                    // TvSwap (scale-and-fade) instead of snapping.
                    TvSwap(state = !isPlaying && !buffering) { paused ->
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
                        title = title,
                        episodeLabel = episodeLabel,
                        isFillerEpisode = isFillerEpisode,
                        sleepLabel = sleepLabel,
                        seekGate = seekGate,
                        topRowRequester = topRowRequester,
                        speedLabel = speedChipLabel(speed),
                        fitLabel = fitChipLabel(resizePref),
                        onLock = { lockScreen() },
                        onCycleFit = { cycleFit() },
                        onCycleSpeed = { cycleSpeed() },
                        // 1.22.10 consolidation: Settings /
                        // Source / Previous live in the top
                        // row; bottom keeps Play, Episodes,
                        // Audio, Subs, Quality, Next only.
                        onSettings = {
                            settingsSection = null
                            settingsOpen = true
                        },
                        // Source changer always visible in
                        // the TV player when a switcher exists
                        // (1.22.11) — even with one source,
                        // where the panel says so plainly.
                        // Labelled "Source: name" so the door
                        // reads as a changer, not a title.
                        sourceLabel = if (switchLoader != null &&
                            sourceOptions.isNotEmpty()
                        ) {
                            // Auto names its WINNER (reviewer
                            // P2): "Source: Auto · AnimeX",
                            // never a bare "Source" that hides
                            // who is actually serving.
                            when {
                                activeSourceKeyState == "auto" ->
                                    if (activeSourceName.isNullOrBlank()) {
                                        "Source: Auto"
                                    } else {
                                        "Source: Auto · $activeSourceName"
                                    }
                                else -> {
                                    val activeName =
                                        sourceOptions.firstOrNull {
                                            it.key == activeSourceKeyState
                                        }?.name ?: activeSourceName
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
                        onSource = if (switchLoader != null &&
                            sourceOptions.isNotEmpty()
                        ) {
                            { sourcesOpen = true }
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
                        onPrevEpisode = onPrev,
                        onPillRowFocusChanged = { tvPillFocused = it }
                    )
                },
                bottom = {
                    TvChromeBottomBar(
                        positionMs = positionMs,
                        durationMs = durationMs,
                        bufferedMs = bufferedMs,
                        seekGate = seekGate,
                        topRowRequester = topRowRequester,
                        onPillRowFocusChanged = { tvPillFocused = it },
                        // 1.17.9: transport wiring — the
                        // Pause/Play pill and the seek bar's
                        // setting-driven step.
                        isPlaying = isPlaying,
                        skipAmountSec = skipAmountSec,
                        onTogglePlayPause = {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        },
                        onSeekBy = { delta ->
                            val target = (positionMs + delta)
                                .coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        },
                        onEpisodes = { episodesOpen = true },
                        // 1.22.6: separate direct doors — Audio
                        // opens Audio only, Subtitles only,
                        // Quality only; Settings gear = full list.
                        onAudio = { settingsSection = "audio"; settingsOpen = true },
                        onSubtitles = { settingsSection = "subs"; settingsOpen = true },
                        onQuality = { settingsSection = "quality"; settingsOpen = true },
                        onExternal = { openExternalPlayer() },
                        externalPreparing = externalPreparing,
                        // Skip reach (1.22.11, row 99): seek
                        // Up lands on Skip while its interval
                        // is active — controls-up and after
                        // the 10 s window alike.
                        skipGate = skipGate,
                        skipActive = activeSkip != null &&
                            !autoSkipFor(activeSkip?.type),
                        // Next is always composed when a next
                        // episode exists (1.22.13, see the Prev
                        // note in the top bar): a constant row
                        // also keeps the pill-row focus restorer
                        // pointing at a node that still exists.
                        onNextEpisode = onNext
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
            if (!screenLocked &&
                !externalReturnAskOpen && !externalBounceOpen && externalMessage == null &&
                externalPickerChoices == null
            ) seekNote?.let { note ->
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
            if (!screenLocked &&
                !externalReturnAskOpen && !externalBounceOpen && externalMessage == null &&
                externalPickerChoices == null
            ) playerNote?.let { note ->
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
        } else if (chromeMounted) {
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
            val iconDoor: @Composable (
                androidx.compose.ui.graphics.vector.ImageVector,
                String, Modifier, () -> Unit
            ) -> Unit = { icon, desc, doorModifier, onClick ->
                IconButton(
                    onClick = onClick,
                    modifier = doorModifier.size(40.dp)
                ) {
                    Icon(
                        icon, contentDescription = desc,
                        tint = Color.White,
                        modifier = Modifier.size(23.dp)
                    )
                }
            }
            // Text doors in the same row language: CC and the
            // playing quality ("1080p") read as words in
            // YouTube's bar, so they stay words here.
            val textDoor: @Composable (String, String, () -> Unit) -> Unit =
                { label, desc, onClick ->
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(
                                androidx.compose.foundation.shape
                                    .RoundedCornerShape(20.dp)
                            )
                            .clickable(
                                onClickLabel = desc
                            ) { onClick() }
                            .padding(horizontal = 8.dp),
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
            // Top bar — on a top gradient scrim.
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = chromeProgress
                        translationY = -16.dp.toPx() * (1f - chromeProgress)
                    }
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(horizontal = sidePad, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onBack() },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        Icons.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    episodeLabel, color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = androidx.compose.ui.text
                        .font.FontWeight.Medium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style
                        .TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                iconDoor(Icons.Filled.Lock, "Lock", Modifier) {
                    lockScreen()
                }
                if (pipAction != null) {
                    iconDoor(
                        Icons.Filled.PictureInPictureAlt, "PiP",
                        Modifier
                    ) { pipAction.invoke() }
                }
                iconDoor(
                    Icons.Filled.Settings, "Settings",
                    Modifier.focusGate(gearGate)
                ) {
                    settingsSection = null; settingsOpen = true
                }
            }
            // Bottom bar: thin seek, then time left + icon
            // doors right, on a bottom gradient scrim.
            val qualityDoorLabel = currentLink?.resolution
                ?.let { "${it}p" }
                ?: currentLink?.quality?.let { q ->
                    Regex("""(\d{3,4})\s?p\b""", RegexOption.IGNORE_CASE)
                        .find(q)?.groupValues?.get(1)?.let { "${it}p" }
                }
                ?: "Auto"
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = chromeProgress
                        translationY = 16.dp.toPx() * (1f - chromeProgress)
                    }
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f)
                            )
                        )
                    )
                    .padding(horizontal = sidePad, vertical = 6.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = if (durationMs > 0) {
                            positionMs.toFloat() / durationMs
                        } else {
                            0f
                        },
                        onValueChange = { frac ->
                            val target = (frac * durationMs).toLong()
                            exoPlayer.seekTo(target)
                            positionMs = target
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.30f)
                        ),
                        // Thin seek (mock A): 3dp track, small
                        // thumb — the bar reads as a line, the
                        // row under it carries the doors.
                        thumb = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        },
                        track = {
                            val frac = if (durationMs > 0) {
                                (positionMs.toFloat() / durationMs)
                                    .coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.30f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .focusGate(seekGate)
                            .tvClaimFocusUntilDelivered(isTv)
                    )
                    // Seek-bar markers: length-matched skip
                    // intervals as thin segments over the bar.
                    if (skipMatched.isNotEmpty() && durationMs > 0) {
                        androidx.compose.foundation.Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .align(Alignment.Center)
                        ) {
                            val durSec = durationMs / 1000.0
                            for (iv in skipMatched) {
                                val x = (iv.startSec / durSec).toFloat() * size.width
                                val x2 = (iv.endSec / durSec).toFloat() * size.width
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.55f),
                                    topLeft = androidx.compose.ui.geometry.Offset(x, 0f),
                                    size = androidx.compose.ui.geometry.Size(
                                        (x2 - x).coerceAtLeast(2f), size.height
                                    ),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f, 2f)
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${fmt(positionMs)} / ${fmt(durationMs)}",
                        color = Color.White, fontSize = 13.sp,
                        maxLines = 1, softWrap = false
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    if (episodeNumbers.isNotEmpty() &&
                        onSelectEpisode != null
                    ) {
                        iconDoor(Icons.Filled.List, "Episodes", Modifier) {
                            episodesOpen = true
                        }
                    }
                    iconDoor(Icons.Filled.Audiotrack, "Audio", Modifier) {
                        settingsSection = "audio"; settingsOpen = true
                    }
                    textDoor("CC", "Subtitles") {
                        settingsSection = "subs"; settingsOpen = true
                    }
                    textDoor(qualityDoorLabel, "Quality") {
                        settingsSection = "quality"; settingsOpen = true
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
                    if (externalPreparing) {
                        // One tap = one launch, visibly
                        // (1.22.41): spinner + plain words
                        // while the handoff resolves; taps
                        // here are ignored by the guard.
                        Row(
                            modifier = Modifier
                                .height(40.dp)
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
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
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
                    } else if (androidx.compose.ui.platform
                            .LocalConfiguration.current
                            .screenWidthDp >= 600
                    ) {
                        textDoor(
                            "External", "External player"
                        ) {
                            openExternalPlayer()
                        }
                    } else {
                        iconDoor(
                            Icons.Filled.OpenInNew,
                            "External player", Modifier
                        ) {
                            openExternalPlayer()
                        }
                    }
                    if (onNext != null) {
                        iconDoor(Icons.Filled.SkipNext, "Next", Modifier) {
                            onNext()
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
                        alpha = chromeProgress
                        val s = 0.96f + 0.04f * chromeProgress
                        scaleX = s
                        scaleY = s
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement =
                    androidx.compose.foundation.layout.Arrangement
                        .spacedBy(36.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .clickable(
                            onClickLabel = "Back $skipAmountSec seconds"
                        ) {
                            val target = (positionMs - skipAmountSec * 1000L)
                                .coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        }
                        .padding(10.dp)
                ) {
                    Icon(
                        Icons.Filled.FastRewind,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        "$skipAmountSec", color = Color.White,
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
                            onClickLabel = if (isPlaying) "Pause" else "Play"
                        ) {
                            if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                            } else {
                                exoPlayer.play()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (buffering) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                    } else {
                        AnimatedContent(
                            targetState = isPlaying,
                            transitionSpec = {
                                (fadeIn(tween(150, easing = M3Emphasized)) +
                                    scaleIn(initialScale = 0.8f, animationSpec = tween(150, easing = M3Emphasized))) togetherWith
                                    (fadeOut(tween(100, easing = M3Emphasized)) +
                                        scaleOut(targetScale = 1.15f, animationSpec = tween(100, easing = M3Emphasized)))
                            },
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .clickable(
                            onClickLabel = "Forward $skipAmountSec seconds"
                        ) {
                            val target = (positionMs + skipAmountSec * 1000L)
                                .coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        }
                        .padding(10.dp)
                ) {
                    Text(
                        "$skipAmountSec", color = Color.White,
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
        if (!isTv && !screenLocked && !inPip && !loading &&
            streamError == null && resumePrompt == null &&
            !externalReturnAskOpen && !externalBounceOpen &&
            externalMessage == null &&
            externalPickerChoices == null
        ) {
            playerNote?.let { note ->
                // Top, never over subtitles (1.22.42):
                // the return note sat on the caption
                // line at the bottom.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer { alpha = playerNoteAlpha }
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
        unlockDoor?.let { door ->
            if (!screenLocked && !inPip &&
                streamError == null && resumePrompt == null &&
                !settingsOpen && !sourcesOpen && !episodesOpen &&
                !externalReturnAskOpen &&
                !externalBounceOpen && externalMessage == null &&
                externalPickerChoices == null &&
                (controlsVisible || loading || sourceSwitching)
            ) {
                Button(
                    onClick = { openUnlockDoor() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(
                            start = 20.dp, end = 20.dp,
                            top = if (isTv) du(124f) else 120.dp
                        )
                        .tvFocus(
                            isTv,
                            RoundedCornerShape(20.dp),
                            ringColor = MaterialTheme.colorScheme.onPrimary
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
                        fontSize = if (isTv) su(15f) else 15.sp,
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
        if (externalPreparing && !screenLocked && !inPip) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        top = if (isTv) du(72f) else 72.dp
                    )
                    .clip(
                        androidx.compose.foundation.shape
                            .RoundedCornerShape(12.dp)
                    )
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Opening in the other player…",
                    color = Color.White,
                    fontSize = if (isTv) su(15f) else 15.sp
                )
            }
        }
        // Hand pick of a pending/skipped server from
        // Quality: extract exactly that server (18s,
        // walk gates bypassed in the bridge) and play
        // it at the carried place. Runs in the core
        // scope, not the drain job — closing the panel
        // stops the drain, never this pick.
        fun pickPendingServer(name: String) {
            if (pendingPickBusy != null) return
            val sid = servingSourceId
            val epUrl = servingEpisodeUrl
            if (sid == 0L || epUrl.isBlank()) return
            pendingPickBusy = name
            scope.launch {
                var played = false
                try {
                    val fetched = ExtensionBridge
                        .fetchPendingManual(
                            sid, epUrl, name, mediaId
                        )
                    when {
                        fetched == null -> playerNote =
                            "$name is already loaded — " +
                                "pick it in Quality above"
                        fetched.isEmpty() -> playerNote =
                            "$name didn't answer — the " +
                                "servers below still play"
                        else -> {
                            val baseUrl = (LoadedExtensions
                                .byId(sid) as?
                                eu.kanade.tachiyomi.animesource
                                    .online.AnimeHttpSource)
                                ?.baseUrl
                            val incoming = fetched.toLinks(
                                baseUrl,
                                PlaybackSettings
                                    .preferredSubType(context)
                            )
                            if (incoming.isEmpty()) {
                                playerNote =
                                    "$name gave no usable link"
                            } else {
                                val knownUrls =
                                    videos.map { it.url }.toSet()
                                val fresh = incoming.filter {
                                    it.url !in knownUrls
                                }
                                val target = if (
                                    fresh.isNotEmpty()
                                ) {
                                    videos = videos + fresh
                                    videos.size - fresh.size
                                } else {
                                    videos.indexOfFirst {
                                        it.url ==
                                            incoming.first().url
                                    }
                                }
                                if (target >= 0) {
                                    val link = videos[target]
                                    val dubLang = videos
                                        .getOrNull(currentIndex)
                                        ?.audioUrls
                                        ?.map { it.first }
                                        ?.elementAtOrNull(
                                            audioPick
                                        )
                                    currentIndex = target
                                    applyServerAudioIntent(
                                        link, dubLang
                                    )
                                    recordManualQualityIntent(
                                        link,
                                        effectiveTypeForLink(link)
                                    )
                                    val pickResumeMs = maxOf(
                                        exoPlayer
                                            .currentPosition
                                            .coerceAtLeast(0L),
                                        if (pendingSeekMs >
                                            exoPlayer
                                                .currentPosition +
                                            2_000L
                                        ) {
                                            pendingSeekMs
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
                                                playerChoice,
                                                externalUsedThisEpisode
                                            )
                                    prepare(
                                        link,
                                        pickResumeMs,
                                        if (goesExternal) {
                                            false
                                        } else {
                                            exoPlayer.playWhenReady
                                        }
                                    )
                                    played = true
                                    if (goesExternal) {
                                        settingsOpen = false
                                        playerNote =
                                            "Opening $name in " +
                                                "the other player"
                                        launchExternalPlayer(
                                            fromStart = false,
                                            resumeOverrideMs =
                                                pickResumeMs
                                        )
                                    } else {
                                        playerNote =
                                            "Playing $name"
                                    }
                                }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    playerNote = t.plainUserReason()
                } finally {
                    pendingPickBusy = null
                    pendingServerNames = ExtensionBridge
                        .pendingServerNames(sid, epUrl)
                    // The pick cancelled the drain to stay
                    // serial; a successful pick resumes it
                    // behind the still-open panel. A failed
                    // pick does not restart it (no hammering
                    // a challenged road).
                    if (played) {
                        ExtensionBridge.fetchRemaining(
                            sid, epUrl,
                            preferredType = PlaybackSettings
                                .preferredSubType(context),
                            mediaId = mediaId,
                            manualOpen = settingsOpen &&
                                settingsSection == "quality"
                        )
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
        if (panelMounted) {
            Box(
                modifier = Modifier.graphicsLayer {
                    translationX = 24.dp.toPx() * (1f - panelProgress)
                    alpha = panelProgress.coerceIn(0f, 1f)
                }
            ) {
                val qualityRowIdx = qualityRowIndices(
                    videos, qualityTypes, currentIndex
                )
                PlayerSettingsPanel(
                    onActivity = { panelActivityTick++ },
                    initialExpanded = settingsSection,
                    isTv = isTv,
                    episodeLabel = episodeLabel,
                    currentAudioLabel = currentAudioLabel,
                    currentSubLabel = currentSubLabel,
                    autoSubLabel = subtitleOptions
                        .firstOrNull { it.selected }?.label
                        ?.takeIf { subPref == "auto" }
                        ?: subtitleOptions.firstOrNull {
                            it.label.equals(
                                prefSubLang.ifBlank { "English" },
                                ignoreCase = true
                            )
                        }?.label
                        ?: subtitleOptions.firstOrNull()?.label
                        ?: "English first",
                    tracksReady = tracksReady,
                    hasPrev = onPrev != null,
                    onPrevEpisode = { settingsOpen = false; onPrev?.invoke() },
                    // Quality sections (1.22.15, row 126):
                    // exact duplicates collapsed to one row
                    // (current link represents its set), row =
                    // server + resolution, type stated once
                    // in the section header. qualityIndices
                    // maps each row back to its link, so
                    // picking/switching back keeps position
                    // through the same onQuality path.
                    qualities = qualityRowIdx.map { idx ->
                        videoLinkRowLabel(
                            videos[idx],
                            qualityTypes.getOrNull(idx)
                                ?: effectiveSubType(videos[idx])
                        )
                    },
                    // Group = type + title language, so
                    // Hindi Dub and English Dub are separate
                    // sections with counts, never one mixed
                    // "Dub" list.
                    qualityGroups = qualityRowIdx.map { idx ->
                        // Honest group header (reviewer
                        // fix): audio language only when
                        // known; a Soft/Hard title
                        // language is named as subtitles.
                        qualityGroupLabel(
                            videos[idx],
                            qualityTypes.getOrNull(idx)
                                ?: effectiveSubType(videos[idx])
                        )
                    },
                    qualityServers = qualityRowIdx.map { idx ->
                        videoLinkServerName(
                            videos[idx],
                            qualityTypes.getOrNull(idx)
                                ?: effectiveSubType(videos[idx])
                        ).ifBlank { "Server" }
                    },
                    qualityResolutions = qualityRowIdx.map { idx ->
                        videoLinkResolution(videos[idx])
                    },
                    qualityIndices = qualityRowIdx,
                    qualityDetails = qualityRowIdx.map { idx ->
                        // Current row only: the languages its
                        // own embedded tracks reported (row
                        // 128 evidence); other rows state only
                        // what the source stated for them, plus
                        // proved/dead proof memory — stated is
                        // never dressed up as working.
                        val isCurrent = idx == currentIndex
                        val rowType = qualityTypes.getOrNull(idx)
                            ?: effectiveSubType(videos[idx])
                        val proofState = subtitleProofStateForLink(
                            subtitleProofMemory,
                            activeSourceName,
                            videos[idx], rowType,
                            playbackIntent?.subtitleLang
                                ?.takeIf { it.isNotBlank() }
                                ?: prefSubLang.ifBlank { "English" }
                        )
                        val detail = videoLinkDetail(
                            videos[idx],
                            rowType,
                            embeddedSubtitleLangs = if (isCurrent) {
                                playerTextTracks(tracks).mapNotNull {
                                    it.languageName
                                }
                            } else {
                                emptyList()
                            },
                            embeddedAudioLangs = if (isCurrent) {
                                tracks?.groups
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
                                videos.any {
                                    effectiveSubType(it) ==
                                        "hard"
                                } &&
                                videos.none {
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
                        val intent = playbackIntent
                        val isIntentRow = intent != null &&
                            intent.type == rowType &&
                            (intent.audioLang.isBlank() ||
                                intent.audioLang == "orig" ||
                                rowType != "dub" ||
                                linkStatesLanguage(
                                    videos[idx], rowType,
                                    intent.audioLang,
                                    forAudio = true
                                )) &&
                            intent.server.equals(
                                videoLinkServerName(
                                    videos[idx], rowType
                                ),
                                ignoreCase = true
                            ) &&
                            intent.resolution ==
                                videoLinkResolution(videos[idx])
                        if (isIntentRow) {
                            "$detail · Your choice for this show"
                        } else {
                            detail
                        }
                    },
                    // Intent type/server lead the Quality
                    // sections for this show; a show with no
                    // intent rides the global preference.
                    qualityPreferredType = playbackIntent?.type
                        ?.takeIf { it.isNotEmpty() }
                        ?: PlaybackSettings.preferredSubType(context),
                    qualityPreferredServer =
                        playbackIntent?.server ?: "",
                    qualityDroppedNote =
                        currentDroppedHosters
                            .map { it.hosterName.trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                            .takeIf { it.isNotEmpty() }
                            ?.let { names ->
                                "Servers that didn't answer: " +
                                    names.joinToString(", ")
                            },
                    qualityDroppedServers =
                        currentDroppedHosters
                            .map { it.hosterName.trim() }
                            .filter { it.isNotBlank() }
                            .distinct(),
                    qualityPendingServers = pendingServerNames,
                    qualityPendingBusy = pendingPickBusy,
                    onPendingServer = { pickPendingServer(it) },
                    currentQuality = qualityRowIdx
                        .indexOf(currentIndex).coerceAtLeast(0),
                    onQuality = { idx ->
                        if (idx in videos.indices) {
                            val link = videos[idx]
                            // Label = playback (fresh-review
                            // fix): Dub auto-picks its dub
                            // audio track, Soft/Hard returns
                            // to original (manual pick this
                            // session / memory / preferred
                            // language win in onTracksChanged);
                            // unknown type preserves the dub
                            // by language name, never by slot.
                            val dubLang = videos
                                .getOrNull(currentIndex)
                                ?.audioUrls?.map { it.first }
                                ?.elementAtOrNull(audioPick)
                            val pickedType =
                                qualityTypes.getOrNull(idx)
                                    ?: effectiveTypeForLink(link)
                            if (idx == currentIndex) {
                                // Tapping the playing row is
                                // still a manual choice: save
                                // it as this show's intent
                                // without re-preparing.
                                recordManualQualityIntent(
                                    link, pickedType
                                )
                                playerNote =
                                    "${videoLinkLabel(link, pickedType)}" +
                                        " saved for this show"
                            } else {
                            currentIndex = idx
                            applyServerAudioIntent(link, dubLang)
                            // The manual pick is this show's
                            // playback intent for the next
                            // episodes (type/server/resolution/
                            // audio/subtitle). Failover never
                            // writes this.
                            recordManualQualityIntent(
                                link, pickedType
                            )
                            // Sub/dub often rides as separate
                            // quality links: same truth rule as
                            // audio — player's position +
                            // playWhenReady, never the ticker's
                            // isPlaying (false while buffering).
                            prepare(
                                link,
                                // Carried place wins while
                                // the previous change is
                                // still buffering toward it
                                // (1.22.41, same truth as
                                // the external handoff).
                                maxOf(
                                    exoPlayer.currentPosition
                                        .coerceAtLeast(0L),
                                    if (pendingSeekMs >
                                        exoPlayer.currentPosition +
                                        2_000L
                                    ) {
                                        pendingSeekMs
                                    } else {
                                        0L
                                    }
                                ),
                                exoPlayer.playWhenReady
                            )
                            }
                        }
                    },
                    variantOptions = variantOptions,
                    variantManualHeight = variantManualHeight,
                    onVariant = { selectVariant(it) },
                    audioOptions = audioOptions,
                    onAudio = { selectAudio(it) },
                    // Hard suppression (effective type):
                    // built-in subs offer no soft choice.
                    subtitleOptions = if (
                        currentEffectiveType == "hard"
                    ) {
                        emptyList()
                    } else {
                        subtitleOptions
                    },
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
                        currentEffectiveType == "hard",
                    currentSubType = if (localMode) {
                        "local"
                    } else {
                        currentEffectiveType
                    },
                    hasSubtitleFiles =
                        currentLink?.subtitleUrls
                            ?.isNotEmpty() == true,
                    borrowedSubtitlesFrom =
                        currentLink?.borrowedSubtitlesFrom
                            ?: "",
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
                    onSpeed = { s -> setSpeedChoice(s) },
                    resizePref = resizePref,
                    onResize = {
                        resizePref = it
                        prefs.edit().putInt(PlayerPrefs.KEY_RESIZE, it).apply()
                    },
                    onDismiss = { closePanelToControls() },
                    exiting = !settingsOpen,
                    sourceName = if (
                        activeSourceKeyState == "auto" &&
                        !activeSourceName.isNullOrBlank()
                    ) {
                        "Auto · $activeSourceName"
                    } else {
                        activeSourceName
                    },
                    canSwitchSource = switchLoader != null && sourceOptions.size > 1,
                    onSwitchSource = {
                        settingsOpen = false
                        sourcesOpen = true
                    },
                    volumeLevel = volumeLevel,
                    onVolume = {
                        volumeLevel = it
                        exoPlayer.volume = it
                        prefs.edit()
                            .putFloat(PlayerPrefs.KEY_VOLUME, it)
                            .apply()
                    },
                    skipAmountSec = skipAmountSec,
                    onSkipAmount = {
                        skipAmountSec = it
                        prefs.edit().putInt(PlayerPrefs.KEY_SKIP_AMOUNT_SEC, it).apply()
                    },
                    sleepSelection = sleepSelection,
                    onSleep = { applySleep(it) },
                    autoSkipOp = prefAutoSkipOp,
                    onAutoSkipOp = {
                        prefAutoSkipOp = it
                        prefs.edit().putBoolean(PlayerPrefs.KEY_AUTO_SKIP_OP, it).apply()
                    },
                    autoSkipEd = prefAutoSkipEd,
                    onAutoSkipEd = {
                        prefAutoSkipEd = it
                        prefs.edit().putBoolean(PlayerPrefs.KEY_AUTO_SKIP_ED, it).apply()
                    },
                    onPictureInPicture = pipAction,
                    autoplayNext = prefAutoplayNext,
                    onAutoplayNext = {
                        prefAutoplayNext = it
                        prefs.edit().putBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, it).apply()
                    },
                    subBg = com.xanyme.app.ui.theme.AppearanceStore
                        .subtitleBg,
                    onSubColor = { name ->
                        com.xanyme.app.ui.theme.AppearanceStore
                            .setSubtitleColorName(context, name)
                    },
                    onSubBg = { v ->
                        com.xanyme.app.ui.theme.AppearanceStore
                            .setSubtitleBg(context, v)
                    },
                    subDelayMs = subDelayMs,
                    onSubDelay = {
                        subDelayMs = it
                        prefs.edit().putInt(PlayerPrefs.KEY_SUB_DELAY_MS, it).apply()
                    },
                    boostMb = boostMb,
                    onBoost = {
                        boostMb = it
                        prefs.edit().putInt(PlayerPrefs.KEY_VOLUME_BOOST_MB, it).apply()
                    },
                    brightness = brightness,
                    onBrightness = {
                        brightness = it
                        prefs.edit().putInt(PlayerPrefs.KEY_BRIGHTNESS, it).apply()
                    },
                    decoderSoftware = decoderSoftware,
                    onDecoder = { applyDecoder(it) },
                    backgroundPlay = backgroundPlay,
                    onBackgroundPlay = {
                        backgroundPlay = it
                        prefs.edit().putBoolean(PlayerPrefs.KEY_BACKGROUND_PLAY, it).apply()
                    },
                    onLockScreen = { lockScreen() },
                    fullScreen = fullScreen,
                    onToggleFullScreen = if (isTv) {
                        null
                    } else {
                        { fullScreen = !fullScreen }
                    },
                    // Patch 5 sweep: a source-only show
                    // keeps the row; its tap says plainly
                    // to download from the show page
                    // (downloadThisEpisode's own note)
                    // instead of the row vanishing.
                    onDownloadEpisode = if (!localMode) {
                        { downloadThisEpisode() }
                    } else {
                        null
                    },
                    // Always offered: streams hand over with
                    // headers/subtitles, direct downloads
                    // through FileProvider, and an HLS
                    // download answers with the plain
                    // cannot-open message instead of a
                    // missing row.
                    onExternalPlayer = { openExternalPlayer() },
                    onEpisodeList = if (episodeNumbers.isNotEmpty() && onSelectEpisode != null) {
                        {
                            settingsOpen = false
                            episodesOpen = true
                        }
                    } else {
                        null
                    },
                    onRestartEpisode = {
                        settingsOpen = false
                        exoPlayer.seekTo(0L)
                        exoPlayer.playWhenReady = true
                        playerNote = "Restarted from beginning"
                    }
                )
            }
        }
        // Loading Back/Source bar (row 193, owner: cannot
        // change source while loading on mobile). The full
        // chrome is hidden while loading (chromeWanted
        // carries !loading) and the phone's only Source
        // door lived inside Settings — so a slow/hung first
        // source left Back-by-gesture and nothing else.
        // This bar is its own layer: Back and a labelled
        // Source door stay visible and reachable for the
        // whole resolve, phone tap and TV D-pad alike, and
        // a pick here wins by generation (switchSource).
        // It also covers a switch whose chrome auto-hid;
        // while the chrome itself is up its own doors serve
        // and this bar stands down (no double top bar, no
        // focus fight with the seek claim).
        // Phone: door bar only while loading/switching
        // AND controls are wanted — buffering during
        // playback must not stick Back/Source on a
        // fullscreen picture with controls hidden
        // (1.22.34 owner proof). TV keeps the buffering
        // door (D-pad reach). One visibility truth.
        if (((loading || sourceSwitching) ||
                (isTv && buffering)) &&
            !chromeWanted && (isTv || controlsVisible) &&
            streamError == null && resumePrompt == null &&
            !externalReturnAskOpen && !externalBounceOpen &&
            externalMessage == null &&
            externalPickerChoices == null && !screenLocked && !inPip
        ) {
            val canPickSource = switchLoader != null &&
                sourceOptions.isNotEmpty()
            val sourceDoorLabel = when {
                sourceSwitching -> switchingTargetName
                    ?.let { "Switching to $it…" }
                    ?: "Switching source…"
                activeSourceKeyState == "auto" ->
                    if (activeSourceName.isNullOrBlank()) {
                        "Source: Auto"
                    } else {
                        "Source: Auto · $activeSourceName"
                    }
                activeSourceName.isNullOrBlank() -> "Source"
                else -> "Source: $activeSourceName"
            }
            // Claim TV focus while the viewer is interacting
            // (controls up / panel just closed) OR while
            // BUFFERING with controls hidden (reviewer P2):
            // the door bar is shown then, but focus stayed
            // parked on the anchor, so the visible Back/
            // Source doors were unreachable by D-pad and
            // Left/Right seeked behind them. A buffering
            // stall is exactly when the viewer reaches for
            // Source. Loading/switching keep the old rule
            // (no steal from hidden-controls seeking when
            // the picture is actually playing).
            val claimDoor = isTv &&
                (controlsVisible || buffering) &&
                !sourcesOpen && !settingsOpen && !episodesOpen
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = sidePad,
                        top = if (isTv) du(28f) else 12.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isTv) {
                    TvControlPill(
                        label = "Back",
                        icon = Icons.Filled.ArrowBack,
                        onClick = { onBack() },
                        isFirst = true,
                        isLast = !canPickSource,
                        claimFocus = claimDoor && !canPickSource
                    )
                    if (canPickSource) {
                        TvControlPill(
                            label = sourceDoorLabel,
                            icon = Icons.Filled.SwapHoriz,
                            onClick = { sourcesOpen = true },
                            isFirst = false,
                            isLast = true,
                            claimFocus = claimDoor
                        )
                    }
                } else {
                    val door: @Composable (
                        androidx.compose.ui.graphics.vector
                            .ImageVector,
                        String, () -> Unit
                    ) -> Unit = { icon, label, onClick ->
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
                                .clickable(
                                    onClickLabel = label
                                ) { onClick() }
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
                    door(Icons.Filled.ArrowBack, "Back") {
                        onBack()
                    }
                    if (canPickSource) {
                        Spacer(modifier = Modifier.width(10.dp))
                        door(
                            Icons.Filled.SwapHoriz,
                            sourceDoorLabel
                        ) { sourcesOpen = true }
                    }
                }
            }
        }
        if (sourcesOpen) {
            if (isTv) {
                TvSourcesPanel(
                    options = sourceOptions,
                    activeKey = activeSourceKeyState,
                    onSelect = { key -> switchSource(key) },
                    onDismiss = { closePanelToControls() },
                    onActivity = { panelActivityTick++ }
                )
            } else {
                PhoneSourcesPanel(
                    options = sourceOptions,
                    activeKey = activeSourceKeyState,
                    onSelect = { key -> switchSource(key) },
                    onDismiss = { closePanelToControls() },
                    onActivity = { panelActivityTick++ }
                )
            }
        }
        if (episodesOpen) {
            if (isTv) {
                TvEpisodesPanel(
                    episodeNumbers = episodeNumbers,
                    currentEpisode = episodeNumber,
                    mediaId = mediaId,
                    coverUrl = coverUrl,
                    rangeIndex = episodeRange,
                    onRange = { episodeRange = it },
                    onSelect = { n ->
                        episodesOpen = false
                        onSelectEpisode?.invoke(n)
                    },
                    onDismiss = { closePanelToControls() },
                    onActivity = { panelActivityTick++ }
                )
            } else {
                PhoneEpisodesPanel(
                    episodeNumbers = episodeNumbers,
                    currentEpisode = episodeNumber,
                    onSelect = { n ->
                        episodesOpen = false
                        onSelectEpisode?.invoke(n)
                    },
                    onDismiss = { closePanelToControls() },
                    onActivity = { panelActivityTick++ }
                )
            }
        }
        // Lock screen (1.22.6 phone; 1.22.9 both faces, owner
        // override): chrome + gestures off, ONE unlock door.
        // Back unlocks via the core BackHandler; on TV the
        // Unlock pill is the only focusable node, claims focus
        // on lock, traps every direction, and OK unlocks —
        // every other key does nothing (onAnyKeyDown gate).
        if (screenLocked) {
          if (isTv) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(modifier = Modifier.padding(bottom = du(48f))) {
                    TvControlPill(
                        label = "Unlock",
                        icon = Icons.Filled.LockOpen,
                        onClick = { unlockScreen() },
                        isFirst = true,
                        isLast = true,
                        claimFocus = true
                    )
                }
            }
          } else {
            Box(modifier = Modifier.fillMaxSize()) {
                Button(
                    onClick = { unlockScreen() },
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
        if (!isTv && chromeMounted && !chromeWanted) {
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
                chromeWanted = chromeWanted,
                hasActiveSkip = activeSkip != null,
                autoSkip = autoSkipFor(activeSkip?.type),
                overlayOpen = nextCardVisible || settingsOpen ||
                    episodesOpen || sourcesOpen,
                inAutoWindow = skipAutoWindow,
                baseBlocked = screenLocked || inPip || loading ||
                    streamError != null || resumePrompt != null
            ),
            enter = fadeIn(tween(300, easing = M3EmphasizedDecelerate)) +
                slideInVertically(tween(300, easing = M3EmphasizedDecelerate)) { it / 2 },
            exit = fadeOut(tween(200, easing = M3EmphasizedAccelerate)) +
                slideOutVertically(tween(200, easing = M3EmphasizedAccelerate)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .then(
                    // 1.17.1 (Defect 1): the end inset is
                    // floored at the safe frame's — du(40)
                    // under-runs a 48dp crop at scale 1.
                    if (isTv) {
                        Modifier.padding(
                            end = maxOf(du(40f), LocalTvSafeFrame.current.insetHDp.dp),
                            bottom = du(176f)
                        )
                    } else {
                        // Clear above the bottom bar (thin
                        // seek + icon row, 1.22.13 A) — never
                        // overlapping seek or doors.
                        Modifier.padding(end = sidePad, bottom = 96.dp)
                    }
                )
        ) {
            Box(
                modifier = Modifier.inputDisabled(
                    transition.currentState == androidx.compose.animation.EnterExitState.Visible &&
                        transition.targetState == androidx.compose.animation.EnterExitState.PostExit
                )
            ) {
            val iv = activeSkip ?: lastSkip
            if (isTv) {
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
                        gate = skipGate,
                        seekGate = seekGate,
                        anchorGate = controlsAnchorGate,
                        topRowRequester = topRowRequester,
                        controlsVisible = controlsVisible,
                        // 1.17.9: NO focus claim on appear —
                        // the pill used to seize focus the
                        // moment a song started, so the
                        // owner's centre press (meant as
                        // pause) fired the skip. It fires
                        // now only on a deliberate navigation
                        // onto it. See TvSkipPill's KDoc.
                        onFocusChange = { skipPillFocused = it },
                        onClick = {
                            val endMs = com.xanyme.app.data.SkipTimes
                                .landingMs(iv, durationMs)
                            exoPlayer.seekToSkipLanding(endMs)
                            positionMs = endMs
                        }
                    )
                }
            } else if (iv != null) {
                Button(
                    onClick = {
                        val endMs = com.xanyme.app.data.SkipTimes
                            .landingMs(iv, durationMs)
                        exoPlayer.seekToSkipLanding(endMs)
                        positionMs = endMs
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .onFocusChanged { skipPillFocused = it.isFocused || it.hasFocus }
                        .tvInitialFocusIf(isTv)
                        .tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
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
            visible = nextCardEffective && onNext != null,
            enter = fadeIn(tween(300, easing = M3EmphasizedDecelerate)) +
                slideInVertically(tween(300, easing = M3EmphasizedDecelerate)) { it / 2 },
            exit = fadeOut(tween(200, easing = M3EmphasizedAccelerate)) +
                slideOutVertically(tween(200, easing = M3EmphasizedAccelerate)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .then(
                    if (isTv) {
                        Modifier.padding(
                            end = maxOf(du(40f), LocalTvSafeFrame.current.insetHDp.dp),
                            bottom = du(160f)
                        )
                    } else {
                        Modifier.padding(end = sidePad, bottom = 96.dp)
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
                modifier = if (isTv) {
                    Modifier
                        .width(minOf(du(420f), (LocalTvSafeFrame.current.widthDp * 0.6f).dp))
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(du(12f)))
                        .background(Color.Black.copy(alpha = 0.85f))
                        .border(du(2f), AccentStore.current.color, androidx.compose.foundation.shape.RoundedCornerShape(du(12f)))
                        .padding(du(20f))
                } else {
                    Modifier
                        .width(320.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(20.dp)
                }
            ) {
                Text(
                    "Up next",
                    // TV card is black in both themes.
                    color = if (isTv) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (isTv) su(16f) else 14.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
                Text(
                    "Episode ${episodeNumbers.firstOrNull { it > episodeNumber } ?: (episodeNumber + 1)}",
                    color = if (isTv) {
                        Color.White
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    fontSize = if (isTv) su(16f) else 20.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(
                    if (nextCardStopped) {
                        "Press Play now when you're ready."
                    } else {
                        "Playing in $nextCountdown s — Back cancels."
                    },
                    color = if (isTv) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (isTv) su(13f) else 14.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Row(modifier = Modifier.padding(top = 16.dp)) {
                    OutlinedButton(
                        onClick = {
                            nextCardStopped = true
                            nextCardVisible = false
                            controlsVisible = true
                            controlsTick++
                            scope.launch { seekGate.claim() }
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .focusGate(nextCancelGate)
                            .focusProperties {
                                right = nextPlayGate.requesterOrDefault()
                                left = FocusRequester.Cancel
                                up = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                            }
                            .tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    ) {
                        Text("Cancel", color = Color.White, fontSize = 16.sp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = {
                            if (!nextFired) {
                                nextFired = true
                                nextCardVisible = false
                                onNext?.invoke()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .focusGate(nextPlayGate)
                            .focusProperties {
                                left = nextCancelGate.requesterOrDefault()
                                right = FocusRequester.Cancel
                                up = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                            }
                            .tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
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
        if (lightsAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = lightsAlpha))
            )
        }
    }
}

/**
 * External-player dialog (ask every time / did you finish /
 * cannot hand off): the resume prompt's overlay shape — dim
 * full screen, episode title, plain message, big focusable
 * choices, primary takes first focus on TV. Back answers
 * [onBack], same as the visible Back door.
 */
@Composable
private fun ExternalPlayerDialog(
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
private fun ExternalPlayerPickerDialog(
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
 * Player settings — Option A Clean List (1.22.6, owner pick).
 * ONE grouped list, same groups/rows/order on phone and TV:
 * This episode / Subtitles / Audio / Playback / Skip & next /
 * More. Big rows, label left, current value right, chevron or
 * switch. TV is the side-panel version of the same list:
 * D-pad navigable, focus = solid white row + black text +
 * halo ring, panel traps focus, Back returns to the player
 * controls. A quick door (Audio / Subtitles / Quality) opens
 * ONLY its section; the gear opens the full list — no two
 * doors land on the same screen (owner verdict 1.22.5).
 * Every row is wired to a real consumer in PlayerCore; rows
 * with no honest consumer (audio delay) have no row and are
 * named deferred in the build log.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun PlayerSettingsPanel(
    isTv: Boolean,
    episodeLabel: String = "",
    currentAudioLabel: String,
    currentSubLabel: String,
    autoSubLabel: String = "English first",
    tracksReady: Boolean = true,
    hasPrev: Boolean,
    onPrevEpisode: () -> Unit,
    qualities: List<String>,
    qualityGroups: List<String> = emptyList(),
    qualityDetails: List<String> = emptyList(),
    // Server group + resolution per row, and the row's
    // original link index (exact duplicates already
    // collapsed by the caller, row 126).
    qualityServers: List<String> = emptyList(),
    qualityResolutions: List<Int?> = emptyList(),
    qualityIndices: List<Int> = emptyList(),
    // The viewer's server-type preference orders the
    // Quality groups (hard first by default — owner rule).
    qualityPreferredType: String = "hard",
    // The show's saved manual server leads its section.
    qualityPreferredServer: String = "",
    // Dropped hosters of the current set, named at the
    // Quality header — aggregate, never just the first.
    qualityDroppedNote: String? = null,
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
    // Quick door section: "audio" / "subs" / "quality" shows
    // only that section; null (gear) shows the full list.
    initialExpanded: String? = null,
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
    onPictureInPicture: (() -> Unit)? = null,
    autoplayNext: Boolean = true,
    onAutoplayNext: (Boolean) -> Unit = {},
    subDelayMs: Int = 0,
    onSubDelay: (Int) -> Unit = {},
    subBg: Int = 1,
    onSubColor: (String) -> Unit = {},
    onSubBg: (Int) -> Unit = {},
    boostMb: Int = 0,
    onBoost: (Int) -> Unit = {},
    brightness: Int = -1,
    onBrightness: (Int) -> Unit = {},
    decoderSoftware: Boolean = false,
    onDecoder: (Boolean) -> Unit = {},
    backgroundPlay: Boolean = true,
    onBackgroundPlay: (Boolean) -> Unit = {},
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
    val focusRestore = remember { PanelFocusRestore() }
    val rowGates = remember { mutableMapOf<String, FocusGate>() }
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
    val sections = playerPanelSections(initialExpanded)
    val quick = initialExpanded != null
    // Hard server (effective type): built-in subs suppress
    // the soft choice entirely. Every other server — even
    // one with an empty subtitle list — keeps Off/Auto
    // selectable, so a per-show/global Off can always be
    // undone here instead of trapping (reviewer P1).
    val hardServer = hardSubbed || currentSubType == "hard"
    // In the full list one section unfolds at a time; a quick
    // door starts with its section already open.
    // Patch 5 sweep: a dropped-server row was a
    // focusable row whose tap did literally nothing.
    // Tapping one now says plainly, at the row, that
    // it cannot play and where the working servers are.
    var droppedTapName by remember {
        mutableStateOf<String?>(null)
    }
    var expanded by remember(initialExpanded) {
        mutableStateOf(
            when (initialExpanded) {
                "audio" -> "audio"
                "subs" -> "subs"
                "quality" -> "quality"
                else -> null
            }
        )
    }
    val title = when (initialExpanded) {
        "audio" -> "Audio"
        "subs" -> "Subtitles"
        "quality" -> "Quality"
        else -> "Player settings"
    }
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
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(if (isTv) du(420f) else 360.dp)
                .background(Color(0xFF121216))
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
                    start = if (isTv) du(22f) else 22.dp,
                    end = if (isTv) {
                        maxOf(du(22f), LocalTvSafeFrame.current.insetHDp.dp)
                    } else {
                        22.dp
                    },
                    top = if (isTv) du(24f) else 24.dp,
                    bottom = if (isTv) {
                        maxOf(du(20f), LocalTvSafeFrame.current.insetVDp.dp)
                    } else {
                        20.dp
                    }
                )
        ) {
            Text(
                title,
                color = Color.White,
                fontSize = if (isTv) su(24f) else 24.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            Text(
                if (isTv) {
                    "$episodeLabel · Use ↑ ↓ and OK · Back closes"
                } else {
                    episodeLabel
                },
                color = Color(0xFF999999),
                fontSize = if (isTv) su(14f) else 14.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
            )
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier
                    .clip(androidx.compose.ui.graphics.RectangleShape)
                    .focusRestorer()
            ) {
                // ---------- THIS EPISODE ----------
                if ("episode" in sections) {
                    item { PlayerSettingsGroupHeader("THIS EPISODE", isTv) }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Source",
                            value = sourceName ?: "Auto",
                            expanded = false,
                            isTv = isTv,
                            claimFocus = canSwitchSource,
                            showChevron = canSwitchSource,
                            enabled = canSwitchSource,
                            onClick = {
                                if (canSwitchSource) {
                                    focusRestore.onRowSelected("sum:source")
                                    onSwitchSource()
                                }
                            },
                            focusKey = "sum:source",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:source")
                        )
                    }
                    if (!canSwitchSource) {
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
                if ("episode" in sections || "quality" in sections) {
                    if (!quick || initialExpanded == "quality") {
                        if ("episode" in sections) {
                            item {
                                PlayerSettingsSummaryRow(
                                    label = "Quality",
                                    // Summary stands alone, so it
                                    // names the type once here;
                                    // rows inside the sections
                                    // do not repeat it (row 126).
                                    value = listOfNotNull(
                                        qualityGroups
                                            .getOrNull(currentQuality),
                                        qualities
                                            .getOrNull(currentQuality),
                                        // Resolution choice, when
                                        // the stream carries
                                        // variants to choose.
                                        if (variantOptions.size > 1) {
                                            if (variantManualHeight > 0) {
                                                variantOptions
                                                    .firstOrNull {
                                                        it.selected
                                                    }?.label
                                                    ?: variantLabel(
                                                        variantManualHeight,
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
                            // Servers that didn't answer stay
                            // VISIBLE as Error rows (1.22.37):
                            // every server the source named is
                            // accounted for in Quality, never
                            // silently missing.
                            if (qualityDroppedServers.isNotEmpty()) {
                                item(key = "q:dropped-head") {
                                    PlayerSettingsGroupHeader(
                                        "DIDN'T ANSWER — " +
                                            qualityDroppedServers.size,
                                        isTv
                                    )
                                }
                                items(
                                    qualityDroppedServers.size,
                                    key = { "q:dropped:$it" }
                                ) { di ->
                                    PlayerSettingsRow(
                                        label = qualityDroppedServers[di],
                                        selected = false,
                                        detail = if (
                                            droppedTapName ==
                                            qualityDroppedServers[di]
                                        ) {
                                            "This server can't " +
                                                "play. Pick one " +
                                                "of the servers " +
                                                "below instead."
                                        } else {
                                            "Error — this server " +
                                                "didn't answer. " +
                                                "The servers " +
                                                "below still play."
                                        },
                                        isTv = isTv,
                                        claimFocus = false,
                                        onClick = {
                                            droppedTapName =
                                                qualityDroppedServers[di]
                                        },
                                        focusKey = "q:dropped:$di",
                                        focusRestore = focusRestore,
                                        focusGate = gateFor("q:dropped:$di")
                                    )
                                }
                            } else {
                                qualityDroppedNote?.let { note ->
                                    item(key = "q:dropped") {
                                        PlayerSettingsNote(note, isTv)
                                    }
                                }
                            }
                            // Pending/skipped servers are
                            // tappable rows, never dead
                            // names: tapping one extracts
                            // exactly that server (walk
                            // gates bypassed) and plays it.
                            if (qualityPendingServers
                                    .isNotEmpty()
                            ) {
                                item(key = "q:pending-head") {
                                    PlayerSettingsGroupHeader(
                                        "NOT TRIED YET — " +
                                            qualityPendingServers
                                                .size,
                                        isTv
                                    )
                                }
                                items(
                                    qualityPendingServers.size,
                                    key = { "q:pending:$it" }
                                ) { pi ->
                                    val pendingName =
                                        qualityPendingServers[pi]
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
                                                "Wait for the " +
                                                    "loading server"
                                            else ->
                                                "Tap to load and " +
                                                    "play this server"
                                        },
                                        isTv = isTv,
                                        claimFocus = false,
                                        onClick = {
                                            if (qualityPendingBusy ==
                                                null
                                            ) {
                                                focusRestore
                                                    .onRowSelected(
                                                        "q:pending:$pi"
                                                    )
                                                onPendingServer(
                                                    pendingName
                                                )
                                            }
                                        },
                                        focusKey = "q:pending:$pi",
                                        focusRestore = focusRestore,
                                        focusGate = gateFor(
                                            "q:pending:$pi"
                                        )
                                    )
                                }
                            }
                            // Resolution variants of the playing
                            // stream FIRST (owner, 2026-12-18):
                            // a master playlist's 1080/720/480
                            // inside one server link, Auto =
                            // adaptive best by default. A truly
                            // single-variant stream says so
                            // plainly; server rows follow below,
                            // unchanged (WAW's per-resolution
                            // servers keep working as before).
                            if (variantOptions.size > 1) {
                                item(key = "qv:header") {
                                    PlayerSettingsGroupHeader(
                                        "RESOLUTION — THIS SERVER",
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
                                            variantManualHeight <= 0,
                                        detail =
                                            "Best for your " +
                                                "connection" +
                                                (playingLabel
                                                    ?.let {
                                                        " · Playing " +
                                                            "$it now"
                                                    } ?: ""),
                                        isTv = isTv,
                                        claimFocus = quick &&
                                            variantManualHeight <= 0,
                                        onClick = {
                                            focusRestore
                                                .onRowSelected(
                                                    "qv:auto"
                                                )
                                            onVariant(0)
                                        },
                                        focusKey = "qv:auto",
                                        focusRestore = focusRestore,
                                        focusGate = gateFor("qv:auto")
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
                                        label = variant.label,
                                        selected = variant.selected,
                                        detail = variant.detail
                                            .ifBlank { null },
                                        isTv = isTv,
                                        claimFocus = quick &&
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
                                        )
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
                                        if (variantOptions.size > 1) {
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
                                        claimFocus = quick,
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
                            // groups inside each section, row =
                            // server + resolution. No Show-all
                            // cap hiding a whole type: the list
                            // scrolls, the current row claims
                            // focus in the quick door, and every
                            // choice stays reachable for
                            // switch-back on phone and TV.
                            fun groupRank(pos: Int): Int =
                                subTypeRank(
                                    when {
                                        qualityGroups.getOrNull(pos)
                                            ?.contains("Hard sub") == true -> "hard"
                                        qualityGroups.getOrNull(pos)
                                            ?.contains("Soft sub") == true -> "soft"
                                        // Generic Sub (type
                                        // unproven) ranks with
                                        // the sub side.
                                        qualityGroups.getOrNull(pos)
                                            ?.contains("Sub ·") == true -> "soft"
                                        qualityGroups.getOrNull(pos)
                                            ?.contains("Dub") == true -> "dub"
                                        else -> ""
                                    },
                                    qualityPreferredType
                                )
                            fun serverOf(pos: Int): String =
                                qualityServers.getOrNull(pos)
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "Server"
                            val orderedPositions = qualities.indices
                                .sortedWith(
                                    compareBy<Int> { groupRank(it) }
                                        // Group-contiguous
                                        // inside the type rank
                                        // (P0): sorting only by
                                        // rank then server
                                        // interleaved groups
                                        // (Japanese Soft /
                                        // English Soft /
                                        // Japanese Soft) and
                                        // the header key
                                        // repeated in the
                                        // LazyColumn — a crash.
                                        .thenBy {
                                            (qualityGroups
                                                .getOrNull(it)
                                                ?: "")
                                                .lowercase()
                                        }
                                        .thenBy {
                                            if (qualityPreferredServer
                                                    .isNotBlank() &&
                                                serverOf(it).equals(
                                                    qualityPreferredServer,
                                                    ignoreCase = true
                                                )
                                            ) {
                                                0
                                            } else {
                                                1
                                            }
                                        }
                                        .thenBy {
                                            serverOf(it).lowercase()
                                        }
                                        .thenByDescending {
                                            qualityResolutions
                                                .getOrNull(it) ?: 0
                                        }
                                        .thenBy { it }
                                )
                            val groupCounts = qualityGroups
                                .groupingBy { it }.eachCount()
                            val serverCounts = orderedPositions
                                .groupingBy {
                                    (qualityGroups.getOrNull(it)
                                        ?: "Type not stated") +
                                        "|" + serverOf(it).lowercase()
                                }.eachCount()
                            val qualityEntries: List<Any> = buildList {
                                var lastGroup: String? = null
                                var lastServer: String? = null
                                var headerSeq = 0
                                for (pos in orderedPositions) {
                                    val group = qualityGroups
                                        .getOrNull(pos)
                                        ?: "Type not stated"
                                    if (group != lastGroup) {
                                        // Unique key belt
                                        // (P0): even if a
                                        // group ever repeats,
                                        // no LazyColumn key
                                        // can collide.
                                        add(
                                            "qg:$group\u0001" +
                                                headerSeq++
                                        )
                                        lastGroup = group
                                        lastServer = null
                                    }
                                    val serverKey = group + "|" +
                                        serverOf(pos).lowercase()
                                    if (serverKey != lastServer) {
                                        lastServer = serverKey
                                        // Server group header only
                                        // when the server offers
                                        // more than one resolution;
                                        // a single row already
                                        // names its server.
                                        // No server subheader
                                        // (1.22.42): the row
                                        // already names its
                                        // server; a second
                                        // header only cluttered
                                        // the list.
                                    }
                                    add(pos)
                                }
                            }
                            items(
                                qualityEntries.size,
                                key = { ei ->
                                    when (val e = qualityEntries[ei]) {
                                        is String -> e
                                        is Int -> "q:" +
                                            (qualityIndices
                                                .getOrNull(e) ?: e) +
                                            ":" + e
                                        else -> "q:$ei"
                                    }
                                }
                            ) { ei ->
                                when (val e = qualityEntries[ei]) {
                                    is String -> if (
                                        e.startsWith("qg:")
                                    ) {
                                        val group = e
                                            .removePrefix("qg:")
                                            .substringBefore("\u0001")
                                        PlayerSettingsGroupHeader(
                                            group.uppercase() + " — " +
                                                (groupCounts[group] ?: 0) +
                                                if ((groupCounts[group]
                                                        ?: 0) == 1
                                                ) {
                                                    " video"
                                                } else {
                                                    " videos"
                                                },
                                            isTv
                                        )
                                    } else {
                                        val qsBody = e
                                            .removePrefix("qs:")
                                            .substringBefore("\u0001")
                                        val server =
                                            qsBody.substringAfterLast("|")
                                        val count = serverCounts[
                                            qsBody
                                                .substringBeforeLast("|")
                                        ] ?: 0
                                        PlayerSettingsNote(
                                            "$server — $count resolutions",
                                            isTv
                                        )
                                    }
                                    is Int -> {
                                        val originalIdx = qualityIndices
                                            .getOrNull(e) ?: e
                                        PlayerSettingsRow(
                                            label = qualities[e],
                                            selected =
                                                e == currentQuality,
                                            detail = qualityDetails
                                                .getOrNull(e),
                                            isTv = isTv,
                                            // With Resolution rows
                                            // above, the selected
                                            // variant/Auto row
                                            // claims quick-door
                                            // focus instead.
                                            claimFocus = quick &&
                                                variantOptions.size <= 1 &&
                                                e == currentQuality,
                                            onClick = {
                                                focusRestore
                                                    .onRowSelected(
                                                        "q:$originalIdx"
                                                    )
                                                onQuality(originalIdx)
                                            },
                                            focusKey = "q:$originalIdx",
                                            focusRestore = focusRestore,
                                            focusGate = gateFor(
                                                "q:$originalIdx"
                                            )
                                        )
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
                if ("episode" in sections || "audio" in sections) {
                    if ("episode" in sections) {
                        item {
                            PlayerSettingsSummaryRow(
                                label = "Audio",
                                value = currentAudioLabel,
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
                        val nowPlayingFormat = audioOptions
                            .firstOrNull { it.selected && it.format != null }
                            ?.format
                        if (nowPlayingFormat != null) {
                            item {
                                PlayerSettingsNote(
                                    "Playing now: " +
                                        audioFormatDetail(nowPlayingFormat),
                                    isTv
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
                        if (audioOptions.size > 1) {
                            item {
                                PlayerSettingsNote(
                                    "${audioOptions.size} audio " +
                                        "choices · " +
                                        audioOptions.joinToString(
                                            ", "
                                        ) { it.label },
                                    isTv
                                )
                            }
                        }
                        items(
                            audioOptions.size,
                            key = { audioOptions[it].key }
                        ) { i ->
                            val option = audioOptions[i]
                            PlayerSettingsRow(
                                label = option.label,
                                detail = option.format?.let {
                                    audioFormatDetail(it)
                                },
                                selected = option.selected,
                                isTv = isTv,
                                claimFocus = quick &&
                                    (audioOptions.indexOfFirst {
                                        it.selected
                                    }.takeIf { it >= 0 } ?: 0) == i,
                                onClick = {
                                    focusRestore.onRowSelected(option.key)
                                    onAudio(option)
                                },
                                focusKey = option.key,
                                focusRestore = focusRestore,
                                focusGate = gateFor(option.key)
                            )
                        }
                    }
                }
                if ("episode" in sections || "subs" in sections) {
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
                                        (if (subtitleMode == "off" &&
                                            !hardServer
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
                        if (tracksReady &&
                            subtitleOptions.isEmpty() && hardServer
                        ) {
                            // Hard server only: built-in subs,
                            // Off/Auto rows would be fake
                            // doors. Honest note above + Close
                            // claimant (1.22.8), never a dead
                            // OK row. A non-hard empty server
                            // keeps Off/Auto below instead —
                            // hiding them trapped a per-show/
                            // global Off with no way back.
                            item {
                                PlayerSettingsRow(
                                    label = "Close",
                                    selected = false,
                                    isTv = isTv,
                                    claimFocus = quick,
                                    onClick = onDismiss,
                                    focusKey = "submode:close",
                                    focusRestore = focusRestore,
                                    focusGate = gateFor("submode:close")
                                )
                            }
                        }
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
                        if (subtitleOptions.isNotEmpty()) {
                            item {
                                PlayerSettingsNote(
                                    "${subtitleOptions.size} " +
                                        if (subtitleOptions.size == 1) {
                                            "choice"
                                        } else {
                                            "choices"
                                        } + " · " +
                                        subtitleOptions.joinToString(
                                            ", "
                                        ) { it.label },
                                    isTv
                                )
                            }
                        }
                        if (!tracksReady ||
                            subtitleOptions.isNotEmpty() ||
                            !hardServer
                        ) {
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
                                detail = if (tracksReady &&
                                    subtitleOptions.isEmpty()
                                ) {
                                    "None in this stream"
                                } else {
                                    autoSubLabel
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
                            subtitleOptions.size,
                            key = { subtitleOptions[it].key }
                        ) { i ->
                            val option = subtitleOptions[i]
                            PlayerSettingsRow(
                                label = option.label,
                                detail = when {
                                    option.format?.id
                                        ?.startsWith("external:") == true ->
                                        "External subtitle file"
                                    option.label.contains("SDH") ->
                                        "In stream · SDH"
                                    option.label.contains("Forced") ->
                                        "In stream · Forced"
                                    else -> "In stream"
                                },
                                selected = option.selected &&
                                    subtitleMode.startsWith("track:"),
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected(option.key)
                                    onSubtitle(option)
                                },
                                focusKey = option.key,
                                focusRestore = focusRestore,
                                focusGate = gateFor(option.key)
                            )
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
                    item { PlayerSettingsGroupHeader("SUBTITLES", isTv) }
                    item {
                        // Live preview at the chosen size.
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
                            Text(
                                "Subtitle preview",
                                color = com.xanyme.app.ui.theme
                                    .AppearanceStore.subtitleColor(),
                                modifier = Modifier
                                    .clip(
                                        androidx.compose.foundation.shape
                                            .RoundedCornerShape(8.dp)
                                    )
                                    .background(
                                        Color.Black.copy(
                                            alpha = com.xanyme.app.ui.theme
                                                .AppearanceStore
                                                .subtitleBgAlpha() / 255f
                                        )
                                    )
                                    .padding(
                                        horizontal = 10.dp, vertical = 4.dp
                                    ),
                                fontSize = when (subSize) {
                                    0 -> if (isTv) su(17f) else 17.sp
                                    2 -> if (isTv) su(27f) else 27.sp
                                    else -> if (isTv) su(22f) else 22.sp
                                },
                                fontWeight =
                                    androidx.compose.ui.text.font.FontWeight.Bold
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
                            label = "Subtitle position",
                            value = listOf("Low", "Raised", "High")
                                .getOrElse(subPos) { "Raised" },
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
                                label = listOf("Low", "Raised", "High")[i],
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
                            label = "Subtitle background",
                            value = listOf("None", "Soft", "Strong")
                                .getOrElse(subBg) { "Soft" },
                            expanded = expanded == "subbg",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:subbg")
                                expanded = if (expanded == "subbg") {
                                    null
                                } else {
                                    "subbg"
                                }
                            },
                            focusKey = "sum:subbg",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:subbg")
                        )
                    }
                    if (expanded == "subbg") {
                        items(3) { i ->
                            PlayerSettingsRow(
                                label = listOf("None", "Soft", "Strong")[i],
                                selected = subBg == i,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("subbg:$i")
                                    onSubBg(i)
                                },
                                focusKey = "subbg:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("subbg:$i")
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
                }
                // ---------- AUDIO (volume + boost) ----------
                if ("audiolook" in sections) {
                    item { PlayerSettingsGroupHeader("AUDIO", isTv) }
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
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Volume boost",
                            value = volumeBoostLabel(boostMb),
                            expanded = expanded == "boost",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:boost")
                                expanded =
                                    if (expanded == "boost") null else "boost"
                            },
                            focusKey = "sum:boost",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:boost")
                        )
                    }
                    if (expanded == "boost") {
                        items(PlayerPrefs.BOOST_CHOICES_MB.size) { i ->
                            val b = PlayerPrefs.BOOST_CHOICES_MB[i]
                            PlayerSettingsRow(
                                label = volumeBoostLabel(b),
                                selected = boostMb == b,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("boost:$i")
                                    onBoost(b)
                                },
                                focusKey = "boost:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("boost:$i")
                            )
                        }
                    }
                }
                // ---------- PLAYBACK ----------
                if ("playback" in sections) {
                    item { PlayerSettingsGroupHeader("PLAYBACK", isTv) }
                    item {
                        PlayerSettingsSummaryRow(
                            label = "Speed",
                            value = if (speed == 1f) "1.0×" else "${speed}×",
                            expanded = expanded == "speed",
                            isTv = isTv,
                            claimFocus = false,
                            onClick = {
                                focusRestore.onRowSelected("sum:speed")
                                expanded =
                                    if (expanded == "speed") null else "speed"
                            },
                            focusKey = "sum:speed",
                            focusRestore = focusRestore,
                            focusGate = gateFor("sum:speed")
                        )
                    }
                    if (expanded == "speed") {
                        items(7) { i ->
                            val s = listOf(
                                0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f
                            )[i]
                            PlayerSettingsRow(
                                label = if (s == 1f) "Normal (1×)" else "${s}×",
                                selected = speed == s,
                                isTv = isTv,
                                claimFocus = false,
                                onClick = {
                                    focusRestore.onRowSelected("speed:$i")
                                    onSpeed(s)
                                },
                                focusKey = "speed:$i",
                                focusRestore = focusRestore,
                                focusGate = gateFor("speed:$i")
                            )
                        }
                    }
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
                }
                // ---------- SKIP & NEXT ----------
                if ("skipnext" in sections) {
                    item { PlayerSettingsGroupHeader("SKIP & NEXT", isTv) }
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
                    item { PlayerSettingsGroupHeader("MORE", isTv) }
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
private fun PlayerSettingsNote(text: String, isTv: Boolean) {
    Text(
        text,
        color = Color(0xFFAAAAAA),
        fontSize = if (isTv) su(14f) else 14.sp,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

/** Option A summary row: label left, value right, chevron.
 *  TV focus = solid white + black text + halo ring (owner
 *  spec); phone rows are big tap targets on the dark panel. */
@Composable
private fun PlayerSettingsSummaryRow(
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
    var focused by remember { mutableStateOf(false) }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (isTv) du(56f) else 56.dp)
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
            .background(if (isTv && focused) AccentStore.current.color else Color.Transparent)
            .then(
                if (isTv && focused) {
                    Modifier.border(du(3f), AccentStore.onColor, shape)
                } else {
                    Modifier
                }
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = if (isTv) du(14f) else 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val main = if (isTv && focused) AccentStore.onColor else Color.White
        val sub = if (isTv && focused) {
            AccentStore.onColor.copy(alpha = 0.75f)
        } else {
            Color(0xFFAAAAAA)
        }
        Text(
            label,
            color = main,
            fontSize = if (isTv) su(18f) else 18.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            value,
            color = sub,
            fontSize = if (isTv) su(16f) else 16.sp,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f)
        )
        if (showChevron) {
            Text(
                if (expanded) "▾" else "›",
                color = if (isTv && focused) AccentStore.onColor else Color(0xFF777777),
                fontSize = if (isTv) su(18f) else 18.sp,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

/** Option A group header: small grey caps, as the mockup. */
@Composable
private fun PlayerSettingsGroupHeader(text: String, isTv: Boolean) {
    Text(
        text,
        color = Color(0xFF8F8F9A),
        fontSize = if (isTv) su(12f) else 12.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        letterSpacing = if (isTv) su(2f) else 2.sp,
        modifier = Modifier.padding(
            start = if (isTv) du(12f) else 12.dp,
            top = if (isTv) du(16f) else 16.dp,
            bottom = if (isTv) du(4f) else 4.dp
        )
    )
}

/** Option A toggle row: label left, switch right. */
@Composable
private fun PlayerSettingsToggleRow(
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
    var focused by remember { mutableStateOf(false) }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (isTv) du(56f) else 56.dp)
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
            .background(if (isTv && focused) AccentStore.current.color else Color.Transparent)
            .then(
                if (isTv && focused) {
                    Modifier.border(du(3f), AccentStore.onColor, shape)
                } else {
                    Modifier
                }
            )
            .clickable { onClick() }
            .padding(horizontal = if (isTv) du(14f) else 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = if (isTv && focused) AccentStore.onColor else Color.White,
            fontSize = if (isTv) su(18f) else 18.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        // Switch: violet on, grey off, white thumb (mockup).
        Box(
            modifier = Modifier
                .width(if (isTv) du(52f) else 52.dp)
                .height(if (isTv) du(30f) else 30.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(15.dp))
                .background(
                    if (checked) AccentStore.current.color else Color(0xFF3A3A42)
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
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    // Thumb contrasts the track: white accent
                    // gets a dark thumb, never white-on-white.
                    .background(
                        if (checked) AccentStore.onColor
                        else Color.White
                    )
            )
        }
    }
}

/** Option A choice row: label + check when selected. TV focus
 *  = solid white + black text + halo ring. */
@Composable
private fun PlayerSettingsRow(
    label: String,
    selected: Boolean,
    detail: String? = null,
    isTv: Boolean,
    claimFocus: Boolean,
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
    var focused by remember { mutableStateOf(false) }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(
                min = if (detail != null) {
                    if (isTv) du(66f) else 66.dp
                } else if (isTv) du(52f) else 52.dp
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
                when {
                    isTv && focused -> AccentStore.current.color
                    selected -> Color.White.copy(alpha = 0.10f)
                    else -> Color.Transparent
                }
            )
            .then(
                if (isTv && focused) {
                    Modifier.border(du(3f), AccentStore.onColor, shape)
                } else {
                    Modifier
                }
            )
            .clickable { onClick() }
            .padding(horizontal = if (isTv) du(14f) else 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                color = if (isTv && focused) AccentStore.onColor else Color.White,
                fontSize = if (isTv) su(17f) else 17.sp,
                fontWeight = if (selected) {
                    androidx.compose.ui.text.font.FontWeight.Bold
                } else {
                    androidx.compose.ui.text.font.FontWeight.Medium
                },
                maxLines = 2
            )
            if (detail != null) {
                Text(
                    detail,
                    color = if (isTv && focused) {
                        AccentStore.onColor.copy(alpha = 0.75f)
                    } else {
                        Color(0xFF9A9AA5)
                    },
                    fontSize = if (isTv) su(13f) else 13.sp,
                    maxLines = 3
                )
            }
        }
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "Selected",
                tint = if (isTv && focused) {
                    AccentStore.onColor
                } else {
                    AccentStore.current.color
                },
                modifier = Modifier.size(if (isTv) du(20f) else 20.dp)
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
private fun TvChromeTopBar(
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
                if (onPrevEpisode != null) {
                    TvControlPill(
                        label = "Prev",
                        icon = Icons.Filled.SkipPrevious,
                        onClick = onPrevEpisode,
                        seekGate = seekGate,
                        downToSeek = true
                    )
                }
                if (onSource != null) {
                    TvControlPill(
                        label = sourceLabel ?: "Source",
                        icon = Icons.Filled.SwapHoriz,
                        onClick = onSource,
                        seekGate = seekGate,
                        downToSeek = true
                    )
                }
                TvControlPill(
                    label = "Settings",
                    icon = Icons.Filled.Settings,
                    onClick = onSettings,
                    seekGate = seekGate,
                    isLast = true,
                    downToSeek = true
                )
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
private fun TvChromeBottomBar(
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
    onNextEpisode: (() -> Unit)?,
    // 1.17.9: the bar finally carries transport — a
    // Pause/Play pill leads the pill row (the bar's KDoc
    // below records why it had none), and the seek bar's
    // Left/Right step is the viewer's skip-amount setting,
    // passed through to TvSeekBar.
    isPlaying: Boolean = false,
    skipAmountSec: Int = PlayerPrefs.SKIP_AMOUNT_DEFAULT_SEC,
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
                    fmt(durationMs),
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
                TvControlPill(label = "Episodes", icon = Icons.Filled.List, onClick = onEpisodes, seekGate = seekGate)
                TvControlPill(label = "Audio", icon = Icons.Filled.Audiotrack, onClick = onAudio, seekGate = seekGate)
                TvControlPill(label = "Subs", icon = Icons.Filled.Subtitles, onClick = onSubtitles, seekGate = seekGate)
                TvControlPill(label = "Quality", icon = Icons.Filled.HighQuality, onClick = onQuality, seekGate = seekGate)
                TvControlPill(label = if (externalPreparing) "Opening…" else "External", icon = Icons.Filled.OpenInNew, onClick = onExternal, seekGate = seekGate, isLast = onNextEpisode == null)
                if (onNextEpisode != null) {
                    TvControlPill(label = "Next", icon = Icons.Filled.SkipNext, onClick = onNextEpisode, seekGate = seekGate, isLast = true)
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
private fun TvSeekBar(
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
private fun TvControlPill(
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
    var focused by remember { mutableStateOf(false) }
    val accent = AccentStore.current.color
    val content = if (focused) AccentStore.onColor else Color.White
    val focusScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (focused) 1.15f else 1f,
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
private fun TvEpisodesPanel(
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
private fun TvSourcesPanel(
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
private fun PhoneEpisodesPanel(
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
                .width(300.dp)
                .background(Color(0xFF121216))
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
                            .padding(horizontal = 14.dp, vertical = 14.dp),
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
private fun PhoneSourcesPanel(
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
                .width(300.dp)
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
private fun TvSkipPill(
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
    var focused by remember { mutableStateOf(false) }
    val accent = AccentStore.current.color
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(du(12f))
    val focusScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (focused) 1.12f else 1f,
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
                        onBackKey.invoke()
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
 * The phone gesture layer, composed by the player core
 * directly above the video surface and below every
 * control layer (resume, chrome, panels, skip pill,
 * next-episode card — later siblings win the hit test,
 * so buttons stay tappable and only empty picture
 * reaches here).
 *
 * ONE [detectTapGestures] owns all three gestures, so
 * they can never consume each other's events:
 *  - single tap toggles the controls (delayed only by
 *    the double-tap window the detector needs to tell
 *    the two apart);
 *  - double-tap on a side seeks by the viewer's skip
 *    amount (left = back, right = forward);
 *  - press-and-hold boosts to 2x until release. The
 *    release runs in a finally, so a cancelled press
 *    (overlay leaving composition mid-hold, gesture
 *    interrupted) always restores the chosen speed —
 *    the old onPress skipped the restore on cancel.
 */
@Composable
private fun PlayerGestureOverlay(
    onTap: () -> Unit,
    onDoubleTapSeek: (Boolean) -> Unit,
    onHoldBoost: (Boolean) -> Unit
) {
    var boosting by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { offset ->
                        onDoubleTapSeek(offset.x > size.width / 2f)
                    },
                    onLongPress = {
                        boosting = true
                        onHoldBoost(true)
                    },
                    onPress = {
                        try {
                            tryAwaitRelease()
                        } finally {
                            if (boosting) {
                                boosting = false
                                onHoldBoost(false)
                            }
                        }
                    }
                )
            }
    ) {
        if (boosting) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    "2x",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
            }
        }
    }
}
