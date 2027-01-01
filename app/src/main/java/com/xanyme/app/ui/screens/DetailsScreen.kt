package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.motionScrollToItem

import com.xanyme.app.ui.theme.motionIncoming

// DetailsScreen.kt — owns: Anime Details: poster left/title+story right, five tabs, episodes, pairing, tracking.
// Must never break: README-exact layout, poster full-size scrolls away, tabs open only on tap/OK, Watching opens My List.
// Design-protected file: split only in a named, proved step.
// See CODEMAP.md at the repo root.

// ===== File map (big file, Patch 5 sweep) =====
// 1. DetailsScreen: hero/actions, tabs (Overview /
//    Episodes / Sources / Related /
//    Recommendations), status + tracking sheets,
//    pairing, trailer.
// 2. Rows below: episode row, range rail, download
//    button, watched toggle, status sheet, actions.
// Split candidate: episode rows + sheets into
// their own files. Not split in Patch 5.

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.material3.TextButton
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.size.Precision
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.AniListSync
import com.xanyme.app.data.AnimeSourcePick
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.DETAILS_SHELL_TIMEOUT_MS
import com.xanyme.app.data.DetailsLoadFailure
import com.xanyme.app.data.DetailsPartialSeedCache
import com.xanyme.app.data.DownloadEngine
import com.xanyme.app.data.DownloadItem
import com.xanyme.app.data.DownloadState
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.FillerGuide
import com.xanyme.app.data.LastPlayedStore
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LibraryStore
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.Media
import com.xanyme.app.data.detailsSeasonChips
import com.xanyme.app.data.detailsShellBannerText
import com.xanyme.app.data.isFullDetailsMedia
import com.xanyme.app.data.PlaybackRequest
import com.xanyme.app.data.PlaybackStore
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.SyncUiState
import com.xanyme.app.data.plainUserReason
import com.xanyme.app.data.userReason
import com.xanyme.app.ui.components.ArtImageWithFallback
import com.xanyme.app.ui.components.ErrorView
import com.xanyme.app.ui.components.posterPlaceholderCacheKey
import com.xanyme.app.ui.components.cleanSynopsisText
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.trackFocusGate
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.SurfaceDark
import com.xanyme.app.ui.theme.SurfaceVariantDark
import com.xanyme.app.ui.theme.TextPrimary
import com.xanyme.app.ui.theme.TextSecondary
import com.xanyme.app.ui.tv.LocalTvSafeFrame
import com.xanyme.app.ui.tv.TvColors
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.su
import com.xanyme.app.ui.tv.tvBoxFocus
import com.xanyme.app.ui.tv.tvFloatFocus
import com.xanyme.app.ui.tv.tvPillFocus
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Details poster with a real fallback chain (1.22.14, row
 * 117): upgraded cover -> the cover URLs exactly as AniList
 * sent them -> banner -> a title placeholder. The 1.22.13
 * poster had NO error path, so one failed request left a
 * silent grey box forever while the backdrop art loaded.
 * Never blank: the last state still names the show.
 */
@Composable
private fun DetailsPoster(
    media: Media,
    widthPx: Int,
    heightPx: Int,
    modifier: Modifier = Modifier
) {
    val candidates = remember(media.id, media.coverImage, media.bannerImage) {
        listOfNotNull(
            media.coverUrl(),
            media.coverImage?.extraLarge,
            media.coverImage?.large,
            media.bannerImage
        ).filter { it.isNotBlank() }.distinct()
    }
    var attempt by remember(media.id, candidates) { mutableStateOf(0) }
    var loaded by remember(media.id, candidates) { mutableStateOf(false) }
    val url = candidates.getOrNull(attempt)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (!loaded) {
            Column(
                modifier = Modifier.fillMaxSize().padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    media.titleText().take(1).uppercase(),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    fontSize = if (widthPx <= 400) su(40f) else 40.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    media.titleText(),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    fontSize = if (widthPx <= 400) su(13f) else 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        if (url != null) {
            val idx = attempt
            val posterContext =
                androidx.compose.ui.platform.LocalContext.current
            // INEXACT + placeholderMemoryCacheKey (poster-speed
            // fix): a smaller decode already cached by a card
            // row paints instantly as placeholder while this
            // slot's decode lands; EXACT upscale-decode past
            // the source was the slow/blank poster.
            val posterRequest = remember(url, widthPx, heightPx) {
                val key = "$url@${widthPx}x$heightPx"
                coil.request.ImageRequest.Builder(posterContext)
                    .data(url)
                    .size(widthPx, heightPx)
                    .precision(coil.size.Precision.INEXACT)
                    .memoryCacheKey(key)
                    .apply {
                        val ph = com.xanyme.app.ui.components
                            .resolvePosterPlaceholderKey(
                                posterContext, url, key
                            ) ?: posterPlaceholderCacheKey(url)
                        if (ph != null && ph != key) {
                            placeholderMemoryCacheKey(ph)
                        }
                    }
                    .crossfade(false).build()
            }
            AsyncImage(
                model = posterRequest,
                contentDescription = media.titleText(),
                contentScale = if (url == media.bannerImage &&
                    url != media.coverUrl()) {
                    ContentScale.Crop
                } else {
                    ContentScale.Fit
                },
                onSuccess = { loaded = true },
                onError = { if (attempt == idx) attempt += 1 },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Per-source match state for the "Watch from" picker (plan Step 1). */
sealed interface SourceMatch {
    val source: AnimeCatalogueSource

    data class Checking(override val source: AnimeCatalogueSource) : SourceMatch
    data class Has(
        override val source: AnimeCatalogueSource,
        val anime: SAnime,
        val episodes: List<SEpisode>,
        // True when a stored pairing produced this match (1.1.9):
        // the card says so, and offers re-pair / unpair.
        val paired: Boolean = false,
        // True when the source FAILED its install self-test but
        // matched this title live anyway (1.2.0, hygiene item 8):
        // the check is advisory — it can fail on a transient
        // network/CDN hiccup — so the source stays selectable with
        // its warning on the row instead of being locked out of
        // manual picking entirely (the 1.1.9 behaviour the owner
        // hit on 123Anime).
        val checkFailed: Boolean = false
    ) : SourceMatch

    data class NoMatch(override val source: AnimeCatalogueSource) : SourceMatch
    data class Errored(override val source: AnimeCatalogueSource, val reason: String) : SourceMatch
    data class HealthFailed(override val source: AnimeCatalogueSource, val reason: String) : SourceMatch
}

/**
 * Details seed retention (Patch A): match state was plain
 * remember, so backing out of the player rebuilt Details
 * from zero — uncached AniList behind its rate gate, then
 * every source re-matched in the background lane, and
 * Resume waited on all of it. The last show's media +
 * matches + pick now survive in-process for
 * [com.xanyme.app.data.DETAILS_SEED_TTL_MS]: re-entry
 * paints and can play at once, and the ordinary load /
 * matching refresh behind the seed (landed Has entries
 * stand until their fresh answer replaces them).
 */
internal data class DetailsSeed(
    val media: Media,
    val matches: List<SourceMatch>,
    val pickChoice: String?,
    // Deliberately NO watched count / episode progress
    // (fresh review P1-1): the seed must never decide
    // which episode Resume plays. Those are re-read from
    // the database on every Details entry (below), so a
    // watch that landed after the seed was put — the
    // player just backed out of, a sync pull — is what
    // Resume names, never the seed's stale copy.
    val atMs: Long
)

internal object DetailsSeedCache {
    @Volatile
    private var seed: DetailsSeed? = null

    fun get(mediaId: Int): DetailsSeed? {
        val s = seed ?: return null
        return s.takeIf {
            com.xanyme.app.data.detailsSeedFresh(
                it.media.id, mediaId, it.atMs,
                System.currentTimeMillis()
            )
        }
    }

    fun put(seed: DetailsSeed) {
        this.seed = seed
    }
}

/**
 * Instant-shell pieces (1.22.73 diagnosis): the no-shell
 * skeleton, the inline Retry banner, the loading pill and
 * the Overview season chips. Skeleton/bars are NEVER
 * focusable; the banner's Retry is a real focus stop on
 * TV. None of them claims focus — Play's one frame-0
 * claim in the TV pane stands, and the full-payload swap
 * re-claims nothing.
 */
@Composable
internal fun DetailsSkeletonBar(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(SurfaceVariantDark)
    )
}

/** No partial seed at all: skeleton in the exact hero
 *  geometry of each face (TV poster 120x180du + title
 *  column; phone 372dp hero + poster frame), so the real
 *  page lands without a jump. */
@Composable
internal fun DetailsShellSkeleton(
    isTv: Boolean,
    sidePad: androidx.compose.ui.unit.Dp
) {
    if (isTv) {
        Box(
            modifier = Modifier.fillMaxSize()
                .background(TvColors.Bg)
                .testTag("details-shell-skeleton")
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(
                        start = du(48f), end = du(48f),
                        top = du(31f)
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        Arrangement.spacedBy(du(22f))
                ) {
                    DetailsSkeletonBar(
                        Modifier.size(du(120f), du(180f))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        DetailsSkeletonBar(
                            Modifier.fillMaxWidth(0.55f)
                                .height(du(26f))
                        )
                        Spacer(Modifier.height(du(10f)))
                        DetailsSkeletonBar(
                            Modifier.fillMaxWidth(0.35f)
                                .height(du(12f))
                        )
                        Spacer(Modifier.height(du(16f)))
                        repeat(3) {
                            DetailsSkeletonBar(
                                Modifier.fillMaxWidth(0.92f)
                                    .height(du(11f))
                            )
                            Spacer(Modifier.height(du(6f)))
                        }
                    }
                }
                Spacer(Modifier.height(du(18f)))
                Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(du(14f))
                ) {
                    DetailsSkeletonBar(
                        Modifier.width(du(120f)).height(du(32f))
                    )
                    DetailsSkeletonBar(
                        Modifier.width(du(110f)).height(du(32f))
                    )
                    DetailsSkeletonBar(
                        Modifier.width(du(110f)).height(du(32f))
                    )
                }
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize()
                .background(BackgroundDark)
                .testTag("details-shell-skeleton")
        ) {
            Box(
                modifier = Modifier.fillMaxWidth()
                    .height(372.dp),
                contentAlignment = Alignment.Center
            ) {
                DetailsSkeletonBar(
                    Modifier.fillMaxHeight()
                        .padding(vertical = 14.dp)
                        .aspectRatio(2f / 3f)
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp)
            ) {
                DetailsSkeletonBar(
                    Modifier.fillMaxWidth(0.7f).height(29.dp)
                )
                Spacer(Modifier.height(10.dp))
                DetailsSkeletonBar(
                    Modifier.fillMaxWidth(0.45f).height(14.dp)
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(10.dp)
                ) {
                    DetailsSkeletonBar(
                        Modifier.weight(1f).height(48.dp)
                    )
                    DetailsSkeletonBar(
                        Modifier.width(120.dp).height(48.dp)
                    )
                }
                Spacer(Modifier.height(20.dp))
                repeat(3) {
                    DetailsSkeletonBar(
                        Modifier.fillMaxWidth().height(14.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

/** Plain loading pill over the shell while the full
 *  payload is in flight. Non-focusable, overlays the
 *  bottom edge so hero geometry never shifts. */
@Composable
internal fun DetailsShellLoadingPill(isTv: Boolean) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(SurfaceVariantDark)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("details-shell-loading"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        com.xanyme.app.ui.theme.MotionProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(14.dp)
        )
        Text(
            "Loading full details…",
            color = TextPrimary,
            fontSize = if (isTv) su(11f) else 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/** Inline Retry banner over a usable shell: the page
 *  stays, the failure is said plainly, Retry is one tap
 *  (TV: one D-pad stop, never auto-claimed). */
@Composable
internal fun DetailsShellBanner(
    failure: DetailsLoadFailure,
    isTv: Boolean,
    onRetry: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(if (isTv) du(12f) else 16.dp))
            .background(SurfaceVariantDark)
            .border(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                RoundedCornerShape(if (isTv) du(12f) else 16.dp)
            )
            .padding(
                horizontal = if (isTv) du(16f) else 16.dp,
                vertical = if (isTv) du(10f) else 12.dp
            )
            .testTag("details-shell-banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            detailsShellBannerText(failure),
            color = TextPrimary,
            fontSize = if (isTv) su(12f) else 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.primary)
                .then(
                    if (isTv) {
                        Modifier.tvBoxFocus(
                            RoundedCornerShape(999.dp),
                            focusedScale = 1.03f
                        )
                    } else {
                        Modifier
                    }
                )
                .clickable { onRetry() }
                .padding(horizontal = 18.dp, vertical = 9.dp)
                .testTag("details-shell-retry"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "Retry",
                color = MaterialTheme.colorScheme.onPrimary,
                fontSize = if (isTv) su(12f) else 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Overview season/sequel chips (KuroX pattern): visible
 * navigation to the prequel/sequel season straight from
 * Overview. Tap stashes that season's partial seed, then
 * opens its Details (route stays ID-only). TV chips are
 * real D-pad stops in the genre-chip language.
 */
@Composable
internal fun DetailsSeasonChips(
    chips: List<com.xanyme.app.data.DetailsSeasonChip>,
    isTv: Boolean,
    onOpenDetails: (Int) -> Unit
) {
    if (chips.isEmpty()) return
    LazyRow(
        modifier = Modifier.testTag("details-season-chips"),
        horizontalArrangement = Arrangement.spacedBy(
            if (isTv) du(6f) else 8.dp
        ),
        contentPadding =
            androidx.compose.foundation.layout.PaddingValues(
                end = if (isTv) du(24f) else 20.dp
            )
    ) {
        itemsIndexed(
            chips,
            key = { _, chip -> "season-chip-${chip.media.id}" }
        ) { _, chip ->
            Box(
                modifier = Modifier
                    .clip(
                        RoundedCornerShape(
                            if (isTv) du(12f) else 14.dp
                        )
                    )
                    .background(
                        if (isTv) TvColors.Surface2
                        else SurfaceVariantDark
                    )
                    .then(
                        if (isTv) {
                            Modifier.tvBoxFocus(
                                RoundedCornerShape(du(12f))
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable {
                        DetailsPartialSeedCache.put(chip.media)
                        onOpenDetails(chip.media.id)
                    }
                    .testTag("details-season-chip-${chip.media.id}")
                    .padding(
                        horizontal = if (isTv) du(12f) else 16.dp,
                        vertical = if (isTv) du(5f) else 9.dp
                    )
            ) {
                Text(
                    chip.label,
                    color = TextPrimary,
                    fontSize = if (isTv) su(11f) else 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Auto's pick among the sources that HAVE a title (1.2.0,
 * hygiene item 8): the index of the first whose self-test did
 * NOT fail; when every candidate failed its check, the first
 * candidate (Auto still needs a route, and a failed check is
 * advisory). -1 when there are no candidates. Pure, so the
 * contract tests drive it directly. [failedFlags] is parallel to
 * the candidate list.
 */
/**
 * Details backdrop wash decode size by blur pick
 * (Patch F1): the wash is a tiny decode stretched
 * full-screen, so a smaller decode IS stronger blur.
 * Strong is the shipped 96x54 exactly; Soft keeps more
 * of the art; Off decodes near-full-size (scrims still
 * protect the text). Pure, for the contract test.
 */
internal fun detailsWashDecode(blur: Int): Pair<Int, Int> =
    when (blur) {
        com.xanyme.app.ui.theme.AppearanceStore
            .DETAILS_BLUR_SOFT -> 384 to 216
        com.xanyme.app.ui.theme.AppearanceStore
            .DETAILS_BLUR_OFF -> 960 to 540
        else -> 96 to 54
    }

internal fun autoPickIndex(failedFlags: List<Boolean>): Int {
    if (failedFlags.isEmpty()) return -1
    val passed = failedFlags.indexOfFirst { !it }
    return if (passed >= 0) passed else 0
}

/**
 * TV Details body bring-into-view distance: MINIMUM
 * scroll (1.22.21 reviewer P1). The old pivot dragged
 * every margin-crossing child to 30% of the container:
 * Down from the tabs into the body scrolled ~150du in
 * one step and cut the poster off the top, and Up-back
 * overshot the same way. Now focus travel scrolls
 * only enough to satisfy the margin actually crossed:
 *  - fully visible inside both margins: NO scroll
 *    (claiming Play on open never cuts the poster);
 *  - crossing the top margin: scroll up just enough
 *    to rest the child's top at [topMarginPx];
 *  - crossing the bottom margin: scroll down just
 *    enough to rest the child's bottom
 *    [bottomMarginPx] above the viewport bottom (the
 *    end spacer + bottom contentPadding provide the
 *    room for the last row; room is not delivery, so
 *    the ask is always made);
 *  - a child too tall for both margins (a Related
 *    poster row under the full header's short
 *    viewport) aligns its TOP to [topMarginPx]: top
 *    visibility wins over a bottom margin that cannot
 *    physically be met.
 * Poster-whole on Up-back is NOT this spec's job any
 * more: focus returning to the actions row scrolls
 * the list to its top (see the actions item), so the
 * header poster is whole again exactly when the
 * viewer is back at Play. Pure, so the contract
 * tests drive it directly.
 */
internal fun tvDetailsBringIntoViewDistance(
    offset: Float,
    size: Float,
    containerSize: Float,
    bottomMarginPx: Float,
    topMarginPx: Float
): Float {
    if (containerSize <= 0f || size <= 0f) return 0f
    if (offset >= topMarginPx &&
        offset + size <= containerSize - bottomMarginPx
    ) {
        return 0f
    }
    if (size + bottomMarginPx + topMarginPx > containerSize) {
        return offset - topMarginPx
    }
    return if (offset < topMarginPx) {
        offset - topMarginPx
    } else {
        (offset + size) - (containerSize - bottomMarginPx)
    }
}


/**
 * TV Overview synopsis chunks (owner proof: synopsis cut off,
 * could not scroll). A LazyColumn on TV scrolls only when
 * D-pad focus travels; the old single synopsis item held no
 * focusable node, so Down from the tabs/genres found nothing
 * below and the list never scrolled — the bottom of a long
 * synopsis was unreachable. The synopsis now renders as
 * sentence chunks (~300 chars, each well under one viewport
 * tall), every chunk its own lazy item with a focus stop, so
 * Down walks chunk to chunk and the bring-into-view spec
 * scrolls each fully clear of the bottom margin; the last
 * chunk + end spacer + bottom padding make the final line
 * reachable and visible. Pure, contract-testable.
 */
internal fun tvSynopsisChunks(text: String): List<String> {
    val clean = text.trim()
    if (clean.isEmpty()) return listOf("No synopsis available.")
    val max = 340
    // Hard-split one sentence into <=max pieces: by words
    // where words exist, by raw characters where a single
    // token (URL, spaceless CJK run) exceeds the cap on
    // its own — no chunk may exceed a viewport (P2).
    fun piecesOf(sentence: String): List<String> {
        if (sentence.length <= max) return listOf(sentence)
        val out = mutableListOf<String>()
        var piece = StringBuilder()
        fun flush() {
            if (piece.isNotEmpty()) {
                out += piece.toString()
                piece = StringBuilder()
            }
        }
        for (word in sentence.split(" ")) {
            if (word.isEmpty()) continue
            var rest = word
            while (rest.length > max) {
                flush()
                out += rest.take(max)
                rest = rest.drop(max)
            }
            if (rest.isEmpty()) continue
            if (piece.isNotEmpty() &&
                piece.length + 1 + rest.length > max
            ) {
                flush()
            }
            if (piece.isNotEmpty()) piece.append(' ')
            piece.append(rest)
        }
        flush()
        return out.ifEmpty { listOf(sentence.take(max)) }
    }
    val chunks = mutableListOf<String>()
    // Paragraphs stay paragraphs (P2): a paragraph break
    // is always a chunk break, never joined away.
    for (paragraph in clean.split(Regex("\n\\s*\n"))) {
        val para = paragraph.replace(Regex("\\s*\n\\s*"), " ")
            .trim()
        if (para.isEmpty()) continue
        val sentences = para
            .split(Regex("(?<=[.!?])\\s+|(?<=[。！？])\\s*"))
            .map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { listOf(para) }
        var current = StringBuilder()
        fun flushCurrent() {
            if (current.isNotEmpty()) {
                chunks += current.toString()
                current = StringBuilder()
            }
        }
        for (sentence in sentences) {
            for (piece in piecesOf(sentence)) {
                if (current.isNotEmpty() &&
                    current.length + 1 + piece.length > max
                ) {
                    flushCurrent()
                }
                if (current.isNotEmpty()) current.append(' ')
                current.append(piece)
            }
        }
        flushCurrent()
    }
    return chunks.ifEmpty { listOf(clean) }
}

/**
 * Where the TV episode range rail must scroll when the
 * active range changes — or null for "do not scroll"
 * (1.23.14). The rail used to animateScrollToItem the
 * active chip to the leading edge on EVERY active-range
 * change, including a chip the viewer had just focused
 * and clicked: that animation fought the focus system's
 * own bring-into-view scroll on the same list state, and
 * the chips jumped. Now the rail scrolls only when the
 * active chip is off-screen (a jump button switched the
 * range); a visible active chip is left exactly where it
 * is, with focus bring-into-view as the rail's one scroll
 * driver. Pure, for the contract tests.
 */
internal fun tvRangeRailScrollTarget(
    activeIndex: Int,
    total: Int,
    firstVisibleIndex: Int,
    lastVisibleIndex: Int
): Int? = when {
    activeIndex !in 0 until total -> null
    firstVisibleIndex >= 0 &&
        activeIndex in firstVisibleIndex..lastVisibleIndex -> null
    else -> activeIndex
}

/** [tvDetailsBringIntoViewDistance] as the body list's spec. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class TvDetailsBringIntoViewSpec(
    private val bottomMarginPx: Float,
    private val topMarginPx: Float
) : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float
    ): Float = tvDetailsBringIntoViewDistance(
        offset, size, containerSize, bottomMarginPx, topMarginPx
    )
}

@OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)
@Composable
fun DetailsScreen(
    isTv: Boolean,
    mediaId: Int,
    db: AppDatabase,
    onPlay: (Int) -> Unit,
    onPlaySession: (String, Int) -> Unit,
    onOpenDetails: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenSources: () -> Unit = {},
    // TV Overview genre chips (1.17.0): a chip tap browses
    // that genre — wired in MainActivity to the same
    // browse?genre= navigation Home's chips use.
    onBrowseGenre: (String) -> Unit = {}
) {
    // Own Back handling (1.17.9): see DiagnosticsScreen —
    // full-screen routes carry their own handler instead of
    // relying on the NavController's dispatcher callback
    // alone. Sheets and dialogs composed above this screen
    // register their own dispatcher callbacks after this
    // one, so an open sheet still takes Back first; with
    // nothing open, Back pops to where the viewer came from.
    BackHandler { onBack() }
    // Patch A seed + last-played identity: re-entry after
    // playing paints from the seed and Resume can go
    // direct at once; the load below refreshes behind it.
    val detailsContext =
        androidx.compose.ui.platform.LocalContext.current
    val seed = remember(mediaId) { DetailsSeedCache.get(mediaId) }
    // Instant shell: the tapped card's Media, stashed
    // before navigation (route stays ID-only). With no
    // full seed it paints hero/title/synopsis at frame 0
    // in the exact shipped geometry; the full payload
    // refreshes in place behind it. A partial NEVER runs
    // source matching and never overwrites a full seed.
    val partialSeed = remember(mediaId) {
        if (seed == null) DetailsPartialSeedCache.get(mediaId)
        else null
    }
    val lastPlayed = remember(mediaId) {
        LastPlayedStore.load(detailsContext, mediaId)
    }
    var media by remember {
        mutableStateOf<Media?>(seed?.media ?: partialSeed)
    }
    // True only when the on-screen media is the full
    // DETAILS payload (relations/synonyms/…). Matching,
    // Related/Recommendations and season chips wait for it.
    var fullLoaded by remember {
        mutableStateOf(
            seed?.media?.let { isFullDetailsMedia(it) } == true
        )
    }
    // Full-payload fetch in flight (shell or skeleton is
    // already painted; this never blanks the page).
    var detailsLoading by remember { mutableStateOf(true) }
    // Inline Retry banner over a usable shell when the
    // full payload times out / is rate-limited / fails.
    var shellFailure by remember {
        mutableStateOf<DetailsLoadFailure?>(null)
    }
    var error by remember { mutableStateOf(false) }
    var retryTick by remember { mutableStateOf(0) }
    var inLibrary by remember { mutableStateOf(false) }
    // The library entry's status + score, mirrored beside
    // [inLibrary] (1.15.0, TV Details): the TV left pane's
    // "My List / current status" action and its status sheet
    // read these; every write site in this screen that flips
    // [inLibrary] keeps them in step.
    var libraryStatus by remember { mutableStateOf<String?>(null) }
    var libraryScore by remember { mutableStateOf<Int?>(null) }
    // My List status sheet (both faces): opened from the
    // status button (TV pill / phone Library button, whose
    // label names the current status — "Watching" etc.).
    //
    // Row 170/305 (owner, phone + TV): that button looked
    // dead. The old road made the TV press prove its
    // identity — Centre Down armed the press by its native
    // downTime and only an Up carrying the SAME downTime
    // opened the sheet, while the preview handler consumed
    // both halves either way, so clickable never fired as
    // a fallback: any press whose Down/Up identities did
    // not match (synthetic remote events, a repeat, focus
    // settling between halves) was eaten whole and nothing
    // opened. The sheet then guarded every action behind
    // the same identity, so a mismatch could also leave
    // the sheet ignoring its first real press. All of that
    // machinery is gone. Now: touch opens through the
    // button's plain onClick; TV Centre Down is consumed
    // and Centre Up opens (slow hold, fast tap, repeats —
    // every complete press opens, exactly once, on the Up,
    // so no half of the opening press is left to act
    // inside the sheet). Inside the sheet, a Centre Up
    // that arrives without a Centre Down seen in the sheet
    // is the opening press finishing and is consumed; a
    // real press (Down then Up in the sheet) acts at once,
    // however fast it follows opening. See
    // [detailsStatusButtonKeyAction] / [DetailsStatusSheetKeyGate].
    // Saveable per title (patch5 reviewer): rotation /
    // recreation must not silently drop an open sheet (or
    // resurrect one for another title).
    var statusSheetOpen by androidx.compose.runtime.saveable
        .rememberSaveable(mediaId) { mutableStateOf(false) }
    // TV focus return: the status pill carries this
    // requester, so closing the sheet (pick, Remove,
    // Cancel, dismiss) lands focus back on the button that
    // opened it. If the pill has scrolled out of
    // composition the request simply fails and the TV
    // pane's overlay-return claim (Play / first visible)
    // is the fallback, exactly as before.
    val statusButtonFocusRequester = remember { FocusRequester() }
    var statusSheetReturnFocus by remember { mutableStateOf(true) }
    fun openStatusSheet() {
        statusSheetOpen = true
    }
    fun closeStatusSheet(returnFocus: Boolean = true) {
        statusSheetReturnFocus = returnFocus
        statusSheetOpen = false
    }
    val statusSheetWasOpen = remember { booleanArrayOf(false) }
    LaunchedEffect(statusSheetOpen) {
        if (statusSheetWasOpen[0] && !statusSheetOpen &&
            isTv && statusSheetReturnFocus
        ) {
            // Let the dialog window release focus first,
            // then claim the pill back.
            kotlinx.coroutines.delay(60)
            runCatching { statusButtonFocusRequester.requestFocus() }
        }
        statusSheetWasOpen[0] = statusSheetOpen
    }
    // The status button's key road (TV only; phone touch
    // opens through onClick and needs no key handling).
    fun statusSheetOpenKeyModifier(): Modifier =
        if (!isTv) {
            Modifier
        } else {
            Modifier.onPreviewKeyEvent { event ->
                val isCentre = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                when (detailsStatusButtonKeyAction(
                    isCentre = isCentre,
                    isDown = event.type == KeyEventType.KeyDown,
                    isUp = event.type == KeyEventType.KeyUp
                )) {
                    DetailsStatusKeyAction.OPEN -> {
                        openStatusSheet()
                        true
                    }
                    DetailsStatusKeyAction.CONSUME -> true
                    DetailsStatusKeyAction.PASS -> false
                }
            }
        }
    var trackingSheetOpen by remember { mutableStateOf(false) }
    // Watched/progress start EMPTY, never from the seed
    // (P1-1 above): the entry DB refresh below fills them
    // from the database at once.
    var watchedEp by remember { mutableStateOf(0) }
    var expanded by remember(mediaId) { mutableStateOf(false) }
    var overviewOverflowing by remember(mediaId) { mutableStateOf(false) }
    // Saved per-episode positions, for the "Left at mm:ss" rows.
    var epProgress by remember {
        mutableStateOf<Map<Int, com.xanyme.app.data.WatchProgress>>(
            emptyMap()
        )
    }
    // Long-press on the poster opens the actions dialog.
    // Episode-row actions (1.2.0, R2): the episode number whose
    // actions dialog is open (Menu key / long-press on the row).
    var epActionFor by remember { mutableStateOf<Int?>(null) }
    // Per-source match state for the "Watch from" picker.
    var matches by remember {
        mutableStateOf<List<SourceMatch>>(
            // Seed matches for sources since disabled do
            // not paint; the refresh rebuilds the list.
            seed?.matches?.filter { match ->
                LoadedExtensions.enabled()
                    .any { it.id == match.source.id }
            } ?: emptyList()
        )
    }
    // The user's Watch-from choice for this title, exactly as stored:
    // null = he has not picked anything yet; "auto" = the Auto choice;
    // otherwise the picked source's id. Nothing is ever defaulted into
    // this — a value appears only from his saved pick or his tap.
    var pickChoice by remember { mutableStateOf<String?>(seed?.pickChoice) }
    // Bumped to send focus to the Watch-from picker (Play pressed with
    // a choice still to make).
    var focusPickerTick by remember { mutableStateOf(0) }
    // Manual pairing (1.1.9): the source whose "Find it on X" flow
    // is open, and a tick that re-runs matching after a pairing
    // changes (pair / re-pair / unpair).
    var pairingSource by remember { mutableStateOf<AnimeCatalogueSource?>(null) }
    var pairTick by remember { mutableStateOf(0) }
    // Details tabs: Overview (synopsis + genres) / Episodes
    // (episodes ONLY) / Sources (the Watch-from picker) / Related
    // (AniList relations; the tab exists only when relations data
    // came back — never a fake tab). Sources got its own tab in
    // 1.1.7 on the owner's word: tapping Episodes used to land on
    // the installed-sources list, which belongs in its own place.
    // Episodes is the DEFAULT tab (1.2.0, hygiene item 5): the
    // page opens on the episodes — the primary surface — with the
    // Play button directly under the header and the source strip
    // one stop below the tab bar. Pre-1.2.0 the page opened on
    // Overview, with genres + synopsis pushing even the actions
    // down the screen (owner: "UI is not good showing ep and all
    // that bottom screen").
    var tab by remember { mutableStateOf(1) }
    // Episode range chunk state (1.1.7): which 50-episode block the
    // Episodes tab shows (-1 = the block holding the next unwatched
    // episode), and the jump-to-episode field's text.
    var epRangeIdx by remember { mutableStateOf(-1) }
    var jumpText by remember { mutableStateOf("") }
    // Episode search (1.3.0): the query + the plain-words result
    // line. Search never filters the list — it JUMPS through the
    // same range-switch + pendingJumpEp path as go-to-episode,
    // so clearing it leaves the full list exactly as it was.
    var epSearchText by remember { mutableStateOf("") }
    var epSearchNote by remember { mutableStateOf<String?>(null) }
    // 1.17.1 (Defect 6): the plain note an unavailable
    // episode's tap leaves under the episodes header when no
    // source can play it (or the picked source lacks it).
    var epTapNote by remember { mutableStateOf<String?>(null) }
    // Filler labels (1.7.0): the verified filler episode set for
    // this show (AnimeFillerList, cross-validated and cached by
    // FillerGuide). Empty until — and unless — a verified set
    // exists; a show with no verified data simply shows no
    // labels, and the fetch never blocks the page.
    var fillerEpisodes by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val fillerContext = androidx.compose.ui.platform.LocalContext.current
    // Full payload only: slug candidates read synonyms,
    // and a partial attempt could cache a negative the
    // full title set would not have earned.
    LaunchedEffect(media?.id, fullLoaded) {
        if (!fullLoaded) return@LaunchedEffect
        val m = media ?: return@LaunchedEffect
        fillerEpisodes = FillerGuide.load(fillerContext, m)
    }
    // AniZip episode enrichment (1.17.8): real episode
    // titles, synopses and air dates merged onto the
    // AniList spine (see data/AniZip). Empty until — and
    // unless — AniZip answers for this show; the rows
    // render exactly as before while it is empty, and the
    // fetch never blocks the page. One load per show open;
    // AniZip itself caches per AniList id in memory, so
    // tab switches and range switches never refetch.
    var zipEpisodes by remember {
        mutableStateOf<Map<Int, com.xanyme.app.data.AniZipEpisode>>(emptyMap())
    }
    // Keyed on the ROUTE id, not the loaded media, and
    // retried while empty (1.22.0): synopsis enrichment is
    // independent of Primary tracker and sign-in state —
    // keyless AniZip by AniList id. A transient failure
    // (sync burst, 429, offline blip) must heal on its own
    // instead of leaving rows synopsis-free.
    LaunchedEffect(mediaId) {
        if (mediaId <= 0) return@LaunchedEffect
        var attempt = 0
        while (true) {
            val loaded = com.xanyme.app.data.AniZip.load(mediaId)
            if (loaded.isNotEmpty()) {
                zipEpisodes = loaded
                break
            }
            attempt++
            if (attempt >= 4) break
            kotlinx.coroutines.delay(attempt * 3_000L)
        }
    }
    // Minute-granularity clock for the next-episode countdown.
    var nowSec by remember { mutableStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(media?.nextAiringEpisode?.airingAt) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            nowSec = System.currentTimeMillis() / 1000
        }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val autoRowGate = remember { FocusGate() }
    // Row 307: whole-map State held unread at screen root;
    // only the failed-ids slice for THIS title's matches is
    // derived below, so an unrelated source's status change
    // never recomposes Details (README geometry untouched).
    val healthState = SourceHealth.statuses.collectAsState()
    // AniList sync state for the TV Tracking sheet (1.15.0) —
    // the same flow Settings' Account section renders.
    val syncUiState by AniListSync.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    val markContext = androidx.compose.ui.platform.LocalContext.current
    // Frequent pull on Details open (throttled + backoff-
    // gated inside the sync facades; IO only). The library
    // observation below applies a landing pull in place —
    // watched/status refresh without leaving the page, and
    // no layout or focus work is touched.
    LaunchedEffect(mediaId) {
        // Delayed behind the tap's own priority details
        // fetch (instant shell): the sync pull is
        // background gate traffic and must not take the
        // slot the viewer is waiting on. It still lands
        // on this page through the library observation.
        kotlinx.coroutines.delay(2_500L)
        com.xanyme.app.data.AniListSync.onDetailsOpen(markContext)
    }
    // Watched/completed ids for Hide-watched
    // recommendations (Patch F2), from the same library
    // observation — no extra query.
    var recWatchedIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    LaunchedEffect(mediaId) {
        db.library().all().collect { entries ->
            val entry = entries.firstOrNull { it.mediaId == mediaId }
            inLibrary = entry != null
            libraryStatus = entry?.status
            libraryScore = entry?.score
            watchedEp = entry?.watchedEpisode ?: 0
            recWatchedIds = entries.filter {
                com.xanyme.app.ui.theme
                    .isWatchedForRecommendations(
                        it.status, it.watchedEpisode
                    )
            }.map { it.mediaId }.toSet()
        }
    }
    // Entry DB refresh (fresh review P1-1): watched count
    // + per-episode progress re-read from the database
    // IMMEDIATELY on entry, in their own effect — not
    // behind the AniList media fetch in the load effect
    // below (rate gate and all), and never from the seed.
    // Room runs the reads off the main thread; they land
    // in milliseconds, before any Resume tap can be aimed.
    LaunchedEffect(mediaId) {
        // A failed read keeps whatever the library flow
        // already landed — never a false zero over it.
        try {
            watchedEp = db.library().get(mediaId)
                ?.watchedEpisode ?: 0
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the flow's value.
        }
        try {
            epProgress = db.progress().forMedia(mediaId)
                .associateBy { it.episode }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the current map.
        }
    }
    val recHistoryRows by db.history().all()
        .collectAsState(initial = emptyList())
    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(
        androidx.compose.ui.platform.LocalContext.current, isTv
    )

    // The per-source matching pass, shared by the page load and by
    // pairing changes (a pair / re-pair / unpair re-runs ONLY this,
    // not the whole page load).
    // Generation guard for the parallel matching below: a newer
    // run (pairing change, new title) supersedes an older one, so
    // a slow source from a stale run can never write into the
    // current list.
    var matchGeneration by remember { mutableStateOf(0) }
    // Seed retention (Patch A): keep the retained copy in
    // step with what is on screen, so backing out of the
    // player and returning repaints this exact state.
    LaunchedEffect(media, matches, pickChoice, fullLoaded) {
        val m = media ?: return@LaunchedEffect
        // Full payload only: a partial shell must never
        // overwrite the retained full seed (or become one
        // — its matches would be empty and Resume would
        // wait on a re-match it never needed).
        if (m.id == mediaId && fullLoaded &&
            isFullDetailsMedia(m)
        ) {
            DetailsSeedCache.put(
                DetailsSeed(
                    media = m,
                    matches = matches,
                    pickChoice = pickChoice,
                    atMs = System.currentTimeMillis()
                )
            )
        }
    }
    fun runMatching(
        mm: Media,
        chosenId: String? = pickChoice,
        // Pairing changes re-run from Checking (the old
        // entry must not stand); a page-load refresh
        // behind a seed keeps landed Has entries until
        // their fresh answer replaces them.
        preserveHas: Boolean = true
    ) {
        // No source matching on a partial shell, ever:
        // synonyms are missing, so a title search could
        // conclude a false NoMatch and poison the picker.
        // Matching starts when the full payload lands.
        if (!isFullDetailsMedia(mm)) return
        val enabled = LoadedExtensions.enabled()
        // Order (Patch A): manual pick first, then the
        // last-played source, then the rest — the first
        // launched take the semaphore slots.
        val byId = enabled.associateBy { it.id }
        val sources = com.xanyme.app.data.orderLastPlayedFirst(
            enabled.map { it.id },
            chosenId?.toLongOrNull(),
            lastPlayed?.sourceId
        ).mapNotNull { byId[it] }
        // Every source starts as Checking — including one whose
        // self-test failed (1.2.0, hygiene item 8): the check is
        // advisory, so a failed source is matched live like any
        // other and stays selectable with its warning if it has
        // the title.
        // Round 1: matching is PARALLEL and no source waits on
        // another. Before, sources matched one after another and
        // a source whose health check was still RUNNING was
        // skipped outright — left at "Checking…" in the picker
        // forever, unselectable, while its check never visibly
        // ended. Now every source matches live at once (the
        // health check is advisory; it never gates selection),
        // each under its own hard timeout, and each result lands
        // in the picker the moment IT answers — Play and the
        // picker work from whatever has landed, never blocked
        // behind the slowest source.
        val generation = ++matchGeneration
        val previousHas = if (preserveHas) {
            matches.filterIsInstance<SourceMatch.Has>()
                .associateBy { it.source.id }
        } else {
            emptyMap()
        }
        matches = sources.map { source ->
            previousHas[source.id] ?: SourceMatch.Checking(source)
        }
        val matchGate = kotlinx.coroutines.sync.Semaphore(3)
        for (source in sources) {
            scope.launch {
                matchGate.acquire()
                try {
                val health = SourceHealth.statusOf(source.id)
                val chosenManual = chosenId != null &&
                    source.id.toString() == chosenId
                // Patch A: the last-played source probes in
                // the manual lane too (never gate-blocked,
                // known entry, no title search); matching
                // the rest is background fallback only.
                val lastPlayedLane =
                    source.id == lastPlayed?.sourceId
                val manualLane = chosenManual || lastPlayedLane
                val out = withTimeoutOrNull(
                    if (manualLane) 45_000L else 20_000L
                ) {
                    // The viewer's CHOSEN source probes as
                    // manual (never gate-blocked); the rest
                    // are background and yield to it.
                    com.xanyme.app.data.TitleMatcher.match(
                        source, mm, db,
                        manual = manualLane,
                        lastPlayed = lastPlayed
                    )
                }
                if (generation != matchGeneration) return@launch
                val result: SourceMatch = when (out) {
                    is com.xanyme.app.data.TitleMatcher.Outcome.Found ->
                        SourceMatch.Has(
                            source, out.anime, out.episodes, paired = out.paired,
                            checkFailed = health is SourceStatus.Failed
                        )
                    is com.xanyme.app.data.TitleMatcher.Outcome.NotFound ->
                        SourceMatch.NoMatch(source)
                    is com.xanyme.app.data.TitleMatcher.Outcome.Errored ->
                        SourceMatch.Errored(source, out.error.plainUserReason())
                    null -> SourceMatch.Errored(
                        source,
                        java.util.concurrent.TimeoutException()
                            .plainUserReason()
                    )
                }
                matches = matches.map {
                    if (it.source.id == source.id) result else it
                }
                } finally { matchGate.release() }
            }
        }
    }

    // 1.22.18 (owner TV photo): two working sources said
    // "Couldn't check" and their cards did nothing on OK — a
    // background check failure locked manual selection out,
    // against the Aniyomi rule (manual use never gate-blocked).
    // Picking such a card now stores the pick AND re-probes
    // that one source as MANUAL (never gate-blocked, long
    // timeout); only its own card returns to Checking, the
    // other matches stand.
    val reprobeJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    fun reprobeSource(source: AnimeCatalogueSource, previousPick: String?) {
        val mm = media ?: return
        val generation = matchGeneration
        reprobeJob[0]?.cancel()
        matches = matches.map {
            if (it.source.id == source.id) SourceMatch.Checking(source) else it
        }
        reprobeJob[0] = scope.launch {
            val health = SourceHealth.statusOf(source.id)
            val out = withTimeoutOrNull(110_000L) {
                com.xanyme.app.data.TitleMatcher.match(
                    source, mm, db, manual = true,
                    lastPlayed = lastPlayed
                )
            }
            if (generation != matchGeneration) return@launch
            val result: SourceMatch = when (out) {
                is com.xanyme.app.data.TitleMatcher.Outcome.Found ->
                    SourceMatch.Has(
                        source, out.anime, out.episodes, paired = out.paired,
                        checkFailed = health is SourceStatus.Failed
                    )
                is com.xanyme.app.data.TitleMatcher.Outcome.NotFound ->
                    SourceMatch.NoMatch(source)
                is com.xanyme.app.data.TitleMatcher.Outcome.Errored ->
                    SourceMatch.Errored(source, out.error.plainUserReason())
                null -> SourceMatch.Errored(
                    source,
                    java.util.concurrent.TimeoutException().plainUserReason()
                )
            }
            matches = matches.map {
                if (it.source.id == source.id) result else it
            }
            // Persist only on Found (review P1): a failed
            // manual try restores the previous pick instead
            // of leaving selected==null banners lying while
            // another source has the anime.
            if (result is SourceMatch.Has) {
                db.source().setPick(
                    AnimeSourcePick(mediaId, source.id.toString())
                )
            } else if (pickChoice == source.id.toString()) {
                pickChoice = previousPick
                if (previousPick != null) {
                    db.source().setPick(
                        AnimeSourcePick(mediaId, previousPick)
                    )
                }
            }
        }
    }
    fun pickSource(match: SourceMatch) {
        val previousPick = pickChoice
        pickChoice = match.source.id.toString()
        if (match is SourceMatch.Has) {
            scope.launch {
                db.source().setPick(
                    AnimeSourcePick(mediaId, match.source.id.toString())
                )
            }
        } else {
            // Checking too: tapping upgrades the background
            // probe to a manual one now, not after it fails.
            reprobeSource(match.source, previousPick)
        }
    }

    LaunchedEffect(pairTick) {
        if (pairTick > 0 && fullLoaded) {
            // Pairing changed: the old entry must not
            // stand behind the seed-preserve road.
            media?.let { runMatching(it, preserveHas = false) }
        }
    }

    LaunchedEffect(mediaId, retryTick) {
        // Instant shell: whatever is on screen (full seed,
        // partial shell, or the skeleton) STAYS painted;
        // this fetch refreshes in place. It rides the
        // rate gate's priority lane (a user tap jumps
        // queued background work; spacing/429 still hold)
        // under a plain UI timeout — past it the shell
        // stays with an inline Retry banner, never a
        // black spinner. An explicit retry bypasses the
        // media cache.
        detailsLoading = true
        shellFailure = null
        error = false
        var timedOut = false
        val outcome = try {
            withTimeout(DETAILS_SHELL_TIMEOUT_MS) {
                AniListApi.mediaByIdOutcome(
                    mediaId,
                    forceRefresh = retryTick > 0,
                    priority = true
                )
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            // External cancellation (leaving the page)
            // is not a timeout: never swallow it.
            if (!isActive) throw e
            timedOut = true
            null
        }
        detailsLoading = false
        val fetched = outcome?.media
        if (fetched != null && isFullDetailsMedia(fetched)) {
            // Full payload refreshes in place: same id,
            // same poster URL, no geometry jump. It also
            // becomes the warm seed for the next tap.
            media = fetched
            fullLoaded = true
            shellFailure = null
            DetailsPartialSeedCache.put(fetched)
        } else if (media != null) {
            // Shell (or full seed) stays usable; say why
            // the full payload did not land, in plain
            // words, with Retry. A fetched-but-partial
            // shape is treated as not landed: matching
            // must never run on it.
            shellFailure = if (timedOut) {
                DetailsLoadFailure.TIMEOUT
            } else {
                outcome?.failure ?: DetailsLoadFailure.FAILED
            }
            if (!fullLoaded) {
                // Library/pick identity still lands from
                // the local DB (watched/progress already
                // did, above); matching waits for full.
                val entry = db.library().get(mediaId)
                inLibrary = entry != null
                libraryStatus = entry?.status
                libraryScore = entry?.score
                if (pickChoice == seed?.pickChoice) {
                    pickChoice =
                        db.source().pick(mediaId)?.sourceId
                }
                return@LaunchedEffect
            }
            // Full seed on screen + failed refresh: fall
            // through and re-match the seed exactly as
            // before; the banner offers Retry.
        } else {
            error = true
            return@LaunchedEffect
        }
        val m = media ?: return@LaunchedEffect
        // Source matching starts FIRST (1.23.4): episodes
        // are already painted from the AniList/cache
        // spine, and matching is the background leg the
        // viewer waits on — nothing local queues ahead
        // of it. Load the pick before matching so the
        // chosen source's probe is the manual one.
        val savedPick = db.source().pick(mediaId)?.sourceId
        // Match every installed source against this title (plan
        // Step 1; 1.1.9 matching rules live in runMatching).
        // Full payload only — runMatching guards it too.
        runMatching(m, savedPick)
        val entry = db.library().get(mediaId)
        inLibrary = entry != null
        libraryStatus = entry?.status
        libraryScore = entry?.score
        // Watched/progress are NOT re-read here (P1-1):
        // the entry DB refresh above already landed them,
        // and a second read behind the AniList fetch could
        // only overwrite a newer mark made meanwhile.
        // Load the saved Watch-from choice for this title — and ONLY
        // that. The previous shape silently fell back to the first
        // source that had the anime when no pick existed; the owner's
        // rule is that the choice is his tap (Auto included), so an
        // unpicked title stays unpicked until he chooses.
        // Patch A: a pick tapped on the seed while this
        // refresh was in flight is newer than the saved
        // read — never overwrite his tap with it.
        if (pickChoice == seed?.pickChoice) {
            pickChoice = savedPick
        }
    }

    if (media == null) {
        // No shell at all (deep link / process death /
        // nothing stashed): a skeleton in the exact hero
        // geometry while the priority fetch runs, then
        // the plain error with Retry. Never a spinner on
        // black. Back works throughout (handler above).
        if (error) {
            ErrorView("Couldn't load this anime.") { retryTick++ }
        } else {
            DetailsShellSkeleton(isTv = isTv, sidePad = sidePad)
        }
        return
    }
    val m = media!!
    // Synopsis, cleaned once per show (reviewer P2):
    // remembered on mediaId + description, paragraphs
    // preserved, shared by the TV chunks and the phone
    // Overview — the phone road used to re-run the whole
    // cleaner on every recomposition, and both faces
    // flattened paragraph breaks away.
    val cleanSynopsis = remember(mediaId, m.description) {
        cleanSynopsisText(m.description, preserveParagraphs = true)
            .takeIf { it.isNotBlank() }
    }

    // A source whose health check failed (at match time or since)
    // keeps its live match and gains the warning flag (1.2.0,
    // item 8) — pre-1.2.0 this mapping REPLACED any match with a
    // HealthFailed dead-end, which is what locked 123Anime out of
    // the picker in the owner's proof video.
    // Remembered (investigation #3, lag): runMatching writes
    // `matches` once per source and SourceHealth emits per phase,
    // so this derivation — and the chunking/counting below — must
    // not re-run on every unrelated recomposition of the body.
    val failedSourceIds by remember(matches) {
        derivedStateOf {
            matches.filterIsInstance<SourceMatch.Has>()
                .filter {
                    healthState.value[it.source.id] is
                        SourceStatus.Failed
                }
                .map { it.source.id }
                .toSet()
        }
    }
    val displayMatches = remember(matches, failedSourceIds) {
        matches.map { match ->
            if (match is SourceMatch.Has &&
                match.source.id in failedSourceIds &&
                !match.checkFailed
            ) {
                match.copy(checkFailed = true)
            } else {
                match
            }
        }
    }
    // The effective source — what the episode list shows and Play
    // uses, derived from the user's choice:
    //  - manual pick: exactly that source, no substitution (a
    //    failed check does not substitute it either — item 8);
    //  - Auto: the first source (in match order) that returned
    //    episodes for this title AND passed its check; if every
    //    candidate failed its check, the first candidate — a
    //    source that fails to return episodes is skipped, which
    //    is Auto's failover;
    //  - no pick yet: AUTO — the standing default the picker
    //    itself presents (its Auto row already renders selected
    //    when pickChoice is null). 1.17.1 (Defect 6): this
    //    branch used to yield NO effective source, so a title
    //    the viewer had never picked showed "select source"
    //    instead of its episodes — the Episodes tab is never
    //    gated behind a pick; the AniList list always shows,
    //    and resolution happens at tap time.
    val hasList = displayMatches.filterIsInstance<SourceMatch.Has>()
    val autoResolvedMatch = hasList.getOrNull(
        autoPickIndex(
            hasList.map {
                it.checkFailed || it.source.id in failedSourceIds
            }
        )
    )
    val selected = when {
        // Patch A: under Auto / no pick, the source that
        // actually played last is the effective source
        // once it has landed — Resume never waits for (or
        // lands on) a different source. A manual pick
        // still names exactly its own source.
        pickChoice == "auto" || pickChoice == null ->
            hasList.firstOrNull {
                it.source.id == lastPlayed?.sourceId
            } ?: autoResolvedMatch
        else -> hasList.firstOrNull { it.source.id.toString() == pickChoice }
    }

    // Related titles from AniList's relations graph (ANIME nodes
    // only — manga sources are filtered by the fetched `type`).
    val directRelated = m.relations?.edges.orEmpty().mapNotNull { e ->
        val n = e.node ?: return@mapNotNull null
        if (n.id == 0 || n.id == mediaId || n.type != "ANIME") null else e to n
    }
    // Overview season/sequel chips (KuroX pattern): direct
    // PREQUEL/SEQUEL relations, tap opens that season.
    // Empty on a partial shell (relations not landed yet);
    // they appear in place when the full payload lands.
    val seasonChips = remember(m.relations, m.id) {
        detailsSeasonChips(m)
    }
    // The full season chain (1.17.11, audit B2): the direct edges
    // alone show only the immediate neighbour season — season 1's
    // page never saw season 3. The walk fetches each season's own
    // relations and returns EVERY season of the franchise in air
    // order; until it lands (and if it finds nothing beyond the
    // direct edges) the direct list below stands as-is.
    var walkedSeasons by remember(mediaId) {
        mutableStateOf<List<com.xanyme.app.data.Media>?>(null)
    }
    // Deferred (instant shell): the season-chain walk is
    // sequential background gate traffic and must never
    // compete with the tap's own fetch or the next tap.
    // It starts only after the full payload has painted,
    // sooner when the viewer actually opens Overview /
    // Related, and the direct relations above stand until
    // it lands. Once walked, tab switches never re-walk.
    LaunchedEffect(mediaId, fullLoaded, tab) {
        if (!fullLoaded || walkedSeasons != null) {
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(
            if (tab == 0 || tab == 3) 600L else 4_000L
        )
        if (walkedSeasons == null) {
            walkedSeasons =
                com.xanyme.app.data.AniListApi.franchiseSeasonChain(m)
        }
    }
    val related = remember(directRelated, walkedSeasons, m.id) {
        val chain = walkedSeasons
        if (chain.isNullOrEmpty()) {
            directRelated
        } else {
            val chainIds = chain.map { it.id }.toSet()
            // Season captions by air order relative to THIS title:
            // earlier = Prequel, later = Sequel (the caption is
            // the only use the rows make of the edge).
            val openKey = com.xanyme.app.data.AniListApi.airDateKey(m)
            val seasonPairs = chain.map { node ->
                val nodeKey =
                    com.xanyme.app.data.AniListApi.airDateKey(node)
                val type = when {
                    nodeKey == Long.MAX_VALUE || openKey == Long.MAX_VALUE ->
                        directRelated.firstOrNull { it.second.id == node.id }
                            ?.first?.relationType ?: "SEQUEL"
                    nodeKey < openKey -> "PREQUEL"
                    else -> "SEQUEL"
                }
                com.xanyme.app.data.RelationEdge(type) to node
            }
            // Non-season relations (side stories, spin-offs, …)
            // keep their direct edges, minus anything the chain
            // already covers.
            val rest = directRelated.filter { (e, n) ->
                n.id !in chainIds &&
                    e.relationType != "SEQUEL" && e.relationType != "PREQUEL"
            }
            seasonPairs + rest
        }
    }
    val hasRelated = related.isNotEmpty()

    // A selected Related/Recommendations tab whose data
    // disappears (refresh landing empty) must fall back
    // to Episodes, never leave an empty body with no tab
    // shown selected.
    LaunchedEffect(tab, hasRelated, m.recommendations) {
        val recEmpty = m.recommendations?.nodes.isNullOrEmpty()
        if ((tab == 3 && !hasRelated) || (tab == 4 && recEmpty)) {
            tab = 1
        }
    }

    // AniList per-episode titles + thumbnails (1.1.7), mapped by
    // episode number. AniList's titles arrive as "Episode 12 - The
    // Real Title"; the number is parsed out and the prefix stripped
    // so rows can show "Episode 12" and the real title separately.
    // Entries whose title carries no number fall back to their list
    // position. Coverage is AniList's — partial, and absence is
    // graceful (the rows fall back to the source's own title).
    // The mapping itself lives in data/buildStreamEpisodeMap
    // (1.8.0): it MERGES duplicate entries per number instead of
    // keeping the first outright — AniList's list can carry the
    // same episode from several streaming sites, and a first
    // entry with no thumbnail used to poison the number for the
    // duplicate that had one (the owner's One Piece rows: plain
    // titles, empty thumbnail boxes, on episodes AniList does
    // carry). The map builder is pure, so the gates drive it
    // with One Piece-shaped fixtures directly.
    val streamEps: Map<Int, com.xanyme.app.data.StreamingEpisode> = remember(m.streamingEpisodes) {
        com.xanyme.app.data.buildStreamEpisodeMap(m.streamingEpisodes)
    }

    // Episode ranges: blocks of 50, so a 1,000-episode show stays
    // navigable. The effective block defaults to the one holding
    // the next unwatched episode; watched/progress state lives
    // outside the blocks (epProgress / watchedEp), so it survives
    // switching.
    //
    // AniList-anchored (owner ruling, 1.1.9): the blocks chunk the
    // ANCHORED list — AniList's count and numbering, the selected
    // source's episodes matched on by number, gaps visible as
    // unavailable, the source's extras appended at the end. When
    // AniList reports no episode count, the anchor falls back to
    // the source's own list exactly as it stands.
    // The spine's length (1.17.7): the AIRED count, not
    // AniList's planned total. latestAiredCount already
    // encodes the rule (a releasing show: next episode − 1;
    // a finished show: the total); the planned total is the
    // fallback when aired is unknowable. Before, a releasing
    // show's list ran to its announced total — rows beyond
    // the aired count that no source could ever have, all
    // reading "not on this source". The header already spoke
    // in aired terms ("10 so far"); the list now matches it.
    val spineCount: Int? = remember(
        m.status, m.episodes, m.nextAiringEpisode,
        zipEpisodes
    ) {
        com.xanyme.app.data.latestAiredCount(
            m.status, m.episodes, m.nextAiringEpisode?.episode
        ) ?: m.episodes
            // Instant episodes (1.23.4): a partial shell
            // whose card carried no episode count still
            // paints the spine from the AniZip cache the
            // moment it lands, instead of "Not aired yet"
            // until the full AniList payload arrives.
            ?: zipEpisodes.keys.maxOrNull()
    }
    val anchoredEps: List<com.xanyme.app.data.AnchoredEpisode> =
        remember(selected?.source?.id, selected?.episodes, spineCount, streamEps) {
            com.xanyme.app.data.anchorEpisodes(
                spineCount, streamEps, selected?.episodes ?: emptyList()
            )
        }
    // 1.17.7 Details additions, all from the one Details
    // fetch: per-anime recommendations (rating order, the
    // show itself and duplicates dropped, capped at 12),
    // the non-spoiler tags (rank order), and the trailer.
    // Patch F2: Hide watched (on by default) and Hide
    // adult (on by default) filter this list too — the
    // AniList recommendations field carries no isAdult
    // argument, so adult filtering is client-side here.
    val hideWatchedRecs = com.xanyme.app.ui.theme
        .AppearanceStore.hideWatchedRecommendations
    val hideAdultRecs = com.xanyme.app.ui.theme
        .AppearanceStore.hideAdult
    val recommendationList: List<com.xanyme.app.data.Media> =
        remember(
            m.recommendations, recWatchedIds, recHistoryRows,
            hideWatchedRecs, hideAdultRecs
        ) {
            val seen = HashSet<Int>()
            val watchedIds = if (hideWatchedRecs) {
                recWatchedIds +
                    recHistoryRows.map { it.mediaId }.toSet()
            } else {
                emptySet()
            }
            m.recommendations?.nodes.orEmpty()
                .filter { it.mediaRecommendation != null }
                .sortedByDescending { it.rating ?: 0 }
                .mapNotNull { it.mediaRecommendation }
                .filter { it.id != 0 && it.id != m.id && seen.add(it.id) }
                .filter { it.id !in watchedIds }
                .filter { !hideAdultRecs || !it.isAdult }
                .take(12)
        }
    val visibleTags: List<com.xanyme.app.data.MediaTag> = remember(m.tags) {
        m.tags.orEmpty()
            .filter { !it.isMediaSpoiler && !it.isGeneralSpoiler }
            .sortedByDescending { it.rank ?: 0 }
    }
    val trailerId: String? = remember(m.trailer) { m.trailerYoutubeId() }
    var trailerOpen by remember { mutableStateOf(false) }
    val epChunks: List<List<com.xanyme.app.data.AnchoredEpisode>> =
        remember(anchoredEps) { anchoredEps.chunked(50) }
    // The ranges as (first, last) number pairs for the rail item.
    val epRanges: List<Pair<Int, Int>> =
        remember(epChunks) { epChunks.map { it.first().number to it.last().number } }
    // How many of the anchored episodes the selected source
    // actually has — the coverage the strip and headers speak
    // ("9 of 12 episodes"). Extras don't count toward it.
    val matchedCount = remember(anchoredEps) {
        anchoredEps.count { it.sourceEpisode != null && !it.isExtra }
    }
    val autoChunkIdx = if (epChunks.isEmpty()) 0 else {
        val nextNum = watchedEp + 1
        epChunks.indexOfFirst { chunk -> chunk.any { it.number == nextNum } }
            .takeIf { it >= 0 } ?: 0
    }
    val activeChunkIdx = if (epRangeIdx in epChunks.indices) epRangeIdx else autoChunkIdx
    val activeChunk = epChunks.getOrNull(activeChunkIdx) ?: emptyList()

    // LazyColumn index of the "Watch from" header item in the
    // tabbed layout (1.1.5): header item, actions item, tabs item,
    // then the header — constant, since genres/synopsis now live
    // under the Overview tab instead of preceding the picker.
    val watchFromItemIndex = 3

    LaunchedEffect(focusPickerTick) {
        // Phone only: the TV pane runs its own picker-focus
        // effect against its own list + requester (1.15.0) —
        // this list and requester are not composed on TV.
        if (focusPickerTick > 0 && !isTv) {
            listState.motionScrollToItem(watchFromItemIndex)
            // 1.17.5: this was the tree's one BARE
            // requestFocus — an unattached throw here had
            // no guard at all. Attach-gated like every
            // other claim now.
            autoRowGate.claim()
        }
    }

    // A new title (or a new effective source) starts the Episodes
    // tab back on its automatic range.
    LaunchedEffect(mediaId, selected?.source?.id) {
        epRangeIdx = -1
        jumpText = ""
        epSearchText = ""
        epSearchNote = null
        epTapNote = null
    }

    // Jump-to-episode: once the target's range is active, scroll
    // the target ROW into view. Since the lag restructure
    // (2026-12-02) every episode row is its own LazyColumn item,
    // so the scroll target is the row's own index: header,
    // actions, tabs, the source strip (when matches exist), the
    // episodes header, and — on multi-range shows, the only ones
    // a jump can target — the jump row and the range rail precede
    // the first row. The target row itself takes focus and clears
    // [pendingJumpEp] once composed.
    // (Pre-restructure this scrolled to the two-pane item, index
    // 6; pre-1.2.0 to 5 — the jump row, not the pane: the count
    // forgot the strip item.)
    var pendingJumpEp by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(pendingJumpEp, activeChunkIdx) {
        val n = pendingJumpEp ?: return@LaunchedEffect
        // TV runs the twin of this effect against its own list
        // state inside the TV pane (1.15.0).
        if (isTv) return@LaunchedEffect
        val pos = activeChunk.indexOfFirst { it.number == n }
        if (pos >= 0) {
            val firstRowIndex = 3 +
                1 +
                (if (epChunks.size > 1) 2 else 0)
            listState.motionScrollToItem(firstRowIndex + pos)
        }
    }

    var pendingPlayEp by remember { mutableStateOf<Int?>(null) }
    var pendingPlaySinceMs by remember {
        mutableStateOf(0L)
    }
    fun playEpisode(epNum: Int) {
        // Drain yields to the tap (Patch A): background
        // Quality extraction never competes with Resume.
        ExtensionBridge.yieldDrainsToManualTap()
        // Patch A fast path: what played last is known, so
        // Resume goes DIRECT — one source, manual lane in
        // the player resolver, no waiting for matching and
        // no landing on a different Auto source. Matching
        // is the background fallback if the direct road
        // fails. Guards: a manual pick of another source
        // wins; a last-played source that already answered
        // NoMatch/Errored (or landed without this episode)
        // does not block the landed effective source.
        val lp = lastPlayed
        val lpMatch = lp?.let { identity ->
            matches.firstOrNull {
                it.source.id == identity.sourceId
            }
        }
        val manualOtherPick = pickChoice != null &&
            pickChoice != "auto" &&
            pickChoice != lp?.sourceId?.toString()
        val lpAnsweredDead = lpMatch is SourceMatch.NoMatch ||
            lpMatch is SourceMatch.Errored ||
            lpMatch is SourceMatch.HealthFailed ||
            (lpMatch is SourceMatch.Has &&
                lpMatch.episodes.none {
                    it.episode_number % 1f == 0f &&
                        it.episode_number.toInt() == epNum
                })
        if (lp != null && lp.usable && !manualOtherPick &&
            !lpAnsweredDead &&
            LoadedExtensions.enabled()
                .any { it.id == lp.sourceId } &&
            (selected == null ||
                ((pickChoice == null || pickChoice == "auto") &&
                    selected.source.id != lp.sourceId))
        ) {
            pendingPlayEp = null
            epTapNote = null
            // Cap like the session road below (fresh
            // review P1-1): watched == total asked for a
            // nonexistent total+1. Proven maxes only — a
            // landed source list, or a FINISHED show's
            // aired total; a releasing show's spine never
            // caps below an episode that may have just
            // aired (the direct road + fallback decide).
            val knownMaxEp = listOfNotNull(
                (lpMatch as? SourceMatch.Has)?.episodes
                    ?.maxOfOrNull { it.episode_number.toInt() },
                selected?.episodes
                    ?.maxOfOrNull { it.episode_number.toInt() },
                spineCount?.takeIf {
                    m.nextAiringEpisode?.episode == null
                }
            ).maxOrNull()
            onPlay(
                com.xanyme.app.data.capResumeEpisode(
                    epNum, knownMaxEp
                )
            )
            return
        }
        if (selected != null) {
            // Cap to an episode the source actually has
            // (1.22.34): Play with watched == aired asked
            // for aired+1, a nonexistent episode.
            val maxEp = selected.episodes
                .maxOfOrNull { it.episode_number.toInt() }
            val cappedEp = com.xanyme.app.data
                .capResumeEpisode(epNum, maxEp)
            // Play through the effective source — the one he picked,
            // or the one Auto resolved to.
            val token = PlaybackStore.put(
                PlaybackRequest(
                    source = selected.source,
                    anime = selected.anime,
                    episodes = selected.episodes,
                    mediaId = mediaId,
                    title = m.titleText(),
                    coverUrl = m.coverUrl()
                )
            )
            onPlaySession(token, cappedEp)
        } else if (!fullLoaded &&
            LoadedExtensions.enabled().isNotEmpty()
        ) {
            // Partial shell, no last-played road: Play is
            // focusable/tappable at frame 0 and queues
            // plainly — matching starts when the full
            // payload lands, then the pending tap fires.
            // Never dead, never a guessed source.
            pendingPlayEp = epNum
            pendingPlaySinceMs = System.currentTimeMillis()
            epTapNote = if (shellFailure != null) {
                "Couldn't load full details yet — " +
                    "tap Retry below, then Play."
            } else {
                "Loading full details… Play will start " +
                    "as soon as your source is found."
            }
        } else if (LoadedExtensions.enabled().isEmpty()) {
            // Nothing is installed at all: route to Sources with
            // the start-here guidance instead of ending on a bare
            // player error. (Pre-1.2.0 this branch also fired when
            // every installed source had FAILED its check — with
            // item 8 a failed check no longer locks a source out,
            // so installed-but-failed sources go to the picker,
            // where they can be picked and tried.)
            onOpenSources()
        } else if (matches.any { it is SourceMatch.Checking }) {
            // Resume direct: wait for matching, then play
            // automatically — no source-select extra step.
            // Bounded (Patch A): all-fail or the timeout
            // un-parks to the picker, never stuck.
            pendingPlayEp = epNum
            pendingPlaySinceMs = System.currentTimeMillis()
            epTapNote = "Finding your source…"
        } else {
            // No effective source: since 1.17.1 (Defect 6) a
            // no-pick title resolves through Auto, so this
            // branch means NO installed source has this title
            // at all. The road is the picker: switch to the
            // Sources tab, scroll to the Watch-from picker and
            // put focus on it, where what each source said is
            // visible.
            tab = 2
            focusPickerTick++
        }
    }
    LaunchedEffect(
        selected?.source?.id, pendingPlayEp, matches,
        fullLoaded, shellFailure
    ) {
        val ep = pendingPlayEp ?: return@LaunchedEffect
        // Shell failed to land full: un-park plainly
        // beside the Retry banner instead of sending the
        // viewer to a picker that has checked nothing.
        if (!fullLoaded && shellFailure != null &&
            selected == null
        ) {
            pendingPlayEp = null
            epTapNote = "Couldn't load full details yet — " +
                "tap Retry below, then Play."
            return@LaunchedEffect
        }
        while (pendingPlayEp == ep) {
            val waited = System.currentTimeMillis() -
                pendingPlaySinceMs
            when (com.xanyme.app.data.pendingPlayDecision(
                hasSelected = selected != null,
                // Still loading the full payload counts as
                // checking: matching has not even started,
                // so an empty match list must not read as
                // "every source answered no".
                anyChecking = !fullLoaded || matches.any {
                    it is SourceMatch.Checking
                },
                waitedMs = waited
            )) {
                com.xanyme.app.data.PendingPlayDecision.FIRE -> {
                    pendingPlayEp = null
                    epTapNote = null
                    playEpisode(ep)
                    break
                }
                com.xanyme.app.data.PendingPlayDecision.PICKER -> {
                    // All sources answered with no match, or
                    // matching outran the wait budget: the
                    // tap un-parks to the picker (matching
                    // keeps running behind it) instead of
                    // sitting on "Finding your source…".
                    pendingPlayEp = null
                    epTapNote =
                        "Couldn't find it yet — pick a source " +
                            "in Watch from."
                    tab = 2
                    focusPickerTick++
                    break
                }
                com.xanyme.app.data.PendingPlayDecision.WAIT ->
                    kotlinx.coroutines.delay(500L)
            }
        }
    }

    // An unavailable episode tapped (1.17.1, Defect 6): the
    // episode is on AniList's list — the list is the truth —
    // but the effective source doesn't carry this number
    // (some sources skip episodes). Under Auto the tap
    // itself resolves: the first OTHER source in match
    // order that has this episode number plays it, and the
    // saved pick stays Auto. Under a specific pick the app
    // says so in plain words and points at the Watch from
    // road. It never renumbers AniList's list and never
    // silently drops the episode.
    fun onUnavailableEpisode(epNum: Int) {
        // Partial shell: no source has been checked yet,
        // so "unavailable" would be a lie. Queue the tap
        // through Play's plain waiting road instead.
        if (!fullLoaded) {
            playEpisode(epNum)
            return
        }
        val auto = pickChoice == null || pickChoice == "auto"
        if (auto) {
            val alt = hasList.firstOrNull { match ->
                match.source.id != selected?.source?.id &&
                    match.episodes.any {
                        it.episode_number % 1f == 0f && it.episode_number.toInt() == epNum
                    }
            }
            if (alt != null) {
                val token = PlaybackStore.put(
                    PlaybackRequest(
                        source = alt.source,
                        anime = alt.anime,
                        episodes = alt.episodes,
                        mediaId = mediaId,
                        title = m.titleText(),
                        coverUrl = m.coverUrl()
                    )
                )
                onPlaySession(token, epNum)
            } else {
                epTapNote = "No installed source has episode $epNum."
            }
        } else {
            epTapNote = "${selected?.source?.name ?: "This source"} doesn't have episode $epNum — " +
                "you can pick another source in Watch from."
        }
    }

    // Mark watched / unwatched from the episode row (1.2.0, R2).
    // Watched: the library's watched count advances to at least
    // this episode (never backwards), the episode's saved position
    // is cleared, and reaching the show's total completes it.
    // Unwatched: the count retreats to just before this episode
    // and its saved position is cleared. Continue Watching and the
    // rows' states all read these same stores, so they follow.
    fun markEpisode(n: Int, watched: Boolean) {
        scope.launch {
            val entry = db.library().get(mediaId)
            val total = m.episodes
            // Verified total only (1.22.21): a known AniList
            // total with NO next episode airing. A stale/
            // split-cour total with ep 22 already scheduled
            // must never auto-complete at 21 — COMPLETED
            // pushed to a tracker inflates progress to the
            // full total server-side and ticks every episode.
            val verifiedTotal = total?.takeIf {
                it > 0 && m.nextAiringEpisode?.episode == null
            }
            if (watched) {
                // Base on the DB row just read, not the
                // possibly stale UI count: a sync landing
                // between composition and tap must not be
                // regressed by marking a lower episode.
                val newWatched = maxOf(
                    entry?.watchedEpisode ?: watchedEp, n
                )
                val base = entry ?: LibraryEntry(
                    mediaId = mediaId,
                    title = m.titleText(),
                    coverUrl = m.coverUrl(),
                    status = "WATCHING",
                    watchedEpisode = 0,
                    totalEpisodes = total,
                    lastWatched = System.currentTimeMillis()
                )
                // 1.22.36 owner: Library explicit Add only.
                // Marking/watching never creates a Library row.
                if (entry != null) LibraryStore(db).upsert(
                    base.copy(
                        watchedEpisode = newWatched,
                        status = if (verifiedTotal != null && newWatched >= verifiedTotal) {
                            "COMPLETED"
                        } else if (base.status == "PLANNING" ||
                            (base.status == "COMPLETED" &&
                                total != null && total > 0 &&
                                newWatched < total)
                        ) {
                            // Partial COMPLETED is not
                            // complete: heal to Watching.
                            "WATCHING"
                        } else {
                            base.status
                        },
                        lastWatched = System.currentTimeMillis()
                    )
                )
                // No auto Watching/Library from watching.
                watchedEp = newWatched
                // Delete watched downloads (Round 1): a manual
                // mark outside the player deletes that episode's
                // download at once when the switch is on — no
                // file is playing here, so no timing trap.
                DownloadEngine.deleteWatchedIfEnabled(markContext, mediaId, n)
            } else {
                if (n <= watchedEp) {
                    val newWatched = n - 1
                    if (entry != null) {
                        LibraryStore(db).upsert(
                            entry.copy(
                                watchedEpisode = newWatched,
                                status = if (entry.status == "COMPLETED") "WATCHING" else entry.status,
                                lastWatched = System.currentTimeMillis()
                            )
                        )
                        if (entry.status == "COMPLETED") libraryStatus = "WATCHING"
                    }
                    watchedEp = newWatched
                }
            }
            db.progress().deleteForEpisode(mediaId, n)
            epProgress = epProgress - n
        }
    }

    // Set (or clear, with null) this title's library status —
    // the write behind the TV My List sheet (1.15.0). Goes
    // through LibraryStore like every library write on this
    // screen; an existing entry keeps its watched count and
    // score, a new entry starts from the current progress.
    fun setLibraryStatus(newStatus: String?) {
        scope.launch {
            if (newStatus == null) {
                LibraryStore(db).delete(mediaId)
                inLibrary = false
                libraryStatus = null
                libraryScore = null
            } else {
                val entry = db.library().get(mediaId)
                val base = entry ?: LibraryEntry(
                    mediaId = mediaId,
                    title = m.titleText(),
                    coverUrl = m.coverUrl(),
                    status = newStatus,
                    watchedEpisode = watchedEp,
                    totalEpisodes = m.episodes,
                    lastWatched = System.currentTimeMillis()
                )
                LibraryStore(db).upsert(
                    base.copy(status = newStatus, lastWatched = System.currentTimeMillis())
                )
                inLibrary = true
                libraryStatus = newStatus
                if (entry == null) libraryScore = null
            }
        }
    }

    // ---- TV Details (premium normal scroll, owner
    // 2026-12-17): ONE LazyColumn — header (poster full
    // size, title/story/stats), actions, tabs and the
    // active tab's body are all items of the same list.
    // The poster scrolls away at full size, never shrinks,
    // never collapses, never pins; tabs are non-sticky and
    // scroll with the page. This replaces the fixed-chrome
    // + body-list frame whose full header left too small a
    // body viewport (focused cards/rows cut off at the
    // bottom) and whose slim-bar latch the owner rejected.
    // Header (poster + "Your progress", pills, title,
    // romaji, synopsis, stat card, countdown), actions
    // (Resume/Play, Trailer, Download, Status — all pill),
    // the focus-select tab row, then the body — episode
    // rows stay individual lazy items, so the recycling
    // discipline holds. Every action/data path is the
    // screen's existing engine, shared with the phone
    // face (untouched); only TV presentation is here.
    val tvDetailsPane: @Composable () -> Unit = {
        val tvContext = androidx.compose.ui.platform.LocalContext.current
        val tvListState = androidx.compose.foundation.lazy.rememberLazyListState()
        // Tab-focus debounce job (plain holder, written
        // from focus callbacks): sweeping Left/Right across
        // the tab row must not rebuild the body under every
        // tab it crosses — only the tab focus settles on
        // (220 ms) switches. Centre/click applies at once.
        val tvTabDebounceJob =
            remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
        // Quick-Down tab select (reviewer P1): the tab
        // focus currently holds, and the pending
        // move-into-body job after a Down that applied a
        // debounced tab immediately (see handleTabDown).
        val tvTabFocusedIndex = remember { intArrayOf(-1) }
        val tvTabDownJob =
            remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
        val tvBodyFocused = remember { booleanArrayOf(false) }
        val tvDensity = androidx.compose.ui.platform.LocalDensity.current
        val tvScaleValue = com.xanyme.app.ui.tv.LocalTvScale.current
        val tvPlayGate = remember { FocusGate() }
        val tvPickerGate = remember { FocusGate() }
        val tvFirstRowGate = remember { FocusGate() }
        // Whole-list focus host: player/sheet return claims
        // this when Play is scrolled out of composition —
        // enter lands on the first visible focusable at the
        // restored scroll place instead of focus nowhere.
        val tvListHostGate = remember { FocusGate() }
        // Downloads (1.16.0): the engine's live item list — the
        // episode rows' download-state lines and the select
        // mode's Downloaded locks read it, keyed by (mediaId,
        // episode number, the effective source's id).
        val downloadItems by DownloadEngine.items.collectAsState()
        // 1.23.13 scroll fix: the episode tab's download
        // lookups were rebuilt inside the LazyColumn DSL
        // on every pane recomposition. Hoisted and
        // remembered here; same keys, same values.
        val tvSelSourceId = selected?.source?.id?.toString().orEmpty()
        val tvDownloadedEps = remember(downloadItems, mediaId, tvSelSourceId) {
            downloadItems
                .filter {
                    it.mediaId == mediaId && it.sourceId == tvSelSourceId &&
                        it.state == DownloadState.DONE
                }
                .map { it.episodeNumber }
                .toSet()
        }
        val tvDownloadsByEp = remember(downloadItems, mediaId, tvSelSourceId) {
            downloadItems.filter {
                it.mediaId == mediaId && it.sourceId == tvSelSourceId
            }.associateBy { it.episodeNumber }
        }
        // 1.23.14 scroll fix: the cover URL every episode
        // row's thumbnail placeholder falls back to was
        // re-derived (URL upgrade string work) inside each
        // row item on every recomposition. Derived once
        // here; same value, same rows.
        val tvCoverUrl = remember(m.id, m.coverImage) { m.coverUrl() }
        // Saveable: survives the player/related push-pop so
        // return is recognised as a return (restore place),
        // not a fresh entry (claim Play at top).
        var tvFocusClaimed by androidx.compose.runtime.saveable
            .rememberSaveable { mutableStateOf(false) }
        // Download select mode (spec §3): the ticked episode
        // numbers, spanning ranges; entering lands on the
        // Episodes tab, leaving (tab switch / Cancel / confirm)
        // clears the ticks.
        var selectMode by remember { mutableStateOf(false) }
        var pickedEps by remember { mutableStateOf<Set<Int>>(emptySet()) }
        var tvSelectFocusTick by remember { mutableStateOf(0) }
        // Body bring-into-view spec (1.22.16 review): pivot
        // floored by a ~72du bottom margin (the safe frame's
        // inset wins where it is larger; 96du in download
        // select mode, clearing the select bar that overlays
        // the body's bottom), so the focused last row is
        // actually scrolled clear of the bottom edge /
        // overscan / select bar — the end spacer and bottom
        // contentPadding below only provide the room for
        // that scroll. Provided around the pane Column
        // below; the body's nested horizontal LazyRows /
        // range rails re-provide the PLATFORM spec (the
        // HomeScreen pattern), so horizontal strip
        // behaviour is untouched and the margin governs
        // the vertical body list only.
        val platformBringIntoViewSpec = LocalBringIntoViewSpec.current
        val tvSpecSafeFrame = LocalTvSafeFrame.current
        val tvBodyBottomMarginPx = with(tvDensity) {
            if (selectMode && tab == 1) {
                du(96f)
            } else {
                maxOf(du(72f), tvSpecSafeFrame.insetVDp.dp)
            }.toPx()
        }
        val tvBodyTopMarginPx = with(tvDensity) { du(12f).toPx() }
        val tvBodyBringIntoViewSpec = remember(
            tvBodyBottomMarginPx, tvBodyTopMarginPx
        ) {
            TvDetailsBringIntoViewSpec(
                tvBodyBottomMarginPx, tvBodyTopMarginPx
            )
        }
        fun exitSelectMode() {
            selectMode = false
            pickedEps = emptySet()
        }
        fun applyTab(i: Int) {
            if (i != 1 && selectMode) exitSelectMode()
            tab = i
            // NO scroll reset: the list keeps its exact
            // place, tabs stay where the viewer left them,
            // the new body starts below them. (The old
            // scroll-to-top on every tab landing was the
            // "lands on Ep 1 then jumps to top" class.)
        }
        fun selectTab(i: Int, immediate: Boolean = false) {
            // 1.22.21 (owner): tabs change on OK/tap only.
            // Focus landing on a tab highlights it and
            // nothing else — no debounce, no focus-select.
            tvTabDebounceJob[0]?.cancel()
            tvTabDownJob[0]?.cancel()
            applyTab(i)
        }
        // Down from a tab is ordinary focus travel into
        // the SELECTED tab's body; it never selects the
        // focused-but-unselected tab (OK does that).
        fun handleTabDown(i: Int): Boolean = false
        // Overview synopsis is plain text (owner
        // 2026-12-18): never focusable/selectable. Down/Up
        // from the last focusable above it (genre chips, or
        // the tabs when there are no genres) scrolls the
        // page instead; focus stays on buttons/tabs/
        // episodes only. At the scroll ends the key is NOT
        // consumed, so ordinary focus travel resumes.
        fun overviewScroll(down: Boolean): Boolean {
            if (tab != 0) return false
            val can = if (down) {
                tvListState.canScrollForward
            } else {
                tvListState.canScrollBackward
            }
            if (!can) return false
            val stepPx = 170f * tvScaleValue * tvDensity.density
            scope.launch {
                // Patch D: D-pad step is instant in
                // Reduced/Off, animated only in On.
                if (com.xanyme.app.ui.theme.XMotion.isOn) {
                    tvListState.animateScrollBy(
                        if (down) stepPx else -stepPx
                    )
                } else {
                    tvListState.scrollBy(
                        if (down) stepPx else -stepPx
                    )
                }
            }
            return true
        }
        // The pick write path (the same one the phone Sources
        // tab performs): the in-memory choice and the stored
        // per-anime pick move together.
        fun setPick(choice: String) {
            pickChoice = choice
            scope.launch { db.source().setPick(AnimeSourcePick(mediaId, choice)) }
        }
        // Play autofocus on fresh entry; on return from
        // the player / a related title (claimed flag is
        // saveable, scroll place restored by the list
        // state) focus returns to Play when the header is
        // composed, else to the first visible focusable at
        // the restored place — never nowhere, never a
        // 10 s claim on a detached Play gate that yanks
        // focus when the viewer later scrolls top.
        LaunchedEffect(Unit) {
            if (!tvFocusClaimed) {
                tvFocusClaimed = true
                // Open at the very top: poster whole, Play
                // claimed without scrolling it off (the
                // bring-into-view spec now asks for no
                // scroll when Play is already visible).
                runCatching { tvListState.scrollToItem(0) }
                // Bounded: a Play gate that never attaches
                // must not claim minutes later under a
                // viewer who has already driven elsewhere.
                tvPlayGate.claim(2_000L)
            } else {
                kotlinx.coroutines.delay(60)
                // Return claim, no steal (reviewer P1): if
                // the framework already restored focus
                // somewhere in the list (the episode row
                // the viewer left), that place stands —
                // the old unconditional claim yanked it to
                // Play / the first visible control.
                if (!tvListHostGate.isFocused) {
                    if (tvPlayGate.isAttached) {
                        tvPlayGate.claim(1_000L)
                    } else {
                        tvListHostGate.claim(1_000L)
                    }
                }
            }
        }
        // Sheet/dialog return: if closing one leaves focus
        // nowhere in the list (framework return missed),
        // claim Play / first visible. If focus already
        // returned to the opener, the host witness is true
        // and nothing is stolen.
        val tvOverlayWasOpen = remember { booleanArrayOf(false) }
        LaunchedEffect(
            statusSheetOpen, trackingSheetOpen, trailerOpen,
            epActionFor, pairingSource
        ) {
            val open = statusSheetOpen || trackingSheetOpen ||
                trailerOpen || epActionFor != null ||
                pairingSource != null
            val wasOpen = tvOverlayWasOpen[0]
            tvOverlayWasOpen[0] = open
            if (wasOpen && !open && tvFocusClaimed) {
                kotlinx.coroutines.delay(80)
                if (!tvListHostGate.isFocused) {
                    if (tvPlayGate.isAttached) {
                        tvPlayGate.claim(1_000L)
                    } else {
                        tvListHostGate.claim(1_000L)
                    }
                }
            }
        }
        // Fresh review P1 (1.22.74): Retry banner exit
        // must not strand D-pad focus nowhere — when the
        // banner leaves (retry tapped or success) and no
        // list focus survived, claim Play/host once.
        val tvBannerWasShown = remember { booleanArrayOf(false) }
        LaunchedEffect(shellFailure) {
            val shown = shellFailure != null
            val wasShown = tvBannerWasShown[0]
            tvBannerWasShown[0] = shown
            if (wasShown && !shown && tvFocusClaimed) {
                kotlinx.coroutines.delay(80)
                if (!tvListHostGate.isFocused) {
                    if (tvPlayGate.isAttached) {
                        tvPlayGate.claim(1_000L)
                    } else {
                        tvListHostGate.claim(1_000L)
                    }
                }
            }
        }
        // Back leaves download select mode first; the
        // screen's own Back (pop) is next. Registered after
        // the outer handler, so it wins while selecting.
        BackHandler(enabled = selectMode) { exitSelectMode() }
        // "See sources" (the Episodes empty states): the
        // Sources tab opens and focus lands on its Auto card —
        // the TV twin of the phone picker-focus effect above
        // (Play with no pick bumps the same tick via
        // playEpisode).
        LaunchedEffect(focusPickerTick) {
            if (focusPickerTick > 0) {
                tvTabDebounceJob[0]?.cancel()
                tab = 2
                // Programmatic door: bring the body start
                // (item 3; header/actions/tabs are 0-2)
                // so the picker card composes, then claim it.
                runCatching { tvListState.scrollToItem(3) }
                tvPickerGate.claim(1_500L)
            }
        }
        // Download pressed: the Episodes tab is showing in
        // select mode; focus lands on the first episode row
        // once it has composed (the two-frame latch).
        LaunchedEffect(tvSelectFocusTick) {
            if (tvSelectFocusTick > 0) {
                runCatching { tvListState.scrollToItem(3) }
                // The first row's own attach signal, not a
                // two-frame hope. Bounded so an empty
                // episode list cannot claim a row that
                // appears long after the viewer moved on.
                tvFirstRowGate.claim(1_500L)
            }
        }
        // Jump-to-episode scroll in the ONE list: header
        // 0, actions 1, tabs 2, episodes header/banner 3,
        // then — multi-range shows only — the jump bar (4)
        // and the range chip strip (5) precede the first row.
        LaunchedEffect(pendingJumpEp, activeChunkIdx) {
            val n = pendingJumpEp ?: return@LaunchedEffect
            val targetEps = if (epChunks.size > 1) activeChunk else anchoredEps
            val pos = targetEps.indexOfFirst { it.number == n }
            if (pos >= 0) {
                val firstRow = if (epChunks.size > 1) 6 else 4
                runCatching { tvListState.motionScrollToItem(firstRow + pos) }
            }
        }
        val nextEp = (watchedEp + 1).coerceAtLeast(1)
        val tvPlayLabel = detailsPlayLabel(
            watchedEp = watchedEp,
            nextEp = nextEp,
            nextPositionMs = epProgress[nextEp]?.positionMs ?: 0L
        )
        val synopsisChunks = remember(
            mediaId, cleanSynopsis, fullLoaded
        ) {
            when {
                cleanSynopsis != null ->
                    tvSynopsisChunks(cleanSynopsis)
                // Partial shell without a description yet:
                // skeleton lines below, never a false
                // "No synopsis available."
                !fullLoaded -> emptyList()
                else -> tvSynopsisChunks(
                    "No synopsis available."
                )
            }
        }
        // Auto's failover, when it happened: the sources Auto
        // passed over because they couldn't load. Shown on the
        // Episodes header and the Sources tab while the pick
        // is Auto's (or not yet made).
        val failoverNote = autoFailoverNote(displayMatches, autoResolvedMatch)
        val showFailover = (pickChoice == "auto" || pickChoice == null) && failoverNote != null
        Box(modifier = Modifier.fillMaxSize().background(TvColors.Bg)) {
            // Details background (Patch F1): Blurred poster
            // is the shipped wash (blur pick = decode
            // size); Poster colour fades the poster's own
            // colour into the page; Plain is the page
            // colour only. Poster/header/tabs untouched.
            val tvDetailsBg = com.xanyme.app.ui.theme
                .AppearanceStore.detailsBackground
            if (tvDetailsBg == com.xanyme.app.ui.theme
                    .AppearanceStore.DETAILS_BG_COLOUR
            ) {
                val fade = com.xanyme.app.ui.theme
                    .dynamicPosterColor(m.coverImage?.color)
                    ?: MaterialTheme.colorScheme.primary
                val colourBrush = remember(fade, TvColors.Bg) {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to fade.copy(alpha = 0.45f),
                            0.55f to fade.copy(alpha = 0.12f),
                            1f to TvColors.Bg
                        )
                    )
                }
                Box(
                    modifier = Modifier.fillMaxSize().background(colourBrush)
                )
            }
            if (tvDetailsBg == com.xanyme.app.ui.theme
                    .AppearanceStore.DETAILS_BG_BLURRED
            ) {
                val wash = detailsWashDecode(
                    com.xanyme.app.ui.theme.AppearanceStore
                        .detailsBlur
                )
                val washUrl = m.bannerImage ?: m.coverUrl()
                val washRequest = remember(tvContext, washUrl, wash.first, wash.second) {
                    coil.request.ImageRequest.Builder(tvContext)
                        // Stable road (owner 2026-12-18):
                        // banner first else poster, loaded
                        // SMALL and stretched = very blurry
                        // colour glow. Decode size is the
                        // blur pick (Patch F1); Strong keeps
                        // the shipped 96x54 exactly.
                        .data(washUrl)
                        .size(wash.first, wash.second)
                        .precision(coil.size.Precision.EXACT)
                        .memoryCacheKey("$washUrl@${wash.first}x${wash.second}")
                        .crossfade(false).build()
                }
                AsyncImage(
                    model = washRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // 1.22.13 (owner: after scrolling down and back
            // up, poster/text unreadable): the backdrop is
            // FIXED behind the scrolling column, and the old
            // scrims left the top 38% and the whole right
            // side clear — so the header (title, synopsis,
            // stats, which run to the right edge) and any
            // episode row scrolled up into that band sat
            // directly on bright banner art. Both scrims now
            // cover the full frame: art still washes through
            // on the right, but never at full strength under
            // text. Image loading untouched.
            val tvBgColor = TvColors.Bg
            val tvVerticalScrim = remember(tvBgColor) {
                Brush.verticalGradient(
                    // README-size pass: lighter top
                    // (0.18->0.08, 0.52->0.35) so art
                    // shows; bottom stays solid for rows.
                    colorStops = arrayOf(
                        0f to tvBgColor.copy(alpha = 0.35f),
                        0.42f to tvBgColor.copy(alpha = 0.62f),
                        0.78f to tvBgColor.copy(alpha = 0.82f),
                        1f to tvBgColor
                    )
                )
            }
            val tvHorizontalScrim = remember(tvBgColor) {
                Brush.horizontalGradient(
                    // Lighter right (0.72/0.38/0.08 ->
                    // 0.55/0.24/0.03); left still darkest
                    // under poster/title.
                    colorStops = arrayOf(
                        0f to tvBgColor.copy(alpha = 0.55f),
                        0.5f to tvBgColor.copy(alpha = 0.24f),
                        1f to tvBgColor.copy(alpha = 0.03f)
                    )
                )
            }
            Box(
                modifier = Modifier.fillMaxSize().background(tvVerticalScrim)
            )
            Box(
                modifier = Modifier.fillMaxSize().background(tvHorizontalScrim)
            )
            // 1.17.1 (Defect 1): every edge of this pane is
            // at least the safe frame's inset — the design
            // pads (48/28/32) stand where they clear it, the
            // safe inset wins where they don't (the top's
            // 28 sat inside a 48dp overscan crop).
            val safeFrame = LocalTvSafeFrame.current
            // ONE LazyColumn, normal scroll (owner
            // 2026-12-17): header/actions/tabs are item 0,
            // the tab body follows in the same list. Poster
            // full size scrolls away, never shrinks/pins;
            // tabs non-sticky. The Box is the list's focus
            // host for player/sheet return. Bring-into-view
            // spec (bottom margin) governs this list; nested
            // horizontal rows re-provide the platform spec.
            CompositionLocalProvider(
                LocalBringIntoViewSpec provides tvBodyBringIntoViewSpec
            ) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .focusRequester(tvListHostGate.requester)
                    .focusGroup()
                    .trackFocusGate(tvListHostGate)
            ) {
                // Patch D Details tabs (TV): incoming tab
                // fades 120 ms, fade only. The old whole-
                // list alpha recomposed the LazyColumn per
                // frame (reviewer P1); motionIncoming reads
                // its progress inside the graphicsLayer
                // lambda (deferred), so no recomposition —
                // the same bounded alpha layer the page
                // wrapper already runs on route change.
                // Focus/D-pad live throughout; entry rests
                // (animateFirst=false, page wrapper carried it).
                val tvPadStart = maxOf(du(48f), safeFrame.insetHDp.dp)
                val tvPadTop = maxOf(du(31f), safeFrame.insetVDp.dp)
                val tvPadBottom = if (selectMode && tab == 1) {
                    du(84f)
                } else {
                    maxOf(du(72f), safeFrame.insetVDp.dp)
                }
                val tvListPadding = remember(tvPadStart, tvPadTop, tvPadBottom) {
                    androidx.compose.foundation.layout.PaddingValues(
                        // README margin 96px = 48du; safe
                        // inset wins where larger (overscan).
                        start = tvPadStart,
                        end = tvPadStart,
                        top = tvPadTop,
                        // Bottom room (72du + end spacer) lets
                        // the bring-into-view bottom margin
                        // scroll the last focusable row fully
                        // clear of the bottom edge / overscan /
                        // select bar — bottom always visible.
                        bottom = tvPadBottom
                    )
                }
                val tvGap14 = du(14f)
                val tvListArrangement = remember(tvGap14) {
                    Arrangement.spacedBy(tvGap14) // README breathing
                }
                LazyColumn(
                    state = tvListState,
                    modifier = Modifier.fillMaxSize()
                        .onFocusChanged { state ->
                            tvBodyFocused[0] = state.hasFocus
                        },
                    contentPadding = tvListPadding,
                    verticalArrangement = tvListArrangement
                ) {
                // Header, actions and tabs are SEPARATE
                // lazy items (1.22.21): one giant item made
                // focus bring-into-view scroll the whole
                // block (poster cut) and blocked recycling.
                item(key = "tv-details-header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                        // ---- Header (full, at body top) ----
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(du(22f))) {
                            // Poster 120x180: README measured
                            // (240x360px in the 1920x1080
                            // photo), full size, scrolls away.
                            Column(modifier = Modifier.width(du(120f))) {
                                DetailsPoster(
                                    media = m,
                                    widthPx = 300,
                                    heightPx = 450,
                                    modifier = Modifier
                                        .motionIncoming(
                                            "details-poster-tv-${m.id}",
                                            isTv = true
                                        )
                                        .size(du(120f), du(180f))
                                        .clip(RoundedCornerShape(du(10f)))
                                        .background(TvColors.Surface2)
                                        .border(
                                            1.dp,
                                            TvColors.Text.copy(alpha = 0.35f),
                                            RoundedCornerShape(du(10f))
                                        )
                                )
                                // "Your progress" under the poster:
                                // watched of the AniList total, or
                                // of the matched count when AniList
                                // gives no total.
                                val progressTotal = m.episodes ?: matchedCount
                                if ((watchedEp > 0 || epProgress.isNotEmpty()) && progressTotal > 0) {
                                    Text(
                                        "Watching $watchedEp of $progressTotal · Next Episode ${watchedEp + 1}",
                                        color = TvColors.Text.copy(alpha = 0.85f),
                                        fontSize = su(10f),
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(top = du(6f))
                                    )
                                    Box(
                                        modifier = Modifier
                                            .padding(top = du(3f))
                                            .fillMaxWidth()
                                            .height(du(2.5f))
                                            .clip(RoundedCornerShape(du(2f)))
                                            .background(TvColors.Text.copy(alpha = 0.15f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(
                                                    (watchedEp.toFloat() / progressTotal).coerceIn(0f, 1f)
                                                )
                                                .fillMaxHeight()
                                                .background(AccentStore.current.color)
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(du(6f)),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Status pill: glass, coloured dot
                                    // (Releasing emerald, Finished
                                    // sky, anything else amber).
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(du(12f)))
                                            .background(TvColors.Text.copy(alpha = 0.10f))
                                            .padding(horizontal = du(10f), vertical = du(4f)),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(du(6f))
                                                .clip(RoundedCornerShape(du(3f)))
                                                .background(
                                                    when (m.status?.uppercase()) {
                                                        "RELEASING" -> TvEmerald
                                                        "FINISHED" -> TvSky
                                                        else -> TvAmber
                                                    }
                                                )
                                        )
                                        Spacer(modifier = Modifier.width(du(4f)))
                                        Text(
                                            prettyStatus(m.status),
                                            color = TvColors.Text,
                                            fontSize = su(11f),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    m.scoreText()?.let { score ->
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(du(12f)))
                                                .background(TvColors.Text.copy(alpha = 0.10f))
                                                .padding(horizontal = du(8f), vertical = du(3f)),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("★", color = TvColors.Gold, fontSize = su(11f), fontWeight = FontWeight.Bold)
                                            Spacer(modifier = Modifier.width(du(3f)))
                                            Text(score, color = TvColors.Text, fontSize = su(11f), fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Text(
                                    m.titleText(),
                                    color = TvColors.Text,
                                    fontSize = su(26f),
                                    lineHeight = su(31f),
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.fillMaxWidth().padding(top = du(8f))
                                )
                                m.title?.romaji?.takeIf { it.isNotBlank() && it != m.titleText() }?.let { romaji ->
                                    Text(
                                        romaji,
                                        color = TvColors.Text.copy(alpha = 0.78f),
                                        fontSize = su(12f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = du(2f))
                                    )
                                }
                                // Story in the header right
                                // (owner 2026-12-18, README
                                // proportions): plain text,
                                // never focusable/selectable;
                                // the full text lives in
                                // Overview below.
                                cleanSynopsis?.takeIf {
                                    it.isNotBlank()
                                }?.let { story ->
                                    Text(
                                        story,
                                        color = TvColors.Text
                                            .copy(alpha = 0.88f),
                                        fontSize = su(11f),
                                        lineHeight = su(15f),
                                        maxLines = 3,
                                        overflow =
                                            TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = du(8f), end = du(12f))
                                    )
                                }
                                // Stats card: five stats, hairline
                                // dividers, one glass surface.
                                val statCells = listOf(
                                    "Status" to prettyStatus(m.status),
                                    "Format" to prettyFormat(m.format),
                                    "Year" to (m.seasonYear?.toString() ?: "—"),
                                    "Episodes" to if (
                                        m.status.equals("RELEASING", ignoreCase = true) &&
                                        m.nextAiringEpisode?.episode != null && m.episodes != null
                                    ) {
                                        "${(m.nextAiringEpisode!!.episode!! - 1).coerceAtLeast(0)} / ${m.episodes}"
                                    } else {
                                        episodesStatText(m.episodes, m.nextAiringEpisode?.episode)
                                    },
                                    "Duration" to (m.duration?.let { "$it min" } ?: "—")
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = du(8f))
                                        .clip(RoundedCornerShape(du(12f)))
                                        .background(TvColors.Text.copy(alpha = 0.07f))
                                        .border(1.dp, TvColors.Text.copy(alpha = 0.10f), RoundedCornerShape(du(12f)))
                                        .padding(vertical = du(10f)),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    statCells.forEachIndexed { idx, (label, value) ->
                                        if (idx > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .width(1.dp)
                                                    .height(du(20f))
                                                    .background(TvColors.Text.copy(alpha = 0.10f))
                                            )
                                        }
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(horizontal = du(10f))
                                        ) {
                                            Text(
                                                label.uppercase(),
                                                color = TvColors.Text.copy(alpha = 0.62f),
                                                fontSize = su(9f),
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = su(0.6f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                value,
                                                color = TvColors.Text,
                                                fontSize = su(13f),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(top = du(2f))
                                            )
                                        }
                                    }
                                }
                                // Countdown + info merged one
                                // line (1.22.38 premium scale:
                                // header ends level with poster).
                                val mergedInfo = listOfNotNull(
                                    tvCountdownText(
                                        m.status,
                                        m.nextAiringEpisode, nowSec
                                    ),
                                    detailsInfoLine(m)
                                ).joinToString(" · ")
                                if (mergedInfo.isNotBlank()) {
                                    Text(
                                        mergedInfo,
                                        color = TvColors.Text
                                            .copy(alpha = 0.85f),
                                        fontSize = su(11f),
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = du(6f), end = du(12f))
                                    )
                                }
                            }
                        }
                }
                }
                item(key = "tv-details-actions") {
                        // ---- Actions: FOUR pill buttons ----
                        // Focus back on the actions row means
                        // the viewer is back at Play: scroll
                        // to the very top so the header poster
                        // is WHOLE again (owner row: Down
                        // through the body, Up back, poster
                        // whole). The minimum-scroll
                        // bring-into-view spec alone rests
                        // the actions at the top margin with
                        // the poster still cut above them.
                        // Only when scrolled; leaving focus
                        // (Down to tabs/body) cancels the
                        // animation mid-flight.
                        var actionsFocused by remember {
                            mutableStateOf(false)
                        }
                        LaunchedEffect(actionsFocused) {
                            if (actionsFocused &&
                                (tvListState.firstVisibleItemIndex > 0 ||
                                    tvListState
                                        .firstVisibleItemScrollOffset > 0)
                            ) {
                                runCatching {
                                    tvListState.motionScrollToItem(0)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .onFocusChanged { state ->
                                    actionsFocused = state.hasFocus
                                },
                            horizontalArrangement = Arrangement.spacedBy(du(14f)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Resume/Play — white fill, black text;
                            // the label is the phone branch's
                            // resume-aware logic (detailsPlayLabel).
                            Row(
                                modifier = Modifier
                                    .height(du(32f))
                                    .clip(RoundedCornerShape(du(10f)))
                                    .background(AccentStore.current.color)
                                    .tvBoxFocus(
                                        RoundedCornerShape(du(10f)),
                                        focusedBorder = AccentStore.onColor,
                                        focusedFill = Color.Transparent,
                                        focusedScale = 1.03f
                                    )
                                    .focusGate(tvPlayGate)
                                    .clickable { playEpisode(nextEp) }
                                    .padding(horizontal = du(18f)),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = AccentStore.onColor,
                                    modifier = Modifier.size(du(14f))
                                )
                                Spacer(modifier = Modifier.width(du(5f)))
                                Text(
                                    tvPlayLabel,
                                    color = AccentStore.onColor,
                                    fontSize = su(14f),
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            // Trailer (1.17.7) — glass, beside
                            // Play, only when AniList carries a
                            // YouTube trailer for this show. Opens
                            // the full-screen trailer dialog; see
                            // TrailerPlayer.kt.
                            if (trailerId != null) {
                                Row(
                                    modifier = Modifier
                                        .height(du(32f))
                                        .clip(RoundedCornerShape(du(10f)))
                                        .background(TvColors.Text.copy(alpha = 0.12f))
                                        .tvBoxFocus(RoundedCornerShape(du(10f)), focusedScale = 1.03f)
                                        .clickable { trailerOpen = true }
                                        .padding(horizontal = du(18f)),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.Movie,
                                        contentDescription = null,
                                        tint = TvColors.Text,
                                        modifier = Modifier.size(du(13f))
                                    )
                                    Spacer(modifier = Modifier.width(du(6f)))
                                    Text(
                                        "Trailer",
                                        color = TvColors.Text,
                                        fontSize = su(14f),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            // Download — glass; the door into
                            // select mode (spec §3). With no
                            // effective source it can only open the
                            // Episodes tab, whose empty states say
                            // why in plain words.
                            Row(
                                modifier = Modifier
                                    .height(du(32f))
                                    .clip(RoundedCornerShape(du(10f)))
                                    .background(
                                        if (selectMode) AccentStore.current.color else TvColors.Text.copy(alpha = 0.12f)
                                    )
                                    .tvBoxFocus(
                                        RoundedCornerShape(du(10f)),
                                        focusedBorder = if (selectMode) {
                                            AccentStore.onColor
                                        } else {
                                            AccentStore.current.color
                                        },
                                        focusedFill = if (selectMode) {
                                            Color.Transparent
                                        } else {
                                            TvColors.FocusRing.copy(alpha = 0.08f)
                                        }
                                    )
                                    .clickable {
                                        when {
                                            selectMode -> exitSelectMode()
                                            selected != null -> {
                                                tvTabDebounceJob[0]?.cancel()
                                                selectMode = true
                                                pickedEps = emptySet()
                                                tab = 1
                                                tvSelectFocusTick++
                                            }
                                            else -> tab = 1
                                        }
                                    }
                                    .padding(horizontal = du(18f)),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Download,
                                    contentDescription = null,
                                    tint = if (selectMode) AccentStore.onColor else TvColors.Text,
                                    modifier = Modifier.size(du(13f))
                                )
                                Spacer(modifier = Modifier.width(du(6f)))
                                Text(
                                    if (selectMode) "Selecting…" else "Download",
                                    color = if (selectMode) AccentStore.onColor else TvColors.Text,
                                    fontSize = su(14f),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            // Status — glass; opens the EXISTING
                            // body-level status sheet (the five
                            // statuses + removal, via
                            // setLibraryStatus).
                            Row(
                                modifier = Modifier
                                    .height(du(32f))
                                    .clip(RoundedCornerShape(du(10f)))
                                    .background(TvColors.Text.copy(alpha = 0.12f))
                                    .tvBoxFocus(RoundedCornerShape(du(10f)), focusedScale = 1.03f)
                                    .focusRequester(statusButtonFocusRequester)
                                    .then(statusSheetOpenKeyModifier())
                                    .clickable { openStatusSheet() }
                                    .padding(horizontal = du(18f)),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (inLibrary) prettyLibraryStatus(libraryStatus) else "Add to list",
                                    color = TvColors.Text,
                                    fontSize = su(14f),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(du(4f)))
                                Text("▾", color = TvColors.Text, fontSize = su(10f))
                            }
                        }
                }
                item(key = "tv-details-tabs") {
                    // ---- Tabs (OK/tap selects; focus only
                    // highlights — 1.22.21 owner rule) ----
                    Column(
                        modifier = Modifier
                            .onPreviewKeyEvent { event ->
                                if (event.type ==
                                    KeyEventType.KeyDown &&
                                    m.genres.isNullOrEmpty()
                                ) {
                                    when (event.key) {
                                        Key.DirectionDown ->
                                            overviewScroll(true)
                                        Key.DirectionUp ->
                                            overviewScroll(false)
                                        else -> false
                                    }
                                } else {
                                    false
                                }
                            }
                            .onFocusChanged { state ->
                            // Focus left the tab row (Down into
                            // the body, Up to actions) before
                            // the debounce settled: cancel the
                            // pending switch so the body never
                            // rebuilds under a focused node.
                            if (!state.hasFocus) {
                                tvTabDebounceJob[0]?.cancel()
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(du(8f))
                        ) {
                            TvDetailsTab("Overview", tab == 0, Modifier, onImmediateSelect = { selectTab(0, immediate = true) }, onDownKey = { handleTabDown(0) }, onFocusedChanged = { f -> if (f) tvTabFocusedIndex[0] = 0 else if (tvTabFocusedIndex[0] == 0) tvTabFocusedIndex[0] = -1 }) { selectTab(0) }
                            TvDetailsTab(
                                if (anchoredEps.isNotEmpty()) {
                                    "Episodes ${anchoredEps.size}"
                                } else {
                                    "Episodes"
                                },
                                tab == 1, Modifier,
                                onImmediateSelect = { selectTab(1, immediate = true) }, onDownKey = { handleTabDown(1) }, onFocusedChanged = { f -> if (f) tvTabFocusedIndex[0] = 1 else if (tvTabFocusedIndex[0] == 1) tvTabFocusedIndex[0] = -1 }
                            ) { selectTab(1) }
                            TvDetailsTab("Sources", tab == 2, Modifier, onImmediateSelect = { selectTab(2, immediate = true) }, onDownKey = { handleTabDown(2) }, onFocusedChanged = { f -> if (f) tvTabFocusedIndex[0] = 2 else if (tvTabFocusedIndex[0] == 2) tvTabFocusedIndex[0] = -1 }) { selectTab(2) }
                            if (hasRelated) {
                                TvDetailsTab("Related", tab == 3, Modifier, onImmediateSelect = { selectTab(3, immediate = true) }, onDownKey = { handleTabDown(3) }, onFocusedChanged = { f -> if (f) tvTabFocusedIndex[0] = 3 else if (tvTabFocusedIndex[0] == 3) tvTabFocusedIndex[0] = -1 }) { selectTab(3) }
                            }
                            if (recommendationList.isNotEmpty()) {
                                TvDetailsTab("Recommendations", tab == 4, Modifier, onImmediateSelect = { selectTab(4, immediate = true) }, onDownKey = { handleTabDown(4) }, onFocusedChanged = { f -> if (f) tvTabFocusedIndex[0] = 4 else if (tvTabFocusedIndex[0] == 4) tvTabFocusedIndex[0] = -1 }) { selectTab(4) }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = du(6f))
                                .height(1.dp)
                                .background(TvColors.Text.copy(alpha = 0.10f))
                        )
                    }
                }
                // ---- Overview ----
                if (tab == 0) {
                    // Season/sequel chips (KuroX pattern):
                    // prequel/sequel navigation at the top of
                    // Overview, D-pad focusable, tap opens
                    // that season's Details.
                    if (seasonChips.isNotEmpty()) {
                        item(key = "tv-overview-seasons-$mediaId") {
                            Column {
                                TvDetailsSectionLabel("Seasons")
                                CompositionLocalProvider(
                                    LocalBringIntoViewSpec provides platformBringIntoViewSpec
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = du(6f))
                                    ) {
                                        DetailsSeasonChips(
                                            chips = seasonChips,
                                            isTv = true,
                                            onOpenDetails = onOpenDetails
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (!m.genres.isNullOrEmpty()) {
                        item {
                            Column {
                                TvDetailsSectionLabel("Genres")
                                // Horizontal row: platform bring-into-view spec,
                                // not the body margin spec (see above).
                                CompositionLocalProvider(
                                    LocalBringIntoViewSpec provides platformBringIntoViewSpec
                                ) {
                                LazyRow(
                                    modifier = Modifier
                                        .padding(top = du(6f))
                                        .onPreviewKeyEvent { event ->
                                            if (event.type ==
                                                KeyEventType.KeyDown
                                            ) {
                                                when (event.key) {
                                                    Key.DirectionDown ->
                                                        overviewScroll(true)
                                                    Key.DirectionUp ->
                                                        overviewScroll(false)
                                                    else -> false
                                                }
                                            } else {
                                                false
                                            }
                                        },
                                    contentPadding =
                                        androidx.compose.foundation
                                            .layout.PaddingValues(
                                                end = du(24f)
                                            ),
                                    horizontalArrangement = Arrangement.spacedBy(du(6f))
                                ) {
                                    itemsIndexed(
                                        m.genres,
                                        key = { i, g -> "tv-genre-$i-$g" }
                                    ) { _, g ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(du(12f)))
                                                .background(TvColors.Surface2)
                                                .tvBoxFocus(RoundedCornerShape(du(12f)))
                                                .clickable { onBrowseGenre(g) }
                                                .padding(horizontal = du(12f), vertical = du(5f))
                                        ) {
                                            Text(
                                                g,
                                                color = TvColors.Text,
                                                fontSize = su(11f),
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                                }
                            }
                        }
                    }
                    // Tags (1.17.7): AniList's community tags
                    // with their agreement rank, spoiler tags
                    // hidden — beside the genres, same chip
                    // language, read-only.
                    if (visibleTags.isNotEmpty()) {
                        item {
                            Column {
                                TvDetailsSectionLabel("Tags")
                                // Horizontal row: platform bring-into-view spec,
                                // not the body margin spec (see above).
                                CompositionLocalProvider(
                                    LocalBringIntoViewSpec provides platformBringIntoViewSpec
                                ) {
                                LazyRow(
                                    modifier = Modifier.padding(top = du(6f)),
                                    horizontalArrangement = Arrangement.spacedBy(du(6f))
                                ) {
                                    itemsIndexed(
                                        visibleTags,
                                        key = { i, t ->
                                            "tv-tag-$i-${t.name}"
                                        }
                                    ) { _, tag ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(du(12f)))
                                                .background(TvColors.Surface2)
                                                .padding(horizontal = du(12f), vertical = du(5f))
                                        ) {
                                            Text(
                                                if (tag.rank != null) {
                                                    "${tag.name} · ${tag.rank}%"
                                                } else {
                                                    tag.name.orEmpty()
                                                },
                                                color = TvColors.Text,
                                                fontSize = su(11f),
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                                }
                            }
                        }
                    }
                    // Synopsis plain text (owner
                    // 2026-12-18): NOT focusable, NOT
                    // selectable — Down from tabs/genres
                    // scrolls the page (overviewScroll);
                    // focus only on buttons/tabs/episodes.
                    item(key = "tv-overview-synopsis-label-$mediaId") {
                        TvDetailsSectionLabel("Synopsis")
                    }
                    if (synopsisChunks.isEmpty() && !fullLoaded) {
                        item(
                            key = "tv-overview-synopsis-skeleton-$mediaId"
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.92f)
                                    .padding(vertical = du(4f))
                                    .testTag(
                                        "details-synopsis-skeleton"
                                    )
                            ) {
                                repeat(3) {
                                    DetailsSkeletonBar(
                                        Modifier.fillMaxWidth()
                                            .height(du(11f))
                                    )
                                    Spacer(
                                        Modifier.height(du(6f))
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(
                        synopsisChunks,
                        key = { index, _ ->
                            "tv-overview-synopsis-$mediaId-$index"
                        }
                    ) { _, chunk ->
                        Text(
                            chunk,
                            color = TvColors.Text.copy(alpha = 0.90f),
                            fontSize = su(12f),
                            lineHeight = su(17f),
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .padding(vertical = du(4f))
                        )
                    }
                    // Recommendations live in their own
                    // tab only (1.22.21: they were duplicated
                    // here in Overview AND in the tab).
                }
                // ---- Episodes ----
                if (tab == 1) {
                    when {
                        anchoredEps.isEmpty() -> {
                            item {
                                TvDetailsEmptyState(
                                    title = "Not aired yet",
                                    body = "Episodes will show up here once the first one airs.",
                                    buttonLabel = null,
                                    onButton = null
                                )
                            }
                        }
                        else -> {
                            // 1.17.7 (the owner's Episodes rule):
                            // the AniList list renders
                            // UNCONDITIONALLY — it is the tab's
                            // spine, and source status is
                            // independent state. Before, both
                            // "no sources installed" and
                            // `selected == null` rendered an
                            // empty state INSTEAD of the list:
                            // the owner's photo showed a show
                            // AniList carries 10 episodes for
                            // with not one episode on its tab.
                            // Now a compact banner sits above
                            // the list when no source carries
                            // the show; the list is always there.
                            val sel = selected
                            val selSourceId = sel?.source?.id?.toString().orEmpty()
                            val downloadedEps = tvDownloadedEps
                            if (sel == null) {
                                item {
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                when {
                                                    LoadedExtensions.enabled().isEmpty() ->
                                                        "This anime isn't in your installed sources — no sources are installed yet."
                                                    // Partial shell:
                                                    // nothing has been
                                                    // checked yet — never
                                                    // claim no source
                                                    // has it.
                                                    !fullLoaded ->
                                                        "Loading full details — your sources check right after."
                                                    else ->
                                                        "This anime isn't in your installed sources."
                                                },
                                                color = TvColors.Text.copy(alpha = 0.75f),
                                                fontSize = su(11f),
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (fullLoaded ||
                                                LoadedExtensions.enabled().isEmpty()
                                            ) Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(du(12f)))
                                                    .background(TvColors.Text.copy(alpha = 0.10f))
                                                    .tvBoxFocus(RoundedCornerShape(du(12f)))
                                                    .clickable {
                                                        if (LoadedExtensions.enabled().isEmpty()) {
                                                            onOpenSources()
                                                        } else {
                                                            focusPickerTick++
                                                        }
                                                    }
                                                    .padding(horizontal = du(12f), vertical = du(5f))
                                            ) {
                                                Text(
                                                    if (LoadedExtensions.enabled().isEmpty()) {
                                                        "Go to Sources"
                                                    } else {
                                                        "See sources"
                                                    },
                                                    color = TvColors.Text,
                                                    fontSize = su(10f),
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                        // The unavailable-tap note
                                        // lives under the banner when
                                        // there is no streaming line
                                        // for it to sit under.
                                        if (epTapNote != null) {
                                            Text(
                                                epTapNote!!,
                                                color = TvAmber,
                                                fontSize = su(10f),
                                                modifier = Modifier.padding(top = du(3f))
                                            )
                                        }
                                    }
                                }
                            } else {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (selectMode) {
                                            Text(
                                                "Select episodes",
                                                color = TvColors.Text,
                                                fontSize = su(11f),
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        } else {
                                            // 1.22.39 owner: no
                                            // source-line clutter;
                                            // episodes directly
                                            // under tabs.
                                            if (showFailover) {
                                                Text(
                                                    failoverNote!!,
                                                    color = TvAmber,
                                                    fontSize = su(10f),
                                                    modifier = Modifier.padding(top = du(3f))
                                                )
                                            }
                                            // 1.17.1 (Defect 6): the
                                            // unavailable-episode
                                            // tap's plain answer,
                                            // under the streaming
                                            // line it belongs to.
                                            if (epTapNote != null) {
                                                Text(
                                                    epTapNote!!,
                                                    color = TvAmber,
                                                    fontSize = su(10f),
                                                    modifier = Modifier.padding(top = du(3f))
                                                )
                                            }
                                        }
                                    }
                                    if (selectMode) {
                                        val allSelectable =
                                            selectableEpisodeNumbers(anchoredEps, downloadedEps)
                                        val everything = allSelectable.isNotEmpty() &&
                                            pickedEps.containsAll(allSelectable)
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(du(12f)))
                                                .background(TvColors.Text.copy(alpha = 0.10f))
                                                .tvBoxFocus(RoundedCornerShape(du(12f)))
                                                .clickable {
                                                    pickedEps = if (everything) {
                                                        emptySet()
                                                    } else {
                                                        allSelectable.toSet()
                                                    }
                                                }
                                                .padding(horizontal = du(12f), vertical = du(5f))
                                        ) {
                                            Text(
                                                if (everything) "Clear all" else "Select all",
                                                color = TvColors.Text,
                                                fontSize = su(10f),
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                            }
                            if (epChunks.size > 1) {
                                val firstEpNum = anchoredEps.firstOrNull()?.number ?: 1
                                val lastEpNum = anchoredEps.lastOrNull()?.number ?: firstEpNum
                                val curRange = epRanges.getOrNull(activeChunkIdx)
                                val curFirst = curRange?.first ?: firstEpNum
                                val curLast = curRange?.second ?: lastEpNum
                                val jumpToEp: (Int) -> Unit = { rawTarget ->
                                    val exactCi = epChunks.indexOfFirst { ch ->
                                        ch.any { it.number == rawTarget }
                                    }
                                    if (exactCi >= 0) {
                                        epRangeIdx = exactCi
                                        pendingJumpEp = rawTarget
                                    } else {
                                        val nearest = anchoredEps.minByOrNull {
                                            kotlin.math.abs(it.number - rawTarget)
                                        }
                                        if (nearest != null) {
                                            val nearCi = epChunks.indexOfFirst { ch ->
                                                ch.any { it.number == nearest.number }
                                            }
                                            if (nearCi >= 0) {
                                                epRangeIdx = nearCi
                                                pendingJumpEp = nearest.number
                                            }
                                        }
                                    }
                                }
                                item(key = "tv-ep-jump-$mediaId") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = du(6f), bottom = du(4f)),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(du(6f))
                                    ) {
                                        com.xanyme.app.ui.components.XanymeBadgePill(
                                            label = "${anchoredEps.size} eps · $curFirst–$curLast",
                                            isTv = true,
                                            containerColor = TvColors.Text.copy(alpha = 0.10f),
                                            contentColor = TvColors.Text.copy(alpha = 0.90f),
                                            borderColor = TvColors.Text.copy(alpha = 0.16f)
                                        )
                                        TvSmallButton("Ep $firstEpNum") {
                                            jumpToEp(firstEpNum)
                                        }
                                        TvSmallButton("-100") {
                                            jumpToEp((curFirst - 100).coerceAtLeast(firstEpNum))
                                        }
                                        TvSmallButton("+100") {
                                            jumpToEp((curFirst + 100).coerceAtMost(lastEpNum))
                                        }
                                        val nextInDifferentRange =
                                            watchedEp > 0 &&
                                                anchoredEps.any { it.number == nextEp } &&
                                                activeChunk.none { it.number == nextEp }
                                        if (nextInDifferentRange) {
                                            TvSmallButton("Next $nextEp") {
                                                jumpToEp(nextEp)
                                            }
                                        }
                                        TvSmallButton("Latest") {
                                            jumpToEp(lastEpNum)
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        var epInputFocused by remember { mutableStateOf(false) }
                                        val inputShape = RoundedCornerShape(du(12f))
                                        Box(
                                            modifier = Modifier
                                                .width(du(70f))
                                                .height(du(30f))
                                                .clip(inputShape)
                                                .background(TvColors.Surface2)
                                                .border(
                                                    width = if (epInputFocused) du(2f) else 1.dp,
                                                    color = if (epInputFocused) {
                                                        AccentStore.current.color
                                                    } else {
                                                        TvColors.Text.copy(alpha = 0.18f)
                                                    },
                                                    shape = inputShape
                                                )
                                                .padding(horizontal = du(10f)),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (jumpText.isEmpty()) {
                                                Text(
                                                    "Ep #",
                                                    color = TvColors.Text.copy(alpha = 0.45f),
                                                    fontSize = su(11.5f),
                                                    maxLines = 1
                                                )
                                            }
                                            androidx.compose.foundation.text.BasicTextField(
                                                value = jumpText,
                                                onValueChange = { s ->
                                                    jumpText = s.filter { c -> c.isDigit() }.take(5)
                                                },
                                                singleLine = true,
                                                textStyle = androidx.compose.ui.text.TextStyle(
                                                    color = TvColors.Text,
                                                    fontSize = su(12f),
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                cursorBrush = androidx.compose.ui.graphics.SolidColor(
                                                    AccentStore.current.color
                                                ),
                                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                                                    imeAction = androidx.compose.ui.text.input.ImeAction.Done
                                                ),
                                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                                    onDone = {
                                                        jumpText.toIntOrNull()?.let(jumpToEp)
                                                    }
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .onFocusChanged { epInputFocused = it.isFocused }
                                            )
                                        }
                                        TvSmallButton("Go") {
                                            jumpText.toIntOrNull()?.let(jumpToEp)
                                        }
                                    }
                                }
                                item(key = "tv-ep-ranges-$mediaId") {
                                    val tvRangeRowState =
                                        androidx.compose.foundation.lazy.rememberLazyListState()
                                    // 1.23.14 scroll fix: scroll
                                    // the rail ONLY when the
                                    // active chip is off-screen
                                    // (tvRangeRailScrollTarget) —
                                    // the old unconditional
                                    // animateScrollToItem fought
                                    // focus bring-into-view on
                                    // the same list state whenever
                                    // the viewer clicked a visible
                                    // chip, and the chips jumped.
                                    // First composition (rail just
                                    // scrolled back into view)
                                    // lands instantly; a later
                                    // range switch travels by the
                                    // motion rule (snap in
                                    // Reduced/Off).
                                    val tvRangeRailFirstRun =
                                        remember { booleanArrayOf(true) }
                                    LaunchedEffect(activeChunkIdx, epRanges.size) {
                                        val visible = tvRangeRowState
                                            .layoutInfo.visibleItemsInfo
                                        val target = tvRangeRailScrollTarget(
                                            activeIndex = activeChunkIdx,
                                            total = epRanges.size,
                                            firstVisibleIndex =
                                                visible.firstOrNull()?.index ?: -1,
                                            lastVisibleIndex =
                                                visible.lastOrNull()?.index ?: -1
                                        )
                                        val firstRun = tvRangeRailFirstRun[0]
                                        tvRangeRailFirstRun[0] = false
                                        if (target != null) {
                                            runCatching {
                                                if (firstRun) {
                                                    tvRangeRowState
                                                        .scrollToItem(target)
                                                } else {
                                                    tvRangeRowState
                                                        .motionScrollToItem(target)
                                                }
                                            }
                                        }
                                    }
                                    // Horizontal row: platform
                                    // bring-into-view spec, not
                                    // the body margin spec (see
                                    // above) — the vertical 72du
                                    // bottom margin must never
                                    // govern this rail's
                                    // trailing edge.
                                    CompositionLocalProvider(
                                        LocalBringIntoViewSpec provides platformBringIntoViewSpec
                                    ) {
                                    LazyRow(
                                        state = tvRangeRowState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = du(6f)),
                                        horizontalArrangement = Arrangement.spacedBy(du(6f))
                                    ) {
                                        items(
                                            epRanges.size,
                                            key = { ci ->
                                                "tv-ep-range-" +
                                                    "${epRanges[ci].first}-" +
                                                    "${epRanges[ci].second}"
                                            },
                                            contentType = { "tv-ep-range" }
                                        ) { ci ->
                                            val (rStart, rEnd) = epRanges[ci]
                                            val selectedRange = ci == activeChunkIdx
                                            val chipShape = RoundedCornerShape(du(12f))
                                            Box(
                                                modifier = Modifier
                                                    .height(du(28f))
                                                    .clip(chipShape)
                                                    .background(
                                                        if (selectedRange) {
                                                            AccentStore.current.color
                                                        } else {
                                                            TvColors.Text.copy(alpha = 0.08f)
                                                        }
                                                    )
                                                    .tvBoxFocus(
                                                        chipShape,
                                                        focusedBorder = if (selectedRange) {
                                                            AccentStore.onColor
                                                        } else {
                                                            AccentStore.current.color
                                                        }
                                                    )
                                                    .clickable { epRangeIdx = ci }
                                                    .padding(horizontal = du(10f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    "$rStart–$rEnd",
                                                    color = if (selectedRange) {
                                                        AccentStore.onColor
                                                    } else {
                                                        TvColors.Text.copy(alpha = 0.85f)
                                                    },
                                                    fontSize = su(11f),
                                                    fontWeight = if (selectedRange) {
                                                        FontWeight.Bold
                                                    } else {
                                                        FontWeight.Medium
                                                    },
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                    }
                                }
                            }
                            val downloadsByEp = tvDownloadsByEp
                            val tvDisplayEps = if (epChunks.size > 1) activeChunk else anchoredEps
                            itemsIndexed(
                                tvDisplayEps,
                                key = { _, aep ->
                                    "ep-${aep.number}-${aep.isExtra}-${aep.sourceEpisode?.url ?: aep.sourceEpisode?.episode_number}"
                                },
                                contentType = { _, _ -> "tv-episode" }
                            ) { rowIdx, aep ->
                                // One AniZip lookup per row
                                // composition, not three.
                                val zipEp = zipEpisodes[aep.number]
                                val rawAirDate = zipEp?.airDate
                                val formattedAirDate = remember(rawAirDate) {
                                    com.xanyme.app.data.aniZipAirDateText(rawAirDate)
                                }
                                val onJumpReady = remember { { pendingJumpEp = null } }
                                val onRowActions = remember(aep.number) { { epActionFor = aep.number } }
                                val hasSourceEp = aep.sourceEpisode != null
                                val onRowMain = remember(aep.number, hasSourceEp, selectMode, downloadedEps, pickedEps, sel) {
                                    {
                                        if (selectMode) {
                                            if (hasSourceEp && aep.number !in downloadedEps) {
                                                pickedEps = if (aep.number in pickedEps) {
                                                    pickedEps - aep.number
                                                } else {
                                                    pickedEps + aep.number
                                                }
                                            }
                                        } else if (hasSourceEp) {
                                            playEpisode(aep.number)
                                        } else {
                                            // 1.17.1 (Defect 6):
                                            // an unavailable row's
                                            // tap resolves honestly
                                            // instead of playing
                                            // nothing.
                                            onUnavailableEpisode(aep.number)
                                        }
                                    }
                                }
                                val onRowToggleWatched = remember(aep.number, watchedEp) {
                                    { markEpisode(aep.number, watched = !(aep.number <= watchedEp)) }
                                }
                                TvDetailsEpRow(
                                    aep = aep,
                                    watchedEp = watchedEp,
                                    prog = epProgress[aep.number],
                                    showDurationMins = m.duration,
                                    coverUrl = tvCoverUrl,
                                    sourceName = sel?.source?.name,
                                    isFiller = aep.number in fillerEpisodes,
                                    zipTitle = zipEp?.title,
                                    zipSynopsis = zipEp?.synopsis,
                                    zipAirDate = formattedAirDate,
                                    isResume = aep.number == nextEp,
                                    downloadItem = downloadsByEp[aep.number],
                                    selectMode = selectMode,
                                    checked = aep.number in pickedEps,
                                    isJumpTarget = pendingJumpEp == aep.number,
                                    onJumpTargetReady = onJumpReady,
                                    rowFocusGate = if (rowIdx == 0) tvFirstRowGate else null,
                                    onMain = onRowMain,
                                    onToggleWatched = onRowToggleWatched,
                                    onActions = onRowActions
                                )
                            }
                            item(key = "tv-ep-end-spacer") { Spacer(modifier = Modifier.height(du(20f))) }
                        }
                    }
                }
                // ---- Sources ----
                if (tab == 2) {
                    item {
                        Column {
                            Text(
                                "Watch from",
                                color = TvColors.Text,
                                fontSize = su(16f),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Your choice is remembered for this anime.",
                                color = TvColors.Text.copy(alpha = 0.55f),
                                fontSize = su(11f),
                                modifier = Modifier.padding(top = du(2f))
                            )
                            if (showFailover) {
                                Row(
                                    modifier = Modifier
                                        .padding(top = du(8f))
                                        .clip(RoundedCornerShape(du(8f)))
                                        .background(TvAmber.copy(alpha = 0.12f))
                                        .border(
                                            1.dp, TvAmber.copy(alpha = 0.25f),
                                            RoundedCornerShape(du(8f))
                                        )
                                        .padding(du(10f)),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("↪", color = TvAmber, fontSize = su(11f))
                                    Spacer(modifier = Modifier.width(du(6f)))
                                    Text(
                                        failoverNote!!,
                                        color = com.xanyme.app.ui.theme.SemanticColors.WarningText,
                                        fontSize = su(11f)
                                    )
                                }
                            }
                        }
                    }
                    item {
                        if (LoadedExtensions.enabled().isEmpty()) {
                            Column {
                                Text(
                                    "No sources are installed yet. Install a source from the Sources screen to play this anime.",
                                    color = TvColors.Secondary,
                                    fontSize = su(12f)
                                )
                                Spacer(modifier = Modifier.height(du(8f)))
                                TvSmallButton("Go to Sources", onClick = onOpenSources)
                            }
                        } else {
                            // Horizontal row: platform bring-into-view spec,
                            // not the body margin spec (see above).
                            CompositionLocalProvider(
                                LocalBringIntoViewSpec provides platformBringIntoViewSpec
                            ) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(du(8f))) {
                                item {
                                    TvSourceCard(
                                        title = "Auto",
                                        line = when {
                                            autoResolvedMatch != null ->
                                                "Auto · playing ${autoResolvedMatch.source.name}"
                                            !fullLoaded ->
                                                "Auto · checking after details load"
                                            else ->
                                                "Auto · no source has this anime"
                                        },
                                        sub = if (showFailover) {
                                            "Skipped ${autoSkippedNames(displayMatches, autoResolvedMatch).joinToString(", ")}"
                                        } else {
                                            "Uses the first source that has it"
                                        },
                                        selected = pickChoice == "auto" || pickChoice == null,
                                        good = autoResolvedMatch != null,
                                        modifier = Modifier.focusGate(tvPickerGate),
                                        onClick = { setPick("auto") }
                                    )
                                }
                                itemsIndexed(displayMatches, key = { i, it -> "match-$i-${it.source.id}-${it::class.simpleName}-${(it as? SourceMatch.Has)?.anime?.url ?: ""}" }) { _, match ->
                                    val line: String
                                    val good: Boolean
                                    val dim: Boolean
                                    when (match) {
                                        is SourceMatch.Has -> {
                                            val srcCount = match.episodes.count { ep ->
                                                ep.episode_number % 1f == 0f &&
                                                    (m.episodes == null ||
                                                        ep.episode_number.toInt() in 1..(m.episodes ?: Int.MAX_VALUE))
                                            }
                                            val aired = (m.nextAiringEpisode?.episode?.minus(1))
                                                ?: m.episodes ?: srcCount
                                            line = "Has this anime · ${minOf(aired, srcCount)} episodes"
                                            good = true
                                            dim = false
                                        }
                                        is SourceMatch.Errored -> {
                                            line = showableReason(match.reason)
                                                ?.let { "Couldn't check — $it" }
                                                ?: "Couldn't check"
                                            good = false
                                            dim = true
                                        }
                                        is SourceMatch.HealthFailed -> {
                                            line = showableReason(match.reason)
                                                ?.let { "Didn't pass its check — $it" }
                                                ?: "Didn't pass its check"
                                            good = false
                                            dim = true
                                        }
                                        is SourceMatch.NoMatch -> {
                                            line = "Doesn't have this anime"
                                            good = false
                                            dim = true
                                        }
                                        is SourceMatch.Checking -> {
                                            line = "Checking…"
                                            good = false
                                            dim = false
                                        }
                                    }
                                    TvSourceCard(
                                        title = match.source.name,
                                        line = line,
                                        sub = when {
                                            // KuroX use-now (1.22.74):
                                            // plain pin wording —
                                            // a manual pick already
                                            // persists per anime.
                                            match is SourceMatch.Has && match.checkFailed ->
                                                "Didn't pass its check — you can still try it"
                                            pickChoice == match.source.id.toString() ->
                                                "Always used for this anime"
                                            pickChoice == "auto" &&
                                                autoResolvedMatch?.source?.id == match.source.id ->
                                                "In use by Auto"
                                            match is SourceMatch.Has && match.checkFailed ->
                                                "Didn't pass its check — you can still try it"
                                            match is SourceMatch.Has && match.paired ->
                                                "Paired by you"
                                            match is SourceMatch.Errored ||
                                                match is SourceMatch.NoMatch ||
                                                match is SourceMatch.HealthFailed ->
                                                "Select to try — kept for this anime if it works"
                                            else -> null
                                        },
                                        selected = pickChoice == match.source.id.toString(),
                                        good = good,
                                        dim = dim,
                                        onClick = { pickSource(match) }
                                    )
                                }
                            }
                            }
                        }
                    }
                    // The pairing door, under the strip: the
                    // selected source's re-pair / unpair when it
                    // was paired by hand, and "Find it on X" for
                    // every source that didn't match — the same
                    // pairingSource dialog the phone tab opens.
                    val selMatch = displayMatches.firstOrNull {
                        it.source.id == selected?.source?.id
                    }
                    val unmatched = displayMatches.filter {
                        it is SourceMatch.NoMatch || it is SourceMatch.Errored
                    }
                    if ((selMatch is SourceMatch.Has && selMatch.paired) || unmatched.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(du(8f))) {
                                if (selMatch is SourceMatch.Has && selMatch.paired) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(du(8f))
                                    ) {
                                        Text(
                                            "Wrong title?",
                                            color = TvColors.Text.copy(alpha = 0.60f),
                                            fontSize = su(11f),
                                            modifier = Modifier.weight(1f)
                                        )
                                        TvSmallButton(
                                            "Change pairing",
                                            onClick = { pairingSource = selMatch.source }
                                        )
                                        TvSmallButton(
                                            "Remove pairing",
                                            onClick = {
                                                scope.launch {
                                                    db.sourceShow().deletePair(mediaId, selMatch.source.id)
                                                    pairTick++
                                                }
                                            }
                                        )
                                    }
                                }
                                for (match in unmatched) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(du(8f))
                                    ) {
                                        Text(
                                            "Wrong title on ${match.source.name}?",
                                            color = TvColors.Text.copy(alpha = 0.60f),
                                            fontSize = su(11f),
                                            modifier = Modifier.weight(1f)
                                        )
                                        TvSmallButton(
                                            "Find it on ${match.source.name}",
                                            onClick = { pairingSource = match.source }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // ---- Related ----
                if (tab == 3 && hasRelated) {
                    itemsIndexed(related.chunked(6), key = { i, row -> "relrow-$i-${row.first().second.id}" }) { _, rowEntries ->
                        Row(horizontalArrangement = Arrangement.spacedBy(du(10f))) {
                            for ((edge, node) in rowEntries) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    // 1.22.16 poster cap: width-
                                    // driven sizing made each
                                    // poster ~136x204du and the
                                    // row+title ~233du — taller
                                    // than the body viewport
                                    // under the full header, so
                                    // next-season posters cut off
                                    // below even when focused.
                                    // Capped at 112du wide
                                    // (168du tall at 2:3, in line
                                    // with Overview's 118x167
                                    // recommendations) the whole
                                    // row+title is ~197du and
                                    // fits the collapsed body
                                    // (~400du) with the focus
                                    // scale and bottom room to
                                    // spare; a narrower column
                                    // still shrinks it by ratio.
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = du(92f))
                                            .fillMaxWidth()
                                            .aspectRatio(2f / 3f)
                                            .tvFloatFocus(
                                                glowColor = com.xanyme.app
                                                    .ui.theme.heroAccentColor(
                                                        node.coverImage?.color
                                                    ),
                                                glowRing = true
                                            )
                                            .clip(RoundedCornerShape(du(8f)))
                                            .background(TvColors.Surface2)
                                            .clickable {
                                                DetailsPartialSeedCache.put(node)
                                                onOpenDetails(node.id)
                                            }
                                    ) {
                                        ArtImageWithFallback(
                                            urls = listOf(
                                                node.coverUrl(),
                                                node.bannerImage
                                            ),
                                            title = node.titleText(),
                                            decodeWidthPx = 240,
                                            decodeHeightPx = 360,
                                            modifier = Modifier.fillMaxSize(),
                                            placeholderBackground =
                                                TvColors.Surface2,
                                            placeholderText =
                                                TvColors.Secondary,
                                            placeholderCacheKey =
                                                posterPlaceholderCacheKey(
                                                    node.coverUrl()
                                                ),
                                            placeholderFontSize = su(10f)
                                        )
                                        (if (com.xanyme.app.ui.theme.AppearanceStore.cardScore) {
                                            node.scoreText()
                                        } else {
                                            null
                                        })?.let { score ->
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(du(4f))
                                                    .clip(RoundedCornerShape(du(12f)))
                                                    .background(Color.Black.copy(alpha = 0.70f))
                                                    .padding(horizontal = du(5f), vertical = du(2f))
                                            ) {
                                                Text(
                                                    "★ $score",
                                                    color = TvColors.Gold,
                                                    fontSize = su(8f),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        node.titleText(),
                                        color = TvColors.Text,
                                        fontSize = su(10f),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(top = du(4f))
                                    )
                                    Text(
                                        edge.relationType?.replace("_", " ")?.lowercase()
                                            ?.replaceFirstChar { it.uppercase() } ?: "",
                                        color = TvColors.Text.copy(alpha = 0.70f),
                                        fontSize = su(9f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(top = du(1f))
                                    )
                                }
                            }
                            repeat(6 - rowEntries.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (tab == 4 && recommendationList.isNotEmpty()) {
                    itemsIndexed(recommendationList.chunked(6), key = { i, row -> "recrow-$i-${row.first().id}" }) { _, rowRecs ->
                        Row(horizontalArrangement = Arrangement.spacedBy(du(10f))) {
                            for (rec in rowRecs) {
                                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier.widthIn(max = du(92f)).fillMaxWidth().aspectRatio(2f / 3f)
                                            .tvFloatFocus(
                                                glowColor = com.xanyme.app
                                                    .ui.theme.heroAccentColor(
                                                        rec.coverImage?.color
                                                    ),
                                                glowRing = true
                                            )
                                            .clip(RoundedCornerShape(du(12f)))
                                            .background(TvColors.Surface2)
                                            .clickable {
                                                DetailsPartialSeedCache.put(rec)
                                                onOpenDetails(rec.id)
                                            }
                                    ) {
                                        ArtImageWithFallback(
                                            urls = listOf(
                                                rec.coverUrl(),
                                                rec.bannerImage
                                            ),
                                            title = rec.titleText(),
                                            decodeWidthPx = 240,
                                            decodeHeightPx = 360,
                                            modifier = Modifier.fillMaxSize(),
                                            placeholderBackground =
                                                TvColors.Surface2,
                                            placeholderText =
                                                TvColors.Secondary,
                                            placeholderCacheKey =
                                                posterPlaceholderCacheKey(
                                                    rec.coverUrl()
                                                ),
                                            placeholderFontSize = su(10f)
                                        )
                                    }
                                    Text(rec.titleText(), color = TvColors.Text, fontSize = su(10f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = du(4f)))
                                }
                            }
                            repeat(6 - rowRecs.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                }
                // End spacer (1.22.16, every tab): scroll room
                // past the last item, on top of the 72du
                // bottom contentPadding, so the last focusable
                // row (Sources pairing buttons, last Related
                // row, last episode) can always be brought
                // fully above the bottom edge / overscan /
                // select bar instead of resting cut off in
                // it. Room alone did not deliver that scroll
                // (review): TvDetailsBringIntoViewSpec's
                // bottom margin is what asks for it, this
                // spacer + padding are the room that lets
                // the list satisfy the ask at the end.
                // Non-focusable: Down from the last row
                // finds nothing here and focus simply stays —
                // no trap, and Up/Down/tab paths are unchanged.
                item(key = "tv-details-end-spacer") {
                    Spacer(modifier = Modifier.height(du(48f)))
                }
                }
            }
            }
            // Instant-shell overlay: loading pill while the
            // full payload is in flight, inline Retry banner
            // if it did not land. Bottom overlay — hero /
            // actions / tabs geometry never shifts, Play's
            // one frame-0 focus claim is never re-claimed,
            // and the pill is non-focusable (Retry is the
            // only new D-pad stop, only on failure).
            if (shellFailure != null && !selectMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(
                            start = maxOf(du(48f), safeFrame.insetHDp.dp),
                            end = maxOf(du(48f), safeFrame.insetHDp.dp),
                            bottom = maxOf(du(20f), safeFrame.insetVDp.dp)
                        )
                ) {
                    DetailsShellBanner(
                        failure = shellFailure!!,
                        isTv = true,
                        onRetry = { retryTick++ }
                    )
                }
            } else if (detailsLoading && !fullLoaded) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            bottom = maxOf(du(20f), safeFrame.insetVDp.dp)
                        )
                ) {
                    DetailsShellLoadingPill(isTv = true)
                }
            }
            // ---- Download select bar (spec §3) ----
            if (selectMode && tab == 1) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(TvColors.Bg.copy(alpha = 0.92f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(TvColors.Text.copy(alpha = 0.10f))
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = maxOf(du(48f), safeFrame.insetHDp.dp), vertical = du(12f)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (pickedEps.isEmpty()) {
                                    "Select episodes to download"
                                } else {
                                    "${pickedEps.size} episode${if (pickedEps.size == 1) "" else "s"} selected"
                                },
                                color = TvColors.Text,
                                fontSize = su(12f),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Downloads queue and run one after another. Finished episodes play offline from Downloads.",
                                color = TvColors.Text.copy(alpha = 0.50f),
                                fontSize = su(9f),
                                modifier = Modifier.padding(top = du(2f))
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(du(8f))) {
                            Row(
                                modifier = Modifier
                                    .height(du(36f))
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(TvColors.Text.copy(alpha = 0.12f))
                                    .tvBoxFocus(RoundedCornerShape(12.dp))
                                    .clickable { exitSelectMode() }
                                    .padding(horizontal = du(14f)),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Cancel",
                                    color = TvColors.Text,
                                    fontSize = su(11f),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            val canDownload = pickedEps.isNotEmpty() && selected != null
                            Row(
                                modifier = Modifier
                                    .height(du(36f))
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (canDownload) AccentStore.current.color else TvColors.Text.copy(alpha = 0.15f)
                                    )
                                    .tvBoxFocus(
                                        RoundedCornerShape(12.dp),
                                        focusedBorder = if (canDownload) {
                                            AccentStore.onColor
                                        } else {
                                            AccentStore.current.color
                                        },
                                        focusedFill = if (canDownload) {
                                            Color.Transparent
                                        } else {
                                            TvColors.FocusRing.copy(alpha = 0.08f)
                                        }
                                    )
                                    .then(
                                        if (canDownload) {
                                            Modifier.clickable {
                                                val sel = selected
                                                if (sel != null) {
                                                    for (n in pickedEps.sorted()) {
                                                        val aep = anchoredEps.firstOrNull {
                                                            it.number == n
                                                        } ?: continue
                                                        val sep = aep.sourceEpisode ?: continue
                                                        DownloadEngine.enqueue(
                                                            context = tvContext,
                                                            mediaId = mediaId,
                                                            title = m.titleText(),
                                                            coverUrl = m.coverUrl(),
                                                            episodeNumber = n,
                                                            episodeTitle = aep.anilistTitle?.trim()
                                                                ?.takeIf { it.isNotBlank() }
                                                                ?: sep.name.trim().takeIf {
                                                                    it.isNotBlank() &&
                                                                        !it.equals(
                                                                            "Episode $n",
                                                                            ignoreCase = true
                                                                        )
                                                                } ?: "Episode $n",
                                                            source = sel.source,
                                                            anime = sel.anime,
                                                            episode = sep
                                                        )
                                                    }
                                                }
                                                exitSelectMode()
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(horizontal = du(14f)),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Download ${pickedEps.size}",
                                    color = if (canDownload) {
                                        AccentStore.onColor
                                    } else {
                                        TvColors.Text.copy(alpha = 0.40f)
                                    },
                                    fontSize = su(11f),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isTv) {
        tvDetailsPane()
    } else {
    // Phone episode download doors (1.18.3): the engine's
    // live items, same flow the TV pane reads.
    val phoneDownloadItems by DownloadEngine.items.collectAsState()
    val phoneDownloadsByEp = remember(phoneDownloadItems, mediaId) {
        phoneDownloadItems.filter { it.mediaId == mediaId }
            .associateBy { it.episodeNumber }
    }
    val phoneCoverUrl = remember(m.id, m.coverImage) { m.coverUrl() }
    val phoneStillChecking = remember(fullLoaded, matches) {
        com.xanyme.app.data.detailsSourcesStillChecking(
            fullLoaded,
            matches.any { it is SourceMatch.Checking }
        )
    }
    Box(modifier = Modifier.fillMaxSize().graphicsLayer().background(BackgroundDark)) {
        // Full Bleed backdrop (DESIGN-V1 Details): the show's art as a
        // blurred, faded wash behind the HEADER — the cover requested
        // tiny (96x54) and stretched, which reads as blur on the box.
        // 1.1.8: the scrims are stronger and the wash dies out by
        // mid-screen, because everything below the header now sits
        // on the opaque content sheet (see detailsSheet) — on 1.1.7
        // the art stayed at 45% under the tab content and bled
        // through the translucent rows, which is half of why the
        // owner called the page "very bad".
        // Lag investigation (2026-12-02): the stack draws in its
        // OWN graphics layer (the modifier above). Everything
        // below the header item sits on the opaque sheet
        // (SurfaceDark is a solid colour), so while the list
        // scrolls, these three full-screen draws — the stretched
        // image plus both gradient fills, ~6.2 Mpx of raster per
        // frame at 1080p — are fully covered by the sheet and
        // contribute nothing visible; without a layer of their
        // own they still re-rasterized on every scroll-frame
        // invalidation of the root. In a layer, the compositor
        // re-uses the cached texture and only the list re-draws.
        // Isolated size-key (1.22.13): this intentional
        // 96x54 blur wash shared Coil's URL-only cache key
        // with the 1080px hero below and, composing first,
        // served it the tiny decode — the blurry hero.
        val washUrl = m.bannerImage ?: m.coverUrl()
        // Details background (Patch F1), as TV: Colour
        // fades the poster colour, Plain shows nothing
        // here, Blurred is the shipped wash with the
        // blur pick as its decode size.
        val phoneDetailsBg = com.xanyme.app.ui.theme
            .AppearanceStore.detailsBackground
        if (phoneDetailsBg == com.xanyme.app.ui.theme
                .AppearanceStore.DETAILS_BG_COLOUR
        ) {
            val fade = com.xanyme.app.ui.theme
                .dynamicPosterColor(m.coverImage?.color)
                ?: MaterialTheme.colorScheme.primary
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to fade.copy(alpha = 0.45f),
                            0.55f to fade.copy(alpha = 0.12f),
                            1f to BackgroundDark
                        )
                    )
                )
            )
        }
        val phoneCtx = androidx.compose.ui.platform.LocalContext.current
        if (phoneDetailsBg == com.xanyme.app.ui.theme
                .AppearanceStore.DETAILS_BG_BLURRED
        ) {
            val wash = detailsWashDecode(
                com.xanyme.app.ui.theme.AppearanceStore
                    .detailsBlur
            )
            val washRequest = remember(washUrl, wash.first, wash.second) {
                coil.request.ImageRequest.Builder(phoneCtx)
                    .data(washUrl)
                    .size(wash.first, wash.second)
                    .precision(coil.size.Precision.EXACT)
                    .memoryCacheKey(
                        "$washUrl@${wash.first}x${wash.second}"
                    )
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = washRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        val phoneHorizScrim = remember(BackgroundDark) {
            Brush.horizontalGradient(
                colorStops = arrayOf(
                    0f to BackgroundDark.copy(alpha = 0.82f),
                    0.55f to BackgroundDark.copy(alpha = 0.52f),
                    1f to BackgroundDark.copy(alpha = 0.28f)
                )
            )
        }
        val phoneVertScrim = remember(BackgroundDark) {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.30f to BackgroundDark.copy(alpha = 0.35f),
                    0.65f to BackgroundDark.copy(alpha = 0.78f),
                    1f to BackgroundDark.copy(alpha = 1f)
                )
            )
        }
        Box(
            modifier = Modifier.fillMaxSize().background(
                // Stable glow road (owner 2026-12-18):
                // stronger left, lighter right/top so the
                // blurry art colours show; bottom solid.
                phoneHorizScrim
            )
        )
        Box(
            modifier = Modifier.fillMaxSize().background(phoneVertScrim)
        )
    // Initial focus, LATCHED (1.5.0 rider — the SourceDetails
    // focus-escape fix's discipline applied here): Play's claim
    // used to ride INSIDE the actions item via tvInitialFocus(),
    // whose LaunchedEffect(Unit) re-fires whenever that item is
    // disposed and recomposed during scroll — focus teleports
    // back to Play mid-travel, the same disease SourceDetails
    // was convicted of (milder here only because Play is where
    // Up-travel ends anyway). The latch lives in the screen body:
    // the claim fires exactly once, when the media first loads.
    // (The episode-action dialog's tvInitialFocus at its Play
    // button is NOT this disease — a dialog is a fresh
    // composition per open, so claim-on-open is its correct
    // behaviour; it stays.)
    var initialFocusClaimed by remember { mutableStateOf(false) }
    val detailsPlayGate = remember { FocusGate() }
    LaunchedEffect(media?.id) {
        if (isTv && !initialFocusClaimed && media != null) {
            initialFocusClaimed = true
            detailsPlayGate.claim()
        }
    }
    var prevTab by remember { mutableStateOf(tab) }
    LaunchedEffect(tab) {
        // Tab switch lands at tabs, not mid-list (1.22.1);
        // first composition must NOT scroll past hero.
        if (prevTab != tab) {
            prevTab = tab
            runCatching { listState.scrollToItem(1) }
        }
    }
    // Opaque art-tinted sheet (1.22.34): the sheet below
    // the header is ONE solid colour — cover art tint
    // blended into the page background — never
    // transparent over the fixed wash (that was the
    // scrolling ghosting/overlap). The header gradient
    // ends in this exact colour: one theme, no line.
    // Details background (Patch F1): Plain drops the
    // poster tint from the sheet too; Colour/Blurred
    // keep the shipped tint.
    val detailsBg = com.xanyme.app.ui.theme.AppearanceStore
        .detailsBackground
    val sheetColor = if (detailsBg == com.xanyme.app.ui.theme
            .AppearanceStore.DETAILS_BG_PLAIN
    ) {
        BackgroundDark
    } else {
        androidx.compose.ui.graphics.lerp(
            BackgroundDark,
            com.xanyme.app.ui.theme.dynamicPosterColor(
                m.coverImage?.color
            ) ?: BackgroundDark,
            0.18f
        ).copy(alpha = 1f)
    }
    val phoneListPadding = remember {
        androidx.compose.foundation.layout.PaddingValues(bottom = 40.dp)
    }
    val heroColumnGradient = remember(sheetColor) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.55f to Color.Transparent,
                1f to sheetColor
            )
        )
    }
    val heroScrimBg = com.xanyme.app.ui.components.Pack.Bg
    val heroScrimGradient = remember(heroScrimBg) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Black.copy(alpha = 0.10f),
                0.45f to Color.Transparent,
                0.78f to heroScrimBg.copy(alpha = 0.45f),
                1f to Color.Transparent
            )
        )
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(sheetColor),
            contentPadding = phoneListPadding) {
        // Pack Details hero (phone, 1.22.13 poster fit):
        // the WHOLE poster, ContentScale.Fit in a 2:3 frame
        // over a darkened art wash — the old 440dp full-bleed
        // Crop cut the poster's bottom (and sides on tall
        // art) and the title sat on what was left. Title/meta
        // now sit BELOW the poster, covering none of it.
        item(key = "phone-details-hero-${m.id}") {
            // No opaque hero column/box: the blurry glow
            // wash behind shows around the sharp poster
            // (owner 2026-12-18, quite black now).
            Column(
                modifier = Modifier.fillMaxWidth().background(heroColumnGradient)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(372.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Decorative wash only (tiny EXACT decode,
                    // size-keyed so it can never serve the
                    // poster slot): the crop lives here, never
                    // on the poster itself.
                    val heroWashUrl = remember(m.id, m.bannerImage, m.coverImage) {
                        m.bannerImage ?: m.coverUrl()
                    }
                    // Hero wash follows the Details
                    // background pick (Patch F1): only
                    // Blurred draws it, decode by blur.
                    // Poster box below is untouched.
                    if (detailsBg == com.xanyme.app.ui.theme
                            .AppearanceStore.DETAILS_BG_BLURRED
                    ) {
                    val heroWashPx = detailsWashDecode(
                        com.xanyme.app.ui.theme.AppearanceStore
                            .detailsBlur
                    ).first
                    val heroWashReq = remember(heroWashUrl, heroWashPx) {
                        coil.request.ImageRequest.Builder(phoneCtx)
                            .data(heroWashUrl)
                            .size(heroWashPx, heroWashPx)
                            .precision(coil.size.Precision.EXACT)
                            .memoryCacheKey(
                                "$heroWashUrl@${heroWashPx}x$heroWashPx"
                            )
                            .crossfade(false).build()
                    }
                    AsyncImage(
                        model = heroWashReq,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                            .alpha(0.95f)
                            // Smooth fade, no hard line below
                            // the poster (owner): the wash
                            // itself alpha-fades out over its
                            // bottom half into the same-art
                            // background wash behind the page,
                            // instead of stopping at the hero
                            // box edge on a solid band.
                            .graphicsLayer {
                                compositingStrategy =
                                    CompositingStrategy.Offscreen
                            }
                            .drawWithCache {
                                val fade = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.52f to Color.Black,
                                        1f to Color.Transparent
                                    ),
                                    startY = 0f,
                                    endY = size.height
                                )
                                onDrawWithContent {
                                    drawContent()
                                    drawRect(
                                        brush = fade,
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                            }
                    )
                    }
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            // Scrim also releases to
                            // transparent at the bottom (was
                            // solid Pack.Bg = the hard line
                            // under the poster).
                            heroScrimGradient
                        )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(vertical = 14.dp)
                            .aspectRatio(2f / 3f)
                            // Patch D poster arrival: fade+rise
                            // in place. A true shared-element
                            // flight needs both pages composed
                            // (dual tree = the ghost/focus
                            // trap), so the poster crossfades
                            // inside the incoming page instead.
                            .motionIncoming(
                                "details-poster-${m.id}",
                                isTv = false,
                                riseDp = 8.dp
                            )
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                com.xanyme.app.ui.components.Pack.Card2
                            )
                            .border(
                                1.dp,
                                Color.White.copy(alpha = 0.18f),
                                RoundedCornerShape(16.dp)
                            )
                    ) {
                        DetailsPoster(
                            media = m,
                            widthPx = 720,
                            heightPx = 1080,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Row(
                        modifier = Modifier.align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.45f))
                                .clickable { onBack() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("‹", color = Color.White, fontSize = 26.sp,
                                fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        val shareContext =
                            androidx.compose.ui.platform.LocalContext.current
                        Box(
                            modifier = Modifier.size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.45f))
                                .clickable {
                                    val send = android.content.Intent(
                                        android.content.Intent.ACTION_SEND
                                    ).apply {
                                        type = "text/plain"
                                        putExtra(
                                            android.content.Intent.EXTRA_TEXT,
                                            "https://anilist.co/anime/${m.id}"
                                        )
                                    }
                                    runCatching {
                                        shareContext.startActivity(
                                            android.content.Intent.createChooser(
                                                send, m.titleText()
                                            )
                                        )
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("↗", color = Color.White, fontSize = 19.sp,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 4.dp)
                ) {
                        Text(m.titleText(), color = TextPrimary,
                            fontSize = 29.sp, fontWeight = FontWeight.ExtraBold,
                            lineHeight = 32.sp, maxLines = 3,
                            overflow = TextOverflow.Ellipsis)
                        val romaji = m.title?.romaji
                        if (!romaji.isNullOrBlank() && romaji != m.titleText()) {
                            Text(romaji,
                                color = TextSecondary,
                                fontSize = 13.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp))
                        }
                        Row(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val meta = listOfNotNull(
                                m.seasonYear?.toString(),
                                m.format?.replace("_", " "),
                                m.episodes?.let { "$it eps" }
                            ).joinToString(" · ")
                            if (meta.isNotEmpty()) {
                                Text(meta,
                                    color = TextSecondary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium)
                            }
                            m.scoreText()?.let { sc ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(SurfaceVariantDark)
                                        .padding(horizontal = 10.dp,
                                            vertical = 2.dp)
                                ) {
                                    Text("★ $sc", color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold)
                                }
                            }
                            m.status?.let { st ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(SurfaceVariantDark)
                                        .padding(horizontal = 10.dp,
                                            vertical = 2.dp)
                                ) {
                                    Text(st.replace("_", " "),
                                        color = TextPrimary, fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (watchedEp > 0 && (m.episodes ?: 0) > 0) {
                            Text(
                                "Watching $watchedEp of ${m.episodes} · Next Episode ${watchedEp + 1}",
                                color = com.xanyme.app.ui.components.Pack.Muted,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = {
                                    watchedEp.toFloat() / (m.episodes ?: 1)
                                },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = com.xanyme.app.ui.components
                                    .Pack.Card2,
                                modifier = Modifier.padding(top = 6.dp)
                                    .fillMaxWidth().height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }
                }
                Column(modifier = Modifier.padding(
                    start = sidePad, end = sidePad)) {
            StatsRow(m, isTv)
            CountdownLine(m, nowSec)
            // The info line (1.17.7): aired dates · source
            // material · season ranking, when AniList has them.
            detailsInfoLine(m)?.let { infoLine ->
                Text(
                    infoLine,
                    color = TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
                }
            }
        }
        // Actions
        item(key = "phone-details-actions-${m.id}") {
            val nextEp = (watchedEp + 1).coerceAtLeast(1)
            // Resume-aware label (owner ruling, 1.1.8): a
            // saved position on the episode this button
            // plays names the resume point; some episodes
            // watched but nothing saved on the next one
            // still names the episode; a fresh title just
            // says Play. The click target never changes —
            // it always plays the next unwatched episode.
            val nextProg = epProgress[nextEp]
            val playLabel = when {
                nextProg != null && nextProg.positionMs > 0 -> {
                    val sec = (nextProg.positionMs / 1000).toInt()
                    "Resume Episode $nextEp · Left at ${sec / 60}:${"%02d".format(sec % 60)}"
                }
                watchedEp > 0 -> "Up next Episode $nextEp"
                else -> "Play"
            }
            DetailsActionsRow(
                isTv = isTv,
                playLabel = playLabel,
                inLibrary = inLibrary,
                libraryStatus = libraryStatus,
                hasTrailer = trailerId != null,
                sidePad = sidePad,
                sheetColor = sheetColor,
                onPlay = { playEpisode(nextEp) },
                onOpenStatusSheet = { openStatusSheet() },
                onTrailer = { trailerOpen = true }
            )
        }
        // Tabs: Overview / Episodes / Sources / Related /
        // Recommendations — scrollable pills on the sheet
        // (see the item below). Sources has its own tab
        // since 1.1.7 (the picker used to sit inside
        // Episodes). Related exists only when relations
        // data came back.
        item(key = "phone-details-tabs-${m.id}") {
            // Phone tabs: a SCROLLABLE pill row, never five
            // labels squeezed into one phone width (owner:
            // very small, Overview cut). Each pill keeps
            // its natural readable width; the row scrolls,
            // and the selected pill auto-centres so
            // Recommendations (and any tab) lands in the
            // middle, fully readable, on selection.
            val phoneTabs = buildList {
                add(0 to "Overview")
                add(1 to "Episodes")
                add(2 to "Sources")
                if (hasRelated) add(3 to "Related")
                if (recommendationList.isNotEmpty()) {
                    add(4 to "Recommendations")
                }
            }
            val phoneTabRowState =
                androidx.compose.foundation.lazy
                    .rememberLazyListState()
            val selectedPhoneTabIndex = phoneTabs
                .indexOfFirst { it.first == tab }
                .coerceAtLeast(0)
            LaunchedEffect(
                selectedPhoneTabIndex,
                phoneTabs.size
            ) {
                // Wait for the row's first layout: on the
                // opening frame the viewport is still 0
                // and centring would silently do nothing.
                val viewportWidth = snapshotFlow {
                    phoneTabRowState.layoutInfo
                        .viewportSize.width
                }.first { it > 0 }
                run {
                    val pillWidth = phoneTabRowState
                        .layoutInfo.visibleItemsInfo
                        .firstOrNull {
                            it.index == selectedPhoneTabIndex
                        }?.size ?: (viewportWidth / 3)
                    // Negative offset pulls the pill right
                    // of the row start by half the spare
                    // width: its centre meets the row's
                    // centre (clamped at the row ends by
                    // the lazy list itself).
                    if (com.xanyme.app.ui.theme.XMotion.isOn) {
                        phoneTabRowState.motionScrollToItem(
                            selectedPhoneTabIndex,
                            -((viewportWidth - pillWidth) / 2)
                        )
                    } else {
                        phoneTabRowState.scrollToItem(
                            selectedPhoneTabIndex,
                            -((viewportWidth - pillWidth) / 2)
                        )
                    }
                }
            }
            LazyRow(
                state = phoneTabRowState,
                modifier = Modifier
                    .fillMaxWidth()
                    .detailsSheet(sheetColor)
                    .padding(top = 16.dp),
                contentPadding = androidx.compose.foundation
                    .layout.PaddingValues(
                        start = sidePad, end = sidePad
                    ),
                horizontalArrangement =
                    Arrangement.spacedBy(8.dp)
            ) {
                items(
                    phoneTabs,
                    key = { it.second }
                ) { (tabIndex, label) ->
                    DetailsTabButton(
                        label,
                        tab == tabIndex,
                        isTv,
                        Modifier
                    ) { tab = tabIndex }
                }
            }
        }
        if (tab == 0) {
        // Season/sequel chips (KuroX pattern, phone twin):
        // prequel/sequel navigation at the top of Overview.
        if (seasonChips.isNotEmpty()) {
            item(key = "phone-overview-seasons-${m.id}") {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .detailsSheet(sheetColor)
                        .padding(start = sidePad, top = 20.dp)
                ) {
                    DetailsSectionTitle("Seasons", isTv)
                    Box(modifier = Modifier.padding(top = 10.dp)) {
                        DetailsSeasonChips(
                            chips = seasonChips,
                            isTv = false,
                            onOpenDetails = onOpenDetails
                        )
                    }
                }
            }
        }
        // Genres — solid label pills on the sheet (1.1.8). They are
        // labels, not controls: the old FilterChip carried a dead
        // no-op click, a touch-shaped target that did nothing when
        // the viewer landed on it. (Home's genre chips DO navigate;
        // they live on Home's hero, not here.)
        if (!m.genres.isNullOrEmpty()) {
            item(key = "phone-overview-genres-${m.id}") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, top = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        m.genres,
                        key = { i, g -> "genre-$i-$g" }
                    ) { _, g ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceVariantDark)
                                .clickable { onBrowseGenre(g) }
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(g, color = com.xanyme.app.ui.theme.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
        // Tags (1.17.7): AniList's community tags with their
        // agreement rank; spoiler tags hidden. Same sheet
        // pills as the genres above.
        if (visibleTags.isNotEmpty()) {
            item(key = "phone-overview-tags-${m.id}") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        visibleTags,
                        key = { i, t -> "tag-$i-${t.name}" }
                    ) { _, tag ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceVariantDark)
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(
                                if (tag.rank != null) "${tag.name} · ${tag.rank}%" else tag.name.orEmpty(),
                                color = com.xanyme.app.ui.theme.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
        // Synopsis (remembered + paragraph-preserving,
        // hoisted above; keyed by mediaId in the item key)
        cleanSynopsis?.let { clean ->
            if (clean.isNotBlank()) {
                item(key = "phone-overview-synopsis-${m.id}") {
                    Column(modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 24.dp)) {
                        DetailsSectionTitle("Synopsis", isTv)
                        Text(
                            text = clean,
                            color = TextSecondary,
                            fontSize = if (isTv) 18.sp else 16.sp,
                            lineHeight = 26.sp,
                            maxLines = if (expanded) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { result ->
                                if (!expanded) {
                                    overviewOverflowing =
                                        result.hasVisualOverflow
                                }
                            },
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        if (overviewOverflowing || expanded) {
                            OutlinedButton(
                                onClick = { expanded = !expanded },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = SurfaceVariantDark,
                                    contentColor = com.xanyme.app.ui.theme.TextPrimary
                                ),
                                modifier = Modifier
                                    .padding(top = 12.dp)
                                    .height(48.dp)
                                    .tvFocus(isTv, RoundedCornerShape(12.dp))
                            ) {
                                Text(if (expanded) "Show less" else "Read more", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        // Partial shell with no description yet: skeleton
        // lines in the synopsis place, never a blank gap
        // or a false "no synopsis".
        if (cleanSynopsis.isNullOrBlank() && !fullLoaded) {
            item(key = "phone-overview-synopsis-skeleton-${m.id}") {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .detailsSheet(sheetColor)
                        .padding(
                            start = sidePad, end = sidePad, top = 24.dp
                        )
                        .testTag("details-synopsis-skeleton")
                ) {
                    DetailsSectionTitle("Synopsis", isTv)
                    Spacer(Modifier.height(12.dp))
                    repeat(3) {
                        DetailsSkeletonBar(
                            Modifier.fillMaxWidth().height(14.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
        // Recommendations: own tab only (1.22.21 dedupe,
        // same as TV; phone design otherwise untouched).
        }
        if (tab == 4 && recommendationList.isNotEmpty()) {
            item(key = "phone-rec-header-${m.id}") {
                DetailsSectionTitle("Recommendations", isTv, modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 8.dp))
            }
            itemsIndexed(recommendationList.chunked(3), key = { i, row -> "phonerec-$i-" + row.joinToString("-") { it.id.toString() } }) { _, rowRecs ->
                // Glow room (1.22.21 P2), as Related above.
                val recGlow =
                    com.xanyme.app.ui.theme.AppearanceStore.cardGlow
                val recSpacing = if (recGlow) 18.dp else 12.dp
                // Derived grid width (reviewer P1): the old
                // fixed 110.dp cards overflowed/clipped on
                // narrow phones (3x110 + spacing + sidePad
                // past the screen) and left a dead gap on
                // wide ones. Card width falls out of the
                // width actually available inside sidePad:
                // three cards + two gaps fill the row
                // exactly at any phone width; height keeps
                // the 2:3 poster ratio. A short last row
                // keeps the same card size, left-aligned.
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(
                        start = sidePad, end = sidePad,
                        top = if (recGlow) 12.dp else 0.dp,
                        bottom = if (recGlow) 20.dp else 12.dp
                    )
                ) {
                    val recCardWidth =
                        (maxWidth - recSpacing * 2) / 3
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(recSpacing)
                    ) {
                        for ((recIndex, rec) in rowRecs.withIndex()) {
                            com.xanyme.app.ui.components.PosterCard(media = rec, width = recCardWidth, height = recCardWidth * 1.5f, isTv = isTv, staggerIndex = recIndex, staggerKey = "details-rec:${rec.id}", onClick = { onOpenDetails(rec.id) })
                        }
                    }
                }
            }
        }
        if (tab == 2) {
        // "Watch from" picker — one row per installed source (Step 1).
        item(key = "phone-sources-header-${m.id}") {
            DetailsSectionTitle(
                "Watch from",
                isTv,
                modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 8.dp)
            )
        }
        if (LoadedExtensions.enabled().isEmpty()) {
            item(key = "phone-sources-empty-${m.id}") {
                Column(modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 4.dp)) {
                    Text(
                        "No sources are installed yet. Install a source from the Sources screen to play this anime.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp
                    )
                    Button(
                        onClick = onOpenSources,
                        // Neutral, not the accent (accent discipline,
                        // 1.1.8): this is a navigation button, not
                        // the page's primary CTA.
                        colors = ButtonDefaults.buttonColors(containerColor = SurfaceVariantDark, contentColor = com.xanyme.app.ui.theme.TextPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .height(48.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text("Go to Sources", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            // Auto — always the first choice in the list. Picking it
            // is a real, persisted choice like any other: Auto means
            // "the first source that returns episodes for this title,
            // else the next" — and the row names the source Auto
            // currently resolves to, so he can see what it picked.
            item(key = "phone-sources-auto-${m.id}") {
                val autoSelected = pickChoice == "auto" || pickChoice == null
                val autoResolved = autoResolvedMatch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .detailsSheet(sheetColor)
                        .padding(horizontal = sidePad, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceVariantDark)
                        .tvRowFocus(isTv, RoundedCornerShape(16.dp))
                        .then(
                            if (autoSelected) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                            } else {
                                Modifier
                            }
                        )
                        .focusGate(autoRowGate)
                        .clickable {
                            pickChoice = "auto"
                            scope.launch {
                                db.source().setPick(AnimeSourcePick(mediaId, "auto"))
                            }
                        }
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Auto",
                            color = com.xanyme.app.ui.theme.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            when {
                                autoResolved != null ->
                                    "Plays from ${autoResolved.source.name} — the first source that has this anime"
                                !fullLoaded ->
                                    "Checking sources after full details load…"
                                else -> "No match found yet"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    if (autoSelected) {
                        DetailsTag("Selected")
                    }
                }
            }
            itemsIndexed(displayMatches, key = { i, it -> "phone-match-$i-${it.source.id}-${it::class.simpleName}-${(it as? SourceMatch.Has)?.anime?.url ?: ""}" }) { _, match ->
                val isSelected = pickChoice == match.source.id.toString()
                // Card = a Column (1.2.0 sweep): the pick area is
                // its own clickable Row and the pairing buttons
                // are SIBLINGS below it, never children of the
                // clickable — focusable controls inside a focused
                // container's bounds are unreachable by D-pad (the
                // focus trap, same family as the player's panel).
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .detailsSheet(sheetColor)
                        .padding(horizontal = sidePad, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceVariantDark)
                        .then(
                            if (isSelected) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                            } else {
                                Modifier
                            }
                        )
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvRowFocus(isTv, RoundedCornerShape(16.dp))
                        .clickable { pickSource(match) }
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            match.source.name,
                            color = com.xanyme.app.ui.theme.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val stateText: String
                        val stateColor: Color
                        when (match) {
                            is SourceMatch.Has -> {
                                if (match.checkFailed) {
                                    // Item 8 (1.2.0): the warning
                                    // rides the row, and the row
                                    // stays tappable — the check is
                                    // advisory, not a lock.
                                    stateText = "Didn't pass its check — you can still try it"
                                    stateColor = MaterialTheme.colorScheme.error
                                } else {
                                    // Coverage, not a bare count
                                    // (1.1.9): how much of AniList's
                                    // list this source carries.
                                    stateText = com.xanyme.app.data.coverageText(
                                        match.episodes.count { ep ->
                                            ep.episode_number % 1f == 0f &&
                                                (spineCount == null ||
                                                    ep.episode_number.toInt() in 1..(spineCount ?: Int.MAX_VALUE))
                                        },
                                        spineCount
                                    )
                                    stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            }
                            is SourceMatch.NoMatch -> {
                                // Honest state (owner ruling,
                                // 1.1.9): a search that finds
                                // nothing does NOT prove the source
                                // lacks the show — and the pairing
                                // action below is the answer to it.
                                stateText = "Couldn't find it on ${match.source.name} · tap to try it"
                                stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            is SourceMatch.Errored -> {
                                // Plain words, never the raw
                                // exception (1.1.7 showed
                                // "NetworkOnMainThreadException"
                                // verbatim — the owner's photo).
                                // The probe itself now runs on IO
                                // via ExtensionBridge, so this state
                                // is for genuine check failures.
                                val r = showableReason(match.reason)
                                stateText = if (r != null) {
                                    "Couldn't check — $r · tap to try it"
                                } else {
                                    "Couldn't check · tap to try it"
                                }
                                stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            is SourceMatch.HealthFailed -> {
                                val r = showableReason(match.reason)
                                stateText = if (r != null) {
                                    "Didn't pass its check: $r"
                                } else {
                                    "Didn't pass its check"
                                }
                                stateColor = MaterialTheme.colorScheme.error
                            }
                            is SourceMatch.Checking -> {
                                stateText = "Checking…"
                                stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        }
                        Text(stateText, color = stateColor, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
                        if (!isSelected) {
                            Text(
                                "Tap to try — kept for this anime if it works",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        // The source's own title for this show,
                        // shown when it differs from AniList's
                        // (owner ruling, 1.1.9): "some have
                        // different name in different sources" —
                        // the difference is on screen, not hidden.
                        if (match is SourceMatch.Has && match.anime.title.isNotBlank() &&
                            !match.anime.title.equals(m.titleText(), ignoreCase = true)
                        ) {
                            Text(
                                "Listed as “${match.anime.title}”",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        // A paired source says so on the row; its
                        // re-pair / unpair buttons live BELOW the
                        // pick row as siblings (1.2.0 — see the
                        // card-structure note above).
                        if (match is SourceMatch.Has && match.paired) {
                            Text(
                                "Paired by you",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                    if (isSelected) {
                        DetailsTag("Always for this anime")
                    }
                    if (pickChoice == "auto" && selected?.source?.id == match.source.id) {
                        DetailsTag("Auto's pick")
                    }
                }
                // Pairing controls (1.1.9; restructured 1.2.0 as
                // siblings of the pick row — see the card note):
                // a paired source can be re-paired or unpaired; an
                // unmatched source offers "Find it on X" — offered
                // on failure only, never forced.
                if (match is SourceMatch.Has && match.paired) {
                    Row(
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { pairingSource = match.source },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = SurfaceVariantDark,
                                contentColor = com.xanyme.app.ui.theme.TextPrimary
                            ),
                            modifier = Modifier.height(44.dp).tvFocus(isTv, RoundedCornerShape(12.dp))
                        ) { Text("Change pairing", fontSize = 14.sp) }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    db.sourceShow().deletePair(mediaId, match.source.id)
                                    pairTick++
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = SurfaceVariantDark,
                                contentColor = com.xanyme.app.ui.theme.TextPrimary
                            ),
                            modifier = Modifier.height(44.dp).tvFocus(isTv, RoundedCornerShape(12.dp))
                        ) { Text("Remove pairing", fontSize = 14.sp) }
                    }
                }
                if (match is SourceMatch.NoMatch || match is SourceMatch.Errored) {
                    Button(
                        onClick = { pairingSource = match.source },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceVariantDark,
                            contentColor = com.xanyme.app.ui.theme.TextPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .padding(start = 18.dp, bottom = 14.dp)
                            .height(44.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) { Text("Find it on ${match.source.name}", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                }
                }
            }
        }
        }
        if (tab == 1) {
        // Episodes tab = episode list only (1.22.1 owner:
        // tabs must be distinct; Watch-from lives in Sources).
        // Episodes — AniList-anchored (1.1.9), in ranges of 50,
        // each row carrying the real episode title + thumbnail
        // AniList has for it when it has them.
        // 1.17.7: the list renders whenever AniList has aired
        // episodes — the same rule as the TV pane. With no
        // effective source the header says so plainly and the
        // picker state rides above the rows; the section no
        // longer vanishes behind `selected != null`.
        if (anchoredEps.isNotEmpty()) {
            item(key = "phone-episodes-header-${m.id}") {
                DetailsSectionTitle(
                    // No source name in the Episodes
                    // header (owner): the Sources tab
                    // is where the source is named.
                    // While matching runs behind the
                    // instant spine, say "checking" —
                    // never claim no source has it
                    // before every source answered.
                    com.xanyme.app.data
                        .phoneDetailsEpisodesHeader(
                            selectedCoverage =
                                if (selected != null) {
                                    com.xanyme.app.data
                                        .coverageText(
                                            matchedCount,
                                            spineCount
                                        )
                                } else {
                                    null
                                },
                            anchoredCount = anchoredEps.size,
                            noSourcesInstalled =
                                LoadedExtensions.enabled()
                                    .isEmpty(),
                            fullLoaded = fullLoaded,
                            anyChecking = matches.any {
                                it is SourceMatch.Checking
                            }
                        ),
                    isTv,
                    modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 8.dp)
                )
            }
            // 1.17.1 (Defect 6): the unavailable-episode
            // tap's plain answer, under the header it
            // belongs to (the TV pane shows the same note
            // under its streaming line).
            if (epTapNote != null) {
                item(key = "phone-episodes-note-${m.id}") {
                    Text(
                        epTapNote!!,
                        color = Color(0xFFFCD34D),
                        fontSize = 13.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .detailsSheet(sheetColor)
                            .padding(start = sidePad, end = sidePad, bottom = 8.dp)
                    )
                }
            }
            if (selected == null &&
                !com.xanyme.app.data
                    .detailsSourcesStillChecking(
                        fullLoaded,
                        matches.any {
                            it is SourceMatch.Checking
                        }
                    )
            ) {
                item(key = "phone-episodes-picker-${m.id}") {
                    PhoneEpisodesEmptyState(
                        displayMatches = displayMatches,
                        autoResolvedMatch = autoResolvedMatch,
                        pickChoice = pickChoice,
                        onPick = { choice ->
                            pickChoice = choice
                            scope.launch {
                                db.source().setPick(AnimeSourcePick(mediaId, choice))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 8.dp)
                    )
                }
            }
            // Jump row, only when the show is long enough to need
            // it (more than one block of 50 — the blocks themselves
            // are the two-pane block's left rail, below).
            if (epChunks.size > 1) {
                item(key = "phone-episodes-jump-${m.id}") {
                    Column(
                        modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 12.dp)
                    ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = jumpText,
                            onValueChange = { jumpText = it.filter { c -> c.isDigit() }.take(5) },
                            placeholder = { Text("Ep #", maxLines = 1) },
                            singleLine = true,
                            shape = RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceVariantDark,
                                unfocusedContainerColor = SurfaceVariantDark,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = SurfaceVariantDark
                            ),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                            ),
                            modifier = Modifier.width(86.dp)
                        )
                        Button(
                            onClick = {
                                val n = jumpText.toIntOrNull() ?: return@Button
                                val ci = epChunks.indexOfFirst { ch ->
                                    ch.any { it.number == n }
                                }
                                if (ci >= 0) {
                                    epRangeIdx = ci
                                    pendingJumpEp = n
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SurfaceVariantDark,
                                contentColor = com.xanyme.app.ui.theme.TextPrimary
                            ),
                            shape = RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.height(48.dp).tvFocus(isTv, RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium))
                        ) {
                            Text("Go", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedTextField(
                            value = epSearchText,
                            onValueChange = { epSearchText = it.take(60) },
                            placeholder = { Text("Search episodes", maxLines = 1) },
                            singleLine = true,
                            shape = RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceVariantDark,
                                unfocusedContainerColor = SurfaceVariantDark,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = SurfaceVariantDark
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val q = epSearchText.trim()
                                if (q.isEmpty()) {
                                    epSearchNote = null
                                } else {
                                    val matches = com.xanyme.app.data.episodeSearchMatches(q, anchoredEps)
                                    val first = matches.firstOrNull()
                                    if (first == null) {
                                        epSearchNote = "No episode matches \"$q\""
                                    } else {
                                        val ci = epChunks.indexOfFirst { ch ->
                                            ch.any { it.number == first.number }
                                        }
                                        if (ci >= 0) {
                                            epRangeIdx = ci
                                            pendingJumpEp = first.number
                                        }
                                        epSearchNote = when {
                                            matches.size == 1 ->
                                                "Episode ${first.number} — tap it to watch"
                                            else ->
                                                "${matches.size} episodes match \"$q\" — showing the first, Episode ${first.number}"
                                        }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SurfaceVariantDark,
                                contentColor = com.xanyme.app.ui.theme.TextPrimary
                            ),
                            shape = RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.height(48.dp).tvFocus(isTv, RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium))
                        ) {
                            Text("Find", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (epSearchText.isNotEmpty() || epSearchNote != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                epSearchNote ?: "",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    epSearchText = ""
                                    epSearchNote = null
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SurfaceVariantDark,
                                    contentColor = com.xanyme.app.ui.theme.TextPrimary
                                ),
                                shape = RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                                modifier = Modifier.height(38.dp).tvFocus(isTv, RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium))
                            ) {
                                Text("Clear", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    }
                }
            }
            // Range rail (restructured — Details lag investigation,
            // 2026-12-02): the ranges of 50 are their OWN item now,
            // a horizontal strip above the rows, because the rows
            // below are individual LazyColumn items. Pre-fix, the
            // rail and all 50 rows of the active range lived inside
            // ONE item as a Row of two Columns (the 1.1.8 two-pane):
            // the outer column could not recycle inside it, so
            // entering the tab, switching range, or any
            // recomposition of that item composed and measured all
            // 50 rows and queued up to 50 thumbnail decodes in one
            // burst on a 2 GB box — the lag the owner still felt in
            // 1.2.1 after the decode sizes and the remembered
            // derivations were fixed (investigation #3 named this
            // the structural follow-up if jank persisted; it
            // persisted). The strip keeps the rail entries' exact
            // styling and selection colours; only the orientation
            // changed, which is the price of rows-as-items in a
            // single LazyColumn.
            if (epChunks.size > 1) {
                item(key = "phone-episodes-range-top-${m.id}") {
                    EpisodeRangeRail(
                        ranges = epRanges,
                        activeIndex = activeChunkIdx,
                        isTv = isTv,
                        onSelect = { epRangeIdx = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .detailsSheet(sheetColor)
                            .padding(start = sidePad, end = sidePad, top = 8.dp)
                    )
                }
            }
            // Episodes — AniList-anchored (1.1.9), in ranges of 50,
            // ONE LAZY ITEM PER ROW (lag investigation, 2026-12-02):
            // the list composes and measures only the rows in and
            // near the viewport — about 5 at the box's 540dp —
            // instead of all 50 of the range, and a recomposition
            // touches only the rows whose own inputs changed. Each
            // row keeps the study spec the pane carried: a 16:9
            // thumbnail with a duration chip where data provides
            // one, a bold "E# - Title" line, a two-line grey
            // synopsis where the source provides a real one, the
            // progress bar pinned to the thumbnail's bottom edge,
            // the watched / left-at state in the row, and a
            // hairline between rows.
            itemsIndexed(
                activeChunk,
                key = { _, aep ->
                    "phone-ep-${m.id}-${aep.number}-${aep.isExtra}-${aep.sourceEpisode?.url ?: aep.sourceEpisode?.episode_number}"
                },
                contentType = { _, _ -> "phone-episode" }
            ) { rowIdx, aep ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .detailsSheet(sheetColor)
                        .padding(start = sidePad, end = sidePad)
                        .then(
                            if (rowIdx == 0 && epChunks.size <= 1) {
                                // The pane's old 8dp top gap, kept
                                // for the single-range shape (with a
                                // rail, the rail item carries it).
                                Modifier.padding(top = 8.dp)
                            } else {
                                Modifier
                            }
                        )
                ) {
                    DetailsEpisodeRow(
                        aep = aep,
                        isTv = isTv,
                        coverUrl = phoneCoverUrl,
                        watchedEp = watchedEp,
                        prog = epProgress[aep.number],
                        showDurationMins = m.duration,
                        sourceName = selected?.source?.name,
                        stillChecking = phoneStillChecking,
                        isFiller = aep.number in fillerEpisodes,
                        zipTitle = zipEpisodes[aep.number]?.title,
                        zipSynopsis = zipEpisodes[aep.number]?.synopsis,
                        isJumpTarget = pendingJumpEp == aep.number,
                        onJumpTargetReady = { pendingJumpEp = null },
                        onPlay = { playEpisode(it) },
                        onUnavailable = { n -> onUnavailableEpisode(n) },
                        onActions = { epActionFor = it },
                        // The visible toggle and the dialog's
                        // mark action call the SAME markEpisode —
                        // one store path, two doors (1.6.0).
                        onToggleWatched = { n ->
                            markEpisode(n, watched = !(n <= watchedEp))
                        },
                        downloadItem = phoneDownloadsByEp[aep.number],
                        onDownload = { n ->
                            val sel = selected
                            val sep = aep.sourceEpisode
                            if (sel != null && sep != null) {
                                DownloadEngine.enqueue(
                                    context = markContext,
                                    mediaId = mediaId,
                                    title = m.titleText(),
                                    coverUrl = m.coverUrl(),
                                    episodeNumber = n,
                                    episodeTitle = aep.anilistTitle?.trim()
                                        ?.takeIf { it.isNotBlank() }
                                        ?: sep.name.trim().takeIf {
                                            it.isNotBlank() &&
                                                !it.equals(
                                                    "Episode $n",
                                                    ignoreCase = true
                                                )
                                        } ?: "Episode $n",
                                    source = sel.source,
                                    anime = sel.anime,
                                    episode = sep
                                )
                            } else {
                                DownloadEngine.enqueueAniList(
                                    context = markContext,
                                    mediaId = mediaId,
                                    title = m.titleText(),
                                    coverUrl = m.coverUrl(),
                                    episodeNumber = n,
                                    episodeTitle = aep.anilistTitle?.trim()
                                        ?.takeIf { it.isNotBlank() }
                                        ?: "Episode $n",
                                    preferredSourceId = pickChoice
                                )
                            }
                        }
                    )
                    if (rowIdx < activeChunk.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp)
                                .height(1.dp)
                                .background(com.xanyme.app.ui.theme.DividerDark)
                        )
                    }
                }
            }
            // Bottom range rail (1.8.0, owner at episode 50 of a
            // ranged list: "Bottom should also next page
            // selection — I need to go back top and select 2
            // page"): the SAME EpisodeRangeRail as the top of the
            // range, mirrored after the last row, writing the
            // SAME epRangeIdx state. The top rail's selection
            // lands the viewer at the top of the new range
            // because he is already at the top when he uses it
            // (the top path scrolls nowhere); the bottom mirror
            // reproduces that landing explicitly — selecting a
            // range here switches the range and scrolls the list
            // back to the top rail item, so the new range opens
            // on its first rows exactly as a top selection does.
            // Focus order: the rail is the item immediately after
            // the last row, so Down past the last row reaches it
            // and Up from it returns to the rows; after a
            // selection the scroll carries the view to the top
            // rail, whose entries are the same stops.
            if (epChunks.size > 1) {
                item(key = "phone-episodes-range-bottom-${m.id}") {
                    EpisodeRangeRail(
                        ranges = epRanges,
                        activeIndex = activeChunkIdx,
                        isTv = isTv,
                        onSelect = { ci ->
                            epRangeIdx = ci
                            scope.launch {
                                // The top rail's own item index:
                                // the jump path's first-row index
                                // minus the first row itself.
                                val railIndex = 3 +
                                    (if (displayMatches.isNotEmpty()) 1 else 0) +
                                    1 +
                                    1
                                listState.motionScrollToItem(railIndex)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .detailsSheet(sheetColor)
                            .padding(start = sidePad, end = sidePad, top = 8.dp)
                    )
                }
            }
        } else {
            // No aired episodes on AniList's spine: the plain
            // note, and — when no source is effective — the
            // picker state under it, so picking a source stays
            // reachable on an unaired show too. (Before 1.17.7
            // this branch also swallowed every no-source show,
            // aired or not, hiding its whole episode list.)
            item(key = "phone-episodes-not-aired-${m.id}") {
                Text(
                    "Not aired yet — episodes will show up here once the first one airs.",
                    color = TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 8.dp)
                )
            }
            if (selected == null &&
                !com.xanyme.app.data
                    .detailsSourcesStillChecking(
                        fullLoaded,
                        matches.any {
                            it is SourceMatch.Checking
                        }
                    )
            ) {
                item(key = "phone-episodes-empty-picker-${m.id}") {
                    PhoneEpisodesEmptyState(
                        displayMatches = displayMatches,
                        autoResolvedMatch = autoResolvedMatch,
                        pickChoice = pickChoice,
                        onPick = { choice ->
                            pickChoice = choice
                            scope.launch {
                                db.source().setPick(AnimeSourcePick(mediaId, choice))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 8.dp)
                    )
                }
            }
        }
        }
        // Related tab content (1.1.5): AniList relations as poster
        // cards; a tap opens that title's Details.
        if (tab == 3 && hasRelated) {
            item(key = "phone-related-header-${m.id}") {
                DetailsSectionTitle(
                    "Related",
                    isTv,
                    modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 8.dp)
                )
            }
            item(key = "phone-related-row-${m.id}") {
                // Glow room (1.22.21 P2): the poster glow
                // shadow was clipped by the row's bounds
                // (no top/bottom/end padding). Content
                // padding gives it room on every side
                // when glow is on; off is the shipped
                // layout exactly.
                val relatedGlow =
                    com.xanyme.app.ui.theme.AppearanceStore.cardGlow
                LazyRow(
                    modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = sidePad,
                        end = sidePad,
                        top = if (relatedGlow) 18.dp else 0.dp,
                        bottom = if (relatedGlow) 18.dp else 0.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(
                        if (relatedGlow) 18.dp else 14.dp
                    )
                ) {
                    itemsIndexed(related, key = { i, it -> "phone-rel-$i-${it.second.id}-${it.first.relationType}" }) { relIndex, (edge, node) ->
                        Column {
                            com.xanyme.app.ui.components.PosterCard(
                                media = node,
                                width = if (isTv) 150.dp else 110.dp,
                                height = if (isTv) 225.dp else 165.dp,
                                isTv = isTv,
                                staggerIndex = relIndex,
                                staggerKey = "details-rel:${node.id}",
                                onClick = { onOpenDetails(node.id) }
                            )
                            Text(
                                edge.relationType?.replace("_", " ")?.lowercase()
                                    ?.replaceFirstChar { it.uppercase() } ?: "",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
        item(key = "phone-details-end-${m.id}") { Spacer(modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).height(48.dp)) }
    }
    // Instant-shell overlay (phone twin of the TV pane):
    // loading pill / inline Retry banner over the usable
    // shell, bottom-anchored so hero geometry never shifts.
    if (shellFailure != null) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = sidePad, end = sidePad, bottom = 20.dp)
        ) {
            DetailsShellBanner(
                failure = shellFailure!!,
                isTv = false,
                onRetry = { retryTick++ }
            )
        }
    } else if (detailsLoading && !fullLoaded) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 20.dp)
        ) {
            DetailsShellLoadingPill(isTv = false)
        }
    }
    }
    // Episode actions (1.2.0, R2): Play, or mark this episode
    // watched / unwatched — the library state, the rows' watched
    // markers and Continue Watching all follow (markEpisode).
    epActionFor?.let { n ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { epActionFor = null },
            containerColor = SurfaceDark,
            title = {
                Text(
                    "Episode $n",
                    color = com.xanyme.app.ui.theme.TextPrimary,
                    fontSize = if (isTv) 24.sp else 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                com.xanyme.app.ui.theme.MotionDialogWindow()
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            epActionFor = null
                            playEpisode(n)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .then(if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text("Play episode $n", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            epActionFor = null
                            scope.launch {
                                db.progress().deleteForEpisode(mediaId, n)
                                epProgress = epProgress - n
                                playEpisode(n)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = SurfaceVariantDark,
                            contentColor = com.xanyme.app.ui.theme.TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text("Start over", fontSize = 16.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            val wasWatched = n <= watchedEp
                            epActionFor = null
                            markEpisode(n, watched = !wasWatched)
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = SurfaceVariantDark,
                            contentColor = com.xanyme.app.ui.theme.TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            if (n <= watchedEp) "Mark as unwatched" else "Mark as watched",
                            fontSize = 16.sp
                        )
                    }
                    // Watched up to here (Aperture adopt):
                    // the same markEpisode road, named for
                    // what it does — every episode up to
                    // this one counts as watched.
                    if (n > watchedEp && n > 1) {
                        OutlinedButton(
                            onClick = {
                                epActionFor = null
                                markEpisode(n, watched = true)
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = SurfaceVariantDark,
                                contentColor = com.xanyme.app.ui.theme.TextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .tvFocus(isTv, RoundedCornerShape(12.dp))
                        ) {
                            Text("Watched up to here", fontSize = 16.sp)
                        }
                    }
                    TextButton(shape = RoundedCornerShape(12.dp),
                        onClick = { epActionFor = null },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text("Cancel", color = com.xanyme.app.ui.theme.TextPrimary, fontSize = 16.sp)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
    // My List status sheet (both faces): the status
    // button opens this; status is set here — the six
    // library statuses Xanyme carries, plus removal.
    // Every write goes through setLibraryStatus →
    // LibraryStore, and the sync engine picks the change
    // up on its own schedule.
    if (statusSheetOpen) {
        DetailsStatusSheet(
            isTv = isTv,
            inLibrary = inLibrary,
            libraryStatus = libraryStatus,
            showTracking = AniListAuth.isSignedIn(
                androidx.compose.ui.platform.LocalContext.current
            ),
            onPick = { value ->
                closeStatusSheet()
                setLibraryStatus(value)
            },
            onRemove = {
                closeStatusSheet()
                setLibraryStatus(null)
            },
            onTracking = {
                // Focus belongs to the tracking sheet next,
                // not back on the status pill.
                closeStatusSheet(returnFocus = false)
                trackingSheetOpen = true
            },
            onDismiss = { closeStatusSheet() }
        )
    }
    // Tracking sheet (1.15.0 TV; Patch 5 sweep: phone
    // too — the status sheet offered "AniList tracking"
    // on both faces but this sheet was TV-gated, so the
    // phone tap closed the sheet and opened nothing):
    // this title's AniList state —
    // status + progress as the sync engine carries them — and
    // the Sync now door into the existing engine (the same
    // AniListSync.syncNow Settings' Account section runs).
    // Score is shown only when one is stored locally: the
    // engine deliberately carries no score field
    // (AniListAuthApi: score sync is out of scope), so nothing
    // here pretends otherwise.
    if (trackingSheetOpen) {
        val syncContext = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { trackingSheetOpen = false },
            containerColor = SurfaceDark,
            title = {
                Text(
                    "AniList tracking",
                    color = com.xanyme.app.ui.theme.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                com.xanyme.app.ui.theme.MotionDialogWindow()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Status: ${if (inLibrary) prettyLibraryStatus(libraryStatus) else "Not in your list"}",
                        color = com.xanyme.app.ui.theme.TextPrimary,
                        fontSize = 16.sp
                    )
                    Text(
                        "Progress: Episode $watchedEp${m.episodes?.let { " of $it" } ?: ""}",
                        color = com.xanyme.app.ui.theme.TextPrimary,
                        fontSize = 16.sp
                    )
                    if (!inLibrary) {
                        // Honest gate (1.23.16, row 643):
                        // watching never auto-adds, so this
                        // show's progress cannot sync until
                        // the viewer adds it to My List.
                        Text(
                            "Not in My List — watching won't add it by itself. " +
                                "Add it to My List and watched progress will sync " +
                                "between your devices.",
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                    libraryScore?.let { sc ->
                        Text(
                            "Your score: $sc (kept on this device — AniList score sync isn't part of the sync engine yet)",
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                    when (val s = syncUiState) {
                        is SyncUiState.Running -> Text(s.text, color = TextSecondary, fontSize = 14.sp)
                        is SyncUiState.Done -> Text(s.summary, color = TextSecondary, fontSize = 14.sp)
                        SyncUiState.Idle -> {}
                    }
                    Button(
                        onClick = {
                            scope.launch { AniListSync.syncNow(syncContext, full = true, manual = true) }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceVariantDark,
                            contentColor = com.xanyme.app.ui.theme.TextPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .then(
                                if (isTv) Modifier.tvInitialFocus()
                                else Modifier
                            )
                            .fillMaxWidth()
                            .height(48.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text("Sync now", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(shape = RoundedCornerShape(12.dp), 
                        onClick = { trackingSheetOpen = false },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text("Close", color = com.xanyme.app.ui.theme.TextPrimary, fontSize = 16.sp)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
    // Manual pairing (1.1.9): "Find it on X" — the source's own
    // search, prefilled with AniList's names; the viewer's pick is
    // stored as the pairing and matching re-runs.
    pairingSource?.let { src ->
        PairingSearchDialog(
            isTv = isTv,
            source = src,
            media = m,
            db = db,
            onDismiss = { pairingSource = null },
            onPaired = {
                pairingSource = null
                pairTick++
            }
        )
    }
    // The trailer (1.17.7): one dialog for both faces at the
    // page root. See TrailerPlayer.kt for the embed +
    // system-player fallback contract.
    if (trailerOpen) {
        trailerId?.let { tid ->
            TrailerPlayerDialog(youtubeId = tid, onExit = { trailerOpen = false })
        }
    }
    }
}

/**
 * The Details content sheet (1.1.8): every LazyColumn item below
 * the header carries this opaque surface, edge to edge, so the
 * page reads as one designed surface — art hero on top, solid
 * sheet under it — and content NEVER sits on the backdrop wash.
 * On 1.1.7 the rows were white-at-6% fills over art that stayed
 * at 45% under the content; bright banner art bled straight
 * through them (the owner's Episodes/Sources photos). Apply
 * BEFORE the item's own padding so the surface is full-bleed;
 * the item's cards then inset inside it.
 */
private fun Modifier.detailsSheet(sheetColor: Color = BackgroundDark): Modifier =
    // OPAQUE art-tinted sheet (1.22.34): transparent over
    // the fixed wash ghosted/overlapped while scrolling
    // and read as two themes. Solid sheet, header
    // gradient ends in this exact colour, cards keep
    // their own fills on top.
    background(sheetColor.copy(alpha = 1f))

private val MONTH_NAMES = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
)

/** One AniList fuzzy date as plain text ("3 Oct 2025", "Oct 2025", "2025"). */
private fun fuzzyDateText(d: com.xanyme.app.data.FuzzyDate?): String? {
    val year = d?.year ?: return null
    val month = d.month?.takeIf { it in 1..12 }
    return if (month != null) {
        val day = d.day
        if (day != null) {
            "$day ${MONTH_NAMES[month - 1]} $year"
        } else {
            "${MONTH_NAMES[month - 1]} $year"
        }
    } else {
        "$year"
    }
}

/** An AniList enum ("LIGHT_NOVEL") in plain words ("Light novel"). */
private fun humaniseEnum(raw: String?): String? {
    val t = raw?.trim().orEmpty()
    if (t.isEmpty()) return null
    return t.lowercase().replace('_', ' ')
        .replaceFirstChar { it.uppercase() }
}

/**
 * The Details info line (1.17.7): aired dates, source
 * material, and the current-season ranking in one plain
 * line — "Aired 3 Oct 2025 – 28 Mar 2026 · Source: Light
 * novel · #12 this season". Null when AniList gave none of
 * the three. The ranking is the entry for THIS show's own
 * season (RATED preferred over POPULAR); all-time and
 * other-season rankings are not this line's business.
 */
private fun detailsInfoLine(m: com.xanyme.app.data.Media): String? {
    val parts = mutableListOf<String>()
    val start = fuzzyDateText(m.startDate)
    val end = fuzzyDateText(m.endDate)
    when {
        start != null && end != null -> parts += "Aired $start – $end"
        start != null && m.status == "RELEASING" -> parts += "Aired $start –"
        start != null -> parts += "Aired $start"
    }
    humaniseEnum(m.source)?.let { parts += "Source: $it" }
    val seasonRank = m.rankings.orEmpty()
        .filter {
            it.allTime != true && it.season != null &&
                it.season == m.season && it.year == m.seasonYear
        }
        .sortedBy { if (it.type == "RATED") 0 else 1 }
        .firstOrNull()
    seasonRank?.rank?.let { parts += "#$it this season" }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/**
 * A stored failure reason, fit to show on a picker row — or null
 * when it isn't. [userReason] returns the bare exception class
 * name when the exception carried no message, and a raw class
 * name is never fit to show the viewer (1.1.7's Sources tab
 * literally displayed "NetworkOnMainThreadException"). Rows fall
 * back to plain words instead.
 */
private fun showableReason(reason: String): String? {
    val r = reason.trim()
    if (r.isEmpty()) return null
    val looksRaw = !r.contains(' ') &&
        (r.endsWith("Exception") || r.endsWith("Error") || r.contains('.'))
    return if (looksRaw) null else r
}

/** AniList status, in plain words for the stats row. */
private fun prettyStatus(s: String?): String = when (s?.uppercase()) {
    "RELEASING" -> "Releasing"
    "FINISHED" -> "Finished"
    "NOT_YET_RELEASED" -> "Not yet released"
    "CANCELLED" -> "Cancelled"
    else -> s?.replace("_", " ") ?: "—"
}

/** AniList format, in plain words for the stats row. */
private fun prettyFormat(f: String?): String = when (f?.uppercase()) {
    "TV" -> "TV"
    "TV_SHORT" -> "TV Short"
    "MOVIE" -> "Movie"
    "SPECIAL" -> "Special"
    "OVA" -> "OVA"
    "ONA" -> "ONA"
    "MUSIC" -> "Music"
    else -> f?.replace("_", " ") ?: "—"
}

/**
 * The Episodes stat's value (investigation #3): AniList's total
 * when it gives one. For a RELEASING title the total is usually
 * null — the owner's Black Clover Season 2 showed "—" while the
 * same screen's countdown already knew Episode 10 was next: the
 * airing schedule IS fetched (AniListApi selects
 * nextAiringEpisode { episode }), so episodes aired so far is
 * that number minus one and is shown as "N so far" instead of a
 * dash that claims nothing is known. Nothing aired yet and no
 * total: the dash stays — it is the honest value.
 */
internal fun episodesStatText(total: Int?, nextAiringEpisode: Int?): String = when {
    total != null -> total.toString()
    nextAiringEpisode != null && nextAiringEpisode > 1 -> "${nextAiringEpisode - 1} so far"
    else -> "—"
}

/**
 * The stats strip (1.1.5, Anilumos Details adoption): Status ·
 * Format · Year · Episodes (+ Duration when AniList gives one) as
 * labelled stats in one surface card under the header.
 */
@Composable
private fun StatsRow(m: Media, isTv: Boolean) {
    if (!isTv) {
        Box(modifier = Modifier.padding(top = 22.dp)) {
            PhoneStatsStrip(m)
        }
        return
    }
    val stats = mutableListOf<Pair<String, String>>()
    stats += "Status" to prettyStatus(m.status)
    stats += "Format" to prettyFormat(m.format)
    val yearText = when {
        m.seasonYear != null && !m.season.isNullOrBlank() ->
            "${m.season.lowercase().replaceFirstChar { it.uppercase() }} ${m.seasonYear}"
        m.seasonYear != null -> m.seasonYear.toString()
        else -> "—"
    }
    stats += "Year" to yearText
    stats += "Episodes" to episodesStatText(m.episodes, m.nextAiringEpisode?.episode)
    m.duration?.let { stats += "Duration" to "$it min" }
    Row(
        modifier = Modifier
            .padding(top = 22.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceVariantDark)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        for ((label, value) in stats) {
            Column {
                Text(label.uppercase(), color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(value, color = com.xanyme.app.ui.theme.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

/**
 * The phone stats strip (1.11.0; wrap-to-fit since 1.12.0): the
 * same four/five stats as [StatsRow]'s TV card, in the same card.
 * 1.11.0 laid them out as weighted columns, and a long value in a
 * narrow column truncated — the owner's phone showed the season
 * as "Fall 2…". 1.12.0: each stat is intrinsic-width and the
 * strip is a FlowRow — a value always renders WHOLE (one line,
 * no ellipsis), and when the values need more room than the
 * phone's width the strip wraps to a second row instead of
 * cutting a value off.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PhoneStatsStrip(m: Media) {
    val yearText = when {
        m.seasonYear != null && !m.season.isNullOrBlank() ->
            "${m.season.lowercase().replaceFirstChar { it.uppercase() }} ${m.seasonYear}"
        m.seasonYear != null -> m.seasonYear.toString()
        else -> "—"
    }
    val stats = mutableListOf<Pair<String, String>>()
    stats += "Status" to prettyStatus(m.status)
    stats += "Format" to prettyFormat(m.format)
    stats += "Year" to yearText
    stats += "Episodes" to episodesStatText(m.episodes, m.nextAiringEpisode?.episode)
    m.duration?.let { stats += "Duration" to "$it min" }
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceVariantDark)
            .testTag("detailsStatsStrip")
            .padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        for ((label, value) in stats) {
            Column {
                Text(
                    label.uppercase(),
                    color = TextSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    maxLines = 1
                )
                Text(
                    value,
                    color = com.xanyme.app.ui.theme.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}

/**
 * The phone Episodes empty state (1.11.0): when the episodes
 * list can't stand (no source has this anime), the phone
 * layout has no source strip above the
 * episodes, so this state carries the picker itself — an Auto
 * row and one row per source that has this anime, in the Sources
 * tab's card shape. Picking a row performs the same write the
 * Sources tab performs, via [onPick] ("auto" for Auto, otherwise
 * the source's id as a string). When no installed source has
 * this anime, only the heading and the body are shown.
 */
@Composable
internal fun PhoneEpisodesEmptyState(
    displayMatches: List<SourceMatch>,
    autoResolvedMatch: SourceMatch.Has?,
    pickChoice: String?,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasMatches = displayMatches.filterIsInstance<SourceMatch.Has>()
    val showRows = hasMatches.isNotEmpty() || autoResolvedMatch != null
    Column(modifier = modifier) {
        Text(
            // 1.17.1 (Defect 6): with no pick resolving
            // through Auto, this state is reached only when
            // NO installed source has the anime — say that,
            // not "pick a source" (a pick was never the gate).
            if (showRows) "No source picked yet" else "No installed source has this anime",
            color = com.xanyme.app.ui.theme.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            if (showRows) {
                "Pick a source for this anime and its episodes will appear here."
            } else {
                "Every installed source was checked and none has this anime. Its episodes will appear here once a source that has it is installed — sources live in the Sources tab."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 6.dp)
        )
        if (showRows) {
            Spacer(modifier = Modifier.height(14.dp))
            PhonePickRow(
                title = "Auto",
                sub = if (autoResolvedMatch != null) {
                    "Plays from ${autoResolvedMatch.source.name} — the first source that has this anime"
                } else {
                    "The first source that has this anime"
                },
                selected = pickChoice == "auto",
                onClick = { onPick("auto") }
            )
            for (match in hasMatches) {
                Spacer(modifier = Modifier.height(10.dp))
                PhonePickRow(
                    title = match.source.name,
                    sub = "Installed source",
                    selected = pickChoice == match.source.id.toString(),
                    onClick = { onPick(match.source.id.toString()) }
                )
            }
            Text(
                "You can change the source for this anime any time in the Sources tab.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}

@Composable
private fun PhonePickRow(
    title: String,
    sub: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceVariantDark)
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                } else {
                    Modifier
                }
            )
            .clickable { onClick() }
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = com.xanyme.app.ui.theme.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                sub,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Text(
            if (selected) "Selected" else "Pick",
            color = com.xanyme.app.ui.theme.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * The next-episode countdown (1.1.5): for a RELEASING title with
 * AniList airing data, "Episode N in D days H hrs M mins" against
 * the screen's minute-granularity clock. Absent for finished
 * titles and when AniList gives no airing time.
 */
@Composable
private fun CountdownLine(m: Media, nowSec: Long) {
    if (!m.status.equals("RELEASING", ignoreCase = true)) return
    val next = m.nextAiringEpisode ?: return
    val airingAt = next.airingAt ?: return
    val ep = next.episode ?: return
    val remain = airingAt - nowSec
    if (remain <= 0) return
    val days = remain / 86400
    val hrs = (remain % 86400) / 3600
    val mins = (remain % 3600) / 60
    val parts = mutableListOf<String>()
    if (days > 0) parts += "$days ${if (days == 1L) "day" else "days"}"
    if (hrs > 0 || days > 0) parts += "$hrs ${if (hrs == 1L) "hr" else "hrs"}"
    parts += "$mins ${if (mins == 1L) "min" else "mins"}"
    Text(
        "Episode $ep in ${parts.joinToString(" ")}",
        color = com.xanyme.app.ui.theme.TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 14.dp)
    )
}

/**
 * A Details section title (1.1.8): PLAIN WHITE, per the owner's
 * accent discipline — section titles are not one of the accent's
 * four jobs (primary CTA, active tab, progress fill, focus), so
 * the shared violet SectionTitle is not used on this page. (This
 * supersedes DESIGN-V1's violet section titles here.)
 */
@Composable
private fun DetailsSectionTitle(text: String, isTv: Boolean, modifier: Modifier = Modifier) {
    Text(
        text,
        color = com.xanyme.app.ui.theme.TextPrimary,
        fontSize = if (isTv) 24.sp else 19.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
    )
}

/**
 * A small state pill on a Details row ("Selected", "Auto's pick",
 * "NEXT UP"). WHITE, not violet (accent discipline, 1.1.8): the
 * accent has exactly four jobs on this page — the primary CTA,
 * the active tab, progress fills and focus — and a state marker
 * is none of them. White on the dark card reads at TV distance
 * without spending the accent.
 */
@Composable
private fun DetailsTag(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(AccentStore.current.color)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        // One line, never wrapped (1.12.0): a state pill is a
        // pill — "NEXT UP" splitting across two lines broke
        // the shape on narrow phone rows.
        Text(
            text,
            color = MaterialTheme.colorScheme.onPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * The "Filler" pill on an episode row (1.7.0): the same pill
 * shape as [DetailsTag], but deliberately MUTED — a dark
 * surface-variant fill with grey text, never the accent and
 * never the white state pill. Filler is a quiet heads-up, not
 * a state the viewer acted on, and the accent has its four
 * jobs already. Plain Box + Text: no click, no focus — the
 * row's two sibling stops are unchanged by its presence.
 */
@Composable
private fun DetailsFillerTag(insetStart: Boolean = true) {
    // The 6dp start inset (1.12.0: now optional) was designed
    // for the tag's place in the episode row's outer Row, where
    // it separates the pill from the title column. The phone
    // tag row inside the title column (1.12.0) spaces its tags
    // itself, so it passes insetStart = false — with the inset
    // kept, a Filler-first row would sit 6dp off the title's
    // left edge.
    Box(
        modifier = Modifier
            .padding(start = if (insetStart) 6.dp else 0.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceVariantDark)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text("Filler", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * One segment of the Details tab bar (1.1.8; focus behaviour
 * rebuilt in investigation #3). An equal-width, full-height D-pad
 * target inside the segmented container — accent-filled when
 * selected, plain when not.
 *
 * Two shipped defects are fixed here, both convicted from this
 * function's own modifier chain:
 *  1. THE FOCUS VISUAL WAS DEAD. The chain ran
 *     `.clickable{}.tvFocus(...)` — clickable is OUTER, so the
 *     focus target it creates sits OUTSIDE (before) tvFocus's
 *     onFocusChanged in the same modifier chain, and focus events
 *     dispatch from a target outward through the elements that
 *     WRAP it: an observer placed inside the target never fires.
 *     tvFocus's own doc states the pairing it needs ("the focus
 *     state is read from the focusable child"), and every working
 *     call site honours it — TvChip puts tvFocus BEFORE clickable;
 *     Material Buttons carry their focusable in a child node.
 *     Only this Box inverted it, so the ring + scale never
 *     rendered and the viewer could not see where he was.
 *  2. SWITCHING WAS CLICK-ONLY. Nothing switched the tab on
 *     focus (the file contained no onFocusChanged at all), so
 *     D-padding across Overview/Episodes/Sources/Related changed
 *     nothing until OK — against the TV convention the owner
 *     navigates by (Crunchyroll/Aniyomi TV switch as you move).
 *
 * Now: tvFocus precedes clickable (the TvChip order); focus
 * landing on a segment SELECTS it on TV (OK remains as a no-op
 * confirmation); and the focused ring is white on the selected
 * (accent-filled) segment, accent on an unselected one — so
 * "I am resting here" and "this tab is open" are two different,
 * both-visible facts.
 */
/** Phone Details tab weight (1.22.21): the long
 *  Recommendations label earns 1.85 of a normal tab;
 *  every other label keeps 1. Pure for tests. */
internal fun phoneDetailsTabWeight(label: String): Float =
    if (label.length > 12) 1.85f else 1f

/** Phone Details tab font size in sp (1.22.21): the
 *  long label 10, normal labels 13, compacting to
 *  11.5 when all five tabs share the phone width.
 *  Pure for tests. */
internal fun phoneDetailsTabFontSp(
    label: String,
    compact: Boolean
): Float = when {
    label.length > 12 -> 10f
    compact -> 11.5f
    else -> 13f
}

@Composable
internal fun DetailsTabButton(
    label: String,
    selected: Boolean,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        targetValue = if (selected) {
            if (isTv) MaterialTheme.colorScheme.primary
            else com.xanyme.app.ui.components.Pack.Card2
        } else if (isTv) {
            Color.Transparent
        } else {
            // Phone scrollable pills: each pill carries
            // its own fill now that the shared segmented
            // container is gone.
            com.xanyme.app.ui.components.Pack.Card
        },
        animationSpec = com.xanyme.app.ui.theme.XMotion
            .colorSpring(),
        label = "detailsTabBg"
    )
    Box(
        modifier = modifier
            .height(if (isTv) 52.dp else com.xanyme.app.ui.theme.DesignTokens.MinTouch)
            .tvFocus(isTv, shape, focusedScale = 1.05f)
            .clip(shape)
            .background(bg)
            .onFocusChanged { state ->
                // OK/tap only (1.22.21): focus highlights,
                // it never switches the page by itself.
                focused = state.isFocused
            }
            .clickable { onClick() }
            .then(
                if (isTv && focused) {
                    Modifier.border(
                        3.dp,
                        if (selected) AccentStore.onColor else MaterialTheme.colorScheme.primary,
                        shape
                    )
                } else if (!isTv && selected) {
                    Modifier.border(
                        1.dp,
                        MaterialTheme.colorScheme.primary,
                        shape
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) {
                if (isTv) MaterialTheme.colorScheme.onPrimary else com.xanyme.app.ui.components.Pack.Text
            } else if (isTv) TvColors.Text
            else com.xanyme.app.ui.components.Pack.Muted,
            // Phone pills are natural-width in a
            // scrollable row, so every label — including
            // Recommendations — reads at one full size;
            // no compact squeeze step any more.
            fontSize = if (isTv) {
                if (label.length > 12) 13.sp else 17.sp
            } else {
                14.5.sp
            },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.Bold,
            // Pill breathing room on phone (natural
            // width); TV segments keep filling their
            // weighted slot exactly as before.
            modifier = if (isTv) {
                Modifier
            } else {
                Modifier.padding(horizontal = 18.dp)
            }
        )
    }
}

/**
 * The Episodes range rail (1.1.8 as the two-pane's left column;
 * restructured 2026-12-02, Details lag investigation): the
 * ranges of 50 as entries — selected bright white, the rest
 * grey — now a horizontal strip item above the episode rows,
 * because the rows are individual LazyColumn items and a
 * vertical rail cannot sit beside lazy items in one column.
 * Entry styling is the old rail's, unchanged.
 *
 * One in-passing correction: the old rail chained
 * `.clickable{}.tvRowFocus(...)` — the focus observer INSIDE
 * the focus target, the inversion investigation #3 convicted
 * on the tab bar, so the rail's ring could never render (its
 * selection colours still showed, which is why nobody flagged
 * the rail itself). Here tvRowFocus precedes clickable — the
 * order every working call site uses.
 */
@Composable
internal fun EpisodeRangeRail(
    ranges: List<Pair<Int, Int>>,
    activeIndex: Int,
    isTv: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(ranges.size) { ci ->
            val (first, last) = ranges[ci]
            val rangeSelected = ci == activeIndex
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                    .clickable { onSelect(ci) }
                    .padding(horizontal = 14.dp, vertical = 13.dp)
            ) {
                Text(
                    "$first – $last",
                    color = if (rangeSelected) com.xanyme.app.ui.theme.TextPrimary else TextSecondary,
                    fontSize = 16.sp,
                    fontWeight = if (rangeSelected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

/**
 * One episode row of the Details Episodes tab (extracted from
 * the two-pane block in the lag restructure, 2026-12-02 — the
 * seam the recycling census test composes, the same pattern as
 * BrowseBody / PlayerRootBox). The row's shape is the 1.1.8
 * study spec, unchanged: a 16:9 thumbnail slot that is ALWAYS
 * present, a bold "E# - Title" line, a two-line grey synopsis
 * where the SOURCE provides a real one, the progress bar
 * pinned to the thumbnail's bottom edge, the watched marker
 * and duration chip on the art, and the watched / left-at
 * state in the row. A row AniList lists but the selected
 * source lacks stays visible and says so, dimmed, with no
 * click — the list never silently shrinks to one source.
 */
/**
 * The designed placeholder for an episode with no thumbnail of
 * its own (1.8.0): the slot is ALWAYS present at 16:9, so what
 * fills it must read as a design, not as a missing image. When
 * the show's cover art exists it fills the slot — requested at
 * the same sized 300x168 as a real thumbnail, so Coil decodes
 * it once and every placeholder row reuses the cached bitmap
 * (no per-row heavy decode; the lag history in the row comments
 * is real) — darkened under a scrim, with the episode number
 * set over it as a deliberate label. With no cover either, the
 * slot keeps its surface-variant block and the number is set
 * larger and brighter than the old faint "EP n" ghost text.
 * Shared by both Details row shapes and by SourceDetails'
 * SourceEpisodeRow (same package), so every episode surface
 * placeholders identically.
 */
@Composable
internal fun EpisodeThumbnailPlaceholder(
    epNum: Int,
    coverUrl: String?,
    isTv: Boolean
) {
    if (!coverUrl.isNullOrBlank()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ArtImageWithFallback(
                urls = listOf(coverUrl),
                title = "",
                decodeWidthPx = 300,
                decodeHeightPx = 168,
                modifier = Modifier.fillMaxSize(),
                placeholderBackground = SurfaceVariantDark,
                placeholderText = TextSecondary
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
            )
            Text(
                "EP $epNum",
                color = com.xanyme.app.ui.theme.TextPrimary,
                fontSize = if (isTv) 17.sp else 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
    } else {
        Text(
            "EP $epNum",
            color = TextSecondary,
            fontSize = if (isTv) 17.sp else 15.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun DetailsEpisodeRow(
    aep: com.xanyme.app.data.AnchoredEpisode,
    isTv: Boolean,
    coverUrl: String? = null,
    watchedEp: Int,
    prog: com.xanyme.app.data.WatchProgress?,
    showDurationMins: Int?,
    sourceName: String?,
    // Phone (1.23.4): matching still running behind the
    // instant AniList spine — rows say "Checking
    // sources…" instead of claiming the episode is
    // missing. Default false keeps every other caller
    // (and TV) exactly as shipped.
    stillChecking: Boolean = false,
    isFiller: Boolean = false,
    zipTitle: String? = null,
    zipSynopsis: String? = null,
    isJumpTarget: Boolean,
    onJumpTargetReady: () -> Unit,
    onPlay: (Int) -> Unit,
    onUnavailable: (Int) -> Unit = {},
    onActions: (Int) -> Unit,
    onToggleWatched: (Int) -> Unit,
    // 1.18.3 (owner): a visible download door on every
    // phone episode row, with the engine's live state.
    downloadItem: DownloadItem? = null,
    onDownload: ((Int) -> Unit)? = null
) {
    val epNum = aep.number
    val sep = aep.sourceEpisode
    // Episode style (Patch F2): Compact list drops the
    // thumbnail and synopsis and tightens padding — same
    // text size, same focus stops and doors (content
    // stop + watched toggle + download/actions).
    val compactEp = com.xanyme.app.ui.theme.AppearanceStore
        .episodeStyle == com.xanyme.app.ui.theme
        .AppearanceStore.EPISODE_COMPACT
    // Owner TV item 5: focused episode shows a bigger
    // synopsis preview. Purely visual — no new focus stop.
    var rowFocused by remember { mutableStateOf(false) }
    if (sep == null) {
        // On AniList's list but NOT on the selected source
        // (1.1.9 anchor): the row stays visible and says so —
        // the list never silently shrinks to what one source
        // carries. 1.17.1 (Defect 6): the row IS tappable —
        // the tap is where source resolution happens (Auto
        // tries the next source that has this episode; a
        // picked source lacking it says so in plain words).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Reserved min height: AniZip title /
                // synopsis landing async must not resize
                // the row under the finger (ghost rows).
                // Phone reserves title + two synopsis
                // lines; TV its fixed synopsis block;
                // compact stays tight (no synopsis).
                .heightIn(
                    min = when {
                        compactEp -> 52.dp
                        isTv -> 118.dp
                        else -> 118.dp
                    }
                )
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceDark)
                .tvRowFocus(isTv, RoundedCornerShape(14.dp))
                .onFocusChanged { rowFocused = it.isFocused || it.hasFocus }
                .clickable { onUnavailable(epNum) }
                .padding(
                    horizontal = if (isTv) 10.dp else 14.dp,
                    vertical = if (compactEp) {
                        6.dp
                    } else if (isTv) {
                        7.dp
                    } else {
                        14.dp
                    }
                )
                .alpha(if (isTv) 0.62f else 1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!compactEp) {
            Box(
                modifier = Modifier
                    .width(if (isTv) 118.dp else 112.dp)
                    .height(if (isTv) 66.dp else 63.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceVariantDark),
                contentAlignment = Alignment.Center
            ) {
                if (!aep.thumbnail.isNullOrBlank()) {
                    val unavailThumbUrls = remember(aep.thumbnail, coverUrl) {
                        listOf(aep.thumbnail, coverUrl)
                    }
                    ArtImageWithFallback(
                        urls = unavailThumbUrls,
                        title = "EP $epNum",
                        decodeWidthPx = if (isTv) 208 else 300,
                        decodeHeightPx = if (isTv) 118 else 168,
                        modifier = Modifier.fillMaxSize(),
                        placeholderBackground = SurfaceVariantDark,
                        placeholderText = TextSecondary,
                        placeholderFontSize = 13.sp
                    )
                } else {
                    EpisodeThumbnailPlaceholder(epNum, coverUrl, isTv)
                }
            }
            Spacer(modifier = Modifier.width(if (isTv) 12.dp else 16.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                // Title (1.17.8): AniList's real title, else
                // AniZip's — a bare "Episode N" from either
                // never shadows a real title (the TV row's
                // precedence, mirrored).
                val aniTitle = aep.anilistTitle?.trim()
                val realTitle = remember(epNum, aniTitle, zipTitle) {
                    aniTitle?.takeIf {
                        it.isNotBlank() && !it.equals("Episode $epNum", ignoreCase = true)
                    } ?: zipTitle?.trim()?.takeIf {
                        it.isNotBlank() && !it.equals("Episode $epNum", ignoreCase = true)
                    } ?: aniTitle?.takeIf { it.isNotBlank() }
                }
                Text(
                    if (realTitle != null) "E$epNum - $realTitle" else "Episode $epNum",
                    color = if (isTv) {
                        TextSecondary
                    } else {
                        com.xanyme.app.ui.theme.TextPrimary
                    },
                    fontSize = if (isTv) 14.sp else 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (isTv) {
                        if (sourceName != null) {
                            "Not on $sourceName"
                        } else {
                            "Not on any installed source"
                        }
                    } else {
                        com.xanyme.app.data
                            .phoneEpisodeUnavailableLabel(
                                sourceName, stillChecking
                            )
                    },
                    color = TextSecondary,
                    fontSize = if (isTv) 13.sp else 14.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
                // AniZip synopsis (1.17.8): the unavailable
                // row carries it too — enrichment is a fact
                // about the episode, not about any source.
                val zipSyn = remember(zipSynopsis) {
                    cleanSynopsisText(zipSynopsis)
                }
                if (!compactEp && zipSyn.isNotBlank()) {
                    EpisodeSynopsis(zipSyn, isTv, rowFocused)
                }
            }
            // Filler is a fact about the EPISODE, not about this
            // source's coverage of it — the label shows on the
            // unavailable row too.
            if (isFiller) {
                DetailsFillerTag()
            }
        }
        return
    }
    val isNext = epNum == watchedEp + 1
    val rowGate = remember { FocusGate() }
    // Go-to-episode landing: once the jump target's row is
    // composed (its range made active and the list scrolled to
    // it first), focus moves to it and the target clears.
    if (isJumpTarget) {
        LaunchedEffect(isJumpTarget) {
            rowGate.claim()
            onJumpTargetReady()
        }
    }
    // FOCUS STRUCTURE (1.6.0 restructure — the InstalledSources
    // sibling-stop pattern, mirrored on SourceDetails): the
    // container Row takes NO click and NO focus. Inside it are
    // TWO SIBLING stops: (1) the content stop — thumbnail,
    // titles, markers and tags; OK plays exactly as before,
    // Menu/long-OK opens the actions dialog (kept as a
    // courtesy), and the go-to-episode jump target's
    // FocusRequester lives here — and (2) the watched toggle
    // (DetailsWatchedToggle) at the trailing side, reached by
    // pressing Right from the content stop. Pre-1.6.0 the whole
    // row was the single clickable stop and mark
    // watched/unwatched lived ONLY behind that dialog, because
    // a focusable inside the clickable row recreates the focus
    // trap; siblings are the cure, not nesting. tvRowFocus sits
    // on the container as an observer only (rings the whole row
    // while either stop holds focus). Focus travel is spatial
    // and column-preserving: Right/Left move between a row's
    // two stops; Up/Down from the content stop lands on the
    // adjacent row's content stop, and from the toggle on the
    // adjacent row's toggle — each column walks rows in order.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Reserved min height, as the unavailable
            // row above: async AniZip title/synopsis
            // fills reserved space instead of growing
            // the row and shifting every row below it.
            .heightIn(
                min = when {
                    compactEp -> 52.dp
                    isTv -> 118.dp
                    else -> 118.dp
                }
            )
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .tvRowFocus(isTv, RoundedCornerShape(14.dp))
            .padding(
                horizontal = if (isTv) 10.dp else 14.dp,
                vertical = if (compactEp) {
                    6.dp
                } else if (isTv) {
                    7.dp
                } else {
                    14.dp
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(8.dp))
            .onFocusChanged { rowFocused = it.isFocused || it.hasFocus }
            .focusGate(rowGate)
            // Episode actions (1.2.0, R2): the remote Menu key,
            // or a long-press of OK, opens this episode's
            // actions (Play / Mark watched).
            .onPreviewKeyEvent { event ->
                val isMenu = event.key == Key.Menu &&
                    event.type == KeyEventType.KeyDown
                val isLongCenter =
                    event.type == KeyEventType.KeyUp &&
                        (event.key == Key.DirectionCenter ||
                            event.key == Key.Enter ||
                            event.key == Key.NumPadEnter) &&
                        event.nativeKeyEvent.isLongPress
                if (isMenu || isLongCenter) {
                    onActions(epNum)
                    true
                } else {
                    false
                }
            }
            .clickable { onPlay(epNum) }
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        // 16:9 thumbnail: AniList's still when it has one, else
        // the source's own preview image, else a clean "EP n"
        // placeholder block — the slot is ALWAYS present (on
        // 1.1.7 it existed only when a URL did, so whole shows
        // collapsed to bare text bars). The anchor already
        // merged the two sources of art.
        val thumb = aep.thumbnail
        if (!compactEp) {
        Box(
            modifier = Modifier
                .width(if (isTv) 104.dp else 112.dp)
                .height(if (isTv) 59.dp else 63.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceVariantDark),
            contentAlignment = Alignment.Center
        ) {
            if (!thumb.isNullOrBlank()) {
                val playThumbUrls = remember(thumb, coverUrl) {
                    listOf(thumb, coverUrl)
                }
                ArtImageWithFallback(
                    urls = playThumbUrls,
                    title = "EP $epNum",
                    decodeWidthPx = 300,
                    decodeHeightPx = 168,
                    modifier = Modifier.fillMaxSize(),
                    placeholderBackground = SurfaceVariantDark,
                    placeholderText = TextSecondary,
                    placeholderFontSize = 13.sp
                )
            } else {
                EpisodeThumbnailPlaceholder(epNum, coverUrl, isTv)
            }
            // Watched marker on the art.
            if (epNum <= watchedEp && watchedEp > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text("✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            // Duration chip, bottom-right — only where data
            // provides one: the exact runtime of an episode
            // already started (its saved WatchProgress duration),
            // else AniList's per-episode duration for the show.
            val chipMins = prog?.durationMs?.takeIf { it > 0 }?.let { maxOf(1L, it / 60000) }
                ?: showDurationMins?.takeIf { it > 0 }?.toLong()
            if (chipMins != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("${chipMins}m", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            // Progress pinned to the thumbnail's bottom edge.
            if (prog != null && prog.positionMs > 0 && prog.durationMs > 0) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f) },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Black.copy(alpha = 0.5f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                )
            }
        }
        // Narrower gap on phone (1.12.0): the title column
        // needs the room more than the gap does.
        Spacer(modifier = Modifier.width(if (isTv) 12.dp else 12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            // Phone tags (1.12.0): on the phone the EXTRA /
            // NEXT UP / Filler pills live HERE, in a small row
            // directly above the title — in the outer Row they
            // squeezed the title column until real titles
            // truncated to a few letters. On TV they stay in
            // the outer Row exactly as shipped (below).
            if (!isTv && (aep.isExtra || isNext || isFiller)) {
                Row(
                    modifier = Modifier.padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (aep.isExtra) {
                        DetailsTag("EXTRA")
                    }
                    if (isNext) {
                        DetailsTag("NEXT UP")
                    }
                    if (isFiller) {
                        DetailsFillerTag(insetStart = false)
                    }
                }
            }
            // Bold "E# - Title" (study spec): the real title is
            // AniList's first, then AniZip's (1.17.8), then the
            // source's own episode name; a title-less episode
            // reads "Episode n". A bare "Episode N" from
            // AniList or AniZip never shadows a real title —
            // it remains only as the last-resort fallback.
            val aniTitle = aep.anilistTitle?.trim()
            val srcName = sep.name.trim()
            val epTitle = remember(epNum, aniTitle, zipTitle, srcName) {
                aniTitle?.takeIf {
                    it.isNotBlank() && !it.equals("Episode $epNum", ignoreCase = true)
                }
                    ?: zipTitle?.trim()?.takeIf {
                        it.isNotBlank() && !it.equals("Episode $epNum", ignoreCase = true)
                    }
                    ?: srcName.takeIf { it.isNotBlank() && !it.equals("Episode $epNum", ignoreCase = true) }
                    ?: aniTitle?.takeIf { it.isNotBlank() }
            }
            Text(
                if (epTitle != null) "E$epNum - $epTitle" else "Episode $epNum",
                color = com.xanyme.app.ui.theme.TextPrimary,
                fontSize = if (isTv) 14.sp else 16.sp,
                fontWeight = FontWeight.Bold,
                // Two lines on phone (1.12.0): with the tags
                // moved above, a long title wraps instead of
                // truncating. TV keeps its single line.
                maxLines = if (isTv || compactEp) 1 else 2,
                overflow = TextOverflow.Ellipsis
            )
            // Two-line grey synopsis — AniZip's first
            // (1.17.8: the canonical episode guide; AniList
            // has no per-episode synopsis field), then the
            // SOURCE's own summary for this episode, as
            // before. Neither → no line; an invented one
            // would be a fabrication.
            val srcSummary = sep.summary
            val epSummary = remember(zipSynopsis, srcSummary) {
                cleanSynopsisText(zipSynopsis).takeIf { it.isNotBlank() }
                    ?: cleanSynopsisText(srcSummary).takeIf { it.isNotBlank() }
            }
            if (!compactEp && !epSummary.isNullOrBlank()) {
                EpisodeSynopsis(epSummary, isTv, rowFocused)
            }
            if (prog != null && prog.positionMs > 0 && prog.durationMs > 0) {
                val leftSec = (prog.positionMs / 1000).toInt()
                Text(
                    "Left at ${leftSec / 60}:${"%02d".format(leftSec % 60)}",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
        // TV tags (1.12.0): the pills stay in the outer Row on
        // TV, exactly as shipped; on phone they moved into the
        // title column above (see the column's tag row).
        if (isTv) {
            if (aep.isExtra) {
                DetailsTag("EXTRA")
            }
            if (isNext) {
                DetailsTag("NEXT UP")
            }
            if (isFiller) {
                DetailsFillerTag()
            }
        }
      }
      if (isTv) {
          DetailsWatchedToggle(
              isWatched = watchedEp > 0 && epNum <= watchedEp,
              isTv = isTv,
              onToggle = { onToggleWatched(epNum) }
          )
      } else {
          // Phone: eye over download, one 40dp column —
          // both doors visible, title keeps its width.
          Column(
              modifier = Modifier.padding(start = 8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
              horizontalAlignment = Alignment.CenterHorizontally
          ) {
              DetailsWatchedToggle(
                  isWatched = watchedEp > 0 && epNum <= watchedEp,
                  isTv = isTv,
                  onToggle = { onToggleWatched(epNum) }
              )
              if (onDownload != null) {
                  PhoneEpisodeDownloadButton(
                      item = downloadItem,
                      onDownload = { onDownload(epNum) }
                  )
                  // Real state in words under the button
                  // (owner: endless spinner looked dead).
                  when (downloadItem?.state) {
                      DownloadState.QUEUED -> Text(
                          "Queued", fontSize = 9.sp,
                          color = TextSecondary, maxLines = 1
                      )
                      DownloadState.FAILED -> Text(
                          "Failed", fontSize = 9.sp,
                          color = MaterialTheme.colorScheme.error,
                          maxLines = 1
                      )
                      DownloadState.DONE -> Text(
                          "Saved", fontSize = 9.sp,
                          color = TextSecondary, maxLines = 1
                      )
                      else -> Unit
                  }
              }
          }
      }
    }
}

/**
 * Episode synopsis (1.18.3, owner: cut at two lines with
 * no way to read the rest). Phone: two lines + a plain
 * "More" tap that opens the full text in place ("Less"
 * folds it). TV (1.22.72): a fixed three-line reserved
 * block — focus never resizes it (ghosting fix) — plus,
 * only when the text really overflows those three lines,
 * a focusable "More" (in a reserved slot, so measuring
 * overflow never grows the row) that opens the full
 * synopsis in an opaque dialog: the text area itself is
 * focused on entry and Up/Down scroll it, Down at the
 * bottom reaches Close, Back closes and focus returns
 * to More. The row itself never grows.
 */
@Composable
internal fun EpisodeSynopsis(
    text: String,
    isTv: Boolean,
    focused: Boolean = false
) {
    var expanded by remember(text) { mutableStateOf(false) }
    var dialogOpen by remember(text) { mutableStateOf(false) }
    // More by REAL overflow, not a length guess: a short
    // synopsis can still wrap past two lines on a narrow
    // phone (owner: ep3+ cut with no More).
    var overflowing by remember(text) { mutableStateOf(false) }
    val longEnough = overflowing || expanded
    // Focus returns to this exact More when the TV dialog
    // closes (it used to land nowhere).
    val moreGate = remember(text) { FocusGate() }
    val scope = rememberCoroutineScope()
    fun closeDialog() {
        dialogOpen = false
        scope.launch { moreGate.claim(1_500L) }
    }
    // Ghosting fix: NO animateContentSize and NO font/maxLines
    // change on TV focus — the row growing under the D-pad
    // printed its text over the rows below. TV synopsis is a
    // fixed 3-line reserved block at one font size, focused
    // or not, PLUS a reserved More slot of fixed height, so
    // discovering overflow after first layout never grows
    // the row either; phone expand/fold stays instant.
    Column {
        Text(
            text,
            color = TextSecondary,
            fontSize = if (isTv) 12.sp else 14.sp,
            lineHeight = if (isTv) 16.sp else 18.sp,
            maxLines = when {
                !isTv && expanded -> Int.MAX_VALUE
                isTv -> 3
                else -> 2
            },
            onTextLayout = { result ->
                if (!expanded) {
                    overflowing = result.hasVisualOverflow
                }
            },
            minLines = if (isTv) 3 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 3.dp)
                .then(
                    if (!isTv && longEnough) {
                        Modifier.clickable { expanded = !expanded }
                    } else {
                        Modifier
                    }
                )
        )
        if (!isTv && longEnough) {
            Text(
                if (expanded) "Less" else "More",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            )
        }
        if (isTv) {
            // Reserved slot: same height whether or not
            // More exists, so rows below never shift when
            // overflow is measured.
            Box(
                modifier = Modifier.height(28.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (overflowing) {
                    Text(
                        "More",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .focusGate(moreGate)
                            .tvFocus(true, RoundedCornerShape(8.dp))
                            .clickable { dialogOpen = true }
                            .padding(vertical = 4.dp, horizontal = 6.dp)
                    )
                }
            }
        }
    }
    if (isTv && dialogOpen) {
        val textGate = remember { FocusGate() }
        val scrollState = rememberScrollState()
        val scrollStepPx = with(
            androidx.compose.ui.platform.LocalDensity.current
        ) { 120.dp.toPx() }
        // Focus lands on the TEXT first: reading is the
        // job here, and Up/Down scroll it (the old dialog
        // focused Close and the text could not scroll at
        // all — no focusable scroll area existed). Down
        // at the very bottom moves on to Close; Back
        // closes from anywhere and focus returns to More.
        LaunchedEffect(Unit) { textGate.claim(1_500L) }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { closeDialog() }
        ) {
            com.xanyme.app.ui.theme.MotionDialogWindow()
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceDark)
                    .padding(24.dp)
            ) {
                Text(
                    "Synopsis",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Up and Down to read · Back to close",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .focusGate(textGate)
                        .tvFocus(
                            true,
                            RoundedCornerShape(12.dp),
                            focusedScale = 1f
                        )
                        .onPreviewKeyEvent { event ->
                            if (event.type !=
                                KeyEventType.KeyDown
                            ) {
                                return@onPreviewKeyEvent false
                            }
                            when (event.key) {
                                Key.DirectionDown,
                                Key.DirectionCenter,
                                Key.Enter -> {
                                    if (scrollState
                                            .canScrollForward
                                    ) {
                                        scope.launch {
                                            if (com.xanyme.app
                                                    .ui.theme
                                                    .XMotion.isOn
                                            ) {
                                                scrollState
                                                    .animateScrollBy(
                                                        scrollStepPx
                                                    )
                                            } else {
                                                scrollState
                                                    .scrollBy(
                                                        scrollStepPx
                                                    )
                                            }
                                        }
                                        true
                                    } else {
                                        // Bottom reached: let
                                        // Down move to Close.
                                        false
                                    }
                                }
                                Key.DirectionUp -> {
                                    if (scrollState
                                            .canScrollBackward
                                    ) {
                                        scope.launch {
                                            if (com.xanyme.app
                                                    .ui.theme
                                                    .XMotion.isOn
                                            ) {
                                                scrollState
                                                    .animateScrollBy(
                                                        -scrollStepPx
                                                    )
                                            } else {
                                                scrollState
                                                    .scrollBy(
                                                        -scrollStepPx
                                                    )
                                            }
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                }
                                else -> false
                            }
                        }
                        .focusable()
                        .verticalScroll(scrollState)
                        .padding(12.dp)
                ) {
                    Text(
                        text,
                        color = TextSecondary,
                        fontSize = 15.sp,
                        lineHeight = 21.sp
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { closeDialog() },
                    modifier = Modifier
                        .tvFocus(true, RoundedCornerShape(12.dp))
                ) {
                    Text("Close")
                }
            }
        }
    }
}

/**
 * The phone episode row's download door (1.18.3): state
 * from the engine, in the eye button's own 40dp round
 * shape. Not downloaded / failed → tap downloads (or
 * retries); queued/downloading → progress ring, tap
 * cancels; downloaded → check, tap deletes. Plain
 * streams only is the engine's rule — a protected
 * stream lands as a FAILED item with plain words on
 * the Downloads screen, exactly as the TV road does.
 */
@Composable
internal fun PhoneEpisodeDownloadButton(
    item: DownloadItem?,
    onDownload: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val state = item?.state
    val label = when (state) {
        DownloadState.DONE -> "Downloaded — tap to delete"
        DownloadState.DOWNLOADING -> "Downloading — tap to cancel"
        DownloadState.QUEUED -> "Queued — tap to cancel"
        DownloadState.FAILED -> "Download failed — tap to retry"
        null -> "Download episode"
    }
    androidx.compose.material3.IconButton(
        onClick = {
            when (state) {
                DownloadState.DONE ->
                    item?.let { DownloadEngine.deleteItem(context, it.id) }
                DownloadState.DOWNLOADING, DownloadState.QUEUED ->
                    item?.let { DownloadEngine.cancel(it.id) }
                else -> onDownload()
            }
        },
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (state == DownloadState.DONE) {
                    MaterialTheme.colorScheme.primary
                } else {
                    SurfaceVariantDark
                }
            )
    ) {
        when (state) {
            DownloadState.DONE -> Icon(
                Icons.Filled.Check,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp)
            )
            DownloadState.DOWNLOADING, DownloadState.QUEUED -> {
                // Visible progress (1.18.4): a determinate ring
                // with the percent once the engine knows it —
                // before, an indeterminate spinner forever read
                // as "not downloading at all".
                val pct = item?.progressPercent?.takeIf { it >= 0 }
                    ?: item?.takeIf { it.totalBytes > 0 }?.let {
                        (it.downloadedBytes * 100 / it.totalBytes).toInt()
                    }
                Box(contentAlignment = Alignment.Center) {
                    if (pct != null) {
                        CircularProgressIndicator(
                            progress = { pct.coerceIn(0, 100) / 100f },
                            color = com.xanyme.app.ui.theme.TextPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            "$pct",
                            color = com.xanyme.app.ui.theme.TextPrimary,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        com.xanyme.app.ui.theme.MotionProgressIndicator(
                            color = com.xanyme.app.ui.theme.TextPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            else -> Icon(
                Icons.Filled.Download,
                contentDescription = label,
                tint = if (state == DownloadState.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    com.xanyme.app.ui.theme.TextPrimary
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * The episode row's visible watched toggle (1.6.0): its OWN
 * focus stop, a SIBLING of the row's content stop — never
 * nested inside the clickable content (that nesting is the
 * focus trap the gates assert against). It reflects the same
 * watched state the thumbnail's ✓ marker reads
 * (`watchedEp > 0 && epNum <= watchedEp` at the call site, so
 * the two can never disagree): watched shows a filled primary
 * pill with a check glyph and the "Mark unwatched" action
 * label; unwatched shows a muted outline pill with an eye
 * glyph and "Mark watched". Pressing it calls the screen's
 * shared markEpisode — the exact function the Menu/long-press
 * dialog's mark action calls — so the toggle and the dialog
 * can never fork. (The unavailable row above — an episode
 * AniList lists but the selected source lacks — keeps no
 * toggle and no focus, exactly as before: there is no row
 * action of any kind on it.)
 */
@Composable
internal fun DetailsWatchedToggle(
    isWatched: Boolean,
    isTv: Boolean,
    onToggle: () -> Unit
) {
    if (isTv) {
        // 1.22.2 owner rule: icon-only on TV too (no big
        // "Mark watched" words). Emerald check = watched,
        // eye = mark watched; semantics carry the words.
        Box(
            modifier = Modifier
                .padding(start = du(6f))
                .size(du(34f))
                .clip(RoundedCornerShape(du(17f)))
                .background(
                    if (isWatched) TvEmerald else TvColors.Text.copy(alpha = 0.10f)
                )
                .tvPillFocus()
                .semantics(mergeDescendants = true) {
                    contentDescription =
                        if (isWatched) "Mark unwatched" else "Mark watched"
                }
                .clickable { onToggle() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (isWatched) Icons.Filled.Check else Icons.Filled.Visibility,
                contentDescription = null,
                tint = if (isWatched) Color.Black else TvColors.Text,
                modifier = Modifier.size(du(17f))
            )
        }
        return
    }
    // Icon only on phone (1.18.2, owner: "We don't need
    // mark watched in big words icon is enough"): a round
    // 40dp eye/check button; titles get the freed width.
    // TV keeps its pill above.
    androidx.compose.material3.IconButton(
        onClick = onToggle,
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (isWatched) MaterialTheme.colorScheme.primary
                else SurfaceVariantDark
            )
    ) {
        Icon(
            if (isWatched) Icons.Filled.Check else Icons.Filled.Visibility,
            contentDescription = if (isWatched) "Mark unwatched" else "Mark watched",
            tint = if (isWatched) MaterialTheme.colorScheme.onPrimary else com.xanyme.app.ui.theme.TextPrimary,
            modifier = Modifier.size(20.dp)
        )
    }
}

// ---- TV Details frame components (1.15.0, §3.5) ----
// These belong to the TV two-pane presentation only; the phone
// face keeps its own components above, untouched. All metrics
// are design units via the foundation's du/su, all colours from
// TvColors, focus from the foundation's white focus kit (§3.4).

/**
 * The My List sheet's status options, in sheet order:
 * stored value to plain label. Remove is a separate
 * action below these, shown only for a listed title.
 */
internal val detailsStatusOptions: List<Pair<String, String>> = listOf(
    "WATCHING" to "Watching",
    "PLANNING" to "Plan to Watch",
    "COMPLETED" to "Completed",
    "ON_HOLD" to "On Hold",
    "REPEATING" to "Rewatching",
    "DROPPED" to "Dropped"
)

/** What the status button's key road does with one key event. */
internal enum class DetailsStatusKeyAction { PASS, CONSUME, OPEN }

/**
 * The status button's TV key road, as a pure decision
 * (row 170/305): Centre/Enter Down is consumed (so the
 * pill's clickable never also fires for keys), Centre/Enter
 * Up opens the sheet and is consumed. No press identity,
 * no timing window: a slow hold (Down, repeats, Up), a
 * fast tap, and a press whose Down was never seen here
 * (synthetic remote event, focus settling mid-press) all
 * open exactly once, on the Up — the opening press is
 * fully spent before the sheet exists. Every other key
 * passes untouched, so D-pad travel is unaffected.
 */
internal fun detailsStatusButtonKeyAction(
    isCentre: Boolean,
    isDown: Boolean,
    isUp: Boolean
): DetailsStatusKeyAction = when {
    !isCentre -> DetailsStatusKeyAction.PASS
    isUp -> DetailsStatusKeyAction.OPEN
    isDown -> DetailsStatusKeyAction.CONSUME
    else -> DetailsStatusKeyAction.CONSUME
}

/**
 * The sheet's own key gate (row 170/305): returns true
 * when the event must be consumed. A Centre/Enter Up
 * arriving without a Centre/Enter Down first seen inside
 * the sheet can only be the opening press finishing —
 * it is consumed so it can never pick a status, remove,
 * or cancel. A real press inside the sheet (Down, then
 * Up) passes whole and acts immediately, however soon
 * after opening it comes. Back and D-pad keys always
 * pass, so dismiss and focus travel are untouched.
 */
internal class DetailsStatusSheetKeyGate {
    private var downSeenInSheet = false

    fun onKey(isCentre: Boolean, isDown: Boolean, isUp: Boolean): Boolean {
        if (!isCentre) return false
        return when {
            isDown -> {
                downSeenInSheet = true
                false
            }
            isUp -> {
                val strayOpeningUp = !downSeenInSheet
                downSeenInSheet = false
                strayOpeningUp
            }
            else -> false
        }
    }
}

/**
 * The My List status sheet (both faces), extracted from
 * [DetailsScreen] so its options and actions are directly
 * testable. Presentation is the shipped sheet exactly:
 * same dialog, title, option order, current-status tick,
 * Remove / AniList tracking / Cancel doors, and TV
 * initial focus on the current status (else the first
 * option — never Remove/Cancel by default).
 */
/**
 * Instant-dismiss guard (row 305, patch5 reviewer): the
 * press that OPENED the sheet must never be the press
 * that closes it. On the phone the opening tap's touch
 * finishing on the dialog scrim (and on TV the opening
 * OK's Up) could dismiss the sheet in the same beat it
 * appeared — the button looked dead, nothing ever seen.
 * A dismiss request inside [DISMISS_GUARD_MS] of opening
 * is that opening press finishing and is ignored; the
 * explicit Cancel / pick / Remove doors are never
 * guarded, and a real later scrim tap or Back dismisses
 * normally.
 */
internal const val DETAILS_STATUS_DISMISS_GUARD_MS = 400L

internal fun detailsStatusSheetDismissAllowed(
    openedAtMs: Long,
    nowMs: Long
): Boolean = nowMs - openedAtMs >= DETAILS_STATUS_DISMISS_GUARD_MS

@Composable
internal fun DetailsStatusSheet(
    isTv: Boolean,
    inLibrary: Boolean,
    libraryStatus: String?,
    showTracking: Boolean,
    onPick: (String) -> Unit,
    onRemove: () -> Unit,
    onTracking: () -> Unit,
    onDismiss: () -> Unit
) {
    val keyGate = remember { DetailsStatusSheetKeyGate() }
    val openedAtMs = remember { System.currentTimeMillis() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = {
            if (detailsStatusSheetDismissAllowed(
                    openedAtMs, System.currentTimeMillis()
                )
            ) {
                onDismiss()
            }
        },
        containerColor = SurfaceDark,
        title = {
            Text(
                "My List",
                color = com.xanyme.app.ui.theme.TextPrimary,
                fontSize = if (isTv) 22.sp else 20.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            com.xanyme.app.ui.theme.MotionDialogWindow()
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.onPreviewKeyEvent { event ->
                    // Every sheet action lives under this
                    // Column, so preview sees the press
                    // before any row/button clickable: a
                    // stray opening-press Up is consumed
                    // here and can act on nothing.
                    val isCentre =
                        event.key == Key.DirectionCenter ||
                            event.key == Key.Enter ||
                            event.key == Key.NumPadEnter
                    keyGate.onKey(
                        isCentre = isCentre,
                        isDown = event.type == KeyEventType.KeyDown,
                        isUp = event.type == KeyEventType.KeyUp
                    )
                }
            ) {
                for ((value, label) in detailsStatusOptions) {
                    val isCurrent = inLibrary && libraryStatus == value
                    // Initial claimant: the current status,
                    // else the first option.
                    val claimsFocus = isTv &&
                        (isCurrent ||
                            (!inLibrary && value == detailsStatusOptions.first().first) ||
                            (inLibrary && detailsStatusOptions.none { it.first == libraryStatus } &&
                                value == detailsStatusOptions.first().first))
                    Row(
                        modifier = Modifier
                            .then(
                                if (claimsFocus) Modifier.tvInitialFocus()
                                else Modifier
                            )
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isCurrent) SurfaceVariantDark else Color.Transparent)
                            .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                            .clickable { onPick(value) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            label,
                            color = com.xanyme.app.ui.theme.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        if (isCurrent) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = AccentStore.current.color,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                if (inLibrary) {
                    TextButton(shape = RoundedCornerShape(12.dp),
                        onClick = onRemove,
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            "Remove from My List",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 16.sp
                        )
                    }
                }
                // Tracking: the commissioned Details design
                // has three actions only, so the tracking
                // door lives here, opening the existing
                // tracking sheet, and only when a tracker
                // is connected (AniList signed in).
                if (showTracking) {
                    TextButton(shape = RoundedCornerShape(12.dp),
                        onClick = onTracking,
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text("AniList tracking", color = com.xanyme.app.ui.theme.TextPrimary, fontSize = 16.sp)
                    }
                }
                TextButton(shape = RoundedCornerShape(12.dp),
                    onClick = onDismiss,
                    modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
                ) {
                    Text("Cancel", color = com.xanyme.app.ui.theme.TextPrimary, fontSize = 16.sp)
                }
            }
        },
        confirmButton = {},
        dismissButton = {}
    )
}


/**
 * The Details actions row (Play full-width on phone;
 * Library/status + Trailer sharing the line below),
 * extracted from the phone LazyColumn item so the REAL
 * wiring — FlowRow, weighted Row, the status button's
 * touch road into the sheet — is directly testable with
 * real touch input (row 305: the button's onClick was
 * never the fault; the sheet could be dismissed by the
 * opening press itself, see
 * [detailsStatusSheetDismissAllowed]). Presentation is
 * the shipped row exactly.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun DetailsActionsRow(
    isTv: Boolean,
    playLabel: String,
    inLibrary: Boolean,
    libraryStatus: String?,
    hasTrailer: Boolean,
    sidePad: androidx.compose.ui.unit.Dp,
    sheetColor: Color,
    onPlay: () -> Unit,
    onOpenStatusSheet: () -> Unit,
    onTrailer: () -> Unit
) {
    // Library + Trailer are built once here so the phone
    // face can put them in a Row with weight(1f) each —
    // truly sharing the line at any width — while TV keeps
    // their natural width in the FlowRow.
    val libraryButton: @Composable (Modifier) -> Unit = { buttonModifier ->
        OutlinedButton(
            colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceVariantDark),
            // Status picker on BOTH faces: opens the My
            // List sheet — Watching / Plan to Watch /
            // Completed / On Hold / Rewatching / Dropped /
            // Remove — and the label names the current
            // status.
            onClick = onOpenStatusSheet,
            shape = RoundedCornerShape(10.dp),
            modifier = buttonModifier.height(56.dp)
                .tvFocus(isTv, RoundedCornerShape(10.dp), focusedScale = 1.05f)
        ) {
            Text(
                if (inLibrary) prettyLibraryStatus(libraryStatus) else "Add to Library",
                fontSize = 16.sp, maxLines = 1, softWrap = false
            )
        }
    }
    val trailerButton: @Composable (Modifier) -> Unit = { buttonModifier ->
        OutlinedButton(
            colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceVariantDark),
            onClick = onTrailer,
            shape = RoundedCornerShape(10.dp),
            modifier = buttonModifier.height(56.dp).tvFocus(isTv, RoundedCornerShape(10.dp), focusedScale = 1.05f)
        ) {
            Icon(Icons.Filled.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Trailer", fontSize = 16.sp, maxLines = 1, softWrap = false)
        }
    }
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.fillMaxWidth().detailsSheet(sheetColor).padding(start = sidePad, end = sidePad, top = 16.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            onClick = onPlay,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .then(if (!isTv) Modifier.fillMaxWidth() else Modifier)
                .height(56.dp)
                .tvFocus(isTv, RoundedCornerShape(10.dp), focusedScale = 1.05f, ringColor = MaterialTheme.colorScheme.onPrimary)
        ) {
            Text(playLabel, color = MaterialTheme.colorScheme.onPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
        if (!isTv) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                libraryButton(Modifier.weight(1f))
                if (hasTrailer) {
                    trailerButton(Modifier.weight(1f))
                }
            }
        } else {
            libraryButton(Modifier)
            if (hasTrailer) {
                trailerButton(Modifier)
            }
        }
    }
}

/** A library status, in plain words for the TV pane + sheets. */
private fun prettyLibraryStatus(status: String?): String = when (status?.uppercase()) {
    "WATCHING" -> "Watching"
    "PLANNING" -> "Plan to Watch"
    "COMPLETED" -> "Completed"
    "ON_HOLD" -> "On Hold"
    "REPEATING" -> "Rewatching"
    "DROPPED" -> "Dropped"
    else -> "My List"
}


/** A compact frame-metrics button for the TV pane's tab bodies
 *  and sheets' inner actions (Go / Search / pairing doors). */
@Composable
private fun TvSmallButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(du(30f))
            .clip(RoundedCornerShape(du(10f)))
            .background(TvColors.Surface2)
            .tvBoxFocus(RoundedCornerShape(du(10f)))
            .clickable { onClick() }
            .padding(horizontal = du(12f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = TvColors.Text,
            fontSize = su(12.5f),
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}


/**
 * One segment of the TV tab bar (1.15.0, §3.5): padding H14/V8,
 * 15u; the active tab is white 700, and focus draws the white
 * pill with black text (§3.4 pill focus). Like the phone face's
 * DetailsTabButton, landing focus on a segment selects it —
 * the TV convention this app navigates by.
 */
@Composable
private fun TvDetailsTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    // Centre/click applies immediately; focus landing is
    // debounced by the caller (sweeping the row must not
    // rebuild the body under every tab crossed).
    onImmediateSelect: (() -> Unit)? = null,
    // Down while this tab's select is still debounced:
    // the caller applies the tab at once and moves focus
    // into the new body; true consumes the press. Down
    // from the selected tab returns false (ordinary
    // focus search into the body).
    onDownKey: () -> Boolean = { false },
    onFocusedChanged: (Boolean) -> Unit = {},
    onSelect: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var consumedDown by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        targetValue = when {
            // Focus is a ring + soft wash, never a solid
            // white/accent blow-out pill (owner 2026-12-18).
            focused -> AccentStore.current.color.copy(alpha = 0.20f)
            selected -> AccentStore.current.color.copy(alpha = 0.22f)
            else -> Color.Transparent
        },
        animationSpec = com.xanyme.app.ui.theme.XMotion
            .colorSpring(),
        label = "tvDetailsTabBg"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(du(12f)))
            // 1.17.0: the SELECTED tab carries a white 12% fill
            // at rest, so the active tab reads even when focus
            // sits elsewhere on the page; focus still takes the
            // full white pill. 1.22.18: colour springs between
            // states instead of snapping.
            .background(bg)
            .tvBoxFocus(
                RoundedCornerShape(du(12f)),
                focusedFill = AccentStore.current.color
                    .copy(alpha = 0.10f),
                focusedScale = 1.03f
            )
            .onFocusChanged { state ->
                // 1.22.21 (owner): focus only HIGHLIGHTS the
                // tab — the page changes on OK/tap only,
                // never by navigating across the row.
                focused = state.isFocused
                onFocusedChanged(state.isFocused)
            }
            .onPreviewKeyEvent { event ->
                if (event.key == Key.DirectionDown) {
                    if (event.type == KeyEventType.KeyDown) {
                        consumedDown = onDownKey()
                        consumedDown
                    } else {
                        val was = consumedDown
                        consumedDown = false
                        was
                    }
                } else {
                    false
                }
            }
            .clickable { (onImmediateSelect ?: onSelect)() }
            .padding(horizontal = du(16f), vertical = du(9f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (focused || selected) {
                TvColors.Text
            } else {
                TvColors.Secondary
            },
            // Long labels (Recommendations) shrink to fit
            // their segment instead of cutting (owner).
            fontSize = if (label.length > 12) su(14f) else su(16f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

/**
 * The TV Episodes range rail (1.15.0): the blocks of 50 as a
 * horizontal focus row of chips above (and below) the episode
 * list — the frame-metrics twin of [EpisodeRangeRail], which
 * the phone face keeps. The active range is a white chip with
 * black text; focus draws the same white pill (§3.4).
 */
@Composable
private fun TvEpisodeRangeRail(
    ranges: List<Pair<Int, Int>>,
    activeIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    // Download select mode (1.17.0): per-range tick state
    // (0 = none picked, 1 = some, 2 = all) drawn as a small
    // tick box before the label; null outside select mode.
    tickStates: List<Int>? = null
) {
    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(du(8f))
    ) {
        items(ranges.size) { ci ->
            val (first, last) = ranges[ci]
            val isActive = ci == activeIndex
            var focused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isActive || focused) AccentStore.current.color else TvColors.Surface2)
                    .tvPillFocus()
                    .onFocusChanged { focused = it.isFocused }
                    .clickable { onSelect(ci) }
                    .padding(horizontal = du(14f), vertical = du(10f))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (tickStates != null) {
                        val st = tickStates.getOrElse(ci) { 0 }
                        val onWhite = isActive || focused
                        Box(
                            modifier = Modifier
                                .size(du(11f))
                                .clip(RoundedCornerShape(du(3f)))
                                .background(
                                    if (st > 0) {
                                        if (onWhite) AccentStore.onColor else Color.White
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .then(
                                    if (st > 0) {
                                        Modifier
                                    } else {
                                        Modifier.border(
                                            du(1.5f),
                                            if (onWhite) {
                                                AccentStore.onColor.copy(alpha = 0.5f)
                                            } else {
                                                TvColors.Text.copy(alpha = 0.5f)
                                            },
                                            RoundedCornerShape(du(3f))
                                        )
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (st == 2) {
                                Text(
                                    "✓",
                                    color = if (onWhite) AccentStore.current.color else Color.Black,
                                    fontSize = su(8f),
                                    fontWeight = FontWeight.ExtraBold
                                )
                            } else if (st == 1) {
                                Text(
                                    "–",
                                    color = if (onWhite) AccentStore.current.color else Color.Black,
                                    fontSize = su(8f),
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(du(6f)))
                    }
                    Text(
                        "$first – $last",
                        color = if (isActive || focused) AccentStore.onColor else TvColors.Secondary,
                        fontSize = su(13f),
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

// ---- TV Details 1.17.0 components ----
// The commissioned single-scroll design's pieces. Semantic
// colours (the brief's D-ACCENT keeps them; only the
// prototype's ORANGE accent became white): emerald for
// watched/downloaded, sky for downloading, amber for the
// filler tag and Auto's failover note.

private val TvEmerald: Color = Color(0xFF34D399)
private val TvSky: Color = Color(0xFF38BDF8)
private val TvAmber: Color = com.xanyme.app.ui.theme.SemanticColors.Warning

/**
 * The Resume/Play label (the phone branch's logic, 1.1.8,
 * extracted pure so the TV pane and the gates share it): a
 * saved position on the next episode names the resume point;
 * some episodes watched but nothing saved on the next one
 * still names the episode; a fresh title just says Play.
 */
internal fun detailsPlayLabel(watchedEp: Int, nextEp: Int, nextPositionMs: Long): String = when {
    nextPositionMs > 0 -> {
        val s = (nextPositionMs / 1000).toInt()
        "Resume Episode $nextEp · Left at ${s / 60}:${"%02d".format(s % 60)}"
    }
    // No exact position here: up next, not resume — the
    // watched count may have synced from the other device,
    // but a position never does.
    watchedEp > 0 -> "Up next Episode $nextEp"
    else -> "Play"
}

/**
 * The sources Auto passed over, in match order: every source
 * that HAS this anime but sits before Auto's pick was skipped
 * because its check failed (autoPickIndex takes the first
 * candidate whose check did not fail). Empty when Auto's pick
 * is the first candidate — no failover happened.
 */
internal fun autoSkippedNames(
    displayMatches: List<SourceMatch>,
    autoResolved: SourceMatch.Has?
): List<String> {
    if (autoResolved == null) return emptyList()
    val hasList = displayMatches.filterIsInstance<SourceMatch.Has>()
    val idx = hasList.indexOfFirst { it.source.id == autoResolved.source.id }
    if (idx <= 0) return emptyList()
    return hasList.take(idx).map { it.source.name }
}

/** Auto's failover note, or null when Auto did not skip any
 *  source: "↪ {names} couldn't load — Auto is using {name}". */
internal fun autoFailoverNote(
    displayMatches: List<SourceMatch>,
    autoResolved: SourceMatch.Has?
): String? {
    val skipped = autoSkippedNames(displayMatches, autoResolved)
    if (skipped.isEmpty() || autoResolved == null) return null
    return "↪ ${skipped.joinToString(", ")} couldn't load — Auto is using ${autoResolved.source.name}"
}

/**
 * The TV countdown line's text (1.17.0): [CountdownLine]'s
 * wording logic over the same inputs, phrased as the
 * commissioned design's "Episode N airs in …". Null when the
 * title isn't releasing or AniList gives no future airing.
 */
internal fun tvCountdownText(
    status: String?,
    next: com.xanyme.app.data.NextAiringEpisode?,
    nowSec: Long
): String? {
    if (!status.equals("RELEASING", ignoreCase = true)) return null
    val airingAt = next?.airingAt ?: return null
    val ep = next.episode ?: return null
    val remain = airingAt - nowSec
    if (remain <= 0) return null
    val days = remain / 86400
    val hrs = (remain % 86400) / 3600
    val mins = (remain % 3600) / 60
    val parts = mutableListOf<String>()
    if (days > 0) parts += "$days ${if (days == 1L) "day" else "days"}"
    if (hrs > 0 || days > 0) parts += "$hrs ${if (hrs == 1L) "hr" else "hrs"}"
    parts += "$mins ${if (mins == 1L) "min" else "mins"}"
    return "Episode $ep airs in ${parts.joinToString(" ")}"
}

/**
 * The episode numbers the download select mode may tick:
 * episodes the effective source actually carries, minus the
 * ones already downloaded (those rows are locked). Pure, so
 * the gates drive it directly.
 */
internal fun selectableEpisodeNumbers(
    episodes: List<com.xanyme.app.data.AnchoredEpisode>,
    downloaded: Set<Int>
): List<Int> =
    episodes
        .filter { it.sourceEpisode != null && it.number !in downloaded }
        .map { it.number }
        .distinct()

/**
 * A range pill's select-mode toggle: when every selectable
 * number of the range is already picked, the pill unticks
 * them all; otherwise it ticks them all.
 */
internal fun toggledRangeSelection(picked: Set<Int>, rangeNumbers: List<Int>): Set<Int> {
    if (rangeNumbers.isEmpty()) return picked
    return if (rangeNumbers.all { it in picked }) {
        picked - rangeNumbers.toSet()
    } else {
        picked + rangeNumbers
    }
}

/** A range's tick state for the rail: 0 none, 1 some, 2 all. */
internal fun rangeTickState(rangeNumbers: List<Int>, picked: Set<Int>): Int = when {
    rangeNumbers.isEmpty() -> 0
    rangeNumbers.all { it in picked } -> 2
    rangeNumbers.any { it in picked } -> 1
    else -> 0
}

/** An uppercase section label of the 1.17.0 TV Details tabs. */
@Composable
private fun TvDetailsSectionLabel(text: String) {
    Text(
        text.uppercase(),
        color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.62f),
        fontSize = su(11f),
        fontWeight = FontWeight.Bold,
        letterSpacing = su(1f)
    )
}

/**
 * One of the Episodes tab's honest empty states (1.17.0): a
 * quiet surface box with the plain-words title, an optional
 * body line and an optional door button. The three states
 * (no sources installed / no pick yet / the pick found
 * nothing) are distinct texts at the call site — never the
 * old dead-end wording.
 */
@Composable
private fun TvDetailsEmptyState(
    title: String,
    body: String?,
    buttonLabel: String?,
    onButton: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(du(12f)))
            .background(TvColors.Text.copy(alpha = 0.06f))
            .border(1.dp, TvColors.Text.copy(alpha = 0.10f), RoundedCornerShape(du(12f)))
            .padding(du(16f))
    ) {
        Text(
            title,
            color = TvColors.Text,
            fontSize = su(14f),
            fontWeight = FontWeight.Bold
        )
        if (body != null) {
            Text(
                body,
                color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.60f),
                fontSize = su(11f),
                modifier = Modifier.padding(top = du(4f))
            )
        }
        if (buttonLabel != null && onButton != null) {
            Box(modifier = Modifier.padding(top = du(10f))) {
                TvSmallButton(buttonLabel, onClick = onButton)
            }
        }
    }
}

/**
 * One card of the Sources tab's horizontal strip (1.17.0):
 * 152×88u, the source's name, its plain-words line, and an
 * optional sub-line. The selected card carries the white
 * ring and the white "Selected" pill (D-ACCENT); a null
 * [onClick] renders the card inert — its line already says
 * why it can't be picked.
 */
@Composable
private fun TvSourceCard(
    title: String,
    line: String,
    sub: String?,
    selected: Boolean,
    good: Boolean,
    dim: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)?
) {
    Column(
        modifier = modifier
            .width(du(152f))
            .height(du(88f))
            .clip(RoundedCornerShape(du(16f)))
            .background(
                if (selected) {
                    TvColors.Text.copy(alpha = 0.16f)
                } else {
                    TvColors.Text.copy(alpha = 0.07f)
                }
            )
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) AccentStore.current.color else TvColors.Text.copy(alpha = 0.10f),
                RoundedCornerShape(du(16f))
            )
            // Selected already wears the accent border:
            // focus rings on-surface so the two states
            // never read as one.
            .tvBoxFocus(
                RoundedCornerShape(du(16f)),
                focusedBorder = if (selected) {
                    TvColors.FocusRing
                } else {
                    AccentStore.current.color
                }
            )
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(du(10f)),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                color = if (dim) TvColors.Secondary else TvColors.Text,
                fontSize = su(13f),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(du(12f)))
                        .background(AccentStore.current.color)
                        .padding(horizontal = du(6f), vertical = du(2f))
                ) {
                    Text(
                        "Selected",
                        color = AccentStore.onColor,
                        fontSize = su(8f),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        Column {
            Text(
                line,
                color = when {
                    good -> TvEmerald
                    dim -> TvColors.Text.copy(alpha = 0.45f)
                    else -> TvColors.Text.copy(alpha = 0.85f)
                },
                fontSize = su(10f),
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (sub != null) {
                Text(
                    sub,
                    color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.45f),
                    fontSize = su(9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = du(2f))
                )
            }
        }
    }
}

/** A small tag on a TV episode row (Filler / Continue /
 *  Up next / EXTRA), in the caller's colour family. */
@Composable
private fun TvEpTag(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(du(3f)))
            .background(bg)
            .padding(horizontal = du(5f), vertical = du(1f))
    ) {
        Text(
            text,
            color = fg,
            fontSize = su(8f),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * One episode row of the 1.17.0 TV Episodes tab, built from
 * the screen's existing data (the AniList-anchored episode,
 * its saved progress, the filler set, the engine's download
 * item). The main surface is one focus stop — OK plays (or,
 * in select mode, ticks the row), Menu / long-OK opens the
 * episode actions — and the watched toggle is its sibling
 * stop at the row's end, hidden in select mode. An episode
 * the source doesn't carry renders dimmed and inert, saying
 * so. A downloaded episode in select mode is LOCKED: no
 * tick, dimmed, its tap does nothing.
 */
@Composable
internal fun TvDetailsEpRow(
    aep: com.xanyme.app.data.AnchoredEpisode,
    watchedEp: Int,
    prog: com.xanyme.app.data.WatchProgress?,
    showDurationMins: Int?,
    coverUrl: String?,
    sourceName: String?,
    isFiller: Boolean,
    isResume: Boolean,
    downloadItem: DownloadItem?,
    selectMode: Boolean,
    checked: Boolean,
    isJumpTarget: Boolean,
    zipTitle: String? = null,
    zipSynopsis: String? = null,
    zipAirDate: String? = null,
    onJumpTargetReady: () -> Unit,
    rowFocusGate: FocusGate? = null,
    onMain: () -> Unit,
    onToggleWatched: () -> Unit,
    onActions: () -> Unit
) {
    val epNum = aep.number
    val sep = aep.sourceEpisode
    val watched = watchedEp > 0 && epNum <= watchedEp
    // Episode style (Patch F2): Compact list drops the
    // thumbnail and synopsis — same stops/doors, select
    // mode and locked-download rules untouched.
    val compactEp = com.xanyme.app.ui.theme.AppearanceStore
        .episodeStyle == com.xanyme.app.ui.theme
        .AppearanceStore.EPISODE_COMPACT
    val downloaded = downloadItem?.state == DownloadState.DONE
    val locked = selectMode && downloaded
    val rowGate = remember { FocusGate() }
    // Go-to-episode landing, the shared row's discipline:
    // once the jump target's row is composed, focus moves to
    // it and the target clears.
    if (isJumpTarget) {
        LaunchedEffect(isJumpTarget) {
            rowGate.claim()
            onJumpTargetReady()
        }
    }
    val aniTitle = aep.anilistTitle?.trim()
    val srcName = sep?.name?.trim()
    // Title precedence (1.17.8): a REAL title only — a bare
    // "Episode N" from any source of titles never shadows a
    // real one. AniList's real title stands first (it is
    // the spine); AniZip's fills the bare/missing case (the
    // owner's 1.17.7 rows: "Episode 174" and nothing else);
    // then the source's own name; a bare AniList title
    // remains the last resort before the "Episode N"
    // fallback at the Text below, exactly as before.
    // 1.23.13 scroll fix: title precedence is pure in
    // its inputs; memoize so focus recomposition of
    // the row does not re-derive it every press.
    val r16 = du(16f)
    val r6 = du(6f)
    val r4 = du(4f)
    val r3 = du(3f)
    val rowShape = remember(r16) { RoundedCornerShape(r16) }
    val thumbShape = remember(r6) { RoundedCornerShape(r6) }
    val checkShape = remember(r4) { RoundedCornerShape(r4) }
    val chipShape = remember(r3) { RoundedCornerShape(r3) }
    val epTitle = remember(epNum, aniTitle, zipTitle, srcName) {
        aniTitle?.takeIf {
            it.isNotBlank() && !it.equals("Episode $epNum", ignoreCase = true)
        }
            ?: zipTitle?.trim()?.takeIf {
                it.isNotBlank() && !it.equals("Episode $epNum", ignoreCase = true)
            }
            ?: srcName?.takeIf { it.isNotBlank() && !it.equals("Episode $epNum", ignoreCase = true) }
            ?: aniTitle?.takeIf { it.isNotBlank() }
    }
    val chipMins = prog?.durationMs?.takeIf { it > 0 }?.let { maxOf(1L, it / 60000) }
        ?: showDurationMins?.takeIf { it > 0 }?.toLong()
    // 1.23.14 scroll fix: a fresh urls list on every row
    // recomposition (focus gain/loss recomposes the row)
    // invalidated ArtImageWithFallback's remembered
    // candidate chain each time. Same list, remembered.
    val thumbUrls = remember(aep.thumbnail, coverUrl) {
        listOf(aep.thumbnail, coverUrl)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(du(6f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(rowShape)
                // Opaque row fill (ghosting fix): translucent
                // white over the page printed scrolling text
                // through. Checked keeps its border; locked
                // keeps its Downloaded words, no alpha wash.
                .background(TvColors.Surface)
                .then(
                    if (selectMode && checked && !locked) {
                        Modifier.border(2.dp, TvColors.FocusRing, rowShape)
                    } else {
                        Modifier
                    }
                )
                .tvRowFocus(true, rowShape)
                .focusGate(rowGate)
                .then(
                    if (rowFocusGate != null) {
                        Modifier.focusGate(rowFocusGate)
                    } else {
                        Modifier
                    }
                )
                .onPreviewKeyEvent { event ->
                    val isMenu = event.key == Key.Menu &&
                        event.type == KeyEventType.KeyDown
                    val isLongCenter =
                        event.type == KeyEventType.KeyUp &&
                            (event.key == Key.DirectionCenter ||
                                event.key == Key.Enter ||
                                event.key == Key.NumPadEnter) &&
                            event.nativeKeyEvent.isLongPress
                    if ((isMenu || isLongCenter) && sep != null && !selectMode) {
                        onActions()
                        true
                    } else {
                        false
                    }
                }
                .then(
                    // 1.17.1 (Defect 6): an unavailable row
                    // (sep == null) is clickable OUTSIDE select
                    // mode — its tap routes to the pane's
                    // unavailable handling (Auto: next source
                    // that has the episode; picked: the plain
                    // note). In select mode it stays inert —
                    // an episode the source lacks can't be
                    // ticked for download.
                    if (!locked && (sep != null || !selectMode)) {
                        Modifier.clickable { onMain() }
                    } else {
                        Modifier
                    }
                )
                .padding(if (compactEp) du(3f) else du(5f)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(du(8f))
        ) {
            if (selectMode && sep != null) {
                Box(
                    modifier = Modifier
                        .size(du(15f))
                        .clip(checkShape)
                        .background(
                            if (checked && !locked) AccentStore.current.color else Color.Transparent
                        )
                        .then(
                            if (checked && !locked) {
                                Modifier
                            } else {
                                Modifier.border(
                                    du(1.5f),
                                    TvColors.Text.copy(alpha = if (locked) 0.20f else 0.60f),
                                    checkShape
                                )
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (checked && !locked) {
                        Text("✓", color = AccentStore.onColor, fontSize = su(10f), fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            // 16:9 thumbnail, 104x59 (README-size pass;
            // was 124x70, card 82 -> ~70 with du(5) pad):
            // AniList's still, else placeholder block.
            if (!compactEp) {
            Box(
                modifier = Modifier
                    .width(du(104f))
                    .height(du(58.5f))
                    .clip(thumbShape)
                    .background(TvColors.Surface2),
                contentAlignment = Alignment.Center
            ) {
                if (!aep.thumbnail.isNullOrBlank()) {
                    ArtImageWithFallback(
                        urls = thumbUrls,
                        title = "EP $epNum",
                        decodeWidthPx = 208,
                        decodeHeightPx = 118,
                        modifier = Modifier.fillMaxSize(),
                        placeholderBackground = TvColors.Surface2,
                        placeholderText = TvColors.Secondary,
                        placeholderFontSize = su(11f)
                    )
                } else {
                    EpisodeThumbnailPlaceholder(epNum, coverUrl, true)
                }
                if (watched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(du(3f))
                            .size(du(11f))
                            .clip(thumbShape)
                            .background(TvEmerald),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✓", color = Color.Black, fontSize = su(7f), fontWeight = FontWeight.ExtraBold)
                    }
                }
                if (chipMins != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(du(3f))
                            .clip(chipShape)
                            .background(Color.Black.copy(alpha = 0.60f))
                            .padding(horizontal = du(4f), vertical = du(1f))
                    ) {
                        Text(
                            "${chipMins}m",
                            // Black pill over art in both themes.
                            color = Color.White,
                            fontSize = su(8f),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                // Partial progress at the thumbnail's bottom
                // edge — WHITE fill (D-ACCENT).
                if (prog != null && prog.positionMs > 0 && prog.durationMs > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(du(2.5f))
                            .background(Color.White.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(
                                    (prog.positionMs.toFloat() / prog.durationMs.toFloat())
                                        .coerceIn(0f, 1f)
                                )
                                .fillMaxHeight()
                                .background(AccentStore.current.color)
                        )
                    }
                }
            }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(du(6f))
                ) {
                    Text(
                        "EPISODE $epNum",
                        color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.50f),
                        fontSize = su(9f),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = su(0.8f)
                    )
                    if (aep.isExtra) {
                        TvEpTag(
                            "EXTRA",
                            TvColors.Text.copy(alpha = 0.15f),
                            TvColors.Text
                        )
                    }
                    if (isFiller) {
                        TvEpTag(
                            "Filler",
                            TvAmber.copy(alpha = 0.20f),
                            Color(0xFFFCD34D)
                        )
                    }
                    if (isResume && !selectMode) {
                        TvEpTag(
                            if ((prog?.positionMs ?: 0L) > 0L) "Continue" else "Up next",
                            TvColors.Text.copy(alpha = 0.15f),
                            TvColors.Text
                        )
                    }
                }
                Text(
                    epTitle ?: "Episode $epNum",
                    color = if (watched) {
                        TvColors.Text.copy(alpha = 0.60f)
                    } else {
                        TvColors.Text
                    },
                    fontSize = su(12.5f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = du(2f))
                )
                // AniZip synopsis (1.17.8): one line under
                // the title, on the column's single text
                // line — the layout was designed and
                // Gridlines-audited before it was built
                // (xanyme-design/episode-row-v1: synopsis
                // su(10.5), white 55%, du(2) above it, the
                // audit's text column clean in all three
                // row states). Absent AniZip data → no line,
                // the row keeps its previous height.
                // 1.23.13 scroll fix: synopsis cleaning
                // builds several Regex objects per call;
                // memoize it so a focus move recomposing
                // the row does not re-clean the same text.
                val synopsis = remember(zipSynopsis) {
                    cleanSynopsisText(zipSynopsis)
                }
                if (!compactEp && !synopsis.isNullOrBlank()) {
                    Text(
                        synopsis,
                        color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.55f),
                        fontSize = su(10.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = du(2f))
                    )
                }
                Row(
                    modifier = Modifier.padding(top = du(2f)),
                    horizontalArrangement = Arrangement.spacedBy(du(8f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (sep == null) {
                        Text(
                            if (sourceName != null) "Not on $sourceName" else "Not on any installed source",
                            color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.50f),
                            fontSize = su(9f)
                        )
                    } else {
                        if (chipMins != null) {
                            Text(
                                "$chipMins min",
                                color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.50f),
                                fontSize = su(9f)
                            )
                        }
                        if (prog != null && prog.positionMs > 0) {
                            val leftSec = (prog.positionMs / 1000).toInt()
                            Text(
                                "Left at ${leftSec / 60}:${"%02d".format(leftSec % 60)}",
                                color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.50f),
                                fontSize = su(9f)
                            )
                        }
                        val dl = downloadItem
                        if (dl != null) {
                            when (dl.state) {
                                DownloadState.DONE -> Text(
                                    "Downloaded ✓",
                                    color = TvEmerald,
                                    fontSize = su(9f),
                                    fontWeight = FontWeight.SemiBold
                                )
                                DownloadState.DOWNLOADING -> {
                                    val pct = dl.progressPercent.takeIf { it >= 0 }
                                        ?: if (dl.totalBytes > 0) {
                                            (dl.downloadedBytes * 100 / dl.totalBytes).toInt()
                                        } else {
                                            null
                                        }
                                    Text(
                                        if (pct != null) "Downloading $pct%" else "Downloading",
                                        color = TvSky,
                                        fontSize = su(9f),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                DownloadState.QUEUED -> Text(
                                    "Queued",
                                    color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.60f),
                                    fontSize = su(9f)
                                )
                                DownloadState.FAILED -> Text(
                                    dl.plainError ?: "Download failed",
                                    color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.70f),
                                    fontSize = su(9f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    // AniZip air date (1.17.8): a fact about
                    // the episode, so it trails the meta row
                    // on BOTH branches (on a source or not),
                    // as the audited mockup has it.
                    if (zipAirDate != null) {
                        Text(
                            zipAirDate,
                            color = com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.50f),
                            fontSize = su(9f)
                        )
                    }
                }
                if (compactEp && prog != null && prog.positionMs > 0 && prog.durationMs > 0) {
                    Box(
                        modifier = Modifier
                            .padding(top = du(3f))
                            .fillMaxWidth()
                            .height(du(2f))
                            .clip(RoundedCornerShape(du(2f)))
                            .background(Color.White.copy(alpha = 0.16f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(
                                    (prog.positionMs.toFloat() / prog.durationMs.toFloat())
                                        .coerceIn(0f, 1f)
                                )
                                .fillMaxHeight()
                                .background(AccentStore.current.color)
                        )
                    }
                }
            }
        }
        if (!selectMode && sep != null) {
            DetailsWatchedToggle(
                isWatched = watched,
                isTv = true,
                onToggle = onToggleWatched
            )
        }
    }
}

