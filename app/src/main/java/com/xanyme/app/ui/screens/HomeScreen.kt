package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.motionScrollToItem

import com.xanyme.app.ui.theme.motionIncoming
import com.xanyme.app.ui.theme.motionStagger
import com.xanyme.app.ui.theme.motionShimmer

// HomeScreen.kt — owns: Home hero, rows, browse/search entry, Continue Watching.
// Must never break: labelled doors, hero Play/My List/More Info, no clutter, TV focus order.
// Design-protected file: split only in a named, proved step.
// See CODEMAP.md at the repo root.

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.request.ImageRequest
import coil.size.Precision
import com.xanyme.app.R
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LibraryStore
import com.xanyme.app.data.DetailsPartialSeedCache
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.CwDismissals
import com.xanyme.app.data.CwEntry
import com.xanyme.app.data.CwKind
import com.xanyme.app.data.cwTrackerName
import com.xanyme.app.data.deriveContinueWatching
import com.xanyme.app.ui.components.ArtImageWithFallback
import com.xanyme.app.ui.components.ErrorView
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.posterDecodeBucket
import com.xanyme.app.ui.components.prefetchPosterArt
import com.xanyme.app.ui.components.posterPlaceholderCacheKey
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.LoadingRow
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.PosterCard
import com.xanyme.app.ui.components.cardGlowShadow
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.tv.LocalTvFocusReporter
import com.xanyme.app.ui.tv.LocalTvShellFocus
import com.xanyme.app.ui.tv.TvClaimOutcome
import com.xanyme.app.ui.tv.TvClaimOutcomeKind
import com.xanyme.app.ui.tv.TvClaimTargetKind
import com.xanyme.app.ui.tv.TvPageFocusHost
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.SurfaceDark
import com.xanyme.app.ui.theme.TextSecondary
import com.xanyme.app.ui.tv.HomeOpenProbe
import com.xanyme.app.ui.tv.LocalTvSafeFrame
import com.xanyme.app.ui.tv.LocalTvWindow
import com.xanyme.app.ui.tv.TvColors
import com.xanyme.app.ui.tv.TvEaseOutCubic
import com.xanyme.app.ui.tv.TvHeroStage
import com.xanyme.app.ui.tv.TvMotion
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.su
import com.xanyme.app.ui.tv.tvEnterStagger
import com.xanyme.app.ui.tv.tvHeroDot
import com.xanyme.app.ui.tv.tvImageReveal
import com.xanyme.app.ui.tv.tvBoxFocus
import com.xanyme.app.ui.tv.tvFloatFocus
import com.xanyme.app.ui.tv.tvPillFocus
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt


/**
 * The defensive focus link (1.13.0, kept in 1.14.0; target
 * type changed 1.17.7): an explicit D-pad target for one
 * direction, applied only when the target exists. The TV
 * Home's bands are separate subtrees of one Box; these
 * links make the crossings between them explicit instead
 * of leaving them to traversal-order luck (the 1.9.0
 * lesson — see the wiring account in TvHomeScreen). A
 * null target is a no-op.
 *
 * 1.17.7: the target is a gate (a [FocusGate] since
 * 1.17.10), never a bare
 * FocusRequester. The old helper's promise — "a link can
 * never point at a node that isn't composed" — was only
 * half true: a null target was a no-op, but a NON-null
 * target whose node had since left composition (the hero
 * scrolled off, the first row recycled) was handed to the
 * framework as-is, and the framework's own focus search
 * threw IllegalStateException on it (the 10 Dec crash,
 * browsing Home). The block now reads the target's LIVE
 * attachment: attached → its requester; detached →
 * FocusRequester.Cancel, and the press STAYS (never a
 * geometric jump to whatever lies that way).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.focusLink(
    upTarget: FocusGate? = null,
    downTarget: FocusGate? = null,
    // 1.22.13: Left/Right links for row ends. Left from a
    // row's FIRST poster used to be geometric: while the
    // row's centring animation still held that poster right
    // of the row-above's first poster, the row above was a
    // legal Left candidate and won — Recommend Left landed
    // on Popular, then the rail, and Right faithfully
    // returned to the row above (owner box proof). The
    // first poster now names the rail gate explicitly, and
    // the last poster cancels Right instead of jumping
    // diagonally to another row.
    leftTarget: FocusGate? = null,
    rightTarget: FocusGate? = null,
    // Stay-put stops: a direction with NO step beyond it
    // cancels instead of letting geometric search jump
    // across the screen to whatever happens to lie that
    // way (hero Play's Up used to land on the top-right
    // switch pill — the only focusable above it).
    upCancel: Boolean = false,
    downCancel: Boolean = false,
    rightCancel: Boolean = false
): Modifier =
    if (upTarget == null && downTarget == null &&
        leftTarget == null && rightTarget == null &&
        !upCancel && !downCancel && !rightCancel
    ) {
        this
    } else {
        // Lazy per-press resolution (fresh review): gates
        // may attach after this composition (rail composes
        // after content), so resolve inside exit, never
        // snapshot requesterOrDefault() at composition.
        this.focusProperties {
            exit = { direction ->
                // Detached target = STAY (Cancel), as this
                // helper's KDoc always promised (1.22.15: the
                // code returned Default, so a Left/Down whose
                // named target had scrolled out of composition
                // fell into geometric search and landed on the
                // row above or the nav rail — "suddenly goes
                // to nav bar"). A null target (no link wired
                // for that direction) keeps Default: ordinary
                // movement inside the page is geometric.
                fun resolve(gate: FocusGate?): FocusRequester =
                    gate?.let {
                        when {
                            it.isAttached -> it.requester
                            // Detached but LIVE-restorable
                            // (1.22.15 review): scroll its row
                            // back and stay this press — the
                            // next press lands on it. The old
                            // bare Cancel trapped the press
                            // forever when the target's row
                            // had scrolled out of composition
                            // (Down from the hero to a disposed
                            // first row did nothing, however
                            // often pressed). Only a live
                            // restore is invoked; a dead gate
                            // (page disposed) stays a plain
                            // Cancel, never a geometric jump.
                            // The restore only launches its
                            // scroll in the page scope, so
                            // invoking it inside the framework's
                            // focus search writes no state here.
                            it.hasLiveRestore -> {
                                runCatching {
                                    it.restoreAction?.invoke()
                                }
                                FocusRequester.Cancel
                            }
                            else -> FocusRequester.Cancel
                        }
                    } ?: FocusRequester.Default
                when (direction) {
                    FocusDirection.Up ->
                        if (upCancel) FocusRequester.Cancel
                        else resolve(upTarget)
                    FocusDirection.Down ->
                        if (downCancel) FocusRequester.Cancel
                        else resolve(downTarget)
                    FocusDirection.Left -> resolve(leftTarget)
                    FocusDirection.Right ->
                        if (rightCancel) FocusRequester.Cancel
                        else resolve(rightTarget)
                    else -> FocusRequester.Default
                }
            }
        }.focusGroup()
    }

/**
 * Exit stops for the TV Home body (1.22.13, owner: "Home
 * scrolling suddenly nav"). While scrolling Down through
 * the rows, a Down press whose next row had no composed
 * focusable yet (skeleton / still-loading row, last row)
 * fell through geometric search to the nav rail — the rail
 * items sit below-left of a pivoted poster and are legal
 * Down candidates. Down/Up/Right now stay inside Home
 * when there is no step that way; Left alone exits,
 * through the page host's wired exit to the rail, exactly
 * as before (and a first poster's Left names the rail
 * gate directly, see focusLink).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.tvHomeExitStops(): Modifier =
    // 1.22.14 (row 120): focusProperties BEFORE focusGroup
    // (exit attaches to this group, not the LazyColumn),
    // and Enter/Exit never Cancel — FocusRequester.focus()
    // redirects re-enter with Enter, so cancelling Enter
    // killed every Left-to-rail redirect in 1.22.13.
    this.focusProperties {
        exit = { direction ->
            when (direction) {
                FocusDirection.Left,
                FocusDirection.Enter,
                FocusDirection.Exit -> FocusRequester.Default
                else -> FocusRequester.Cancel
            }
        }
    }.focusGroup()

/**
 * Home's bring-into-view spec (1.17.7 — the opening fix).
 *
 * The mechanism this replaces was misdiagnosed for three
 * builds: in foundation 1.7.6 a LocalBringIntoViewSpec DOES
 * exist — in the gestures package, behind the experimental
 * opt-in (1.8 only promoted it to the stable package; the
 * 1.17.4 round's compile failure was the stable-package
 * import, and its "the API arrives in 1.8" verdict was
 * wrong). On leanback devices the spec the platform
 * installs by default is the PIVOT: a child that takes
 * focus is scrolled until it sits at 30% of the container.
 * That pivot is the whole 309 / 750 story — Play sits ~633
 * px down the hero, and 633 − (0.3 × 1080) = 309, the exact
 * resting scroll the probe kept recording; a first-row
 * poster at ~1074 gives 1074 − 324 = 750, the other one.
 * Focus WAS landing on Play; the pivot then slid the page
 * under it, racing the claim's scroll-back and the 1.17.6
 * pin, and winning whenever it ran last.
 *
 * This spec scopes the cure to the Home column:
 *  - focus inside the hero: NO pivot. At rest the answer
 *    is 0; with item 0 partly scrolled, the answer pulls
 *    the column flush back to its top (−the item's own
 *    scroll offset), so any hero control's focus lands the
 *    hero at top = 0, never at 30%.
 *  - focus anywhere below the hero: minimal
 *    bring-into-view (Aperture adopt, 1.23.9 batch):
 *    [minimalScrollDistance] scrolls 0 when the focused
 *    item already fits inside the safe zone and only the
 *    shortfall when it does not — never the pivot's shove
 *    to 30%, which read as a late jump. Fractions of the
 *    container only — every TV size gets the same rule.
 * The nested LazyRows provide [HomeRowBringIntoViewSpec]
 * instead (see TvHomeScreen): a row's own focus-centring
 * is its ONE scroll driver.
 *
 * Scroll timing (1.23.14 scroll fix): the spec's default
 * animation is a critically-damped spring. Holding Down
 * re-targets it at every key repeat, and each restart
 * begins from zero velocity — the column barely moved
 * between repeats, then jumped when the repeat paused
 * (owner: Home scroll static/jerky on TV). A short
 * ease-out tween starts fast and lands inside one repeat
 * interval, so held Down/Up reads as continuous motion
 * to the same resting places. Reduced/Off snap, matching
 * motionScrollToItem's jump-there rule.
 */
internal const val HOME_FOCUS_SCROLL_MS: Int = 150

@OptIn(ExperimentalFoundationApi::class)
private class HomeBringIntoViewSpec(
    private val listState: LazyListState,
    private val heroFocusInside: () -> Boolean
) : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float>
        get() = if (TvMotion.reduced) {
            snap()
        } else {
            tween(HOME_FOCUS_SCROLL_MS, easing = TvEaseOutCubic)
        }

    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float
    ): Float {
        if (heroFocusInside()) {
            return if (listState.firstVisibleItemIndex == 0) {
                -listState.firstVisibleItemScrollOffset.toFloat()
            } else {
                0f
            }
        }
        return minimalScrollDistance(offset, size, containerSize)
    }
}

/**
 * Minimal bring-into-view distance (Aperture adopt):
 * the focused item's safe zone is the middle 84% of the
 * container (8% air top and bottom, so a poster's title
 * under it is never shaved). Already inside = 0 scroll;
 * above = pull down only to the top air line; below =
 * lift only to the bottom air line; taller than the zone
 * = align its top to the top air line. Pure, for tests.
 */
internal fun minimalScrollDistance(
    offset: Float,
    size: Float,
    containerSize: Float
): Float {
    if (containerSize <= 0f || size <= 0f) return 0f
    val topAir = containerSize * 0.08f
    val bottomAir = containerSize * 0.92f
    val start = offset
    val end = offset + size
    return when {
        size >= bottomAir - topAir -> start - topAir
        start < topAir -> start - topAir
        end > bottomAir -> end - bottomAir
        else -> 0f
    }
}

/**
 * A Home row's bring-into-view spec (1.23.14 scroll fix):
 * NO scroll of its own. Until now the rows re-provided
 * the platform spec, so every poster focus started TWO
 * scroll animations on the same LazyRow — the platform
 * pivot (focused card to ~30%) and the row's designed
 * focus-centring (card to centre, onFocused below). The
 * two share the row's scroll mutex, so whichever started
 * second cancelled the first mid-flight and restarted
 * from zero velocity; holding Right repeated that fight
 * at every key repeat and the row read static, then
 * jumped. Centring is the designed resting place, so it
 * stays as the row's single driver and this spec answers
 * 0 — focus still lands exactly as before (the column's
 * own spec above still scrolls vertically), only the
 * duplicate horizontal animator is gone.
 */
@OptIn(ExperimentalFoundationApi::class)
private object HomeRowBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float
    ): Float = 0f
}

/**
 * Home (1.15.0 — the Zangetsu frame on TV; 1.17.0 — Home
 * design v2): the TV face is TvHomeScreen below — a
 * free-scroll list whose full-bleed hero spans the window
 * (1.22.11: no Anime/Source pill; Sources is a rail door),
 * then the full AniList row set (Continue Watching,
 * Upcoming, Action, Popular, Recommend, Top Airing,
 * Trending, genre rows), on flat TvColors.Bg. The 1.14.0
 * pack Home (TvNavBar bands, the HomeLayout engine, the
 * root FullBleedBackdrop feed) is gone from the TV face.
 * The phone face is ONE LazyColumn exactly as shipped —
 * the moving pager hero first, the shared rows after —
 * untouched by this build except where the TV rebuild
 * shares this function's data loads.
 *
 * The load effects below feed BOTH faces: the three
 * catalogue lists (Trending, Top Airing, Popular This
 * Season) and Continue Watching. The TV face adds its own
 * local first-frame join (Room progress + library) inside
 * TvHomeScreen; the phone keeps the shipped grey loading
 * box while the lists settle.
 */
/**
 * Home's built state, held at process level (1.17.9).
 *
 * Until now every Home value — the six AniList lists, the
 * Continue Watching join, the settled flags — lived in
 * plain `remember` inside [HomeScreen]. Navigation Compose
 * disposes a destination's composition when another screen
 * covers it, so EVERY return (from Details, from a source
 * page, from the player) recomposed Home empty and replayed
 * the whole staged load: the owner's 1.17.8 box words were
 * "it's loading again all of the home page", and the
 * remembered poster whose row had not republished yet could
 * not reclaim focus, which is how returns kept stranding
 * focus on the rail. The lists now write through to this
 * cache as they land and initialise from it, so a return is
 * an instant restoration — same rows, same Continue
 * Watching, and (via the scroll fields TvHomeScreen keeps
 * updated) the same scroll place. A cache older than
 * [REFRESH_AFTER_MS] is refreshed in place by the staged
 * load, so a long session never serves a day-old Home.
 * Process-lifetime only: a cold start loads exactly as
 * before.
 */
/** Which hero slide shows: the saved anime if it is
 *  still in the list (same anime after scroll/tab
 *  return, even if the list reordered), else the
 *  saved index clamped. Pure, so tests pin it. */
internal fun heroIndexFor(
    ids: List<Int>,
    savedMediaId: Int?,
    savedIndex: Int
): Int {
    if (ids.isEmpty()) return 0
    val byId = savedMediaId?.let { ids.indexOf(it) } ?: -1
    return if (byId >= 0) {
        byId
    } else {
        savedIndex.coerceIn(0, ids.lastIndex)
    }
}

internal object HomeStateCache {
    const val REFRESH_AFTER_MS: Long = 30L * 60L * 1000L

    var trending: List<Media> = emptyList()
    var topAiring: List<Media> = emptyList()
    var popularSeason: List<Media> = emptyList()
    var upcoming: List<Media> = emptyList()
    var recommendations: List<Media> = emptyList()
    var genreRows: List<Pair<String, List<Media>>> = emptyList()
    var continueItems: List<Pair<Media, CwEntry>> = emptyList()
    var progressRows: List<com.xanyme.app.data.WatchProgress>? = null
    var libraryRows: List<com.xanyme.app.data.LibraryEntry>? = null
    var cwLoaded: Boolean = false
    var primariesLoaded: Boolean = false
    var deferredComplete: Boolean = false
    var allPrimaryEmpty: Boolean = false
    var loadedAtMs: Long = 0L
    // Row keys the cached load actually fetched. A fresh
    // cache only stands down when it covers every row now
    // wanted — a row switched back on after being hidden
    // (never fetched) reloads instead of resting empty.
    var loadedWanted: Set<String> = emptySet()
    // Patch B per-row freshness: when each row last
    // SUCCEEDED, and which rows' last attempt failed. One
    // failed alias no longer poisons the whole cache —
    // only that row reloads on return, its cached posters
    // staying up meanwhile (see HomeRowFreshness).
    val rowSucceededAtMs: MutableMap<String, Long> =
        mutableMapOf()
    val failedRowKeys: MutableSet<String> = mutableSetOf()

    fun markRowSucceeded(key: String, nowMs: Long) {
        rowSucceededAtMs[key] = nowMs
        failedRowKeys -= key
        loadedWanted = loadedWanted + key
        deferredComplete = failedRowKeys.isEmpty()
    }

    fun markRowFailed(key: String) {
        failedRowKeys += key
        deferredComplete = false
    }

    /** Wanted rows that must (re)load now. */
    fun staleRows(
        wanted: Set<String>,
        nowMs: Long = System.currentTimeMillis()
    ): Set<String> = com.xanyme.app.data.HomeRowFreshness
        .staleRows(
            wanted, rowSucceededAtMs, failedRowKeys,
            nowMs, REFRESH_AFTER_MS
        )

    /** Any catalogue row already held (process cache or
     *  disk snapshot) — cached rows never skeleton. */
    fun hasCachedRows(): Boolean =
        trending.isNotEmpty() || topAiring.isNotEmpty() ||
            popularSeason.isNotEmpty() || upcoming.isNotEmpty() ||
            recommendations.isNotEmpty() ||
            genreRows.any { it.second.isNotEmpty() }

    /** Every held row by key, for the disk snapshot. */
    fun rowsByKey(): Map<String, List<Media>> = buildMap {
        put("trending", trending)
        put("airing", topAiring)
        put("season", popularSeason)
        put(HomeLoads.KEY_UPCOMING, upcoming)
        put(HomeLoads.KEY_RECOMMEND, recommendations)
        genreRows.forEach { (genre, items) ->
            put(HomeLoads.genreRowKey(genre), items)
        }
    }
    var scrollIndex: Int = 0
    var scrollOffset: Int = 0
    // Place memory (1.22.15, row 129 + owner "forgets
    // page/place"): the row key + media id of the poster
    // that last held focus on TV Home. Gate objects die
    // with the page composition on a tab switch; this
    // identity does not, so a return scrolls the column to
    // that row and the poster's fresh gate is the host's
    // preferred target — the same row, the same poster.
    // Cleared when focus lands on the hero/banner/notice
    // (the place is the top then) and when a return claim
    // resolves somewhere else (the poster is gone).
    var lastFocusRowKey: String? = null
    var lastFocusMediaId: Int? = null
    // Hero place (1.23.0 fix-all): the showing hero
    // anime per face, by media id + index. The phone
    // hero item disposes when scrolled away and both
    // faces dispose on tab switch; without this the
    // hero restarted from the first anime on every
    // scroll return / tab return. Id wins over index
    // so a refreshed list that reordered still shows
    // the same anime (see heroIndexFor).
    var phoneHeroMediaId: Int? = null
    var phoneHeroIndex: Int = 0
    var tvHeroMediaId: Int? = null
    var tvHeroIndex: Int = 0
    // 1.22.11: no header-switch tab is cached any more. The
    // Anime/Source pill is removed and Sources is its own
    // rail door/route, so Home always reopens as Home and a
    // return from a source page lands on the Sources route
    // in the back stack, never on a restored tab (row 100:
    // "stuck on sources page" after exit + reopen).

    /** Test seam: gates composing Home with fixture
     *  loaders must not inherit another gate's cached
     *  rows (the fresh-cache stand-down would hide the
     *  fixtures entirely). Production never calls this. */
    /** Catalogue rows only (hide-adult flip, P1-2): the
     *  AniList rows + their freshness go, so the next Home
     *  entry refetches under the new filter; Continue
     *  Watching, scroll and focus place — the viewer's
     *  own — survive untouched. */
    fun clearCatalogueRows() {
        trending = emptyList(); topAiring = emptyList()
        popularSeason = emptyList(); upcoming = emptyList()
        recommendations = emptyList(); genreRows = emptyList()
        primariesLoaded = false; deferredComplete = false
        allPrimaryEmpty = false; loadedAtMs = 0L
        loadedWanted = emptySet()
        rowSucceededAtMs.clear(); failedRowKeys.clear()
    }

    fun clear() {
        trending = emptyList(); topAiring = emptyList()
        popularSeason = emptyList(); upcoming = emptyList()
        recommendations = emptyList(); genreRows = emptyList()
        continueItems = emptyList(); cwLoaded = false
        primariesLoaded = false; deferredComplete = false
        allPrimaryEmpty = false; loadedAtMs = 0L
        loadedWanted = emptySet()
        rowSucceededAtMs.clear(); failedRowKeys.clear()
        scrollIndex = 0
        scrollOffset = 0; lastFocusRowKey = null
        lastFocusMediaId = null
        phoneHeroMediaId = null; phoneHeroIndex = 0
        tvHeroMediaId = null; tvHeroIndex = 0
    }

    fun fresh(wanted: Set<String> = loadedWanted): Boolean =
        primariesLoaded && staleRows(wanted).isEmpty()
}

@Composable
fun HomeScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenDetails: (Int) -> Unit,
    onPlay: (Int, Int) -> Unit,
    onOpenSearch: () -> Unit = {},
    onBrowseGenre: (String) -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    // A source page opened from the TV Home's Source
    // Catalogue tab (1.17.9): a plain push (MainActivity),
    // NOT the tab navigator — see MainActivity's wiring.
    onOpenSourcePage: (Long) -> Unit = {},
    // The TV Home's own route identity, for the pack nav
    // (1.14.0, spec §2.1): MainActivity passes
    // currentRouteBase and its navigate lambda; TvNavBar
    // highlights the matching tab and navigates through
    // onNavigate. Defaults keep the gates' direct
    // compositions (which never navigate) compiling.
    selectedRoute: String = "home",
    onNavigate: (String) -> Unit = {},
    // 1.8.0 AniList seam (the hero gate's cost, HERO-TITLE-
    // RESEARCH §5.3.1): the list loads are injectable so the
    // REAL HomeScreen composable can be composed in a gate with
    // fixture data (HeroStageContractTest). The defaults are
    // exactly the production calls, in the production shapes —
    // MainActivity passes none of these and production
    // behaviour is unchanged in effect. Top Rated's seam is
    // GONE in 1.14.0 (spec §4.2): the load, the state and
    // the row leave Home on both faces.
    // Outcome-honest seams (fresh review): null = row
    // FAILED, empty = AniList answered with no rows.
    loadTrending: suspend () -> List<Media>? = { AniListApi.trendingDetailed(1, 12) },
    loadTopAiring: suspend () -> List<Media>? = { AniListApi.topAiringDetailed(1, 12) },
    loadPopularSeason: suspend () -> List<Media>? = { AniListApi.popularThisSeasonDetailed(1, 12) },
    // 1.17.0 (Home v2): the full AniList row set's seams, in
    // the same injectable shape. The genre seam is guarded
    // per genre at the load site (a genre failure lands as
    // an empty row, never as Home's error state — the error
    // flag stays driven by the original three, below).
    loadUpcoming: suspend () -> List<Media>? = { AniListApi.upcomingDetailed(1, 12) },
    loadRecommendations: suspend () -> List<Media>? = { AniListApi.recommendationsDetailed(12) },
    loadGenre: suspend (String) -> List<Media>? = { g -> AniListApi.byGenreDetailed(g, 1, 12) },
    loadMediaById: suspend (Int) -> Media? = { id -> AniListApi.mediaById(id) },
    // Batched CW enrichment (row 184). Nullable so existing
    // tests injecting only loadMediaById keep their seam;
    // production (MainActivity) passes AniListApi.mediaByIds.
    loadMediaByIds: (suspend (List<Int>) -> Map<Int, Media>)? = null,
    // Fast path seam (1.22.68 test honesty): the one-request
    // AniList home load. Production (MainActivity) passes
    // AniListApi.homeRows; gates composing Home with fixture
    // row loaders pass nothing and take the staged loader
    // road, so a gate never fires a real network request
    // (the old unconditional fast path starved every hero
    // gate for its full 15 s deadline, then fell back).
    loadHomeRows: (suspend (List<String>, Set<String>, Boolean) ->
        AniListApi.HomeRowsResult?)? = null
) {
    // TV-class hardening: MainActivity decides isTv from the UI mode
    // alone, and some TV boxes (the Jio box is the primary target)
    // report a non-television UI mode. The Leanback system feature is
    // the second signal — if either says TV, the boxed phone hero
    // branch below is unreachable and Full Bleed is used.
    val context = LocalContext.current
    val tv = isTv || remember {
        context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
    }
    // Wanted rows first (phone frame-0 fix): the initial
    // loading/error below must know whether the cache is
    // FRESH for the rows actually wanted, before the
    // first frame paints. Hidden rows do not load
    // (Appearance audit): the load set is the visible
    // rows, plus trending+airing while the hero is on
    // (the hero is built from them). Read in composition,
    // so a Settings toggle recomposes Home and re-keys
    // the load effect below.
    // Read in composition: a hide-adult flip recomposes
    // Home and re-keys the load effect below (P1-2).
    val hideAdultNow =
        com.xanyme.app.ui.theme.AppearanceStore.hideAdult
    val wantedRows: Set<String> = run {
        val store = com.xanyme.app.ui.theme.AppearanceStore
        val keys = listOf(
            "trending", "airing", "season",
            HomeLoads.KEY_UPCOMING, HomeLoads.KEY_RECOMMEND
        ) + HOME_GENRES.map { HomeLoads.genreRowKey(it) }
        val visible = keys.filter { store.homeRowVisible(it) }.toMutableSet()
        if (store.heroEnabled) {
            visible += "trending"
            visible += "airing"
        }
        visible
    }
    // Frame-0 fresh snapshot (phone): a fresh cache
    // paints its rows (or its settled error) at once; a
    // stale/absent cache paints the loading skeleton at
    // once. Before, initial loading/error ignored
    // freshness — a stale all-empty cache showed
    // "Couldn't load / Retry" for a frame, then the load
    // effect flipped to loading (owner flicker), and
    // stale rows painted then vanished into the skeleton.
    // TV keeps its shipped initial values exactly.
    val homeCacheFreshAtEntry = remember {
        !tv && HomeStateCache.fresh(wantedRows)
    }
    // 1.17.9: every list initialises from HomeStateCache —
    // on a return visit the rows are on screen from the
    // first frame, exactly as they were left (see the
    // cache's KDoc). A cold process finds the cache empty
    // and everything below behaves as it always did.
    var trending by remember { mutableStateOf(HomeStateCache.trending) }
    var topAiring by remember { mutableStateOf(HomeStateCache.topAiring) }
    var popularSeason by remember { mutableStateOf(HomeStateCache.popularSeason) }
    // 1.17.0 (Home v2): the new row set's state — Upcoming,
    // the global Recommendations, and the genre rows (in
    // HOME_GENRES order, as (genre, items) pairs).
    var upcoming by remember { mutableStateOf(HomeStateCache.upcoming) }
    var recommendations by remember { mutableStateOf(HomeStateCache.recommendations) }
    var genreRows by remember { mutableStateOf(HomeStateCache.genreRows) }
    // 1.17.1 (Defects 2+3): the deferred rows still in flight,
    // by row key — a listed row whose key is in this set shows
    // its skeleton instead of vanishing while it waits its
    // turn in the staged queue (see HomeLoads).
    var pendingRows by remember { mutableStateOf<Set<String>>(emptySet()) }
    var failedRows by remember {
        mutableStateOf(HomeStateCache.failedRowKeys.toSet())
    }
    var continueItems by remember { mutableStateOf(HomeStateCache.continueItems) }
    // Whether the Continue Watching load has settled
    // (1.14.0): TvHomeScreen needs it to tell a still-loading
    // CW row (skeleton) from a genuinely empty one.
    var cwLoaded by remember { mutableStateOf(HomeStateCache.cwLoaded) }
    var loading by remember {
        mutableStateOf(
            // Patch B: held rows (process cache or disk
            // snapshot) paint at once on both faces — the
            // skeleton is only for a genuinely empty Home.
            !HomeStateCache.hasCachedRows() &&
                if (tv) {
                    !HomeStateCache.primariesLoaded
                } else {
                    !homeCacheFreshAtEntry
                }
        )
    }
    var error by remember {
        mutableStateOf(
            if (tv) {
                HomeStateCache.primariesLoaded &&
                    HomeStateCache.allPrimaryEmpty
            } else {
                homeCacheFreshAtEntry &&
                    HomeStateCache.allPrimaryEmpty
            }
        )
    }
    // Bumped by the error retry so the load effect actually reloads.
    var reloadKey by remember { mutableStateOf(0) }
    // The error view's retry is the one road that forces a
    // real reload over a settled cache (1.17.9).
    var forceReload by remember { mutableStateOf(false) }
    var autoRetried by remember { mutableStateOf(false) }
    // Hide-adult flip while Home is composed (P1-2):
    // setHideAdult already cleared the process cache +
    // disk snapshot; the local row states clear here too,
    // and the load effect (keyed on hideAdultNow below)
    // refetches under the new filter. First composition
    // is not a flip.
    val hideAdultSeen = remember { booleanArrayOf(hideAdultNow) }
    LaunchedEffect(hideAdultNow) {
        if (hideAdultSeen[0] != hideAdultNow) {
            hideAdultSeen[0] = hideAdultNow
            trending = emptyList(); topAiring = emptyList()
            popularSeason = emptyList(); upcoming = emptyList()
            recommendations = emptyList(); genreRows = emptyList()
            failedRows = emptySet()
            loading = true; error = false
        }
    }
    // Disk snapshot seed (Patch B stale-while-revalidate,
    // fresh review P2): a cold process paints the last
    // good AniList rows, then the load effect below
    // revalidates only the rows whose freshness expired.
    // Production seam only (loadHomeRows wired) — fixture
    // gates never read the file. The read + JSON parse run
    // OFF the main thread and paint async when they land
    // (the old synchronous remember{} read blocked the
    // first frame's composition); a row the network has
    // already published fresher is never overwritten, and
    // a hide-adult flip mid-read discards the seed whole.
    LaunchedEffect(Unit) {
        if (loadHomeRows == null ||
            HomeStateCache.primariesLoaded ||
            HomeStateCache.hasCachedRows()
        ) {
            return@LaunchedEffect
        }
        val hideAdultAtStart = hideAdultNow
        val snapshot = withContext(Dispatchers.IO) {
            com.xanyme.app.data.HomeSnapshotStore
                .load(context, hideAdultAtStart)
        } ?: return@LaunchedEffect
        if (com.xanyme.app.ui.theme.AppearanceStore
                .hideAdult != hideAdultAtStart
        ) {
            return@LaunchedEffect
        }
        var painted = false
        snapshot.rows.forEach { (key, items) ->
            when (key) {
                "trending" -> if (trending.isEmpty()) {
                    trending = items
                    HomeStateCache.trending = items
                    painted = true
                }
                "airing" -> if (topAiring.isEmpty()) {
                    topAiring = items
                    HomeStateCache.topAiring = items
                    painted = true
                }
                "season" -> if (popularSeason.isEmpty()) {
                    popularSeason = items
                    HomeStateCache.popularSeason = items
                    painted = true
                }
                HomeLoads.KEY_UPCOMING ->
                    if (upcoming.isEmpty()) {
                        upcoming = items
                        HomeStateCache.upcoming = items
                        painted = true
                    }
                HomeLoads.KEY_RECOMMEND ->
                    if (recommendations.isEmpty()) {
                        recommendations = items
                        HomeStateCache.recommendations = items
                        painted = true
                    }
                else -> if (key.startsWith(
                        HomeLoads.GENRE_KEY_PREFIX
                    )
                ) {
                    val genre = key.removePrefix(
                        HomeLoads.GENRE_KEY_PREFIX
                    )
                    if (genreRows.none { it.first == genre }) {
                        genreRows = (
                            genreRows + (genre to items)
                            ).sortedBy {
                                HOME_GENRES.indexOf(it.first)
                            }
                        HomeStateCache.genreRows = genreRows
                        painted = true
                    }
                }
            }
        }
        if (painted) {
            // Only stamps for rows actually painted, and
            // never over a fresher network stamp.
            snapshot.rowSucceededAtMs.forEach { (key, at) ->
                val held = HomeStateCache.rowSucceededAtMs[key]
                if (held == null || at > held) {
                    HomeStateCache.rowSucceededAtMs[key] = at
                }
            }
            HomeStateCache.loadedWanted =
                HomeStateCache.loadedWanted + snapshot.rows.keys
            if (HomeStateCache.loadedAtMs == 0L) {
                HomeStateCache.loadedAtMs = snapshot.savedAtMs
            }
            HomeStateCache.primariesLoaded =
                HomeStateCache.trending.isNotEmpty() ||
                    HomeStateCache.topAiring.isNotEmpty() ||
                    HomeStateCache.popularSeason.isNotEmpty()
            HomeStateCache.allPrimaryEmpty = false
            loading = false
            error = false
        }
    }
    // Long-press / Menu-key poster actions target.
    var actionMedia by remember { mutableStateOf<Media?>(null) }
    var actionDismissedAt by remember { mutableStateOf(0L) }
    fun openPosterActions(m: Media, fromCw: Boolean, setFrom: (Boolean) -> Unit) {
        // One-shot latch (1.22.1): no repeat sheet from
        // gesture re-trigger right after dismiss.
        if (actionMedia != null) return
        if (android.os.SystemClock.uptimeMillis() - actionDismissedAt < 600) return
        setFrom(fromCw); actionMedia = m
    }
    // Whether the long-pressed poster came from the Continue
    // Watching row — only those cards offer "Remove from
    // Continue Watching" in the menu (1.3.0).
    var actionFromCw by remember { mutableStateOf(false) }
    // CW remove with Undo (Aperture adopt): the dismissal
    // key + captured progress rows, held briefly so Undo
    // restores the exact card. No server names, ever.
    var cwUndo by remember {
        mutableStateOf<Triple<String?, String, List<com.xanyme.app.data.WatchProgress>>?>(null)
    }
    LaunchedEffect(cwUndo) {
        if (cwUndo != null) {
            kotlinx.coroutines.delay(8_000L)
            cwUndo = null
        }
    }
    // Update sheet (1.23.0) owns the new-version road
    // now (MainActivity's daily check + sheet); Home no
    // longer runs its own check or banner, so the viewer
    // is never told twice. The state stays null and the
    // banner/focus wiring below simply never composes.
    val noticeContext = LocalContext.current
    var updateAvailable by remember { mutableStateOf<String?>(null) }
    var actionInList by remember { mutableStateOf(false) }
    LaunchedEffect(actionMedia) {
        actionInList = actionMedia?.let { db.library().get(it.id) != null } ?: false
    }

    // 1.17.1 (Defects 2+3): the STAGED load. 1.17.0 fired
    // every row query in one coroutineScope and published
    // all six state writes back-to-back only after the
    // slowest settled — Home took very long to show
    // anything, and when everything landed at once the
    // whole screen composed + decoded in one burst (the
    // post-load crash on the owner's 2 GB box). HomeLoads
    // runs the three primaries concurrently, each guarded
    // and published the moment IT lands; the deferred rows
    // then fetch one at a time in row order, each published
    // on landing, so the screen settles early and the work
    // (and the image burst) spreads out. The error flag
    // keeps its meaning: all three primaries empty.
    val wantedKey = wantedRows.sorted().joinToString(",")
    // Continue Watching loads only while its row shows
    // (appearance review P1): the hero used to keep the
    // per-card AniList lookups running for a hidden row —
    // the TV hero's fallback is the LOCAL derivation in
    // TvHomeScreen, which needs no network build.
    val cwWanted = com.xanyme.app.ui.theme.AppearanceStore
        .homeRowVisible("cw")
    val rowRetryScope = rememberCoroutineScope()
    fun publishDeferred(key: String, items: List<Media>) {
        when (key) {
            "trending" -> {
                trending = items; HomeStateCache.trending = items
            }
            "airing" -> {
                topAiring = items; HomeStateCache.topAiring = items
            }
            "season" -> {
                popularSeason = items; HomeStateCache.popularSeason = items
            }
            HomeLoads.KEY_UPCOMING -> {
                upcoming = items; HomeStateCache.upcoming = items
            }
            HomeLoads.KEY_RECOMMEND -> {
                recommendations = items; HomeStateCache.recommendations = items
            }
            else -> {
                val genre = key.removePrefix(HomeLoads.GENRE_KEY_PREFIX)
                genreRows = (genreRows.filter { it.first != genre } + (genre to items))
                    .sortedBy { HOME_GENRES.indexOf(it.first) }
                HomeStateCache.genreRows = genreRows
            }
        }
        // Patch B: publishing IS the row's success stamp —
        // only this row's freshness renews.
        HomeStateCache.markRowSucceeded(
            key, System.currentTimeMillis()
        )
        failedRows = failedRows - key
    }
    // Persist the held rows for the next cold start
    // (Patch B snapshot). Production seam only; IO scope,
    // never the frame that just painted.
    fun saveHomeSnapshot() {
        if (loadHomeRows == null) return
        val rows = HomeStateCache.rowsByKey()
        val times = HomeStateCache.rowSucceededAtMs.toMap()
        val hideAdultAtSave = hideAdultNow
        rowRetryScope.launch(Dispatchers.IO) {
            // A hide-adult flip since this save was queued
            // cleared the snapshot (P1-2) — this stale save
            // must not resurrect rows fetched under the old
            // filter. Save filters adult titles too.
            if (com.xanyme.app.ui.theme.AppearanceStore
                    .hideAdult != hideAdultAtSave
            ) {
                return@launch
            }
            com.xanyme.app.data.HomeSnapshotStore.save(
                context, rows, times,
                System.currentTimeMillis(),
                hideAdult = hideAdultAtSave
            )
        }
    }
    fun retryRow(key: String) {
        if (key in pendingRows || key !in wantedRows) return
        failedRows = failedRows - key
        pendingRows = pendingRows + key
        rowRetryScope.launch {
            val items = try {
                withTimeoutOrNull(HomeLoads.ROW_TIMEOUT_MS) {
                    when (key) {
                        "trending" -> loadTrending()
                        "airing" -> loadTopAiring()
                        "season" -> loadPopularSeason()
                        HomeLoads.KEY_UPCOMING -> loadUpcoming()
                        HomeLoads.KEY_RECOMMEND -> loadRecommendations()
                        else -> loadGenre(
                            key.removePrefix(HomeLoads.GENRE_KEY_PREFIX)
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            pendingRows = pendingRows - key
            // Empty is empty (publish it, row rests);
            // only null/timeout is a failure with Retry.
            if (items == null) {
                // Cached posters stay up; only this row's
                // freshness stays failed for the next return.
                HomeStateCache.markRowFailed(key)
                failedRows = failedRows + key
            } else {
                publishDeferred(key, items)
                saveHomeSnapshot()
            }
        }
    }
    LaunchedEffect(reloadKey, wantedKey, hideAdultNow) {
        // Patch B stale-while-revalidate: held rows paint
        // at once (process cache / disk snapshot); only
        // STALE rows load — a fresh row stands down even
        // when a neighbour failed last time, and a failed
        // row keeps its cached posters while it retries.
        // The error retry (forceReload) reloads every
        // wanted row. Primaries load first and paint alone;
        // the deferred rows follow in a second, lean-field
        // request, so nothing waits on the whole catalogue.
        val stale = if (forceReload) {
            wantedRows
        } else {
            HomeStateCache.staleRows(wantedRows)
        }
        if (stale.isEmpty()) {
            loading = false
            error = HomeStateCache.allPrimaryEmpty &&
                !HomeStateCache.hasCachedRows()
            return@LaunchedEffect
        }
        forceReload = false
        // Skeleton only when nothing is held to paint.
        loading = !HomeStateCache.hasCachedRows()
        error = false
        pendingRows = stale.filter {
            it in HomeLoads.deferredRowKeys()
        }.toSet()
        try {
            val primaryKeys = listOf("trending", "airing", "season")
            val stalePrimaries = stale.intersect(primaryKeys.toSet())
            val staleDeferred = stale - primaryKeys.toSet()
            fun settlePrimaries() {
                val wantedPrimaries = listOf(
                    "trending" to trending,
                    "airing" to topAiring,
                    "season" to popularSeason
                ).filter { it.first in wantedRows }
                val allEmpty = wantedPrimaries.isNotEmpty() &&
                    wantedPrimaries.all { it.second.isEmpty() }
                // Held rows are never replaced by an error
                // page: a failed revalidation keeps painting
                // the stale rows (honest Retry lives on the
                // empty row itself).
                error = allEmpty && !HomeStateCache.hasCachedRows()
                loading = false
                HomeStateCache.primariesLoaded = true
                HomeStateCache.allPrimaryEmpty = allEmpty
                HomeStateCache.loadedAtMs =
                    System.currentTimeMillis()
            }
            if (loadHomeRows != null) {
                // Split fast path: primaries first (hero
                // fields), deferred second (lean fields).
                // Each is one rate-gate token; the deferred
                // request starts only after primaries paint.
                var primariesWholeFailed = false
                if (stalePrimaries.isNotEmpty()) {
                    val fast = withTimeoutOrNull(
                        HomeLoads.ROW_TIMEOUT_MS
                    ) {
                        loadHomeRows(
                            HOME_GENRES, stalePrimaries, false
                        )
                    }
                    if (fast == null) {
                        primariesWholeFailed = true
                    } else {
                        fast.rows.forEach { (key, items) ->
                            // A failed alias keeps its cached
                            // posters — never publish its
                            // empty placeholder over them.
                            if (key !in fast.failed) {
                                publishDeferred(key, items)
                            }
                        }
                        fast.failed.forEach { key ->
                            HomeStateCache.markRowFailed(key)
                        }
                        failedRows =
                            HomeStateCache.failedRowKeys.toSet()
                    }
                    settlePrimaries()
                    saveHomeSnapshot()
                } else {
                    loading = false
                }
                if (!primariesWholeFailed &&
                    staleDeferred.isNotEmpty()
                ) {
                    val fast = withTimeoutOrNull(
                        HomeLoads.ROW_TIMEOUT_MS
                    ) {
                        loadHomeRows(
                            HOME_GENRES, staleDeferred, true
                        )
                    }
                    if (fast == null) {
                        staleDeferred.forEach { key ->
                            HomeStateCache.markRowFailed(key)
                        }
                    } else {
                        fast.rows.forEach { (key, items) ->
                            if (key !in fast.failed) {
                                publishDeferred(key, items)
                            }
                        }
                        fast.failed.forEach { key ->
                            HomeStateCache.markRowFailed(key)
                        }
                    }
                    failedRows =
                        HomeStateCache.failedRowKeys.toSet()
                    pendingRows = emptySet()
                    saveHomeSnapshot()
                    return@LaunchedEffect
                }
                if (!primariesWholeFailed) {
                    pendingRows = emptySet()
                    return@LaunchedEffect
                }
                // Primaries whole-request failure: the
                // bounded staged load below is the fallback,
                // for the stale rows only.
            }
            val allPrimaryEmpty = HomeLoads.runStaged(
                primaries = listOf(
                    {
                        if ("trending" in stale) loadTrending()
                        else trending
                    },
                    {
                        if ("airing" in stale) loadTopAiring()
                        else topAiring
                    },
                    {
                        if ("season" in stale) {
                            loadPopularSeason()
                        } else {
                            popularSeason
                        }
                    }
                ),
                deferred = (listOf<Pair<String, suspend () -> List<Media>?>>(
                    HomeLoads.KEY_UPCOMING to { loadUpcoming() },
                    HomeLoads.KEY_RECOMMEND to { loadRecommendations() }
                ) + HOME_GENRES.map { genre ->
                    val genreLoad: suspend () -> List<Media>? = { loadGenre(genre) }
                    HomeLoads.genreRowKey(genre) to genreLoad
                }).filter { it.first in stale },
                onPrimary = { index, items ->
                    val key = primaryKeys[index]
                    // A fresh primary republishes its held
                    // list without renewing its stamp.
                    if (key in stale) {
                        publishDeferred(key, items)
                    }
                },
                onDeferred = { key, items ->
                    publishDeferred(key, items)
                },
                onDeferredFailed = { key ->
                    HomeStateCache.markRowFailed(key)
                    failedRows = failedRows + key
                },
                onPrimaryFailed = { index ->
                    val key = primaryKeys[index]
                    if (key in stale) {
                        HomeStateCache.markRowFailed(key)
                        failedRows = failedRows + key
                    }
                },
                onPending = { pendingRows = it },
                onPrimariesSettled = { settlePrimaries() }
            )
            error = allPrimaryEmpty &&
                wantedRows.any { it in primaryKeys } &&
                !HomeStateCache.hasCachedRows()
            saveHomeSnapshot()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Honest failure only when nothing is held;
            // held rows keep painting (Retry on the row).
            error = !HomeStateCache.hasCachedRows()
        } finally {
            loading = false
            pendingRows = emptySet()
        }
    }

    // Transient AniList failure (owner 1.22.63
    // Home error): retry once by itself after a
    // short wait, then the plain Retry road is
    // the user's. Never a loop, never hammering.
    LaunchedEffect(error, loading) {
        if (error && !loading && !autoRetried) {
            autoRetried = true
            delay(4_000)
            forceReload = true
            reloadKey++
        }
    }

    // Continue Watching is tracker-first: derived from the
    // synced library (WATCHING/REPEATING at watched+1, so a
    // show watched on the other device appears here) merged
    // with this device's exact progress positions — see
    // deriveContinueWatching. It observes BOTH tables, so a
    // sync pull landing while Home is open, or a watch
    // recorded this session, rebuilds the row in place with
    // no restart and no reload. A failed per-card AniList
    // lookup falls back to the library's stored title/cover,
    // so the network can never drop a card.
    // Frequent pull on Home open (throttled + backoff-gated
    // inside the sync facades; IO only, focus-safe).
    LaunchedEffect(Unit) {
        // Patch B: sync yields the AniList rate gate to
        // Home's own rows. The pull is throttled inside
        // the facade; starting it seconds after first
        // paint keeps primaries/deferred ahead of it in
        // the shared 2.1 s-spaced queue.
        delay(3_000L)
        com.xanyme.app.data.AniListSync.onHomeOpen(context)
    }
    var cwTracker by remember { mutableStateOf(cwTrackerName(context)) }
    // Media for the cards, by AniList id — a remembered join
    // cache so a table emission rebuilds from what is already
    // known instead of re-fetching every card.
    val cwMediaCache = remember { mutableStateMapOf<Int, Media>() }
    val progressRows by remember(db) { db.progress().recentFlow() }
        .collectAsState(initial = HomeStateCache.progressRows)
    val libraryRows by remember(db) { db.library().all() }
        .collectAsState(initial = HomeStateCache.libraryRows)
    androidx.compose.runtime.SideEffect {
        if (progressRows != null) HomeStateCache.progressRows = progressRows
        if (libraryRows != null) HomeStateCache.libraryRows = libraryRows
    }
    LaunchedEffect(progressRows, libraryRows, reloadKey, cwWanted) {
        if (!cwWanted) {
            // Hidden: no per-card lookups, and the settled
            // flag is cleared so switching the row back on
            // shows its skeleton and rebuilds — never the
            // stale cards from before it was hidden (P1).
            cwLoaded = false
            continueItems = emptyList()
            HomeStateCache.cwLoaded = false
            HomeStateCache.continueItems = emptyList()
            return@LaunchedEffect
        }
        val rows = progressRows ?: return@LaunchedEffect
        val library = libraryRows ?: return@LaunchedEffect
        cwTracker = cwTrackerName(context)
        val picks = deriveContinueWatching(
            library = library,
            progressRows = rows,
            dismissed = CwDismissals.load(context),
            // Mark-watched pick (Patch F3).
            finishedFraction = PlayerPrefs
                .markWatchedFraction(
                    android.preference.PreferenceManager
                        .getDefaultSharedPreferences(context)
                )
        )
        fun localMedia(pick: CwEntry): Media? =
            cwMediaCache[pick.mediaId] ?: pick.libraryEntry?.let { entry ->
                Media(
                    id = entry.mediaId,
                    title = MediaTitle(english = entry.title),
                    coverImage = CoverImage(large = entry.coverUrl)
                )
            }
        // LOCAL-FIRST (row 184, CW slow): publish every card
        // the local tables can already name RIGHT NOW, before
        // any network lookup. Before this, the row waited on
        // one sequential DETAILS fetch per card (5 s cap each)
        // and TV/phone both showed skeleton/empty while the
        // library already held title+cover for the cards.
        // Progress-only picks have no local title; they join
        // after enrichment below, never block the rest.
        val localBuilt = picks.mapNotNull { pick ->
            localMedia(pick)?.let { it to pick }
        }
        if (localBuilt.isNotEmpty() || picks.isEmpty()) {
            continueItems = localBuilt
            HomeStateCache.continueItems = localBuilt
        }
        // Enrich only the uncached ids, in ONE batched query
        // when production wired it; the single-id seam (tests)
        // still runs, but in parallel, never sequentially.
        val missing = picks.map { it.mediaId }
            .filter { it !in cwMediaCache }.distinct()
        if (missing.isNotEmpty()) {
            // Patch B: enrichment yields the rate gate to
            // the catalogue rows — local CW cards already
            // painted above; richer art joins a beat later
            // instead of queueing ahead of Trending/Airing.
            delay(1_500L)
            val fetched: Map<Int, Media> = try {
                withTimeoutOrNull(CW_LOOKUP_TIMEOUT_MS) {
                    val batch = loadMediaByIds
                    if (batch != null) {
                        batch(missing)
                    } else {
                        coroutineScope {
                            missing.map { id ->
                                async {
                                    id to try {
                                        loadMediaById(id)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        null
                                    }
                                }
                            }.map { it.await() }
                                .mapNotNull { (id, m) -> m?.let { id to it } }
                                .toMap()
                        }
                    }
                } ?: emptyMap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyMap()
            }
            // Only real fetched media enters the cache: a
            // local fallback card must not poison it and
            // block enrichment on the next emission.
            cwMediaCache.putAll(fetched)
        }
        val built = picks.mapNotNull { pick ->
            localMedia(pick)?.let { it to pick }
        }
        continueItems = built
        cwLoaded = true
        HomeStateCache.continueItems = built
        HomeStateCache.cwLoaded = true
    }

    // The phone cards' size (1.13.3, the owner's word on
    // 1.13.2's box photo — "very big posters, not good
    // seeing on tv"): 120x180, the phone rows' proven size
    // and the shipped 2:3 aspect. The TV face no longer
    // uses these — its poster size comes from the engine
    // (HomeLayout) — but the phone rows still do.
    // Poster size reaches phone Home rows too (was TV-only,
    // so the phone row in Settings changed nothing here).
    val phonePosterScale = PosterSizeSetting.scaleFactor(
        PosterSizeSetting.current(context)
    )
    val cardW = 116.dp * phonePosterScale
    val cardH = 174.dp * phonePosterScale
    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(
        androidx.compose.ui.platform.LocalContext.current, tv
    )
    // All-sources-down state (1.2.0, R4): at least one source is
    // loaded and EVERY loaded source's last check failed.
    // Row 307: derived boolean only — Home recomposes when
    // the all-down verdict flips, not on every source's
    // status change during a check sweep.
    val healthState = com.xanyme.app.data.SourceHealth.statuses
        .collectAsState()
    // Registry revision (patch5 reviewer): enabled() is a
    // plain list, not snapshot state — without this key
    // the banner only recomputed when a health status
    // changed, so installing/removing/toggling a source
    // could leave all-sources-down stale either way.
    val registryRevision by com.xanyme.app.data.LoadedExtensions
        .revision.collectAsState()
    val allSourcesDown by remember(registryRevision) {
        derivedStateOf {
            // Enabled sources only (1.17.11, audit B1): a
            // source the viewer switched off is not "down"
            // and must not feed the banner — nor hide it
            // when every live source failed.
            val loaded =
                com.xanyme.app.data.LoadedExtensions.enabled()
            loaded.isNotEmpty() && loaded.all {
                healthState.value[it.id] is
                    com.xanyme.app.data.SourceStatus.Failed
            }
        }
    }
    // The some-sources-down line is GONE from Home (owner
    // ruling, 2026-12-02: "We don't need sources check out in
    // home"). Home no longer reads SourceTestStore at all: the
    // partial-failure state that fed the line (testResults /
    // someSourcesDown, 1.3.0 C4) is removed with the line itself.
    // The health data is untouched — Sources and Diagnostics keep
    // their own surfaces over SourceTestStore / SourceHealth —
    // and the all-sources-down banner above (a different state:
    // EVERY source down, from SourceHealth) stays, as does
    // [partialFailureCount], which other callers still use.

    // The phone's loading box (shipped): while the lists
    // settle the phone shows the grey hero skeleton + a
    // skeleton row. The TV face does NOT take this branch
    // (1.14.0, spec §5.2): its frame paints from the local
    // join immediately (case A) or its own loading face
    // (case B) — the lists settling never hides frame one.
    if (!tv && loading) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = sidePad)
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(12.dp)).background(com.xanyme.app.ui.theme.SurfaceFill).motionShimmer())
            Spacer(modifier = Modifier.height(28.dp))
            LoadingRow(cardW, cardH)
        }
        return
    }
    if (!tv && error) {
        ErrorView("Couldn't load anime. Check your connection.") {
            forceReload = true
            reloadKey++
        }
        return
    }

    // The phone column's scroll state (the phone Home is one
    // LazyColumn, as shipped — 1.13.0 changes the TV face
    // only). Declared unconditionally: a remember inside the
    // phone branch would be a conditional hook call.
    val listState = rememberLazyListState()

    // Phone hero place, HOISTED above the LazyColumn
    // (1.23.0 fix-all): the index used to live inside
    // the hero list item, so scrolling down disposed
    // the item and scrolling back restarted the hero
    // from the first anime (timer + art reload too).
    // State now lives at Home level and writes through
    // to HomeStateCache, so scroll return AND tab
    // return continue the same anime; the timer below
    // pauses while the hero is scrolled away and
    // resumes on return.
    var phoneHeroIndex by remember {
        mutableStateOf(HomeStateCache.phoneHeroIndex)
    }
    var phoneHeroMediaId by remember {
        mutableStateOf(HomeStateCache.phoneHeroMediaId)
    }
    val phoneHeroSafeIndex = heroIndexFor(
        trending.map { it.id },
        phoneHeroMediaId, phoneHeroIndex
    )
    val phoneHeroMedia = trending.getOrNull(phoneHeroSafeIndex)
    fun setPhoneHero(index: Int) {
        if (trending.isEmpty()) return
        val safe = index.coerceIn(0, trending.lastIndex)
        phoneHeroIndex = safe
        phoneHeroMediaId = trending[safe].id
        HomeStateCache.phoneHeroIndex = safe
        HomeStateCache.phoneHeroMediaId = trending[safe].id
    }
    var phoneHeroTouching by remember { mutableStateOf(false) }
    val phoneHeroVisible by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 }
    }
    // Scrolling away while a finger is still down
    // disposes the hero item before any pressed=false
    // event can arrive; without this reset the hoisted
    // touching flag sticks true and auto-advance stays
    // paused forever after scrolling back (review P1).
    // HeroBanner also resets on disposal; this covers
    // the item still composed but no longer first.
    LaunchedEffect(phoneHeroVisible) {
        if (!phoneHeroVisible) phoneHeroTouching = false
    }
    val phoneHeroIntervalMs = com.xanyme.app.ui.theme
        .MotionPolicy.heroAutoAdvanceMs(
            com.xanyme.app.ui.theme.XMotion.mode,
            com.xanyme.app.ui.theme.DeviceTier.weak
        )
    val phoneHeroStageInteractive =
        com.xanyme.app.ui.theme.LocalTabStageInteractive.current
    val phoneUpdateSheetOpen =
        com.xanyme.app.ui.components.UpdatePrompt.release != null
    val phoneHeroAutoOn = !tv &&
        com.xanyme.app.ui.theme.AppearanceStore.heroAutoAdvance &&
        com.xanyme.app.ui.theme.AppearanceStore.heroEnabled &&
        com.xanyme.app.ui.theme.AppearanceStore.heroStyle !=
        com.xanyme.app.ui.theme.AppearanceStore.HERO_PORTRAIT
    LaunchedEffect(
        phoneHeroSafeIndex, phoneHeroMedia?.id,
        trending.size, phoneHeroVisible,
        phoneHeroIntervalMs, phoneHeroTouching,
        selectedRoute, phoneHeroStageInteractive,
        phoneUpdateSheetOpen, actionMedia, phoneHeroAutoOn
    ) {
        if (phoneHeroAutoOn && trending.size > 1 &&
            phoneHeroVisible &&
            phoneHeroIntervalMs != null &&
            !phoneHeroTouching &&
            selectedRoute == "home" &&
            phoneHeroStageInteractive &&
            !phoneUpdateSheetOpen &&
            actionMedia == null
        ) {
            delay(phoneHeroIntervalMs)
            setPhoneHero((phoneHeroSafeIndex + 1) % trending.size)
        }
    }
    // Preload the NEXT hero art (one capped decode,
    // weak devices included) so a change never shows
    // black art under the glass chips/buttons.
    val phoneNextHero = if (trending.size > 1) {
        trending[(phoneHeroSafeIndex + 1) % trending.size]
    } else {
        null
    }
    DisposableEffect(
        phoneNextHero?.id, phoneHeroAutoOn,
        phoneHeroVisible, phoneHeroIntervalMs
    ) {
        // No preload when auto-advance can never run:
        // animations Off (interval null) or the hero
        // scrolled away (review P2) — one capped decode
        // is still wasted work on a weak phone.
        val disposables = if (phoneHeroAutoOn &&
            phoneHeroVisible &&
            phoneHeroIntervalMs != null &&
            phoneNextHero != null
        ) {
            prefetchPosterArt(
                context,
                listOf(phoneNextHero.coverUrl()),
                decodeWidthPx = 720,
                decodeHeightPx = 1080,
                limit = 1,
                allowWeak = true
            )
        } else {
            emptyList()
        }
        onDispose { disposables.forEach { it.dispose() } }
    }

    // Hide watched recommendations (Patch F2, on by
    // default): completed/rewatching/watching-started
    // library rows and anything with saved progress
    // leave the Recommended row on both faces. Planning
    // stays. Off shows the row exactly as shipped.
    // Remembered (Patch B): the watched-set rebuild ran
    // over the whole library+progress on every Home
    // recomposition (hero rotation, row publishes).
    val hideWatchedRecs = com.xanyme.app.ui.theme
        .AppearanceStore.hideWatchedRecommendations
    val visibleRecommendations = remember(
        recommendations, libraryRows, progressRows,
        hideWatchedRecs
    ) {
        if (hideWatchedRecs) {
            val watchedIds = HashSet<Int>()
            libraryRows.orEmpty().forEach { entry ->
                if (com.xanyme.app.ui.theme
                        .isWatchedForRecommendations(
                            entry.status, entry.watchedEpisode
                        )
                ) {
                    watchedIds += entry.mediaId
                }
            }
            progressRows.orEmpty().forEach {
                watchedIds += it.mediaId
            }
            recommendations.filter { it.id !in watchedIds }
        } else {
            recommendations
        }
    }

    val scope = rememberCoroutineScope()
    Box(modifier = Modifier.fillMaxSize()) {
        // No backdrop here since 1.2.0 — it lives at the app root
        // (MainActivity) so it can fill the whole screen; this
        // screen only publishes the hero and lays its content
        // over the root layer.
        // NO root key handler (1.11.0, kept): the 1.8.0/1.9.0
        // handler that intercepted Up/Down at the stage boundary
        // stays deleted. Every crossing on the TV face is steered
        // by the explicit focus links (see TvHomeScreen), never
        // by a key machine.
        if (tv) {
            TvHomeScreen(
                db = db,
                selectedRoute = selectedRoute,
                onNavigate = onNavigate,
                onOpenDetails = onOpenDetails,
                onPlay = onPlay,
                onOpenDiagnostics = onOpenDiagnostics,
                trending = trending,
                topAiring = topAiring,
                popularSeason = popularSeason,
                upcoming = upcoming,
                recommendations = visibleRecommendations,
                genreRows = genreRows,
                pendingRows = pendingRows,
                failedRows = failedRows,
                onRetryRow = { retryRow(it) },
                continueItems = continueItems,
                cwTracker = cwTracker,
                cwLoaded = cwLoaded,
                loading = loading,
                error = error,
                onRetry = {
                    forceReload = true
                    reloadKey++
                },
                allSourcesDown = allSourcesDown,
                updateAvailable = updateAvailable,
                updateCurrentLabel = com.xanyme.app.data.UpdateNotice.currentVersion(noticeContext),
                onDismissUpdate = {
                    com.xanyme.app.data.UpdateNotice.dismiss(noticeContext, updateAvailable!!)
                    updateAvailable = null
                },
                dialogOpen = actionMedia != null,
                onPosterLongClick = { m, fromCw ->
                    openPosterActions(m, fromCw) { actionFromCw = it }
                },
                onOpenSourcePage = onOpenSourcePage
            )
        } else {
            // Home options (1.22.11), read in composition so a
            // Settings toggle flips Home live on this face too.
            val phoneHeroEnabled =
                com.xanyme.app.ui.theme.AppearanceStore.heroEnabled
            val phoneVisibleRows: Set<String> = (
                listOf("cw", "trending", "airing", "airingToday", "season",
                    HomeLoads.KEY_UPCOMING, HomeLoads.KEY_RECOMMEND) +
                    HOME_GENRES.map { HomeLoads.genreRowKey(it) }
                ).filter {
                    com.xanyme.app.ui.theme.AppearanceStore
                        .homeRowVisible(it)
                }.toSet()
            // The phone Home: ONE LazyColumn, exactly as
            // shipped — the moving pager hero is its first
            // item and the shared rows follow. 1.13.0 does not
            // touch the phone face; 1.14.0 touches it only
            // where Top Rated leaves (see homeRowsItems).
            LazyColumn(
                state = listState,
                // Patch D skeleton crossfade: content fades
                // in over the opaque page when loading ends
                // (one tree; the skeleton is already gone).
                // Premium Spring: hero + headers + cards
                // rise on the tab clock; the whole list
                // itself stays put (no double motion).
                modifier = Modifier.fillMaxSize(),
                // Clearance so the last row scrolls clear of
                // the floating nav bar (1.18.3 audit).
                contentPadding = androidx.compose.foundation.layout
                    .PaddingValues(bottom = com.xanyme.app.ui.components.rememberPhoneNavClearance())
            ) {
                // The phone hero MOVES (1.12.0, owner's word):
                // the same featured set as TV — the whole
                // trending list — in a swipeable pager,
                // advancing by itself on a 7-second timer.
                // Before 1.12.0 the phone hero sat static on
                // trending[0] while only the TV hero changed.
                // The pager writes NO heroMedia: the root
                // backdrop stays with the focus-follow state,
                // and each page's buttons act on that page's
                // own show.
                // Search at the TOP of Home (mobile redesign,
                // v2 details): no Search tab — search and
                // browsing rows both live on Home, search
                // first, hero and rows below.
                // Pack Home (1.22.0): full-bleed hero first
                // (brand row INSIDE the hero, pack Hero.tsx),
                // then the owner's search pill below it — no
                // global XANYME overlay, nothing overlaps.
                if (phoneHeroEnabled && trending.isNotEmpty() &&
                    com.xanyme.app.ui.theme.AppearanceStore
                        .heroStyle ==
                    com.xanyme.app.ui.theme.AppearanceStore
                        .HERO_PORTRAIT
                ) {
                    // Portrait posters hero (Patch F2,
                    // phone): the featured set as a big
                    // portrait row instead of the banner.
                    // Same shows, same tap/long-press doors;
                    // no auto-advance to fight the scroll.
                    item(key = "home-hero-portrait") {
                        Column(
                            modifier = Modifier
                                .padding(top = 52.dp)
                        ) {
                            HomeRow(
                                title = "Featured",
                                items = trending,
                                cardW = cardW * 1.35f,
                                cardH = cardH * 1.35f,
                                sidePad = sidePad,
                                onOpenDetails = onOpenDetails,
                                onPosterLongClick = { m ->
                                    openPosterActions(m, false) {
                                        actionFromCw = it
                                    }
                                }
                            )
                        }
                    }
                }
                if (phoneHeroEnabled && trending.isNotEmpty() &&
                    com.xanyme.app.ui.theme.AppearanceStore
                        .heroStyle !=
                    com.xanyme.app.ui.theme.AppearanceStore
                        .HERO_PORTRAIT
                ) {
                    item(key = "home-hero") {
                        // TV hero behaviour on mobile (1.22.1):
                        // stage crossfade inside HeroBanner;
                        // buttons/dots static. Index + timer
                        // are hoisted above the LazyColumn
                        // (1.23.0 fix-all) so this item
                        // disposing on scroll loses nothing.
                        val safeIndex = phoneHeroSafeIndex
                        val pageMedia = trending[safeIndex]
                        var heroInList by remember(pageMedia.id) {
                            mutableStateOf(false)
                        }
                        LaunchedEffect(pageMedia.id) {
                            heroInList = db.library().get(pageMedia.id) != null
                        }
                        HeroBanner(
                            media = pageMedia,
                            isTv = tv,
                            onPlay = { onPlay(pageMedia.id, 1) },
                            onMoreInfo = {
                                DetailsPartialSeedCache.put(pageMedia)
                                onOpenDetails(pageMedia.id)
                            },
                            pageCount = trending.size,
                            currentPage = safeIndex,
                            inList = heroInList,
                            onToggleList = {
                                scope.launch {
                                    if (heroInList) {
                                        LibraryStore(db).delete(pageMedia.id)
                                        heroInList = false
                                    } else {
                                        LibraryStore(db).upsert(
                                            LibraryEntry(
                                                mediaId = pageMedia.id,
                                                title = pageMedia.titleText(),
                                                coverUrl = pageMedia.coverUrl(),
                                                status = "PLANNING",
                                                totalEpisodes = pageMedia.episodes,
                                                lastWatched = System.currentTimeMillis()
                                            )
                                        )
                                        heroInList = true
                                    }
                                }
                            },
                            onPrev = {
                                setPhoneHero((safeIndex - 1 + trending.size) % trending.size)
                            },
                            onNext = {
                                setPhoneHero((safeIndex + 1) % trending.size)
                            },
                            onDot = { i -> setPhoneHero(i) },
                            onBrowseGenre = onBrowseGenre,
                            onTouchingChanged = {
                                phoneHeroTouching = it
                            }
                        )
                    }
                }
                item(key = "home-search-entry") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = sidePad, end = sidePad,
                                // Hero off: clear the status bar
                                // the hero used to cover.
                                top = if (phoneHeroEnabled) 20.dp else 52.dp
                            )
                            .height(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(com.xanyme.app.ui.components.Pack.Card)
                            .clickable { onOpenSearch() }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = "Search",
                            tint = com.xanyme.app.ui.components.Pack.Muted,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            "Search anime…",
                            color = com.xanyme.app.ui.components.Pack.Muted,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                }
                homeRowsItems(
                    visibleRowKeys = phoneVisibleRows,
                    sidePad = sidePad,
                    cardW = cardW,
                    cardH = cardH,
                    allSourcesDown = allSourcesDown,
                    updateAvailable = updateAvailable,
                    updateCurrentLabel = com.xanyme.app.data.UpdateNotice.currentVersion(noticeContext),
                    continueItems = continueItems,
                    cwTracker = cwTracker,
                    trending = trending,
                    topAiring = topAiring,
                    popularSeason = popularSeason,
                    upcoming = upcoming,
                    recommendations = visibleRecommendations,
                    genreRows = genreRows,
                    pendingRows = pendingRows,
                    failedRows = failedRows,
                    onRetryRow = { retryRow(it) },
                    onOpenDiagnostics = onOpenDiagnostics,
                    onDismissUpdate = {
                        com.xanyme.app.data.UpdateNotice.dismiss(noticeContext, updateAvailable!!)
                        updateAvailable = null
                    },
                    onOpenDetails = onOpenDetails,
                    onPosterLongClick = { m, fromCw ->
                        openPosterActions(m, fromCw) { actionFromCw = it }
                    }
                )
            }
        }
        // CW Undo banner (Aperture adopt): plain words, one
        // Undo door, auto-expires. On TV it is focusable
        // but never claims focus — the rail/rows keep the
        // viewer's place.
        cwUndo?.let { (dismissKey, title, captured) ->
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = 20.dp, end = 20.dp,
                        bottom = if (tv) 36.dp else 96.dp
                    )
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.Black.copy(alpha = 0.88f))
                    .border(
                        1.dp, Color.White.copy(alpha = 0.22f),
                        RoundedCornerShape(percent = 50)
                    )
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "Removed $title from Continue Watching",
                    color = Color.White,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 420.dp)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(percent = 50))
                        .background(Color.White.copy(alpha = 0.16f))
                        .then(
                            if (tv) {
                                Modifier.tvBoxFocus(
                                    RoundedCornerShape(percent = 50)
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable {
                            scope.launch {
                                dismissKey?.let {
                                    CwDismissals.undismiss(context, it)
                                }
                                captured.forEach {
                                    db.progress().upsert(it)
                                }
                                cwUndo = null
                                reloadKey++
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text(
                        "Undo",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        // Long-press poster actions (Play / My List / Details).
        actionMedia?.let { am ->
            PosterActionsDialog(
                title = am.titleText(),
                isTv = tv,
                onDismiss = { actionMedia = null; actionDismissedAt = android.os.SystemClock.uptimeMillis() },
                onPlay = { onPlay(am.id, 1) },
                libraryLabel = if (actionInList) "Remove from My List" else "Add to My List",
                onToggleLibrary = {
                    scope.launch {
                        if (actionInList) {
                            LibraryStore(db).delete(am.id)
                            actionInList = false
                        } else {
                            LibraryStore(db).upsert(
                                LibraryEntry(
                                    mediaId = am.id,
                                    title = am.titleText(),
                                    coverUrl = am.coverUrl(),
                                    status = "PLANNING",
                                    totalEpisodes = am.episodes,
                                    lastWatched = System.currentTimeMillis()
                                )
                            )
                            actionInList = true
                        }
                    }
                },
                onDetails = {
                    DetailsPartialSeedCache.put(am)
                    onOpenDetails(am.id)
                },
                onRemoveFromContinueWatching = if (actionFromCw) {
                    {
                        scope.launch {
                            // Local removal only: clear this
                            // device's positions and record a
                            // dismissal for the current
                            // watched count, so a tracker-
                            // derived card leaves too without
                            // touching the synced status.
                            val dismissKey = continueItems
                                .firstOrNull { it.first.id == am.id }
                                ?.second?.dismissKey
                            val captured = db.progress().forMedia(am.id)
                            dismissKey?.let {
                                CwDismissals.dismiss(context, it)
                            }
                            db.progress().deleteForMedia(am.id)
                            cwUndo = Triple(
                                dismissKey, am.titleText(), captured
                            )
                            reloadKey++
                        }
                    }
                } else {
                    null
                },
                rememberedLabel = com.xanyme.app.data
                    .LastPlayedStore.load(context, am.id)
                    ?.let {
                        "Remembered: ${it.sourceName} — forget"
                    },
                onForgetRemembered = {
                    com.xanyme.app.data.LastPlayedStore
                        .clear(context, am.id)
                }
            )
        }
    }
}


/**
 * 1.15.0 — the Zangetsu frame's numbers (ZANGETSU-UI-SPEC-150,
 * corrections C-B1/C-B2/C-B4/C-B9/C-B12 applied). Every value is
 * in 540-height design units; the composables below apply them
 * through the foundation's du()/su(), so at the owner's box
 * (960x540 logical) 1 unit = 1 dp. This object is the pure,
 * composition-free surface of the frame: the gates pin the
 * numbers here and observe the same numbers on screen through
 * bounds and pixels.
 */
internal object TvHomeSpec {
    // The hero Prev/Next + dots cluster's end inset inside
    // the safe frame (was the switch pill's end margin; the
    // pill itself was removed in 1.22.11, Sources is a rail
    // door now — the cluster keeps its measured place).
    const val HERO_CLUSTER_END = 12f

    /** Hero height as a fraction of the WINDOW height
     *  (1.17.2 — the approved hero-fix mockup: the
     *  full-bleed hero stands 780px of the 1080 reference
     *  = 72.2% of the SCREEN. 1.17.1 took 70% of the safe
     *  FRAME's height instead — 57.6% of the screen — and
     *  the hero read small and cluttered on the owner's
     *  TV, his photo vs the mockup. The frame constrains
     *  the hero's CONTENT, never its height or its art.) */
    const val HERO_HEIGHT_FRACTION = 780f / 1080f

    /**
     * The hero's height in dp for a window [windowHeightDp]
     * tall (1.16.0, brief D2): the basis is the REAL window
     * (LocalTvWindow), never a content box — 1.15.0 read the
     * fraction off Home's own inset BoxWithConstraints, so
     * the hero came out short with black bands on the box.
     */
    fun heroHeightDp(windowHeightDp: Float): Float =
        windowHeightDp * HERO_HEIGHT_FRACTION

    /**
     * The first row's top pad (hero-fix mockup: Continue
     * Watching's heading starts 36px below the hero's
     * bottom edge — 816px against the hero's 780 — so the
     * gap from the hero's bottom edge to the FIRST row's
     * title is 18u). Inter-row spacing is untouched —
     * every later row keeps ROW_TOP_PAD 26u.
     */
    const val FIRST_ROW_TOP_PAD = 18f
    /** Hero content's start, relative to the safe frame
     *  (hero-fix mockup: content at 288px of 1920 = frame
     *  96px + 192px, so du(96) inside the frame — clear of
     *  the floating nav bar, whose right edge stands at
     *  frame + 12 + 52 = 112px-equivalent with 32u of air
     *  after it). The copy block, the buttons row and
     *  every section row share this start. */
    const val HERO_CONTENT_START = 96f
    /** The hero content's bottom line (mockup: the
     *  actions' bottom edge ~70px above the hero's bottom
     *  edge = 35u; the pager's rounds end on the same
     *  line). */
    const val HERO_COPY_BOTTOM = 35f
    /** The hero title (mockup: 104px type = su(52), one
     *  line — ~10% of the screen height). */
    const val HERO_TITLE = 52f
    const val EYEBROW_TEXT = 12.5f
    const val EYEBROW_BAR_W = 17f
    const val EYEBROW_BAR_H = 2.5f
    const val EYEBROW_TO_TITLE_GAP = 7f
    const val HERO_TITLE_TO_META_GAP = 10f
    /** The hero meta line (mockup: 29px = su(14.5)). */
    const val HERO_META = 14.5f
    const val HERO_META_TO_BUTTONS_GAP = 17f
    /** Hero buttons (mockup: ~76px tall = du(38), text
     *  30px = su(15), gap 20px = du(10), side padding
     *  40px = du(20)). Radius: TV Aperture small pieces
     *  (1.23.9, owner-approved cleaner pill buttons —
     *  improvement, not a UI change) makes the radius
     *  half the height, a true pill; height, gap, order
     *  and focus links are exactly as shipped. */
    const val HERO_BTN_H = 34f
    const val HERO_BTN_GAP = 10f
    const val HERO_BTN_RADIUS = 17f
    const val PLAY_PAD_H = 16f
    const val OTHER_PAD_H = 16f
    /** Prev/Next round glass buttons + dots (mockup:
     *  rounds 62px = du(31); dots 11px = du(5.5), the
     *  active dot a 34px = du(17) pill; cluster gap 22px
     *  = du(11)), bottom-right of the hero, inside the
     *  frame. */
    const val PN_SIZE = 31f
    const val DOT_SIZE = 5.5f
    const val DOT_ACTIVE_W = 17f

    /** Row posters (1.17.2, owner ruling: "the poster
     *  should be big — it's home page"): 137x206u — the
     *  height is 38.1% of the 540-unit screen height, the
     *  size at which the design's 834u content area shows
     *  ~5.5 across (5 whole + ~half a peek). Size wins
     *  over count: inside the safe frame fewer fit, and
     *  that is the accepted trade. (1.17.0–1.17.1 stood
     *  them at 124x186 for a ~6-across count; the owner
     *  called them small on his TV.) */
    const val POSTER_W = 137f
    const val POSTER_H = 206f
    const val POSTER_RADIUS = 12f
    const val POSTER_GAP = 16f
    const val POSTER_TITLE_GAP = 10f
    const val POSTER_TITLE = 14f
    /** Section titles (mockup: the CW heading at 38px =
     *  su(19)). */
    const val SECTION_TITLE = 19f
    /** Rows' horizontal padding, relative to the safe
     *  frame: start du(96) — aligned with the hero
     *  content — end du(28). The rows' LazyRow VIEWPORTS
     *  begin and end at these lines (1.17.2): the padding
     *  is on the row container, so a scrolled poster clips
     *  at the content-start line and can never slide
     *  under the floating nav bar. */
    const val SECTION_TITLE_PAD_L = 96f
    const val SECTION_TITLE_PAD_R = 28f
    const val SECTION_TITLE_GAP = 14f
    const val ROW_TOP_PAD = 26f
    const val ROW_PAD_END = 28f
    const val BADGE_TEXT = 9f
    const val BADGE_STAR = 10f

    /** Continue Watching cards (hero-fix mockup: 430x200px
     *  = 215x100u, radius 18px = du(9), row gap 26px =
     *  du(13), title 25px = su(12.5), sub 22px = su(11),
     *  progress bar 6px = du(3)). */
    const val CW_W = 215f
    const val CW_H = 100f
    const val CW_RADIUS = 9f
    const val CW_GAP = 13f
    const val CW_PROGRESS_H = 3f
    const val CW_TITLE_GAP = 6f
    const val CW_TITLE = 12.5f
    const val CW_SUB = 11f

    const val BOTTOM_SPACER = 48f

    /** Auto-rotation: ~6.5 s On (MotionPolicy
     *  .heroAutoAdvanceMs owns mode/weak intervals),
     *  first 6 of the hero list. */
    const val ROTATE_MS = 6_500L
    const val HERO_COUNT = 6

    /** Poster-size knob factors (C-B1/C-N5) — delegated to
     *  the setting's own store so Home and Settings can
     *  never disagree. */
    fun posterScaleFactor(name: String): Float =
        PosterSizeSetting.scaleFactor(name)

    /**
     * How many posters fit WHOLE in [contentWidth] design units
     * at [posterScale] (C-B1, sizes 1.17.2): posters are 137
     * wide, gaps 16. At the design's content width (960 − 96 −
     * 28 = 836, the hero-fix row insets) and Standard scale
     * this is 5 whole (5×137 + 4×16 = 749) with ~half of the
     * sixth peeking — the design's ~5.5-across. Inside the
     * safe frame the visible width is narrower and 4 stand
     * whole with the fifth nearly whole: size wins over
     * count (the owner's ruling). Small fits 6 whole at the
     * design width; Large fits 4.
     */
    fun fullPostersAcross(contentWidth: Float, posterScale: Float): Int {
        val w = POSTER_W * posterScale
        var count = 0
        var used = 0f
        while (true) {
            val add = if (count == 0) w else POSTER_GAP + w
            if (used + add <= contentWidth + 0.01f) {
                used += add
                count++
            } else {
                return count
            }
        }
    }

    /** C-B2 derived poster-row height: top pad 26 + title line
     *  ≈23 + gap 14 + card + title gap 10 + title line ≈18
     *  (card 206 at Standard since 1.17.2 → 297). */
    fun posterRowHeight(posterScale: Float): Float =
        ROW_TOP_PAD + 23f + SECTION_TITLE_GAP +
            POSTER_H * posterScale + POSTER_TITLE_GAP + 18f

    /** C-B2 derived Continue Watching row height: top pad 26 +
     *  title line ≈23 + gap 14 + card 100 + title gap 6 + title
     *  line ≈15 + sub line ≈13 ≈ 197 (hero-fix CW size). */
    fun cwRowHeight(): Float =
        ROW_TOP_PAD + 23f + SECTION_TITLE_GAP + CW_H +
            CW_TITLE_GAP + 15f + 13f
}

/**
 * The Poster size setting (C-N5) is ONE store for the whole
 * app: [PosterSizeSetting] in SettingsScreen.kt — the
 * default SharedPreferences, key "poster_size", values
 * SMALL / STANDARD / LARGE, default STANDARD, factors
 * 0.85 / 1.0 / 1.15. Home reads the scale through it
 * (see TvHomeScreen); it keeps no second read of its own,
 * so the Settings row and the Home rows share the one key
 * by construction.
 */

/**
 * The staged Home load (1.17.1, Defects 2+3) — the shape
 * the 1.17.0 load should have had. [runStaged] runs the
 * primary loads concurrently and publishes EACH the moment
 * it lands (guarded: a throwing primary publishes empty,
 * never takes the others down); only then does the
 * deferred queue start, ONE row at a time in list order,
 * each published on landing and removed from the pending
 * set the screen reads for its skeletons. Nothing waits
 * for the slowest row, and the post-load composition/image
 * burst of the 1.17.0 single-scope load cannot recur.
 * Pure sequencing — the loads and the publish sinks are
 * injected, so the staging is JVM-testable without the
 * network or the composition.
 */
/** Per-lookup deadline for the Continue Watching media
 *  lookups (1.17.6): the CW load runs its lookups one at a
 *  time, so the deadline is what bounds the whole row's
 *  settle time — at most ten lookups, each cut at this. */
// Whole-batch enrichment cap (row 184): local cards are
// already published, so this only bounds how long the
// richer art / progress-only cards may take to join.
private const val CW_LOOKUP_TIMEOUT_MS = 8_000L

internal object HomeLoads {
    const val KEY_UPCOMING = "upcoming"
    const val KEY_RECOMMEND = "recommend"
    const val GENRE_KEY_PREFIX = "genre:"

    /** The pending-set key for a genre row — the same key
     *  the row list in TvHomeScreen is built with. */
    fun genreRowKey(genre: String): String = GENRE_KEY_PREFIX + genre

    /** Every deferred row key, in queue order. */
    fun deferredRowKeys(): Set<String> =
        (listOf(KEY_UPCOMING, KEY_RECOMMEND) + HOME_GENRES.map { genreRowKey(it) }).toSet()

    /**
     * Run the staged load. Returns true when every primary
     * came back empty (the screen's error condition).
     * [onPrimariesSettled] fires the moment the primaries
     * have all landed — before the deferred queue starts —
     * so the caller can drop its loading state early.
     */
    /** Per-row deadline (1.22.10): a hung AniList call can
     *  never shimmer forever or block the other rows. */
    const val ROW_TIMEOUT_MS = 15_000L

    /** Bounded staged-fallback budget (fresh review):
     *  fast path 15 s + staged 30 s = Home always settles
     *  within 45 s; rows the budget cannot reach fail
     *  honestly with Retry instead of queueing for
     *  minutes behind the rate gate. */
    const val STAGED_BUDGET_MS = 30_000L

    suspend fun runStaged(
        primaries: List<suspend () -> List<Media>?>,
        deferred: List<Pair<String, suspend () -> List<Media>?>>,
        onPrimary: (Int, List<Media>) -> Unit,
        onDeferred: (String, List<Media>) -> Unit,
        onPending: (Set<String>) -> Unit,
        onPrimariesSettled: (Boolean) -> Unit,
        onDeferredFailed: (String) -> Unit = {},
        onPrimaryFailed: (Int) -> Unit = {},
        budgetMs: Long = STAGED_BUDGET_MS
    ): Boolean {
        val startedAt = System.currentTimeMillis()
        fun remainingMs(): Long =
            (startedAt + budgetMs - System.currentTimeMillis())
                .coerceAtLeast(0L)
        val pending = deferred.map { it.first }.toMutableSet()
        onPending(pending.toSet())
        val primaryResults = coroutineScope {
            primaries.mapIndexed { index, load ->
                async {
                    val items = try {
                        withTimeoutOrNull(
                            minOf(ROW_TIMEOUT_MS, remainingMs())
                                .coerceAtLeast(1L)
                        ) { load() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    if (items == null) {
                        onPrimaryFailed(index)
                        emptyList()
                    } else {
                        onPrimary(index, items)
                        items
                    }
                }
            }.map { it.await() }
        }
        val allEmpty = primaryResults.all { it.isEmpty() }
        onPrimariesSettled(allEmpty)
        // Deferred rows run ONE at a time in row order:
        // the shared rate gate spaces request starts
        // 2.1 s apart, so launching all at once only made
        // later rows burn their 15 s deadline in the gate
        // queue and fail untouched. Sequential + budget:
        // each row gets min(15 s, remaining budget); a
        // row the budget cannot reach fails honestly.
        // Empty publishes empty; null/throw/timeout fails.
        for ((key, load) in deferred) {
            val remaining = remainingMs()
            val items = if (remaining <= 0L) {
                null
            } else {
                try {
                    withTimeoutOrNull(minOf(ROW_TIMEOUT_MS, remaining)) {
                        load()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
            if (items == null) {
                onDeferredFailed(key)
            } else {
                onDeferred(key, items)
            }
            pending.remove(key)
            onPending(pending.toSet())
        }
        return allEmpty
    }
}

/**
 * The hero list (C-B9 — the ONLY hero source): the first 6 of
 * Top Airing; if Top Airing is empty, Trending's first 6.
 * Continue Watching NEVER feeds the hero.
 */
internal fun heroListFor(topAiring: List<Media>, trending: List<Media>): List<Media> =
    (topAiring.ifEmpty { trending }).take(TvHomeSpec.HERO_COUNT)

/**
 * The focus-centring scroll offset for a TV row (1.16.0,
 * Part A2 — the first-poster hardening): middle items
 * centre exactly as 1.15.0 did — a negative offset of half
 * the slack between viewport and card. The END items are
 * clamped to 0: item 0's requested offset must never pull
 * it left of the row's start content padding, and the last
 * item's never past the row's end — at offset 0 the list's
 * own scroll clamp rests an end item against its content
 * padding, which is where the designed peek geometry
 * (D1/D2) puts it.
 */
internal fun rowFocusScrollOffset(
    index: Int,
    itemCount: Int,
    viewportPx: Int,
    cardPx: Int
): Int =
    if (index <= 0 || index >= itemCount - 1) {
        0
    } else {
        -((viewportPx - cardPx) / 2)
    }

/**
 * The scroll delta that centres a focused row card from
 * where it sits RIGHT NOW (1.23.14 scroll fix): the same
 * resting places [rowFocusScrollOffset] always produced
 * through animateScrollToItem — middle cards centred
 * (plus the row's start content padding, which the item
 * offset already includes), first card at its padding,
 * last card against the end padding — expressed as a
 * delta from the card's current viewport offset. Pure,
 * for tests. Because the delta is recomputed from the
 * live offset at every focus gain, a held Right/Left
 * that interrupts the previous step's animation loses
 * nothing: the new delta still aims at the new card's
 * exact centre.
 */
internal fun rowCentreDeltaPx(
    index: Int,
    itemCount: Int,
    viewportPx: Int,
    cardPx: Int,
    startPadPx: Int,
    itemOffsetPx: Int
): Int {
    if (viewportPx <= 0 || cardPx <= 0 || itemCount <= 0) {
        return 0
    }
    val desiredOffsetPx = when {
        index <= 0 -> startPadPx
        index >= itemCount - 1 ->
            viewportPx - startPadPx - cardPx
        else -> startPadPx + (viewportPx - cardPx) / 2
    }
    return itemOffsetPx - desiredOffsetPx
}

/**
 * Centre the focused card in its row on the short
 * ease-out tween (see HOME_FOCUS_SCROLL_MS) instead of
 * animateScrollToItem's spring: holding Right re-targets
 * at every key repeat, and the spring's zero-velocity
 * restart each time is what read as static/jerky. A card
 * not currently composed (entry/restore landing) keeps
 * the old absolute animateScrollToItem road, whose
 * resting place [rowCentreDeltaPx] mirrors. Reduced/Off
 * jump straight there, as motionScrollToItem did.
 */
private suspend fun LazyListState.centreFocusedRowItem(
    index: Int,
    itemCount: Int,
    viewportPx: Int,
    cardPx: Int,
    startPadPx: Int
) {
    val itemOffsetPx = layoutInfo.visibleItemsInfo
        .firstOrNull { it.index == index }?.offset
    if (itemOffsetPx == null) {
        motionScrollToItem(
            index,
            scrollOffset = rowFocusScrollOffset(
                index, itemCount, viewportPx, cardPx
            )
        )
        return
    }
    val deltaPx = rowCentreDeltaPx(
        index, itemCount, viewportPx, cardPx,
        startPadPx, itemOffsetPx
    )
    if (deltaPx == 0) return
    if (com.xanyme.app.ui.theme.XMotion.isOn) {
        animateScrollBy(
            deltaPx.toFloat(),
            tween(HOME_FOCUS_SCROLL_MS, easing = TvEaseOutCubic)
        )
    } else {
        scrollBy(deltaPx.toFloat())
    }
}

/**
 * The genre rows' order on TV Home (1.17.0, Home v2 spec
 * §1): Action leads (it sits between Upcoming and Popular);
 * the rest follow Trending in this order.
 */
internal val HOME_GENRES: List<String> =
    listOf("Action", "Romance", "Comedy", "Fantasy", "Drama", "Sci-Fi")

/**
 * The hero meta line (1.17.0, Home design v2): up to 3
 * genres · the year (the episode count when no year is
 * known) · ★ score, joined " · ", drawn uppercase at 13
 * w700 ls 1.6 with the ★ in gold (TvHero styles the glyph).
 */
internal fun heroMetaLine(
    media: Media,
    // 1.22.8: genres ONCE on TV too — when the genre chips
    // show, the meta line drops them (phone rule, row 68).
    includeGenres: Boolean = true
): String {
    val parts = mutableListOf<String>()
    if (includeGenres) media.genres?.take(3)?.let { parts += it }
    val tail = media.seasonYear?.toString() ?: media.episodes?.let { "$it episodes" }
    if (tail != null) parts += tail
    media.scoreText()?.let { parts += "★ $it" }
    return parts.joinToString(" · ").uppercase()
}

/**
 * The TV Home (1.15.0 — the Zangetsu frame,
 * ZANGETSU-UI-SPEC-150 with the Goldfish corrections;
 * 1.17.0 — Home design v2): a FREE-SCROLL vertical list on
 * flat TvColors.Bg, whose first item is the FULL-BLEED hero
 * (art spans the full window width and 70% of its height;
 * the design's three scrims ride with the art). Home
 * publishes nothing to any root backdrop layer. 1.22.11:
 * the Anime/Source switch pill is removed — Sources is a
 * rail door to its own route, Home always opens as Home,
 * and hero/rows can be toggled in Settings (Appearance).
 *
 * Data is the shipped Home data (Room first-frame join,
 * the AniList seam lists, Continue Watching from progress +
 * library) — this is a presentation rebuild, not a data
 * rewrite. The hero cycles the first 6 of Top Airing
 * (fallback Trending) every 9 s ONLY while focus is inside
 * the hero (C-B9); Play is autofocused on landing, so
 * rotation runs at rest on the landing screen.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TvHomeScreen(
    db: AppDatabase,
    selectedRoute: String,
    onNavigate: (String) -> Unit,
    onOpenDetails: (Int) -> Unit,
    onPlay: (Int, Int) -> Unit,
    onOpenDiagnostics: () -> Unit,
    trending: List<Media>,
    topAiring: List<Media>,
    popularSeason: List<Media>,
    upcoming: List<Media>,
    recommendations: List<Media>,
    genreRows: List<Pair<String, List<Media>>>,
    pendingRows: Set<String>,
    failedRows: Set<String> = emptySet(),
    onRetryRow: (String) -> Unit = {},
    continueItems: List<Pair<Media, CwEntry>>,
    cwTracker: String? = null,
    cwLoaded: Boolean,
    loading: Boolean,
    error: Boolean,
    onRetry: () -> Unit,
    allSourcesDown: Boolean,
    updateAvailable: String?,
    updateCurrentLabel: String,
    onDismissUpdate: () -> Unit,
    dialogOpen: Boolean,
    onPosterLongClick: (Media, Boolean) -> Unit,
    // Kept wiring shape (1.22.11): Home no longer embeds
    // the Sources catalogue, so nothing here opens a source
    // page today; the callback stays so MainActivity's
    // wiring is unchanged if a Home door needs it again.
    onOpenSourcePage: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Restore liveness (1.22.15): row restore actions run
    // in [scope] (which outlives any one row) and report
    // through this holder whether the page itself is still
    // composed. After a tab switch disposes Home, a stale
    // gate's restore is dead and the host must not wait on
    // it — the identity memory below is the return path.
    val homeAlive = remember { booleanArrayOf(true) }
    DisposableEffect(homeAlive) {
        homeAlive[0] = true
        onDispose { homeAlive[0] = false }
    }
    val posterScale = PosterSizeSetting.scaleFactor(PosterSizeSetting.current(context))

    // 1.22.11: no Anime/Source pill, no tab state. Sources
    // is a rail door (TvRail) to its own route; Home is
    // always the anime surface and always reachable.
    // Hero buttons, in the spec's order: Play, My List,
    // More Info, Prev, Next.
    val heroTargets = remember { List(5) { FocusGate() } }
    val bannerTarget = remember { FocusGate() }
    val noticeTarget = remember { FocusGate() }
    val errorRetryGate = remember { FocusGate() }
    // The notice Dismiss pill's own focus, for the pill
    // treatment's caller half (white fill → black content).
    var noticeDismissFocused by remember { mutableStateOf(false) }
    var firstRowEntryTarget by remember { mutableStateOf<FocusGate?>(null) }
    // The trailer overlay (1.17.7): the YouTube id of the
    // trailer being watched full-screen, or null. Set by the
    // hero's Trailer button (which exists only when the hero
    // show has a YouTube trailer); the player dialog renders
    // at the root, below.
    var trailerYoutubeId by remember { mutableStateOf<String?>(null) }

    // The local first frame (kept from 1.14.0, spec §5.2's
    // case A): the same tracker-first derivation over the
    // local tables — synced library + exact positions —
    // painted the moment Home opens, before any network
    // list lands. Progress-only shows have no local title,
    // so they wait for the main derivation's lookup.
    var localContinueItems by remember { mutableStateOf<List<Pair<Media, CwEntry>>>(emptyList()) }
    var localLoaded by remember { mutableStateOf(false) }
    // The local derivation feeds the CW row's first frame
    // and the hero fallback — with both off it does not
    // load at all, and a toggle flip re-runs it (P1).
    val localCwRowVisible =
        com.xanyme.app.ui.theme.AppearanceStore.homeRowVisible("cw")
    val localCwWanted = localCwRowVisible ||
        com.xanyme.app.ui.theme.AppearanceStore.heroEnabled
    // Keyed on the row toggle too: hero-on kept the local
    // list alive while the row was hidden, and switching
    // the row back on must re-derive it, not paint stale.
    LaunchedEffect(localCwWanted, localCwRowVisible) {
        if (!localCwWanted) {
            localContinueItems = emptyList()
            localLoaded = true
            return@LaunchedEffect
        }
        val recent = try {
            db.progress().recent()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val library = try {
            db.library().all().first()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val picks = deriveContinueWatching(
            library = library,
            progressRows = recent,
            dismissed = CwDismissals.load(context),
            finishedFraction = PlayerPrefs
                .markWatchedFraction(
                    android.preference.PreferenceManager
                        .getDefaultSharedPreferences(context)
                )
        )
        localContinueItems = picks.mapNotNull { pick ->
            pick.libraryEntry?.let { entry ->
                Media(
                    id = entry.mediaId,
                    title = MediaTitle(english = entry.title),
                    coverImage = CoverImage(large = entry.coverUrl)
                ) to pick
            }
        }
        localLoaded = true
    }
    // Once the main derivation settles it is the fresher
    // truth (sync pull / watch recorded this session):
    // the local fallback follows it instead of going stale
    // behind it for the hero fallback.
    LaunchedEffect(continueItems, cwLoaded) {
        if (cwLoaded) {
            localContinueItems = continueItems
            localLoaded = true
        }
    }
    val localHero = localContinueItems.firstOrNull()?.first
    val hasLocalContent = localHero != null || localContinueItems.isNotEmpty()
    val cwItems = if (cwLoaded) continueItems else localContinueItems

    // The hero (C-B9): the first 6 of Top Airing, Trending
    // as fallback, the local hero only while both are empty.
    // 1.17.1 (Defect 3): remembered on its inputs — 1.17.0
    // rebuilt the list instance on EVERY recomposition, and
    // the effects keyed on it (the clamp below, the 9 s
    // rotation) restarted each time, churning the hero
    // while rows published.
    val heroList = remember(topAiring, trending) { heroListFor(topAiring, trending) }
    // Hero place survives tab return (1.23.0 fix-all):
    // state seeds from HomeStateCache and every change
    // writes through, so leaving Home and coming back
    // continues the same anime instead of restarting
    // from the first. Id wins over index (heroIndexFor).
    var heroIndex by remember {
        mutableStateOf(HomeStateCache.tvHeroIndex)
    }
    var heroMediaId by remember {
        mutableStateOf(HomeStateCache.tvHeroMediaId)
    }
    val heroIds = remember(heroList) { heroList.map { it.id } }
    val heroSafeIndex = heroIndexFor(
        heroIds, heroMediaId, heroIndex
    )
    fun setHero(index: Int) {
        if (heroList.isEmpty()) return
        val safe = index.coerceIn(0, heroList.lastIndex)
        heroIndex = safe
        heroMediaId = heroList[safe].id
        HomeStateCache.tvHeroIndex = safe
        HomeStateCache.tvHeroMediaId = heroList[safe].id
    }
    val hero: Media? = heroList.getOrNull(heroSafeIndex) ?: localHero

    // My List state for the hero's show, re-checked on change.
    var heroInList by remember { mutableStateOf(false) }
    LaunchedEffect(hero?.id) {
        heroInList = hero?.let { db.library().get(it.id) != null } ?: false
    }

    // Focus inside the hero (C-B9): Play is autofocused on
    // landing, so the landing state is "inside" — rotation
    // runs at rest. Any focus gain outside the hero (a tab,
    // the banner, a poster) writes false through the hooks
    // below; the hero container's own hook writes both ways.
    // Starts OUTSIDE (1.23.0): rotation pauses only
    // while focus is really on the hero buttons. The
    // old landing assumption (inside) paused rotation
    // forever when arrival stood down on the rail and
    // no hero focus event ever fired. A delivered
    // claim / viewer move writes true through the
    // hooks below.
    var heroFocusInside by remember { mutableStateOf(false) }
    // Whether focus has genuinely been inside the hero on
    // this visit (Play's claim delivered, or the viewer
    // moved it there). The hero container's focus hook
    // fires once at first composition with hasFocus=false —
    // nothing is focused yet, the claim has not landed —
    // and that transient write must not rewrite the landing
    // state: if it did, rotation would be dead at rest
    // until a real focus event, even though C-B9's landing
    // state IS "inside" (and on a real box the same kill
    // lands whenever the claim races the window's focus).
    // Only a focus-out AFTER focus was truly inside counts
    // as leaving the hero; the header / banner / notice /
    // row hooks keep writing false on their own real focus
    // gains, untouched.
    var heroFocusClaimed by remember { mutableStateOf(false) }
    // Coordinator witness for rotation isolation below.
    val shellFocusForHero = LocalTvShellFocus.current
    // 1.17.10: the pending Details return is a STATE
    // sampled once at entry (the 1.17.8 lesson stands —
    // never a race). Everything the old arbitration did
    // with timers — the sweep, the two-phase resolution,
    // the Play-claim stand-down — is deleted: the page
    // host owns this visit's entry claim now. While the
    // return is unresolved, the remembered poster's row
    // scroll machinery below runs and the poster's gate
    // (reported up by its row as it composes) is the
    // host's preferred target; the host's OBSERVED
    // outcome resolves the return and writes the
    // Diagnostics Return line — never an intention.
    // A Details return names its poster explicitly; any
    // other return (tab switch, sudden focus loss) falls
    // back to the identity memory — same row, same poster
    // (1.22.15). Cold start: both null, Play is the entry.
    // Home reads ONLY its own pending return: a
    // Library/Search/Browse open arms lastDetailsId
    // for that door, never a Home return.
    val returnIdAtEntry = remember {
        TvFocusMemory.homeReturnId ?: HomeStateCache.lastFocusMediaId
    }
    // The identity's ROW (1.22.15 review): lastFocusRowKey
    // was written on every poster focus but never read, so
    // a return matched the media id in the FIRST row
    // holding it — the same show in Continue Watching and
    // Trending returned to whichever row came first, not
    // the row the viewer left. Sampled once at entry like
    // the id; honoured only when it names the same media
    // (a Details return for a different show than the
    // cached poster carries no row identity).
    val returnRowKeyAtEntry = remember {
        val cachedId = HomeStateCache.lastFocusMediaId
        if (cachedId != null &&
            (TvFocusMemory.homeReturnId == null ||
                TvFocusMemory.homeReturnId == cachedId)
        ) {
            HomeStateCache.lastFocusRowKey
        } else {
            null
        }
    }
    var returnResolved by remember { mutableStateOf(false) }
    var returnPosterGate by remember { mutableStateOf<FocusGate?>(null) }
    // Set only by the host's observed outcome (Play was
    // the delivered preferred target) — the scroll-back
    // and the open probe below key on it, as before.
    var playClaimDelivered by remember { mutableStateOf(false) }
    // 1.17.7: the 1.17.6 opening pin is REMOVED. It existed
    // to undo, after the fact, a scroll whose driver nobody
    // had named; the driver is now named and disarmed at the
    // source — the platform's pivot bring-into-view spec,
    // overridden for this column by HomeBringIntoViewSpec
    // (see its KDoc and the provider under listState below).
    // With the pivot unable to move the page for hero focus,
    // there is nothing left for a pin to undo, and the
    // pin's own corrections (a snapshotFlow fighting the
    // column's scroll) leave the opening path entirely.
    //
    // Whether focus is inside the hero, RAW — the hero item
    // container's own hasFocus, written unconditionally (the
    // rotation logic below keeps its claimed/transient
    // reading; the spec needs the plain fact). The
    // bring-into-view spec reads this on every focus-driven
    // scroll request.
    var heroFocusForSpec by remember { mutableStateOf(false) }

    // 1.22.2: any focus gain is interaction — it restarts
    // the hero clock (pause while navigating, resume after
    // 9 s idle). Declared above the funnel that bumps it.
    var heroResetKey by remember { mutableStateOf(0) }
    // Focus gains no longer restart the hero clock
    // (1.23.0): browsing rows / driving the rail must
    // not starve auto-advance. Only a manual Prev/Next
    // step (stepHero) restarts it, and focus ON the
    // hero buttons pauses it (heroFocusInside).
    // 1.23.14 scroll fix: the gain only stamps a plain
    // (non-snapshot) time, so it never recomposes Home;
    // the rotation below reads it to avoid landing its
    // whole-screen recomposition + art crossfade in the
    // middle of a held D-pad scroll.
    val lastFocusGainAtMs = remember { longArrayOf(0L) }
    fun onAnyFocusGain() {
        lastFocusGainAtMs[0] = System.currentTimeMillis()
    }

    // Rotation (1.23.0, owner): the hero advances by
    // itself every ~6.5 s (slower Reduced/weak, never
    // Off) whether focus sits on the rail, in the rows
    // or nowhere — no nav/hero focus needed. It pauses
    // ONLY while focus is on the hero buttons (the Play
    // target must not change under the viewer), while a
    // dialog/trailer is open, while Home is not the
    // showing settled page (another tab selected, a
    // drill/player over it, or a switch still running).
    // Buttons/dots live outside TvHeroStage and their
    // gates never change identity on rotation, so focus
    // in the rows/rail is never moved by a change; the
    // stage crossfades art only and cuts text opaque,
    // so no two titles blend.
    val heroIdsKey = remember(heroIds) {
        heroIds.joinToString(",") { it.toString() }
    }
    val heroStageInteractive =
        com.xanyme.app.ui.theme.LocalTabStageInteractive.current
    // Pause behind the update sheet (P1-4): dialogOpen
    // already covers poster-actions/trailer on TV.
    val updateSheetOpen =
        com.xanyme.app.ui.components.UpdatePrompt
            .release != null
    // Keyed on the hero place itself (review P0): the
    // old while-loop captured heroSafeIndex once, so
    // after the first advance it kept setting the same
    // next index forever and rotation stuck. One delay
    // per place, relaunched by the index/id change —
    // the phone hero's shape.
    LaunchedEffect(
        heroSafeIndex, hero?.id,
        dialogOpen, updateSheetOpen,
        heroIdsKey, heroResetKey,
        heroFocusInside, selectedRoute,
        heroStageInteractive, trailerYoutubeId,
        com.xanyme.app.ui.theme.AppearanceStore.heroEnabled,
        com.xanyme.app.ui.theme.AppearanceStore.heroAutoAdvance,
        com.xanyme.app.ui.theme.XMotion.mode,
        com.xanyme.app.ui.theme.DeviceTier.weak
    ) {
        val intervalMs = com.xanyme.app.ui.theme
            .MotionPolicy.heroAutoAdvanceMs(
                com.xanyme.app.ui.theme.XMotion.mode,
                com.xanyme.app.ui.theme.DeviceTier.weak
            )
        if (!com.xanyme.app.ui.theme.AppearanceStore.heroEnabled ||
            !com.xanyme.app.ui.theme.AppearanceStore.heroAutoAdvance ||
            intervalMs == null ||
            dialogOpen || updateSheetOpen ||
            trailerYoutubeId != null ||
            heroFocusInside ||
            selectedRoute != "home" ||
            !heroStageInteractive ||
            heroList.size <= 1
        ) return@LaunchedEffect
        delay(intervalMs)
        // Rotation isolation: never rotate while an
        // entry claim is running — the recomposition
        // churn (gate identity, row republishes) must
        // not land mid-claim on the page that froze.
        // Bounded wait inside the claim cap; rotation
        // then proceeds exactly as before, no visual
        // or layout change.
        var claimWaitMs = 0L
        while (shellFocusForHero
                ?.claimInFlight("home") == true &&
            claimWaitMs <
            com.xanyme.app.ui.tv.TV_HOME_CLAIM_CAP_MS +
            com.xanyme.app.ui.tv.TV_CLAIM_RUNG_BUDGET_MS
        ) {
            delay(50L)
            claimWaitMs += 50L
        }
        // Scroll isolation (1.23.14): a rotation landing
        // mid-scroll recomposes the whole Home (heroIndex
        // is read at this screen's top) and crossfades
        // the hero art over the moving rows — one dropped
        // hitch inside a held Down/Right. Wait for a
        // short quiet gap after the last focus gain
        // instead; bounded, so continuous browsing still
        // rotates, and at rest nothing changes.
        var navWaitMs = 0L
        while (System.currentTimeMillis() -
            lastFocusGainAtMs[0] < 700L &&
            navWaitMs < 12_000L
        ) {
            delay(100L)
            navWaitMs += 100L
        }
        if (heroList.size > 1) {
            setHero((heroSafeIndex + 1) % heroList.size)
        }
    }
    fun stepHero(delta: Int) {
        if (heroList.size > 1) {
            setHero(
                (heroSafeIndex + delta + heroList.size) %
                    heroList.size
            )
            heroResetKey++
        }
    }
    // Preload the NEXT hero banner (one capped decode,
    // weak box included) so rotation never shows black
    // art under the copy/buttons.
    val nextHero = if (heroList.size > 1) {
        heroList[(heroSafeIndex + 1) % heroList.size]
    } else {
        null
    }
    val tvHeroPreloadOn =
        com.xanyme.app.ui.theme.AppearanceStore.heroAutoAdvance &&
            com.xanyme.app.ui.theme.AppearanceStore.heroEnabled &&
            com.xanyme.app.ui.theme.MotionPolicy
                .heroAutoAdvanceMs(
                    com.xanyme.app.ui.theme.XMotion.mode,
                    com.xanyme.app.ui.theme.DeviceTier.weak
                ) != null
    DisposableEffect(nextHero?.id, tvHeroPreloadOn) {
        // No preload when the hero is off or animations
        // are Off (review P2): rotation can never show
        // this art, so the decode is pure waste.
        val disposables = if (tvHeroPreloadOn &&
            nextHero != null
        ) {
            prefetchPosterArt(
                context,
                listOf(nextHero.bannerImage ?: nextHero.coverUrl()),
                decodeWidthPx = 1280,
                decodeHeightPx = 720,
                limit = 1,
                allowWeak = true
            )
        } else {
            emptyList()
        }
        onDispose { disposables.forEach { it.dispose() } }
    }

    // Back (C-N6): the first press shows the plain line, a
    // second press within 2 s exits. Disabled while the
    // poster-actions dialog is open (it dismisses first).
    var exitHintAt by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(exitHintAt) {
        if (exitHintAt != null) {
            delay(2_000)
            exitHintAt = null
        }
    }
    BackHandler(enabled = !dialogOpen && com.xanyme.app.ui.theme.LocalTabStageInteractive.current) {
        val now = System.currentTimeMillis()
        val first = exitHintAt
        if (first != null && now - first < 2_000) {
            (context as? android.app.Activity)?.finish()
        } else {
            exitHintAt = now
        }
    }

    // Home options (1.22.11): read in composition here, not
    // inside the LazyColumn's scope, so a Settings toggle
    // recomposes Home the moment it flips (switch-back too).
    val heroEnabled = com.xanyme.app.ui.theme.AppearanceStore.heroEnabled
    val visibleHomeRows: Set<String> = (
        listOf("cw", "trending", "airing", "season",
            HomeLoads.KEY_UPCOMING, HomeLoads.KEY_RECOMMEND) +
            HOME_GENRES.map { HomeLoads.genreRowKey(it) }
        ).filter {
            com.xanyme.app.ui.theme.AppearanceStore.homeRowVisible(it)
        }.toSet()

    // Focus-link chain (kept discipline): Down from the hero
    // lands on the first focusable below it — the banner's
    // Diagnostics button if composed, else the notice's
    // Dismiss, else the first row's entry card. Up from the
    // first row walks the same chain back to Play.
    val heroDownTarget: FocusGate? = when {
        allSourcesDown -> bannerTarget
        updateAvailable != null -> noticeTarget
        else -> firstRowEntryTarget
    }
    // 1.22.11: with no banner/notice in between, Up from the
    // top content row returns to hero Play (the pill it used
    // to reach is gone; Sources is on the rail, Left from
    // anywhere in the page). Hero off/absent: the Play gate
    // is detached, so the link reads Cancel and Up stays at
    // the top row instead of jumping geometrically.
    val heroShown = heroEnabled && hero != null
    val firstRowUpTarget: FocusGate = when {
        updateAvailable != null -> noticeTarget
        allSourcesDown -> bannerTarget
        else -> heroTargets[0]
    }
    val bannerDownTarget: FocusGate? = when {
        updateAvailable != null -> noticeTarget
        else -> firstRowEntryTarget
    }
    val noticeUpTarget: FocusGate = when {
        allSourcesDown -> bannerTarget
        else -> heroTargets[0]
    }
    // Home's wired content entry: hero Play when the hero is
    // shown; while it is off/absent/loading, the banner, the
    // notice, or the first row's entry — whichever content
    // is actually composed. Null only when nothing focusable
    // is composed yet (the host then stays; Left reaches the
    // rail, Back is Home's own exit hint).
    val animeContentGate: FocusGate? = when {
        heroShown -> heroTargets[0]
        allSourcesDown -> bannerTarget
        updateAvailable != null -> noticeTarget
        firstRowEntryTarget != null -> firstRowEntryTarget
        // Entry gate exists at frame 0 (1.23.0): while
        // the hero/rows still load, name hero Play's
        // gate (it attaches when the hero composes)
        // instead of null, so the arrival claim has a
        // named rung from settle and never waits out a
        // grace on an unnamed target. Hero off with no
        // row yet stays null (nothing to enter).
        heroEnabled -> heroTargets[0]
        else -> null
    }

    // The loading face (kept behaviour, new geometry): with
    // local content the frame paints immediately; a fresh
    // install shows the composed face until the first list
    // lands AND 2 s have passed, then a 450 ms crossfade out.
    var faceFirstPaintedAt by remember { mutableStateOf<Long?>(null) }
    var faceGone by remember { mutableStateOf(false) }
    val showFace = localLoaded && !hasLocalContent && !faceGone
    var faceFading by remember { mutableStateOf(false) }
    LaunchedEffect(showFace) {
        if (showFace && faceFirstPaintedAt == null) {
            faceFirstPaintedAt = System.currentTimeMillis()
        }
    }
    LaunchedEffect(showFace, loading) {
        if (showFace && !loading) {
            // Patch D: the 2 s minimum face hold is an On
            // nicety only — Reduced/Off never wait on it.
            if (com.xanyme.app.ui.theme.XMotion.isOn) {
                val waited = System.currentTimeMillis() - (faceFirstPaintedAt ?: 0L)
                if (waited < 2_000) delay(2_000 - waited)
            }
            faceFading = true
            delay(
                com.xanyme.app.ui.theme.MotionPolicy
                    .durationFor(
                        com.xanyme.app.ui.theme.XMotion.mode,
                        com.xanyme.app.ui.theme.MotionPolicy.HERO_MS
                    ).toLong()
            )
            faceGone = true
        }
    }
    val faceAlpha by animateFloatAsState(
        targetValue = if (faceFading) 0f else 1f,
        animationSpec = com.xanyme.app.ui.theme.XMotion
            .exit(com.xanyme.app.ui.theme.MotionPolicy.HERO_MS),
        label = "homeFaceAlpha"
    )
    // Visible floor, never 0 (P1-4): even under the face
    // the content rests at the TV entrance floor, so the
    // crossfade reveals a readable hero + focus ring
    // from its first frame.
    val contentAlpha by animateFloatAsState(
        // Sequenced: content rests opaque under the opaque
        // face; only the face fades. No dual-alpha reveal.
        targetValue = 1f,
        animationSpec = com.xanyme.app.ui.theme.XMotion
            .enter(com.xanyme.app.ui.theme.MotionPolicy.HERO_MS),
        label = "homeContentAlpha"
    )

    // The Home-at-open probe state (1.17.4): the hero item's
    // measured height and window top, written by the layout
    // hook on the hero item below; the focus label, written
    // by the same focus hooks that already track gains for
    // the Play claim. The settle effect under listState
    // publishes all of it (plus the column's resting scroll)
    // to HomeOpenProbe, once per launch, for Diagnostics.
    var probeHeroHeightPx by remember { mutableStateOf(0) }
    var probeHeroTopPx by remember { mutableStateOf(0) }
    var probeFocusLabel by remember { mutableStateOf("none yet") }

    // The bring-into-view spec (1.17.7): the 1.17.4 note
    // that used to stand here — "the mechanism does not
    // exist in foundation 1.7.6" — was WRONG: the API is in
    // 1.7.6's gestures package behind the experimental
    // opt-in, and that round's compile failure was the
    // stable-package import. The spec IS provided now (see
    // HomeBringIntoViewSpec): hero focus scrolls nothing,
    // everything below the hero gets the minimal distance
    // on the short ease-out tween. The nested LazyRows
    // provide HomeRowBringIntoViewSpec (no scroll of
    // their own) so each row's focus-centring is its one
    // horizontal driver — re-providing the platform pivot
    // there made two animators fight over every row
    // (1.23.14 scroll fix, see HomeRowBringIntoViewSpec).

    // 1.17.9: the column starts where the cache says it was
    // left (a return restores its place from the first
    // frame) and writes its place back as it moves. On the
    // opening-claim path the scroll-back below still pulls
    // the column to item 0 when Play's claim delivers,
    // exactly as before — the restore serves the returns
    // whose claim does not run (a Details return above
    // all), where the resolution effect's row scroll takes
    // over from the restored place.
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = HomeStateCache.scrollIndex,
        initialFirstVisibleItemScrollOffset = HomeStateCache.scrollOffset
    )
    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            HomeStateCache.scrollIndex = index
            HomeStateCache.scrollOffset = offset
        }
    }
    val homeBringIntoViewSpec = remember(listState) {
        HomeBringIntoViewSpec(listState) { heroFocusForSpec }
    }
    // The claim's scroll-back (1.17.5): when the opening
    // Play claim delivers, the column must be at scroll 0.
    // A framework default-focus landing in the first frames
    // can drag the column down before Play even exists, and
    // Play becoming visible again does not by itself return
    // the column to the exact top — so the delivery itself
    // pulls the column back to item 0.
    val shellFocusForEntryScroll =
        LocalTvShellFocus.current
    LaunchedEffect(playClaimDelivered) {
        // Not if the viewer has since taken the rail
        // (P1-3): the page place is theirs to keep
        // while they drive the rail.
        if (playClaimDelivered &&
            shellFocusForEntryScroll?.railFocused != true &&
            (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)
        ) {
            listState.scrollToItem(0)
        }
    }

    // 1.17.9: the remembered poster's place in the column —
    // which published row holds it and that row's index in
    // the LazyColumn — so a return can scroll the column to
    // the row. A poster three rows down never composes at
    // rest (the column only composes near the viewport), so
    // its reclaim never fired: the other half of why
    // returns stranded. Mirrors the items block below
    // exactly: hero, then the banner/notice when present,
    // then Continue Watching, then the content rows in
    // order (a row occupies its slot whether it renders
    // posters or its skeleton). Null while the poster is in
    // no published row.
    val homeRowOrder = com.xanyme.app.ui.theme.AppearanceStore.homeRowOrder
    val tvGenreByName = remember(genreRows) { genreRows.toMap() }
    val tvAiringToday = remember(topAiring, trending, popularSeason) {
        airingTodayOf(topAiring + trending + popularSeason)
    }
    val orderedRows: List<Triple<String, String, List<Media>>> = remember(
        tvAiringToday, upcoming, tvGenreByName, popularSeason,
        recommendations, topAiring, trending, homeRowOrder
    ) {
        com.xanyme.app.ui.theme.AppearanceStore.orderHomeRows(
            listOf(
                Triple("airingToday", "Airing today", tvAiringToday),
                Triple(HomeLoads.KEY_UPCOMING, "Upcoming", upcoming),
                Triple(
                    HomeLoads.genreRowKey(HOME_GENRES[0]),
                    HOME_GENRES[0],
                    tvGenreByName[HOME_GENRES[0]] ?: emptyList()
                ),
                Triple("season", "Popular", popularSeason),
                Triple(HomeLoads.KEY_RECOMMEND, "Recommend", recommendations),
                Triple("airing", "Top Airing", topAiring),
                Triple("trending", "Trending", trending)
            ) + HOME_GENRES.drop(1).map { genre ->
                Triple(
                    HomeLoads.genreRowKey(genre),
                    genre,
                    tvGenreByName[genre] ?: emptyList()
                )
            }
        ) { it.first }
    }
    val shownRows = remember(orderedRows, visibleHomeRows) {
        orderedRows.filter { it.first in visibleHomeRows }
    }
    val returnTarget: Pair<Int, Int>? = remember(
        cwItems, orderedRows, loading, pendingRows, failedRows,
        cwLoaded, localLoaded, allSourcesDown, updateAvailable,
        visibleHomeRows, returnIdAtEntry, returnRowKeyAtEntry
    ) {
        val id = returnIdAtEntry
        var found: Pair<Int, Int>? = null
        if (id != null) {
            var idx = 1 // the hero item
            if (allSourcesDown) idx++
            if (updateAvailable != null) idx++
            val cwRowItems = cwItems.map { it.first }
            val cwOccupies = cwItems.isNotEmpty() || !cwLoaded || !localLoaded
            val rowKeys = listOf("cw") + orderedRows.map { it.first }
            val rowLists = listOf(cwRowItems) + orderedRows.map { it.third }
            for (i in rowKeys.indices) {
                val items = rowLists[i]
                val key = rowKeys[i]
                // A toggled-off row (1.22.11) occupies no slot.
                val occupies = key in visibleHomeRows && if (i == 0) {
                    cwOccupies
                } else {
                    items.isNotEmpty() || loading ||
                        key in pendingRows || key in failedRows
                }
                if (!occupies) continue
                // Row identity first: with a remembered row,
                // only THAT row's poster is the place — the
                // same media in an earlier row is a different
                // place and must not claim the return.
                val at = if (returnRowKeyAtEntry == null ||
                    key == returnRowKeyAtEntry
                ) {
                    items.indexOfFirst { it.id == id }
                } else {
                    -1
                }
                if (at >= 0) {
                    found = idx to at
                    break
                }
                idx++
            }
        }
        found
    }

    // The return's row scroll: while a return is pending
    // and the remembered poster's row is published, bring
    // that row into the column's view so the poster
    // composes (its own claim then does the rest). Re-runs
    // as the published rows change under the pending return.
    // Entry scroll guard (P1-3): while the viewer is
    // driving the rail (arrival cancelled, or stood
    // down past its deadline) the return scroll must
    // not yank the column behind the expanded rail.
    // Keyed on the entry token too, so the viewer's
    // explicit Right re-runs it and the poster
    // composes for the same-place claim.
    val entryTokenForScroll =
        shellFocusForEntryScroll?.entryToken
    LaunchedEffect(
        returnResolved, returnTarget, entryTokenForScroll
    ) {
        val target = returnTarget
        val coordinator = shellFocusForEntryScroll
        val scrollAllowed = coordinator == null ||
            com.xanyme.app.ui.tv.tvEntryScrollAllowed(
                coordinator.entryOrigin,
                coordinator.railFocused,
                coordinator.wasCancelledByUserRailInput(
                    coordinator.entryToken
                ),
                android.os.SystemClock.uptimeMillis(),
                coordinator.tokenMintedAtMs,
                com.xanyme.app.ui.tv.TV_HOME_CLAIM_CAP_MS
            )
        if (!returnResolved && target != null &&
            scrollAllowed
        ) {
            runCatching { listState.scrollToItem(target.first) }
        }
    }

    // 1.17.10: the pending return's resolution — the page
    // host's OBSERVED entry-claim outcome, nothing else.
    // The 1.17.9 edition of this code ran a two-phase
    // timer effect and wrote the Diagnostics Return line
    // from focus-hook flags; the host now observes the
    // landing itself (delivered + which target kind, or
    // timeout / cancelled) and this handler is the only
    // writer of the line. The remembered id is cleared
    // here, once, at resolution — the sweep that used to
    // race it is deleted with the rest of the arbitration.
    val onHomeClaimOutcome: (TvClaimOutcome) -> Unit = { outcome ->
        if (outcome.kind == TvClaimOutcomeKind.DELIVERED &&
            outcome.target == TvClaimTargetKind.PREFERRED &&
            outcome.targetGate === heroTargets[0]
        ) {
            playClaimDelivered = true
        }
        if (returnIdAtEntry != null && !returnResolved) {
            val posterGate = returnPosterGate
            // Resolve only on a landing, or when the
            // poster composed and the claim resolved
            // away from it (place proved gone). A
            // timeout/cancel with the poster never
            // composed — data still landing, viewer
            // driving the rail — keeps the return
            // pending: the next explicit Right retries
            // same-place inside the cap instead of the
            // place being silently dropped. Each retry
            // is bounded; nothing waits unbounded.
            val resolveReturn =
                outcome.kind ==
                    TvClaimOutcomeKind.DELIVERED ||
                    posterGate != null
            if (resolveReturn) {
                returnResolved = true
                // Spend Home's return alone; the
                // all-doors id is cleared only when it
                // names this same open (already consumed
                // here), never another door's pending
                // same-place return.
                if (TvFocusMemory.lastDetailsId ==
                    TvFocusMemory.homeReturnId
                ) {
                    TvFocusMemory.lastDetailsId = null
                }
                TvFocusMemory.homeReturnId = null
            }
            // Identity memory honesty (1.22.15): if the
            // claim did not land on the remembered poster,
            // that place no longer exists (row gone, data
            // changed) — forget it, so the next entry is
            // the hero instead of retrying a dead return.
            val landedOnPoster =
                outcome.kind == TvClaimOutcomeKind.DELIVERED &&
                    posterGate != null &&
                    outcome.targetGate === posterGate
            // Poster not yet composed (posterGate == null:
            // its row had not published when the claim
            // resolved — a timeout on the rail, data still
            // landing) keeps the identity for the next
            // entry; only a composed poster the claim
            // resolved away from proves the place is gone.
            if (!landedOnPoster && posterGate != null &&
                HomeStateCache.lastFocusMediaId == returnIdAtEntry
            ) {
                HomeStateCache.lastFocusMediaId = null
                HomeStateCache.lastFocusRowKey = null
            }
            scope.launch {
                when {
                    outcome.kind == TvClaimOutcomeKind.DELIVERED &&
                        outcome.target == TvClaimTargetKind.PREFERRED &&
                        posterGate != null &&
                        outcome.targetGate === posterGate ->
                        com.xanyme.app.data.Diagnostics.record(
                            db, "Home return", "home", "Return",
                            "Return: poster took focus",
                            "Observed: the page host's entry claim delivered focus to " +
                                "the remembered poster's gate on the return to Home."
                        )
                    outcome.kind == TvClaimOutcomeKind.DELIVERED &&
                        outcome.target == TvClaimTargetKind.PREFERRED ->
                        com.xanyme.app.data.Diagnostics.record(
                            db, "Home return", "home", "Return",
                            "Return: poster never appeared — Play took focus",
                            "Observed: the remembered poster never composed as the " +
                                "claim's preferred target; the claim delivered focus " +
                                "to the hero Play button instead."
                        )
                    outcome.kind == TvClaimOutcomeKind.DELIVERED ->
                        com.xanyme.app.data.Diagnostics.record(
                            db, "Home return", "home", "Return",
                            "Return: focus landed in the page, not on the poster",
                            "Observed: the entry claim delivered focus inside Home " +
                                "(target kind ${outcome.target}), but not to the " +
                                "remembered poster."
                        )
                    else ->
                        com.xanyme.app.data.Diagnostics.record(
                            db, "Home return", "home", "Return",
                            "Return: focus did not land in the page",
                            "Observed: the entry claim ended ${outcome.kind} without " +
                                "focus landing inside Home."
                        )
                }
            }
        }
    }


    // 1.17.6): once the hero exists, wait for the opening
    // Play claim to deliver — or a bounded beat, on a visit
    // where no claim runs (a Details return) — then give
    // the scroll-back a moment and record the resting
    // picture ONCE per launch. 1.17.4 keyed this on
    // cwLoaded; on the owner's 1.17.5 cold open the CW
    // lookups never settled inside the opening, so the
    // probe never wrote at all (Diagnostics showed only
    // the Window line). Its inputs are all local now — it
    // fires on a cold open even while CW is still loading.
    // HomeOpenProbe.claim() is the process-level guard, so
    // tab switches and Details returns within the launch
    // never overwrite the launch's own numbers.
    LaunchedEffect(hero != null) {
        if (hero != null) {
            if (HomeOpenProbe.current == null) {
                withTimeoutOrNull(2_500) {
                    snapshotFlow { playClaimDelivered }.first { it }
                }
                delay(300)
                if (HomeOpenProbe.claim()) {
                    val idx = listState.firstVisibleItemIndex
                    val off = listState.firstVisibleItemScrollOffset
                    val scrollText = if (idx == 0) "$off" else "item $idx + $off px"
                    HomeOpenProbe.current =
                        "Home at open: hero $probeHeroHeightPx px · top $probeHeroTopPx · " +
                            "scroll $scrollText · focus $probeFocusLabel"
                }
            }
            // The second snapshot (1.17.7): the same four
            // values ~2.5 s after the first shot. One shot
            // cannot distinguish "never settled" from "moved
            // after settling" — the pair can, and 1.17.6's
            // launches disagreed with each other (top 0 on
            // one, top −309 on another) precisely in the
            // window this shot watches.
            delay(2_500)
            if (HomeOpenProbe.claimSecond()) {
                val idx = listState.firstVisibleItemIndex
                val off = listState.firstVisibleItemScrollOffset
                val scrollText = if (idx == 0) "$off" else "item $idx + $off px"
                HomeOpenProbe.currentSecond =
                    "Home +2.5s: hero $probeHeroHeightPx px · top $probeHeroTopPx · " +
                        "scroll $scrollText · focus $probeFocusLabel"
            }
        }
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Bg)
            // Keys in the rows/rail do NOT restart the
            // hero clock (1.23.0 auto-advance); only
            // hero-button focus pauses it.
            .onPreviewKeyEvent { event ->
                // OK guard (fresh review P1-4/P2): while
                // the opaque loading face fully covers
                // Home, Centre/Enter is consumed — hero
                // Play can hold focus under the face, and
                // OK must not play a show nobody has seen.
                // The guard lifts the moment the face
                // starts fading (content at its visible
                // floor, ring readable), so a deliberate
                // hero OK is never swallowed. Arrows are
                // never consumed.
                val isOk = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                isOk && showFace && !faceFading
            }
    ) {
        // D2 (1.16.0): the hero's height is a fraction of
        // the REAL window height from LocalTvWindow (780 of
        // 1080 since 1.17.2) — the 1.15.0
        // content-box fraction (maxHeight inside this screen's
        // own BoxWithConstraints, already shrunk by the shell
        // insets) is deleted; no BoxWithConstraints remains
        // here. The 960×540 default keeps direct test
        // compositions on the reference frame.
        // 1.17.2 (owner's photo vs the approved hero-fix
        // mockup): the fraction's basis is the WINDOW's
        // height again — 780 of 1080, 72.2% of the SCREEN.
        // 1.17.1 took the fraction of the SAFE FRAME's
        // height (444dp → a 310.8dp hero, 57.6% of the
        // screen) and the hero read small with Continue
        // Watching crowding in under the buttons. The
        // frame constrains the hero's CONTENT (copy,
        // buttons, pill, pager — all inside it below and
        // in TvHero), never the hero's height or its art:
        // the art spans the full window width from the
        // window's top edge at the mockup's scale.
        val safeFrame = LocalTvSafeFrame.current
        // 1.17.3: the hero's height is measured HERE, at
        // this screen's own root — the maxHeight of a
        // bounded fillMaxSize BoxWithConstraints — captured
        // BEFORE the LazyColumn below exists and applied to
        // the hero item as an explicit height. Two traps are
        // ruled out structurally: the fraction never travels
        // through the scrolling column (whose axis hands its
        // children infinite height, where a fraction has
        // nothing to bite on), and it no longer depends on
        // a window value provided by another composition —
        // whatever any box reports, this root measures the
        // same window the hero is drawn into. (Research
        // verdict 2026-12-09: a fraction of the measured
        // window is the only density-immune basis; a fixed
        // dp height, or one derived from an assumed window,
        // shrinks in exact proportion to the density the
        // box happens to report — the owner's box behaves
        // like ~213dpi against the harness's assumptions,
        // and his 1.17.2 photo showed the hero at ~48%.)
        val heroH = maxHeight * TvHomeSpec.HERO_HEIGHT_FRACTION
        // The probe's layout hook (1.17.4), shared by the
        // hero and its skeleton: the hero item's measured
        // height and its top edge in the window, captured
        // until the probe's one shot is recorded — after
        // that the hook writes nothing.
        val heroProbeModifier = Modifier.onGloballyPositioned { coords ->
            // 1.17.7: the hook keeps writing until the probe's
            // SECOND snapshot is recorded — the second shot's
            // whole point is the hero's top AFTER the opening,
            // which the first shot's freeze would hide.
            if (HomeOpenProbe.currentSecond == null) {
                probeHeroHeightPx = coords.size.height
                probeHeroTopPx = coords.positionInWindow().y.toInt()
            }
        }
        // 1.17.10: the whole tab body lives inside the
        // page focus host (see TvPageFocusHost): the host
        // owns this visit's entry claim — the remembered
        // poster's gate on a Details return, Play
        // otherwise — with the Anime tab chip as the
        // always-composed fallback anchor. The body's own
        // arbitration (sweep, two-phase resolution,
        // fresh-entry row gate) is deleted; nothing in
        // here claims entry focus any more.
        val shellFocus = LocalTvShellFocus.current
        val homeBody: @Composable () -> Unit = {
        // Read inside the lambda: the host provides the
        // reporter around homeBody(), not around this screen.
        val homeFocusReporter = LocalTvFocusReporter.current
        // 1.22.11: no switch pill over Home — Sources is a
        // rail door to its own route. The hero owns the
        // window's top edge (or, hero off, the rows start
        // under a safe-frame spacer). Home is exempt from
        // the shell's tab inset (TvShell), so this root Box
        // IS the full window.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .tvHomeExitStops()
        ) {
        when {
                error && !hasLocalContent -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            ErrorView("Couldn't load anime. Check your connection.", errorRetryGate) { onRetry() }
                        }
                    }
                }
                else -> {
                    CompositionLocalProvider(
                        LocalBringIntoViewSpec provides homeBringIntoViewSpec
                    ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = contentAlpha }
                    ) {
                        // The hero (1.17.0, design v2):
                        // full-bleed across the window;
                        // before any show exists its place
                        // holds the flat Surface2 skeleton
                        // at the same height.
                        if (!heroEnabled) {
                            // Hero off (1.22.11): rows start at
                            // the top, clear of the safe frame.
                            // This spacer is the column's first
                            // slot, exactly where the hero item
                            // sits when on (returnTarget's
                            // index walk relies on that).
                            item(key = "home_top_spacer") {
                                Spacer(
                                    modifier = Modifier.height(
                                        safeFrame.insetVDp.dp + du(28f)
                                    )
                                )
                            }
                        } else item(key = "home_hero") {
                            // 1.17.7: the hero item is a
                            // full-height container from the
                            // first frame — the skeleton inside
                            // holds the same 72% height while
                            // data loads, never zero-height, so
                            // the column's anchor can never
                            // shift under it.
                            // The item reports its raw hasFocus
                            // to the bring-into-view spec.
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(heroH)
                                    .onFocusChanged { state ->
                                        heroFocusForSpec = state.hasFocus
                                    }
                            ) {
                            if (hero != null) {
                                val h = hero
                                TvHero(
                                    media = h,
                                    heroHeight = heroH,
                                    inList = heroInList,
                                    index = heroSafeIndex,
                                    count = heroList.size,
                                    onPlay = { onPlay(h.id, 1) },
                                    onMoreInfo = {
                                        DetailsPartialSeedCache.put(h)
                                        onOpenDetails(h.id)
                                    },
                                    onToggleList = {
                                        scope.launch {
                                            if (heroInList) {
                                                LibraryStore(db).delete(h.id)
                                                heroInList = false
                                            } else {
                                                LibraryStore(db).upsert(
                                                    LibraryEntry(
                                                        mediaId = h.id,
                                                        title = h.titleText(),
                                                        coverUrl = h.coverUrl(),
                                                        status = "PLANNING",
                                                        totalEpisodes = h.episodes,
                                                        lastWatched = System.currentTimeMillis()
                                                    )
                                                )
                                                heroInList = true
                                            }
                                        }
                                    },
                                    onPrevious = if (heroList.size > 1) {
                                        { stepHero(-1) }
                                    } else {
                                        null
                                    },
                                    onNext = if (heroList.size > 1) {
                                        { stepHero(1) }
                                    } else {
                                        null
                                    },
                                    targets = heroTargets,
                                    probeModifier = heroProbeModifier,
                                    // Pill gone (1.22.11): Up from
                                    // the hero stays (see TvHeroButton).
                                    upTarget = null,
                                    downTarget = heroDownTarget,
                                    onTrailer = h.trailerYoutubeId()?.let { ytId ->
                                        { trailerYoutubeId = ytId }
                                    },
                                    // Any hero control's focus —
                                    // Play, My List, More Info,
                                    // Trailer, Prev/Next — is
                                    // the place now (1.22.15
                                    // review): the root
                                    // container's hasFocus only
                                    // fires on the enter/leave
                                    // transition, so a move
                                    // Play -> secondary never
                                    // re-cleared the poster
                                    // identity (nor reported the
                                    // secondary gate as the
                                    // page's last-focused). The
                                    // genre chips are display
                                    // pills, deliberately not
                                    // focus stops; the root hook
                                    // covers them if that ever
                                    // changes.
                                    onAnyControlFocused = {
                                        heroFocusClaimed = true
                                        heroFocusInside = true
                                        onAnyFocusGain()
                                        HomeStateCache.lastFocusMediaId = null
                                        HomeStateCache.lastFocusRowKey = null
                                    },
                                    onFocusChanged = { inside ->
                                        if (inside) {
                                            heroFocusClaimed = true
                                            heroFocusInside = true
                                            probeFocusLabel = "Play"
                                            onAnyFocusGain()
                                            // Place = the hero now
                                            // (1.22.15 identity memory).
                                            HomeStateCache.lastFocusMediaId = null
                                            HomeStateCache.lastFocusRowKey = null
                                        } else if (heroFocusClaimed) {
                                            heroFocusInside = false
                                        }
                                        // else: the container's
                                        // first-composition
                                        // hasFocus=false, before
                                        // any claim — the landing
                                        // state stands (see
                                        // heroFocusClaimed above).
                                    }
                                )
                            } else {
                                // The hero skeleton (1.17.0):
                                // full-bleed like the hero
                                // itself — full window width,
                                // no card, no pads, no radius.
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(heroH)
                                        .background(TvColors.Surface2)
                                        .tvHomeShimmer()
                                        .then(heroProbeModifier)
                                )
                            }
                            }
                        }
                        // The all-sources-down banner (kept
                        // wording + Diagnostics door), on the
                        // solid background below the hero.
                        if (allSourcesDown) {
                            item(key = "banner") {
                                Box {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = du(12f) + safeFrame.insetHDp.dp, vertical = du(8f))
                                        .clip(RoundedCornerShape(du(16f)))
                                        .background(TvColors.Surface)
                                        .padding(du(20f))
                                ) {
                                    Text(
                                        "Your sources aren't answering right now",
                                        color = TvColors.Text,
                                        fontSize = su(19f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Every installed source failed its last check. You can see what each one said in Report a problem.",
                                        color = TvColors.Secondary,
                                        fontSize = su(15f),
                                        modifier = Modifier.padding(top = du(6f))
                                    )
                                    Box(
                                        modifier = Modifier
                                            .padding(top = du(14f))
                                            .height(du(48f))
                                            // Cleaner pill (1.23.9):
                                            // radius half the height,
                                            // focus ring follows it.
                                            .clip(RoundedCornerShape(du(24f)))
                                            .background(TvColors.Text.copy(alpha = 0.12f))
                                            .border(
                                                1.dp,
                                                TvColors.Text.copy(alpha = 0.20f),
                                                RoundedCornerShape(du(24f))
                                            )
                                            .tvBoxFocus(RoundedCornerShape(du(24f)))
                                            .focusGate(bannerTarget)
                                            .focusLink(
                                                // Detached Play gate (hero
                                                // off/absent) reads Cancel:
                                                // Up stays on the banner.
                                                upTarget = heroTargets[0],
                                                downTarget = bannerDownTarget
                                            )
                                            .clickable { onOpenDiagnostics() }
                                            .onFocusChanged { state ->
                                                if (state.isFocused) {
                                                    homeFocusReporter?.invoke(bannerTarget)
                                                    onAnyFocusGain()
                                                    heroFocusInside = false
                                                    probeFocusLabel = "Diagnostics banner"
                                                    HomeStateCache.lastFocusMediaId = null
                                                    HomeStateCache.lastFocusRowKey = null
                                                }
                                            }
                                            .padding(horizontal = du(22f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "Report a problem",
                                            color = TvColors.Text,
                                            fontSize = su(15f),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                }
                            }
                        }
                        // The new-version notice (kept): one
                        // slim dismissible line.
                        if (updateAvailable != null) {
                            item(key = "notice") {
                                Box {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = du(12f) + safeFrame.insetHDp.dp, vertical = du(6f))
                                        .clip(RoundedCornerShape(du(12f)))
                                        .background(TvColors.Surface)
                                        .padding(horizontal = du(20f), vertical = du(10f)),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Xanyme $updateAvailable is available — you have $updateCurrentLabel",
                                        color = TvColors.Text,
                                        fontSize = su(15f),
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(du(20f)))
                                            .tvPillFocus()
                                            .focusGate(noticeTarget)
                                            .focusLink(
                                                upTarget = noticeUpTarget,
                                                downTarget = firstRowEntryTarget
                                            )
                                            .clickable { onDismissUpdate() }
                                            .onFocusChanged { state ->
                                                noticeDismissFocused = state.isFocused
                                                if (state.isFocused) {
                                                    homeFocusReporter?.invoke(noticeTarget)
                                                    onAnyFocusGain()
                                                    heroFocusInside = false
                                                    probeFocusLabel = "Update notice"
                                                    HomeStateCache.lastFocusMediaId = null
                                                    HomeStateCache.lastFocusRowKey = null
                                                }
                                            }
                                            .padding(horizontal = du(16f), vertical = du(8f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "Dismiss",
                                            color = if (noticeDismissFocused) AccentStore.onColor else TvColors.Text,
                                            fontSize = su(15f),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                }
                            }
                        }
                        // Rows (1.17.0, Home v2 spec §1
                        // order): Continue Watching →
                        // Upcoming → Action → Popular →
                        // Recommend → Top Airing → Trending
                        // → the remaining genre rows
                        // (Romance, Comedy, Fantasy, Drama,
                        // Sci-Fi). A row whose list is still
                        // in flight shows its skeleton; a list
                        // that settled empty doesn't render.
                        // Action leads the genre rows
                        // (HOME_GENRES order); the remaining
                        // genres follow Trending.
                        // 1.17.1 (Defects 2+3): the genre
                        // part is built from HOME_GENRES
                        // itself, not from the landed prefix
                        // of genreRows — every genre row
                        // EXISTS from the first frame (as a
                        // skeleton while its key is pending),
                        // so rows publish in place as the
                        // staged queue reaches them instead
                        // of popping in and shifting the list.
                        // Row keys are the HomeLoads pending
                        // keys, so the skeleton test below is
                        // the same key the loader publishes.
                        val firstRowKey = when {
                            cwItems.isNotEmpty() && "cw" in visibleHomeRows -> "cw"
                            else -> shownRows.firstOrNull { it.third.isNotEmpty() }?.first
                        }
                        // Column slot of every row (1.22.15,
                        // row 129): a deep row's restore must
                        // scroll the COLUMN back to the row, not
                        // only the row horizontally. The count
                        // mirrors the items below exactly: hero
                        // (or its spacer) slot 0, banner, notice,
                        // CW row-or-skeleton, then each shown row
                        // that occupies a slot (posters, error,
                        // or skeleton — a settled-empty row
                        // occupies none).
                        var nextColumnIndex = 1
                        if (allSourcesDown) nextColumnIndex++
                        if (updateAvailable != null) nextColumnIndex++
                        val cwColumnIndex = if (
                            (cwItems.isNotEmpty() && "cw" in visibleHomeRows) ||
                            ("cw" in visibleHomeRows &&
                                (!cwLoaded || !localLoaded))
                        ) {
                            nextColumnIndex++
                        } else {
                            -1
                        }
                        val rowColumnIndex = mutableMapOf<String, Int>()
                        for ((rowKey, _, rowItems) in shownRows) {
                            val occupies = rowItems.isNotEmpty() ||
                                (rowKey in failedRows &&
                                    rowKey !in pendingRows) ||
                                loading || rowKey in pendingRows
                            if (occupies) {
                                rowColumnIndex[rowKey] = nextColumnIndex++
                            }
                        }
                        if (cwItems.isNotEmpty() && "cw" in visibleHomeRows) {
                            item(key = "row-cw") {
                                // 1.23.14: the row's LazyRow
                                // gets the no-scroll spec — its
                                // focus-centring is the one
                                // horizontal driver; the Home
                                // override governs the column.
                                Box {
                                CompositionLocalProvider(
                                    LocalBringIntoViewSpec provides HomeRowBringIntoViewSpec
                                ) {
                                TvContinueWatchingRow(
                                    items = cwItems,
                                    cwTracker = cwTracker,
                                    isFirstRow = firstRowKey == "cw",
                                    firstRowUpTarget = firstRowUpTarget,
                                    onFirstRowEntry = { firstRowEntryTarget = it },
                                    restoreFocusIndex = if (returnResolved ||
                                        (returnRowKeyAtEntry != null &&
                                            returnRowKeyAtEntry != "cw")
                                    ) {
                                        -1
                                    } else {
                                        cwItems.indexOfFirst { it.first.id == returnIdAtEntry }
                                    },
                                    onPosterGate = { id, gate ->
                                        if (id == returnIdAtEntry &&
                                            (returnRowKeyAtEntry == null ||
                                                returnRowKeyAtEntry == "cw")
                                        ) {
                                            returnPosterGate = gate
                                        }
                                    },
                                    onFocusGain = {
                                        onAnyFocusGain()
                                        heroFocusInside = false
                                        probeFocusLabel = "Poster"
                                    },
                                    onOpenDetails = onOpenDetails,
                                    onPosterLongClick = { onPosterLongClick(it, true) },
                                    rowKey = "cw",
                                    columnIndex = cwColumnIndex,
                                    columnListState = listState,
                                    columnScope = scope,
                                    restoreAlive = { homeAlive[0] },
                                    onFocusIdentity = { key, id ->
                                        HomeStateCache.lastFocusRowKey = key
                                        HomeStateCache.lastFocusMediaId = id
                                    }
                                )
                                }
                                }
                            }
                        } else if ("cw" in visibleHomeRows &&
                            (!cwLoaded || !localLoaded)
                        ) {
                            item(key = "row-cw-skeleton") {
                                TvSkeletonRow(
                                    title = "Continue Watching",
                                    posterScale = posterScale,
                                    landscape = true,
                                    firstRow = true
                                )
                            }
                        }
                        for ((key, title, items) in shownRows) {
                            if (items.isNotEmpty()) {
                                item(key = "row-$key") {
                                    Box {
                                    CompositionLocalProvider(
                                        LocalBringIntoViewSpec provides HomeRowBringIntoViewSpec
                                    ) {
                                    TvPosterRow(
                                        title = title,
                                        items = items,
                                        posterScale = posterScale,
                                        isFirstRow = firstRowKey == key,
                                        firstRowUpTarget = firstRowUpTarget,
                                        onFirstRowEntry = { firstRowEntryTarget = it },
                                        restoreFocusIndex = if (returnResolved ||
                                            (returnRowKeyAtEntry != null &&
                                                returnRowKeyAtEntry != key)
                                        ) {
                                            -1
                                        } else {
                                            items.indexOfFirst { it.id == returnIdAtEntry }
                                        },
                                        onPosterGate = { id, gate ->
                                            if (id == returnIdAtEntry &&
                                                (returnRowKeyAtEntry == null ||
                                                    returnRowKeyAtEntry == key)
                                            ) {
                                                returnPosterGate = gate
                                            }
                                        },
                                        onFocusGain = {
                                            onAnyFocusGain()
                                            heroFocusInside = false
                                            probeFocusLabel = "Poster"
                                        },
                                        onOpenDetails = onOpenDetails,
                                        onPosterLongClick = { onPosterLongClick(it, false) },
                                        rowKey = key,
                                        columnIndex =
                                            rowColumnIndex[key] ?: -1,
                                        columnListState = listState,
                                        columnScope = scope,
                                        restoreAlive = { homeAlive[0] },
                                        onFocusIdentity = { k, id ->
                                            HomeStateCache.lastFocusRowKey = k
                                            HomeStateCache.lastFocusMediaId = id
                                        }
                                    )
                                    }
                                    }
                                }
                            } else if (key in failedRows && key !in pendingRows) {
                                item(key = "row-$key-error") {
                                    TvRowError(title = title, onRetry = { onRetryRow(key) })
                                }
                            } else if (loading || key in pendingRows) {
                                item(key = "row-$key-skeleton") {
                                    TvSkeletonRow(title = title, posterScale = posterScale, landscape = false)
                                }
                            }
                        }
                        if (!heroShown &&
                            visibleHomeRows.isEmpty() &&
                            !allSourcesDown &&
                            updateAvailable == null
                        ) {
                            // Every Home option off (1.22.11
                            // fresh review): say so plainly
                            // instead of a blank page that
                            // reads as broken. Non-focusable;
                            // the rail (Left) is the way out,
                            // Settings turns rows back on.
                            item(key = "home-all-off") {
                                Column(
                                    modifier = Modifier.padding(
                                        start = du(120f),
                                        end = du(48f),
                                        top = du(24f)
                                    )
                                ) {
                                    Text(
                                        "Home is empty",
                                        color = TvColors.Text,
                                        fontSize = su(24f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "The hero and every Home row are switched off. Turn them back on in Settings → Appearance.",
                                        color = TvColors.Secondary,
                                        fontSize = su(16f),
                                        modifier = Modifier.padding(
                                            top = du(8f)
                                        )
                                    )
                                }
                            }
                        }
                        item(key = "bottom-spacer") {
                            Spacer(modifier = Modifier.height(du(TvHomeSpec.BOTTOM_SPACER)))
                        }
                    }
                    }
                }
            }
        }
        }
        if (shellFocus != null) {
            // Preferred/fallback named once here so the
            // grace cap below reads the same gates the
            // host ladder will try.
            val homePreferredGate = when {
                error && !hasLocalContent -> errorRetryGate
                // Arrival law: an automatic arrival
                // never names a detached return poster
                // (that held the rail expanded for the
                // whole grace, then jumped). Only an
                // attached poster is the arrival target;
                // a detached one is place memory for the
                // viewer's own Right, whose explicit
                // claim names it and restores same place
                // inside the cap.
                !returnResolved &&
                    shellFocus.entryOrigin ==
                    com.xanyme.app.ui.tv.TvClaimOrigin
                        .ARRIVAL ->
                    returnPosterGate
                        ?.takeIf { it.isAttached }
                        ?: animeContentGate
                !returnResolved -> returnPosterGate
                    ?: animeContentGate
                else -> animeContentGate
            }
            val homeFallbackGate = when {
                error && !hasLocalContent -> errorRetryGate
                !returnResolved &&
                    returnPosterGate != null &&
                    (shellFocus.entryOrigin !=
                        com.xanyme.app.ui.tv
                            .TvClaimOrigin.ARRIVAL ||
                        returnPosterGate
                            ?.isAttached == true) ->
                    animeContentGate
                // Hero attached: My List, a distinct node
                // if Play alone will not land. Hero
                // DETACHED (scrolled deep): the attached
                // first row is the fallback, so the hero
                // never blocks the rows the viewer can
                // already see.
                heroShown && heroTargets[0].isAttached ->
                    heroTargets[1]
                heroShown &&
                    firstRowEntryTarget?.isAttached == true ->
                    firstRowEntryTarget
                heroShown -> heroTargets[1]
                else -> animeContentGate
            }
            val homeReturnPending =
                returnIdAtEntry != null && !returnResolved
            // A detached last-focused poster with a live
            // restore is a same-place return too: it
            // keeps the full cap budget, never cap 0.
            val homeRestorePlacePending =
                shellFocus.lastFocusedFor("home")?.let {
                    !it.isAttached && it.hasLiveRestore
                } == true
            TvPageFocusHost(
                route = "home",
                coordinator = shellFocus,
                // Explicit content gates only: return poster /
                // hero Play / banner / notice / first row /
                // error Retry. With no content gate attached
                // the host enter STAYS (Left still reaches
                // the rail; Sources/Home are rail doors).
                // The remembered poster is preferred only
                // while its return is unresolved. Naming it
                // forever (the old wiring) left a stale,
                // detached gate as preferred after the row
                // scrolled/recycled away, and the claim's
                // preferred grace then blocked the hero
                // fallback — Home alone could not be entered
                // from nav, worse after idle/data republish.
                preferredTargetGate = homePreferredGate,
                fallbackAnchorGate = homeFallbackGate,
                // OK Home = hero/top fresh; Right = restore
                // same row/item (host intent ladder).
                freshTopTargetGate = if (error && !hasLocalContent) {
                    errorRetryGate
                } else {
                    animeContentGate
                },
                // Hard cap, EVERY origin (1.23.13 Home
                // freeze): arrival, explicit Right,
                // recovery and focus-nowhere all wait at
                // most the cap for the preferred rung,
                // pending return included — the return
                // scroll starts at mint, so the poster
                // composes inside the cap or the
                // fallback/rail lands. Detached preferred
                // + attached fallback + nothing to
                // restore (and not fresh-top, whose
                // scroll-to-top must compose the hero):
                // cap 0, the rows land at once.
                preferredGraceCapMs = if (
                    !homeReturnPending &&
                    !homeRestorePlacePending &&
                    shellFocus.intentFor("home") !=
                    com.xanyme.app.ui.tv.TvEnterIntent
                        .FRESH_TOP &&
                    homePreferredGate?.isAttached == false &&
                    homeFallbackGate?.isAttached == true
                ) {
                    0L
                } else {
                    com.xanyme.app.ui.tv
                        .TV_HOME_CLAIM_CAP_MS
                },
                onFreshTopEnter = {
                    returnResolved = true
                    if (TvFocusMemory.lastDetailsId ==
                        TvFocusMemory.homeReturnId
                    ) {
                        TvFocusMemory.lastDetailsId = null
                    }
                    TvFocusMemory.homeReturnId = null
                    HomeStateCache.lastFocusMediaId = null
                    HomeStateCache.lastFocusRowKey = null
                    scope.launch {
                        // Re-checked inside the launch
                        // (P1-3): if the viewer took the
                        // rail in the beat since, the
                        // scroll-to-top must not yank
                        // the page behind it.
                        val coordinator = shellFocus
                        val scrollAllowed =
                            com.xanyme.app.ui.tv
                                .tvEntryScrollAllowed(
                                    coordinator.entryOrigin,
                                    coordinator.railFocused,
                                    coordinator
                                        .wasCancelledByUserRailInput(
                                            coordinator.entryToken
                                        ),
                                    android.os.SystemClock
                                        .uptimeMillis(),
                                    coordinator.tokenMintedAtMs,
                                    com.xanyme.app.ui.tv
                                        .TV_HOME_CLAIM_CAP_MS
                                )
                        if (scrollAllowed) {
                            runCatching {
                                listState.scrollToItem(0)
                            }
                        }
                    }
                },
                overlayOpen = dialogOpen || trailerYoutubeId != null,
                enterFallbackStay = true,
                onClaimOutcome = onHomeClaimOutcome,
                modifier = Modifier.fillMaxSize()
            ) { _ ->
                homeBody()
            }
        } else {
            homeBody()
        }
        if (showFace) {
            TvHomeLoading(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = faceAlpha }
            )
        }
        if (exitHintAt != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = du(24f) + safeFrame.insetVDp.dp)
                    .clip(RoundedCornerShape(du(20f)))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = du(20f), vertical = du(10f))
            ) {
                Text(
                    "Press Back again to exit",
                    color = Color.White,
                    fontSize = su(15f),
                    fontWeight = FontWeight.Medium
                )
            }
        }
        // The trailer (1.17.7): a full-screen dialog over
        // Home; Back dismisses it and focus returns to the
        // hero. It never touches normal playback.
        trailerYoutubeId?.let { ytId ->
            TrailerPlayerDialog(
                youtubeId = ytId,
                onExit = { trailerYoutubeId = null }
            )
        }
    }
}

/**
 * The hero (1.17.0, Home design v2; 1.17.2 — the approved
 * hero-fix mockup): FULL-BLEED, 780/1080 of the window
 * height, art spanning the full window width (banner else
 * cover, Crop, top-centre; flat Surface2 when a show has
 * no art) — no card, no radius, no pads. The copy block
 * inside the safe frame at start du(96) past it / bottom
 * du(35): the FEATURED eyebrow, the 52u w800 title (ONE
 * line, ellipsis) and the uppercase meta line; the three
 * glass buttons (Play white, My List / More Info glass)
 * at the same bottom line, and Prev/Next + rotation dots
 * at the bottom-right, inside the frame.
 *
 * 1.16.0: the backdrop and the copy swap through
 * TvHeroStage on rotation (Part B); the buttons, the step
 * buttons and the dots stay OUTSIDE the stage as siblings
 * in this box — anything focusable inside an AnimatedContent
 * loses focus when the hero rotates. The scrims ride with
 * the backdrop: the hero-fix mockup's two gradients (left
 * Bg 0.72 → 0.38 → 0 at 0.46/0.75; bottom fading to solid
 * Bg at the hero's bottom edge from 0.66; no top scrim),
 * so the title/meta stay legible on a near-white backdrop
 * while the art's right side stays clear.
 *
 * [claimInitialFocus] is the gates' direct-composition
 * seam (the FullBleedHero seam, kept): production claims
 * Play through TvHomeScreen's requesters instead.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvHero(
    media: Media,
    heroHeight: Dp,
    inList: Boolean,
    index: Int,
    count: Int,
    onPlay: () -> Unit,
    onMoreInfo: () -> Unit,
    onToggleList: () -> Unit,
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    targets: List<FocusGate>? = null,
    upTarget: FocusGate? = null,
    downTarget: FocusGate? = null,
    // 1.17.7: the Trailer button's action — non-null only
    // when this hero show has a playable (YouTube) trailer.
    onTrailer: (() -> Unit)? = null,
    onFocusChanged: (Boolean) -> Unit = {},
    // Every hero control's focus gain (1.22.15 review):
    // reported with the control's gate (null for Trailer,
    // which has none) so the caller can clear the poster
    // identity on ANY hero focus, not only the root
    // container's enter transition.
    onAnyControlFocused: (FocusGate?) -> Unit = {},
    claimInitialFocus: Boolean = false,
    onInitialFocusClaimed: () -> Unit = {},
    // 1.17.4: the Home-at-open probe's layout hook, applied
    // to the hero's root so Diagnostics can read the hero's
    // measured height and window position off the box.
    probeModifier: Modifier = Modifier
) {
    // 1.17.10: Play's counted gate — the caller's first
    // hero target on TV Home (the page host's preferred
    // target), this hero's own in direct compositions.
    val internalPlayGate = remember { FocusGate() }
    val playGate = targets?.getOrNull(0) ?: internalPlayGate
    val focusReporter = LocalTvFocusReporter.current
    if (claimInitialFocus) {
        LaunchedEffect(Unit) {
            playGate.claim()
            onInitialFocusClaimed()
        }
    }
    val playTarget = playGate
    fun noteControlFocused(gate: FocusGate?) {
        gate?.let { focusReporter?.invoke(it) }
        onAnyControlFocused(gate)
    }
    // 1.17.1 (Defect 1): the hero's CONTROLS sit inside the
    // safe frame — the copy block and the buttons row start
    // after its left inset, Prev/Next + dots end before its
    // right inset. The ART above them stays full-bleed.
    val safeH = LocalTvSafeFrame.current.insetHDp.dp
    // 1.17.0 (Home design v2): FULL-BLEED — the art spans the
    // full window width and the hero height; no card, no
    // radius, no side/top padding. Flat Surface2 under the
    // art for a show with none.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            // Premium Spring TV hero rise (veil tiny on
            // Auto weak, curtain rise on manual On).
            .motionIncoming(
                "tv-hero", isTv = true, riseDp = 18.dp
            )
            .background(TvColors.Surface2)
            .testTag("tvHero")
            .onFocusChanged { state -> onFocusChanged(state.hasFocus) }
            .then(probeModifier)
    ) {
        // The stage (1.16.0, Part B): backdrop + copy swap
        // on rotation through TvHeroStage. The scrims ride
        // in the backdrop so they cross-fade with the art
        // they belong to; the buttons and dots are siblings
        // AFTER the stage (see this function's KDoc).
        TvHeroStage(
            item = media,
            contentKey = { it.id },
            modifier = Modifier.fillMaxSize(),
            backdrop = { stageMedia ->
                Box(modifier = Modifier.fillMaxSize()) {
                    // Banner -> cover, NO title placeholder
                    // in hero art (1.23.0 fix-all): the
                    // placeholder title painted a second,
                    // small title behind the hero copy on
                    // every recompose/return — the double-
                    // title ghost. Poster cards keep their
                    // named placeholder (row 123); hero art
                    // rests on Surface2 while loading.
                    // INEXACT
                    // capped decode (the banner source is
                    // ~1900x400 — EXACT 1280x720 upscale-decoded
                    // its height), with the row poster's cached
                    // cover decode as the instant placeholder.
                    ArtImageWithFallback(
                        urls = listOf(
                            stageMedia.bannerImage,
                            stageMedia.coverUrl()
                        ),
                        title = "",
                        decodeWidthPx = 1280,
                        decodeHeightPx = 720,
                        modifier = Modifier.fillMaxSize(),
                        placeholderBackground = TvColors.Surface2,
                        placeholderText = TvColors.Secondary,
                        placeholderCacheKey = posterPlaceholderCacheKey(
                            stageMedia.coverUrl()
                        ),
                        placeholderFontSize = su(20f)
                    )
                    // Ambient poster-colour glow scrim
                    // (1.23.9 TV Aperture small pieces): the
                    // poster's own AniList colour washes the
                    // lower hero as a plain gradient — NO
                    // blur, no extra decode, one static Box,
                    // so the 2 GB box pays nothing per frame.
                    // It sits UNDER the scrims below, so the
                    // proven text-contrast stops still win;
                    // no poster colour = no wash, the shipped
                    // hero exactly. The stage crossfades it
                    // with the art it belongs to.
                    com.xanyme.app.ui.theme
                        .dynamicPosterColor(
                            stageMedia.coverImage?.color
                        )?.let { ambient ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.40f to Color.Transparent,
                                                0.80f to ambient.copy(
                                                    alpha = 0.20f
                                                ),
                                                1f to Color.Transparent
                                            )
                                        )
                                    )
                            )
                        }
                    // The hero-fix mockup's scrims (1.17.2 —
                    // the approved mockup supersedes design
                    // v2's stops for the hero): left black
                    // 0.72 → 0.38 at 46% → 0 at 75%; bottom
                    // fading up to solid at the hero's
                    // bottom edge, clear by 34% up (stated
                    // top-down below). No top scrim — the
                    // floating bar and the switch pill carry
                    // their own glass. The mockup's black is
                    // stated on the app's Bg so the hero's
                    // bottom edge lands on the page colour.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colorStops = arrayOf(
                                        0f to TvColors.Bg.copy(alpha = 0.72f),
                                        0.46f to TvColors.Bg.copy(alpha = 0.38f),
                                        0.75f to TvColors.Bg.copy(alpha = 0f)
                                    )
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.66f to Color.Transparent,
                                        1f to TvColors.Bg
                                    )
                                )
                            )
                    )
                }
            },
            content = { stageMedia ->
                Box(modifier = Modifier.fillMaxSize()) {
                    // The copy block (1.17.0, design v2):
                    // start du(96) past the frame — clear of
                    // the floating nav bar, aligned
                    // with the rows below; its bottom edge
                    // rests HERO_BTN_H +
                    // HERO_META_TO_BUTTONS_GAP above the
                    // buttons row's own bottom line (35u), so
                    // eyebrow/title/meta/buttons keep the
                    // design's stack with the buttons outside
                    // the stage.
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(
                                start = du(TvHomeSpec.HERO_CONTENT_START) + safeH,
                                end = du(TvHomeSpec.ROW_PAD_END) + safeH,
                                bottom = du(
                                    TvHomeSpec.HERO_COPY_BOTTOM +
                                        TvHomeSpec.HERO_BTN_H +
                                        TvHomeSpec.HERO_META_TO_BUTTONS_GAP
                                )
                            )
                    ) {
                        // The FEATURED eyebrow (design v2):
                        // a small white bar + the letterspaced
                        // word at su(12.5) bold, white 85%.
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(du(7f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(du(TvHomeSpec.EYEBROW_BAR_W))
                                    .height(du(TvHomeSpec.EYEBROW_BAR_H))
                                    .clip(RoundedCornerShape(du(1.5f)))
                                    // Dynamic poster colour
                                    // reaches the eyebrow too
                                    // (1.22.11 fresh review: it
                                    // stayed picked-accent while
                                    // Play/glow followed the
                                    // poster).
                                    .background(
                                        com.xanyme.app.ui.theme
                                            .heroAccentColor(
                                                stageMedia
                                                    .coverImage?.color
                                            )
                                    )
                            )
                            Text(
                                text = "FEATURED",
                                color = TvColors.Text.copy(alpha = 0.85f),
                                fontSize = su(TvHomeSpec.EYEBROW_TEXT),
                                fontWeight = FontWeight.Bold,
                                letterSpacing = su(3f),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.height(du(TvHomeSpec.EYEBROW_TO_TITLE_GAP)))
                        Text(
                            text = stageMedia.titleText(),
                            color = TvColors.Text,
                            fontSize = su(TvHomeSpec.HERO_TITLE),
                            lineHeight = su(TvHomeSpec.HERO_TITLE),
                            fontWeight = FontWeight.W800,
                            letterSpacing = su(-0.8f),
                            // The hero-fix mockup's title is
                            // ONE line (104px, nowrap) — a
                            // longer title ellipsises on that
                            // line rather than wrapping.
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            // C-B4's "line height 1.0": the style below
                            // centres the glyphs in the set line box
                            // (no font padding, trimmed line edges).
                            // The node's LAYOUT height in the app's
                            // themed composition still follows the
                            // theme font's natural line box (pinned
                            // as such in HeroProductionProbeTest);
                            // the exact line contract is measured
                            // unthemed by HeroTitleFitTest.
                            style = TextStyle(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = LineHeightStyle(
                                    alignment = LineHeightStyle.Alignment.Center,
                                    trim = LineHeightStyle.Trim.Both
                                )
                            )
                        )
                        Spacer(modifier = Modifier.height(du(TvHomeSpec.HERO_TITLE_TO_META_GAP)))
                        val heroChipsShown =
                            com.xanyme.app.ui.theme.AppearanceStore.heroChips &&
                                !stageMedia.genres.isNullOrEmpty()
                        val meta = heroMetaLine(
                            stageMedia,
                            includeGenres = !heroChipsShown
                        )
                        if (meta.isNotEmpty()) {
                            // The ★ carries the GOLD star
                            // (design v2); the rest of the
                            // line is white 90%.
                            val starAt = meta.indexOf('★')
                            val metaText = if (starAt >= 0) {
                                androidx.compose.ui.text.buildAnnotatedString {
                                    append(meta)
                                    addStyle(
                                        androidx.compose.ui.text.SpanStyle(
                                            color = TvColors.Gold
                                        ),
                                        starAt,
                                        starAt + 1
                                    )
                                }
                            } else {
                                androidx.compose.ui.text.AnnotatedString(meta)
                            }
                            Text(
                                text = metaText,
                                color = TvColors.Text.copy(alpha = 0.90f),
                                fontSize = su(TvHomeSpec.HERO_META),
                                fontWeight = FontWeight.W700,
                                letterSpacing = su(1.5f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        // Genre chips (1.22.8): the Settings
                        // toggle now reaches TV — pills under
                        // the meta line, genres shown ONCE
                        // (meta drops them above; off = genres
                        // back in the meta line, as the row
                        // promises). Display pills over the
                        // art scrim, deliberately NOT focus
                        // stops: the hero's D-pad order
                        // (Play/My List/More Info) is settled,
                        // and genre browsing lives in Browse.
                        // Black-alpha fill + white words read
                        // over art in both themes.
                        if (heroChipsShown) {
                            Spacer(modifier = Modifier.height(du(10f)))
                            // Wrap/overflow guard (fresh
                            // review): three long genre names
                            // in a plain Row pushed chips past
                            // the copy block; FlowRow wraps to
                            // a second line (the block is
                            // bottom-anchored, so it grows up,
                            // never into the buttons) and each
                            // chip ellipsizes past du(200).
                            FlowRow(
                                horizontalArrangement =
                                    Arrangement.spacedBy(du(8f)),
                                verticalArrangement =
                                    Arrangement.spacedBy(du(6f)),
                                modifier = Modifier.widthIn(max = du(560f))
                            ) {
                                stageMedia.genres.orEmpty().take(3).forEach { g ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.Black.copy(alpha = 0.45f))
                                            .border(
                                                1.dp,
                                                Color.White.copy(alpha = 0.35f),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .padding(
                                                horizontal = du(12f),
                                                vertical = du(5f)
                                            )
                                    ) {
                                        Text(
                                            g,
                                            color = Color.White,
                                            fontSize = su(12f),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .widthIn(max = du(200f))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        )
        // The buttons row: a sibling of the stage, at the
        // copy block's bottom line (start du(96), bottom
        // 35u) — focusable, so it never enters the
        // AnimatedContent. THREE buttons only since 1.17.0:
        // Prev/Next moved to the bottom-right cluster below.
        // Focus order, step by step: Left/Right walk this
        // row (Left from Play exits to the rail — Sources
        // and Home are rail doors since 1.22.11), Down steps
        // to the first row below, Up stays on this row (no
        // pill above it any more).
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = du(TvHomeSpec.HERO_CONTENT_START) + safeH,
                    bottom = du(TvHomeSpec.HERO_COPY_BOTTOM)
                ),
            horizontalArrangement = Arrangement.spacedBy(du(TvHomeSpec.HERO_BTN_GAP))
        ) {
                TvHeroButton(
                    icon = Icons.Filled.PlayArrow,
                    label = "Play",
                    primary = true,
                    gate = playTarget,
                    leftTarget = LocalTvShellFocus.current
                        ?.railGateFor("home"),
                    onFocused = { noteControlFocused(playTarget) },
                    upTarget = upTarget,
                    downTarget = downTarget,
                    // Dynamic poster colour (1.22.11).
                    accentColor = com.xanyme.app.ui.theme
                        .heroAccentColor(media.coverImage?.color),
                    onAccentColor = com.xanyme.app.ui.theme.onColorFor(
                        com.xanyme.app.ui.theme
                            .heroAccentColor(media.coverImage?.color)
                    ),
                    onClick = onPlay
                )
                TvHeroButton(
                    icon = if (inList) Icons.Filled.Check else Icons.Filled.Add,
                    label = "My List",
                    primary = false,
                    gate = targets?.getOrNull(1),
                    upTarget = upTarget,
                    downTarget = downTarget,
                    onFocused = {
                        noteControlFocused(targets?.getOrNull(1))
                    },
                    onClick = onToggleList
                )
                TvHeroButton(
                    icon = Icons.Filled.Info,
                    label = "More Info",
                    primary = false,
                    gate = targets?.getOrNull(2),
                    upTarget = upTarget,
                    downTarget = downTarget,
                    onFocused = {
                        noteControlFocused(targets?.getOrNull(2))
                    },
                    onClick = onMoreInfo
                )
                // The Trailer button (1.17.7): glass, beside
                // More Info, present only when this show has
                // a YouTube trailer. It carries no requester
                // of its own (nothing links TO it); its
                // up/down links are the row's, guarded like
                // its neighbours'.
                if (onTrailer != null) {
                    TvHeroButton(
                        icon = Icons.Filled.Movie,
                        label = "Trailer",
                        primary = false,
                        gate = null,
                        upTarget = upTarget,
                        downTarget = downTarget,
                        onFocused = { noteControlFocused(null) },
                        onClick = onTrailer
                    )
                }
        }
        // Prev/Next + dots (1.17.0, design v2): the hero's
        // bottom-right cluster (end du(12) past the
        // frame, bottom du(35)) —
        // the rotation dots first (inactive = du(4.5) circles
        // white 38%; active = an elongated white pill
        // du(15) x du(4.5)), then two round glass step
        // buttons du(31). They stay heroTargets[3]/[4]
        // with the existing stepHero behaviour and focus
        // links. The active dot's brighten/grow rides
        // tvHeroDot (1.16.0, Part B).
        if (onPrevious != null || onNext != null || count > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = du(TvHomeSpec.HERO_CLUSTER_END) + safeH,
                        bottom = du(TvHomeSpec.HERO_COPY_BOTTOM)
                    ),
                horizontalArrangement = Arrangement.spacedBy(du(11f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (count > 1) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(du(5f)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(count) { i ->
                            Box(
                                modifier = Modifier
                                    .width(
                                        du(
                                            if (i == index) {
                                                TvHomeSpec.DOT_ACTIVE_W
                                            } else {
                                                TvHomeSpec.DOT_SIZE
                                            }
                                        )
                                    )
                                    .height(du(TvHomeSpec.DOT_SIZE))
                                    .clip(RoundedCornerShape(du(3f)))
                                    .background(
                                        if (i == index) {
                                            TvColors.Text
                                        } else {
                                            TvColors.Text.copy(alpha = 0.38f)
                                        }
                                    )
                                    .tvHeroDot(active = i == index)
                            )
                        }
                    }
                }
                if (onPrevious != null) {
                    TvHeroStepButton(
                        icon = Icons.Filled.ChevronLeft,
                        contentDescription = "Prev",
                        target = targets?.getOrNull(3),
                        upTarget = upTarget,
                        downTarget = null,
                        onFocused = {
                            noteControlFocused(targets?.getOrNull(3))
                        },
                        onClick = onPrevious
                    )
                }
                if (onNext != null) {
                    TvHeroStepButton(
                        icon = Icons.Filled.ChevronRight,
                        contentDescription = "Next",
                        target = targets?.getOrNull(4),
                        upTarget = upTarget,
                        downTarget = null,
                        onFocused = {
                            noteControlFocused(targets?.getOrNull(4))
                        },
                        onClick = onNext
                    )
                }
            }
        }
    }
}

/**
 * One Prev/Next step button (1.17.0, design v2): a round
 * glass button du(31) — black 50% fill, 1dp white 30%
 * border, white chevron. Focus is the foundation's box
 * treatment at the circle shape. The content description
 * carries the "Prev"/"Next" name the labelled buttons had
 * before 1.17.0 (the gates address them by it).
 */
@Composable
private fun TvHeroStepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    target: FocusGate?,
    upTarget: FocusGate?,
    downTarget: FocusGate?,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(du(TvHomeSpec.PN_SIZE))
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.50f))
            .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape)
            .tvBoxFocus(CircleShape)
            .then(if (target != null) Modifier.focusGate(target) else Modifier)
            .focusLink(upTarget = upTarget, downTarget = downTarget, upCancel = upTarget == null)
            .onFocusChanged { state ->
                if (state.isFocused) onFocused()
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(du(15f))
        )
    }
}

/**
 * One hero button (1.17.0, design v2; cleaner pill
 * 1.23.9): height du(34), radius du(17) — a true pill.
 * Play is the accent primary (icon/label on-accent w700);
 * the others are cleaner pills — text-colour 20% fill +
 * 1dp text-colour 38% border, label w600, so the pill edge
 * reads over bright art without a heavier fill. Same
 * height, order and focus links as shipped. Focus is the
 * foundation's box treatment at the pill shape.
 */
@Composable
private fun TvHeroButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    primary: Boolean,
    gate: FocusGate? = null,
    upTarget: FocusGate?,
    downTarget: FocusGate?,
    leftTarget: FocusGate? = null,
    upCancel: Boolean = false,
    // Dynamic poster colour (1.22.11): the primary fill/ink;
    // defaults are the picked accent exactly as shipped.
    accentColor: Color = AccentStore.current.color,
    onAccentColor: Color = AccentStore.onColor,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(du(TvHomeSpec.HERO_BTN_RADIUS))
    Box(
        modifier = Modifier
            .height(du(TvHomeSpec.HERO_BTN_H))
            .clip(shape)
            .background(if (primary) accentColor else TvColors.Text.copy(alpha = 0.20f))
            .then(
                if (primary) {
                    Modifier
                } else {
                    Modifier.border(1.dp, TvColors.Text.copy(alpha = 0.38f), shape)
                }
            )
            // Primary fill is the (dynamic) accent: its
            // focus border is the on-accent ink, never the
            // fill's own colour (appearance review P1).
            .tvBoxFocus(
                shape,
                focusedBorder = if (primary) {
                    onAccentColor
                } else {
                    AccentStore.current.color
                },
                focusedFill = if (primary) {
                    Color.Transparent
                } else {
                    TvColors.FocusRing.copy(alpha = 0.08f)
                },
                focusedScale = 1.05f
            )
            .then(if (gate != null) Modifier.focusGate(gate) else Modifier)
            .focusLink(
                upTarget = upTarget,
                downTarget = downTarget,
                leftTarget = leftTarget,
                // No Up target (1.22.11, pill gone): Up stays
                // on the hero row, never a geometric jump.
                upCancel = upCancel || upTarget == null
            )
            .onFocusChanged { state -> if (state.isFocused) onFocused() }
            .clickable(onClick = onClick)
            .padding(
                horizontal = du(
                    if (primary) TvHomeSpec.PLAY_PAD_H else TvHomeSpec.OTHER_PAD_H
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(du(6f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (primary) onAccentColor else TvColors.Text,
                modifier = Modifier.size(du(17f))
            )
            Text(
                text = label,
                color = if (primary) onAccentColor else TvColors.Text,
                // The mockup's buttons all speak at 30px =
                // su(15); Play is bold, the ghosts semibold.
                fontSize = su(14f),
                fontWeight = if (primary) FontWeight.W700 else FontWeight.W600,
                maxLines = 1
            )
        }
    }
}

/** The section title (§3.3): 20u w700 white, padding
 *  L12 / R48u. */
@Composable
private fun TvSectionTitle(text: String) {
    // 1.17.1 (Defect 1): the design pads stand relative to
    // the safe frame — the title starts inside it.
    val safeH = LocalTvSafeFrame.current.insetHDp.dp
    Text(
        text = text,
        color = TvColors.Text,
        fontSize = su(TvHomeSpec.SECTION_TITLE),
        fontWeight = FontWeight.W700,
        letterSpacing = su(-0.2f),
        maxLines = 1,
        modifier = Modifier.padding(
            start = du(TvHomeSpec.SECTION_TITLE_PAD_L) + safeH,
            end = du(TvHomeSpec.SECTION_TITLE_PAD_R) + safeH
        )
    )
}

/**
 * One portrait poster row (§3.3 as corrected by C-B1/C-B2):
 * a horizontal LazyRow (posters 150x225u at the Poster size
 * setting's scale, radius 12u, gap 16u) under its section
 * title. Focus scroll CENTRES the focused poster (alignment
 * 0.5; the requested offset is clamped at the row's ends by
 * rowFocusScrollOffset, 1.16.0 Part A2 — no end padding is
 * added, C-N9). The row's height is the derived sum of its
 * parts (C-B2), never a fixed constant.
 */
@Composable
internal fun TvPosterRow(
    title: String,
    items: List<Media>,
    posterScale: Float,
    isFirstRow: Boolean,
    firstRowUpTarget: FocusGate,
    onFirstRowEntry: (FocusGate) -> Unit,
    onFocusGain: () -> Unit,
    onOpenDetails: (Int) -> Unit,
    onPosterLongClick: (Media) -> Unit,
    // 1.17.10: every composed card reports its counted
    // gate up, so the screen can name the remembered
    // poster's gate as the page host's preferred target.
    onPosterGate: (Int, FocusGate) -> Unit = { _, _ -> },
    // 1.17.9: the index of the remembered (return) poster
    // in this row, or -1 — the row scrolls it into its own
    // view so it composes and its gate can be the page
    // host's preferred target (a poster off the row's
    // right edge never
    // composed, the horizontal twin of the column problem).
    restoreFocusIndex: Int = -1,
    // 1.22.15 (row 129): this row's identity + its slot in
    // the Home column, and the column's state/scope (which
    // outlive the row) — a deep row's restore scrolls the
    // column to the row, then the row to the poster, then
    // claims it. Defaults keep direct compositions working.
    rowKey: String = "",
    columnIndex: Int = -1,
    columnListState: LazyListState? = null,
    columnScope: kotlinx.coroutines.CoroutineScope? = null,
    restoreAlive: () -> Boolean = { true },
    onFocusIdentity: (String, Int) -> Unit = { _, _ -> }
) {
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val shellFocus = LocalTvShellFocus.current
    // Entry scroll guard (P1-3): no row yank while
    // the viewer drives the rail; keyed on the entry
    // token so an explicit Right re-runs it.
    LaunchedEffect(
        restoreFocusIndex, shellFocus?.entryToken
    ) {
        val coordinator = shellFocus
        val scrollAllowed = coordinator == null ||
            com.xanyme.app.ui.tv.tvEntryScrollAllowed(
                coordinator.entryOrigin,
                coordinator.railFocused,
                coordinator.wasCancelledByUserRailInput(
                    coordinator.entryToken
                ),
                android.os.SystemClock.uptimeMillis(),
                coordinator.tokenMintedAtMs,
                com.xanyme.app.ui.tv.TV_HOME_CLAIM_CAP_MS
            )
        if (restoreFocusIndex > 0 && scrollAllowed) {
            runCatching { rowState.scrollToItem(restoreFocusIndex) }
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    var viewportW by remember { mutableStateOf(0) }
    val cardW = TvHomeSpec.POSTER_W * posterScale
    // 1.17.1 (Defect 1): row content sits inside the safe
    // frame — the design pads stack on its insets.
    // 1.17.2: the pads moved from the LazyRow's
    // contentPadding to the row CONTAINER (the modifier
    // padding below). contentPadding only ever set the
    // REST position of the first poster — the row's
    // viewport still spanned the full window, so a
    // focus-scrolled row dragged its posters left through
    // the pad zone and under the nav strip (the owner's
    // photo: rail icons printed over the first poster,
    // its title's first letter covered). As container
    // padding, the same values bound the VIEWPORT: items
    // clip at the content-start line, physically unable
    // to reach the floating nav bar.
    val safeH = LocalTvSafeFrame.current.insetHDp.dp
    // Hoisted out of the focus callback: du() is @Composable, the
    // onFocused lambda is not — the px width is computed here, in
    // composition scope, and captured by the callback.
    val cardPx = with(density) { du(cardW).roundToPx() }
    // Poster-speed: warm the first screenful-plus of this row
    // so D-pad Right never waits on a cold download.
    val prefetchContext = LocalContext.current
    DisposableEffect(items, cardPx) {
        val (dw, dh) = posterDecodeBucket(cardPx)
        val prefetches = prefetchPosterArt(
            prefetchContext, items.map { it.coverUrl() }, dw, dh,
            // Visible posters request themselves first;
            // prefetch warms only the next screenful.
            skip = 6, limit = 6
        )
        onDispose { prefetches.forEach { it.dispose() } }
    }
    // The first row rides FIRST_ROW_TOP_PAD 18u under the
    // full-bleed hero (the mockup's 36px); every later row
    // keeps ROW_TOP_PAD (see TvHomeSpec).
    val topPad = if (isFirstRow) TvHomeSpec.FIRST_ROW_TOP_PAD else TvHomeSpec.ROW_TOP_PAD
    // Glow room (Patch E, Library pattern): the focused
    // card's scale + coloured shadow/ring was clipped by
    // the LazyRow viewport on the top and left (zero
    // content padding, viewport at the content-start
    // line) and painted over by neighbours at the shipped
    // gap. Glow/ring on: the title gap becomes the row's
    // top content padding (poster and title keep their
    // exact places, section height unchanged — no jump
    // when toggling), the container start widens by the
    // same room the content padding gives back (first
    // poster keeps its place under the title; the
    // widened viewport still ends well clear of the
    // floating rail), the end pad lets the last card
    // glow whole, and the gap widens. Both off is the
    // shipped geometry exactly.
    val glowRoom =
        com.xanyme.app.ui.theme.AppearanceStore.glowRoom
    val glowPadU = if (glowRoom) 14f else 0f
    val glowPadPx = with(density) { du(glowPadU).roundToPx() }
    val distinctItems = remember(items) { items.distinctBy { it.id } }
    Column(modifier = Modifier.padding(top = du(topPad))) {
        TvSectionTitle(title)
        Spacer(
            modifier = Modifier.height(
                du(TvHomeSpec.SECTION_TITLE_GAP - glowPadU)
            )
        )
        LazyRow(
            state = rowState,
            modifier = Modifier
                .fillMaxWidth()
                // Start only: the viewport begins at the
                // content-start line and bleeds to the
                // window's right edge, exactly as the
                // hero-fix mockup draws its rows (posters
                // run off the right rim; only the left
                // start is framed).
                .padding(
                    start = du(
                        TvHomeSpec.SECTION_TITLE_PAD_L - glowPadU
                    ) + safeH
                )
                .onSizeChanged { viewportW = it.width },
            contentPadding = PaddingValues(
                start = du(glowPadU),
                top = du(glowPadU),
                end = du(glowPadU)
            ),
            horizontalArrangement = Arrangement.spacedBy(
                du(
                    TvHomeSpec.POSTER_GAP +
                        if (glowRoom) 6f else 0f
                )
            )
        ) {
            itemsIndexed(distinctItems, key = { _, it -> "home-${it.id}" }, contentType = { _, _ -> "poster" }) { index, media ->
                val cardTarget = remember(media.id) { FocusGate() }
                LaunchedEffect(cardTarget) { onPosterGate(media.id, cardTarget) }
                // 1.22.15 (row 129): if this poster is the
                // page host's last-focused gate but its row
                // has scrolled out of the column's composition,
                // its restore — run in the PAGE scope, which
                // outlives the disposed row (the old row-scope
                // launch was cancelled with the row) — scrolls
                // the COLUMN to this row's slot, then the row
                // to this poster, then claims it, so Right
                // from the rail returns to THIS poster, never
                // the row above. The claim only lands while
                // the viewer is still waiting on the same rail
                // item (generation unchanged): driving the
                // rail on cancels the steal. When focus is
                // elsewhere in the page, the host's claim loop
                // owns the landing instead.
                // Restore generation/cancel guard
                // (P1-3): a newer invocation cancels
                // this card's previous restore outright.
                val restoreGeneration = remember(cardTarget) {
                    intArrayOf(0)
                }
                val restoreJob = remember(cardTarget) {
                    arrayOfNulls<kotlinx.coroutines.Job>(1)
                }
                LaunchedEffect(cardTarget, index, columnIndex) {
                    cardTarget.restoreLive = restoreAlive
                    cardTarget.restoreAction = {
                        val generation =
                            ++restoreGeneration[0]
                        restoreJob[0]?.cancel()
                        val coordinator = shellFocus
                        val token = coordinator?.entryToken
                        val origin =
                            coordinator?.entryOrigin
                        val mintedAtMs =
                            coordinator?.tokenMintedAtMs ?: 0L
                        val railGeneration =
                            coordinator?.railFocusGeneration
                        // Scroll road: entry scroll law +
                        // same token + viewer not already
                        // in the page. Focus-nowhere
                        // recovery still scrolls so the
                        // poster composes for the host
                        // ladder.
                        fun scrollAllowed(): Boolean =
                            generation ==
                                restoreGeneration[0] &&
                                (coordinator == null ||
                                    (!coordinator
                                        .activePageHasFocus &&
                                        coordinator.entryToken ==
                                        token &&
                                        token != null &&
                                        origin != null &&
                                        com.xanyme.app.ui.tv
                                            .tvEntryScrollAllowed(
                                                origin,
                                                coordinator
                                                    .railFocused,
                                                coordinator
                                                    .wasCancelledByUserRailInput(
                                                        token
                                                    ),
                                                android.os
                                                    .SystemClock
                                                    .uptimeMillis(),
                                                mintedAtMs,
                                                com.xanyme.app
                                                    .ui.tv
                                                    .TV_HOME_CLAIM_CAP_MS
                                            ) &&
                                        (!coordinator
                                            .railFocused ||
                                            coordinator
                                                .railFocusGeneration ==
                                                railGeneration)))
                        // Claim road (P1-3): still waiting
                        // on the SAME rail item, same
                        // token, not cancelled, and the
                        // arrival deadline still open —
                        // a restore can never land a
                        // seconds-late steal.
                        fun stillWaiting(): Boolean =
                            generation ==
                                restoreGeneration[0] &&
                                (coordinator == null ||
                                    (coordinator.railFocused &&
                                        coordinator
                                            .railFocusGeneration ==
                                            railGeneration &&
                                        coordinator.entryToken ==
                                        token &&
                                        token != null &&
                                        origin != null &&
                                        !coordinator
                                            .wasCancelledByUserRailInput(
                                                token
                                            ) &&
                                        com.xanyme.app.ui.tv
                                            .tvArrivalWindowOpen(
                                                origin,
                                                coordinator
                                                    .railFocused,
                                                android.os
                                                    .SystemClock
                                                    .uptimeMillis(),
                                                mintedAtMs,
                                                com.xanyme.app
                                                    .ui.tv
                                                    .TV_HOME_CLAIM_CAP_MS
                                            )))
                        fun attachBudgetMs(): Long {
                            if (coordinator == null) {
                                return 1_200L
                            }
                            // Inside the claim cap, every
                            // origin and focus state: the
                            // restore scroll starts at
                            // mint, so attach lands inside
                            // the hard deadline or the
                            // fallback/rail already owns
                            // focus — never a late steal.
                            val remaining =
                                com.xanyme.app.ui.tv
                                    .tvClaimHardDeadlineMs(
                                        mintedAtMs,
                                        com.xanyme.app.ui.tv
                                            .TV_HOME_CLAIM_CAP_MS
                                    ) -
                                    android.os.SystemClock
                                        .uptimeMillis()
                            return remaining
                                .coerceAtLeast(0L)
                        }
                        restoreJob[0] =
                            (columnScope ?: scope).launch {
                                if (!scrollAllowed()) {
                                    return@launch
                                }
                                if (columnIndex >= 0) {
                                    runCatching {
                                        columnListState
                                            ?.scrollToItem(
                                                columnIndex
                                            )
                                    }
                                }
                                if (!scrollAllowed()) {
                                    return@launch
                                }
                                runCatching {
                                    rowState.scrollToItem(index)
                                }
                                cardTarget.awaitAttached(
                                    attachBudgetMs()
                                )
                                if (stillWaiting()) {
                                    cardTarget
                                        .tryRequestFocus()
                                }
                            }
                    }
                }
                if (isFirstRow && index == 0) {
                    // Keyed on the gate, not Unit: a data
                    // republish swapping the first card
                    // must re-report its entry gate, or
                    // the host keeps naming the disposed
                    // card's detached gate.
                    LaunchedEffect(cardTarget) {
                        onFirstRowEntry(cardTarget)
                    }
                }
                TvPosterCard(
                    media = media,
                    posterScale = posterScale,
                    index = index,
                    replayKey = title,
                    focusTarget = cardTarget,
                    upTarget = if (isFirstRow) firstRowUpTarget else null,
                    leftTarget = if (index == 0) {
                        LocalTvShellFocus.current?.railGateFor("home")
                    } else {
                        null
                    },
                    rightCancel = index == distinctItems.lastIndex,
                    onFocused = {
                        onFocusGain()
                        // Identity memory (1.22.15): this row +
                        // poster is the place a return restores.
                        onFocusIdentity(rowKey, media.id)
                        if (isFirstRow) onFirstRowEntry(cardTarget)
                        // Centre the focused poster (0.5) —
                        // the row's ONE horizontal scroll
                        // driver (HomeRowBringIntoViewSpec
                        // answers 0), on the short ease-out
                        // tween from the card's live offset,
                        // clamped at the row's ends exactly
                        // as rowFocusScrollOffset always
                        // rested it (Part A2).
                        if (viewportW > 0) {
                            scope.launch {
                                rowState.centreFocusedRowItem(
                                    index, distinctItems.size,
                                    viewportW, cardPx, glowPadPx
                                )
                            }
                        }
                    },
                    onClick = { onOpenDetails(media.id) },
                    onLongClick = { onPosterLongClick(media) }
                )
            }
        }
    }
}

/**
 * One TV poster card (§3.3): the art at 150x225u x the
 * Poster size scale, radius 12u, with the score badge
 * (black-60% pill, radius 4u, gold star 10u, text 9u w700)
 * and the title below (gap 10u, 14u w600 Secondary, 1
 * line). Focus is the foundation's float treatment at
 * 1.06. Long-press opens the poster actions, as shipped.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TvPosterCard(
    media: Media,
    posterScale: Float,
    index: Int,
    replayKey: Any?,
    focusTarget: FocusGate,
    upTarget: FocusGate?,
    leftTarget: FocusGate? = null,
    rightCancel: Boolean = false,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val focusReporter = LocalTvFocusReporter.current
    val w = TvHomeSpec.POSTER_W * posterScale
    val h = TvHomeSpec.POSTER_H * posterScale
    // Card roundness (1.22.8): the Settings pick reaches
    // Home's TV poster cards too (Library/Search cells
    // already read it) — focus ring follows the same shape.
    // du()-scaled like every other TV length here (fresh
    // review): raw dp made the radius grow relative to the
    // card on a sub-540dp-high window.
    val roundnessDp = com.xanyme.app.ui.theme.AppearanceStore.cardRoundnessDp
    val radius = du(roundnessDp.toFloat())
    val artShape = remember(radius) { RoundedCornerShape(radius) }
    val glowColorHex = media.coverImage?.color
    val dynamicPosterOn = com.xanyme.app.ui.theme.AppearanceStore.dynamicPosterColor
    val currentAccent = com.xanyme.app.ui.theme.AccentStore.current.color
    val cardGlowColor = remember(glowColorHex, dynamicPosterOn, currentAccent) {
        com.xanyme.app.ui.theme.heroAccentColor(glowColorHex)
    }
    // Row entrance (1.16.0, Part B): the pack's stagger —
    // first 6 items, 40 ms steps, keyed on the row's title
    // so a re-entered Home replays it.
    Column(
        modifier = Modifier
            .width(du(w))
            .tvEnterStagger(index, "$replayKey:${media.id}")
    ) {
        Box(
            modifier = Modifier
                .size(du(w), du(h))
                .focusGate(focusTarget)
                // Glow order (1.22.21): tvFloatFocus's shadow
                // must sit OUTSIDE the clip — clip-first
                // clipped the glow to the card bounds and it
                // never showed.
                .tvFloatFocus(
                    1.05f, artShape,
                    glowColor = cardGlowColor,
                    glowRing = true
                )
                .clip(artShape)
                .background(TvColors.Surface2)
                .focusLink(
                    upTarget = upTarget,
                    leftTarget = leftTarget,
                    rightCancel = rightCancel
                )
                .combinedClickable(
                    onClick = {
                        // Instant shell stash (see PosterCard).
                        DetailsPartialSeedCache.put(media)
                        onClick()
                    },
                    onLongClick = onLongClick
                )
                .onFocusChanged { state ->
                    if (state.isFocused) {
                        focusReporter?.invoke(focusTarget)
                        onFocused()
                    }
                }
        ) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val artWpx = with(density) { du(w).roundToPx() }
            val (decodeW, decodeH) = remember(artWpx) { posterDecodeBucket(artWpx) }
            val artUrls = remember(media.id, media.bannerImage) {
                listOf(media.coverUrl(), media.bannerImage)
            }
            val titleText = remember(media.id) { media.titleText() }
            ArtImageWithFallback(
                urls = artUrls,
                title = titleText,
                decodeWidthPx = decodeW,
                decodeHeightPx = decodeH,
                modifier = Modifier.fillMaxSize(),
                placeholderBackground = TvColors.Surface2,
                placeholderText = TvColors.Secondary,
                placeholderFontSize = su(13f),
                imageModifier = { loaded ->
                    Modifier.tvImageReveal(loaded)
                }
            )
            val showCardScore = com.xanyme.app.ui.theme.AppearanceStore.cardScore
            val cornerBadge = remember(media.id, showCardScore) {
                val score = if (showCardScore) media.scoreText() else null
                media.cornerBadgeLabel() ?: score?.let { "★ $it" }
            }
            if (cornerBadge != null) {
                val badgeShape = remember { RoundedCornerShape(percent = 50) }
                // Cleaner badge pill (1.23.9): full-pill
                // shape, hairline edge so it separates from
                // bright poster art.
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(du(6f))
                        .clip(badgeShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(
                            1.dp,
                            Color.White.copy(alpha = 0.18f),
                            badgeShape
                        )
                        .padding(horizontal = du(7f), vertical = du(3f)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(du(3f))
                ) {
                    Text(
                        text = cornerBadge,
                        color = Color.White,
                        fontSize = su(TvHomeSpec.BADGE_TEXT),
                        fontWeight = FontWeight.W700,
                        maxLines = 1
                    )
                }
            }
            // Title on poster (Patch F1): same words/size
            // as the row below, over the art.
            if (com.xanyme.app.ui.theme.AppearanceStore
                    .cardStyle ==
                com.xanyme.app.ui.theme.AppearanceStore
                    .CARD_STYLE_ON_POSTER &&
                com.xanyme.app.ui.theme.AppearanceStore.cardTitle
            ) {
                com.xanyme.app.ui.components.CardTitleOverlay(
                    title = media.titleText(),
                    meta = if (com.xanyme.app.ui.theme
                            .AppearanceStore.cardEpisodes &&
                        media.episodes != null
                    ) {
                        "${media.episodes} Ep"
                    } else {
                        null
                    },
                    titleFontSize = su(TvHomeSpec.POSTER_TITLE),
                    metaFontSize = su(TvHomeSpec.POSTER_TITLE),
                    modifier = Modifier.align(Alignment.BottomStart)
                )
            }
        }
        // Card title / episode count (1.22.8): both Settings
        // toggles reach Home's TV cards, mirroring
        // TvMediaPosterCell — title left, "n Ep" right,
        // the row gone entirely when both are off.
        if (com.xanyme.app.ui.theme.AppearanceStore.cardStyle !=
            com.xanyme.app.ui.theme.AppearanceStore
                .CARD_STYLE_ON_POSTER &&
            (com.xanyme.app.ui.theme.AppearanceStore.cardTitle ||
            (com.xanyme.app.ui.theme.AppearanceStore.cardEpisodes &&
                media.episodes != null))
        ) {
            Spacer(
                modifier = Modifier.height(
                    du(
                        // Compact rows (Patch F1): tighter
                        // gap, same text size.
                        if (com.xanyme.app.ui.theme.AppearanceStore
                                .cardStyle ==
                            com.xanyme.app.ui.theme.AppearanceStore
                                .CARD_STYLE_COMPACT
                        ) {
                            TvHomeSpec.POSTER_TITLE_GAP / 2f
                        } else {
                            TvHomeSpec.POSTER_TITLE_GAP
                        }
                    )
                )
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (com.xanyme.app.ui.theme.AppearanceStore.cardTitle) {
                    Text(
                        text = media.titleText(),
                        color = TvColors.Secondary,
                        fontSize = su(TvHomeSpec.POSTER_TITLE),
                        fontWeight = FontWeight.W600,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                // Rating under the title (single-badge
                // discipline); episodes when score is off.
                val rightLabel = if (
                    com.xanyme.app.ui.theme.AppearanceStore.cardScore
                ) {
                    media.scoreText()?.let { "★ $it" }
                } else {
                    null
                } ?: if (
                    com.xanyme.app.ui.theme.AppearanceStore.cardEpisodes &&
                    media.episodes != null
                ) {
                    "${media.episodes} Ep"
                } else {
                    null
                }
                if (rightLabel != null) {
                    Text(
                        text = rightLabel,
                        color = TvColors.Tertiary,
                        fontSize = su(TvHomeSpec.POSTER_TITLE),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * The Continue Watching row (§3.3, decision 8): landscape
 * cards 300x176u, radius 10u, focus 1.05, the 5u progress
 * bar pinned to the card's base (track black 55%, fill =
 * the accent — white by default). Title (15u w700) and the
 * "E n · time left" sub (13u Secondary) sit BELOW the
 * card (C-B2), never on the art. Resume behaviour is the
 * shipped one: a tap opens Details.
 */
@Composable
private fun TvContinueWatchingRow(
    items: List<Pair<Media, CwEntry>>,
    cwTracker: String? = null,
    isFirstRow: Boolean,
    firstRowUpTarget: FocusGate,
    onFirstRowEntry: (FocusGate) -> Unit,
    onFocusGain: () -> Unit,
    onOpenDetails: (Int) -> Unit,
    onPosterLongClick: (Media) -> Unit,
    // 1.17.10: every composed card reports its counted
    // gate up, so the screen can name the remembered
    // poster's gate as the page host's preferred target.
    onPosterGate: (Int, FocusGate) -> Unit = { _, _ -> },
    // 1.17.9: the remembered (return) poster's index in
    // this row, or -1 — see TvPosterRow's copy.
    restoreFocusIndex: Int = -1,
    // 1.22.15 (row 129): identity + column slot + the
    // column's state/scope — see TvPosterRow's copy.
    rowKey: String = "",
    columnIndex: Int = -1,
    columnListState: LazyListState? = null,
    columnScope: kotlinx.coroutines.CoroutineScope? = null,
    restoreAlive: () -> Boolean = { true },
    onFocusIdentity: (String, Int) -> Unit = { _, _ -> }
) {
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val shellFocus = LocalTvShellFocus.current
    // Entry scroll guard (P1-3): no row yank while
    // the viewer drives the rail; keyed on the entry
    // token so an explicit Right re-runs it.
    LaunchedEffect(
        restoreFocusIndex, shellFocus?.entryToken
    ) {
        val coordinator = shellFocus
        val scrollAllowed = coordinator == null ||
            com.xanyme.app.ui.tv.tvEntryScrollAllowed(
                coordinator.entryOrigin,
                coordinator.railFocused,
                coordinator.wasCancelledByUserRailInput(
                    coordinator.entryToken
                ),
                android.os.SystemClock.uptimeMillis(),
                coordinator.tokenMintedAtMs,
                com.xanyme.app.ui.tv.TV_HOME_CLAIM_CAP_MS
            )
        if (restoreFocusIndex > 0 && scrollAllowed) {
            runCatching { rowState.scrollToItem(restoreFocusIndex) }
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    var viewportW by remember { mutableStateOf(0) }
    // 1.17.1 (Defect 1): safe-frame insets under the design
    // pads, as on the poster rows.
    val safeH = LocalTvSafeFrame.current.insetHDp.dp
    // Hoisted: du() is @Composable, the onFocused lambda is not.
    val cwCardPx = with(density) { du(TvHomeSpec.CW_W).roundToPx() }
    // The first-row gap applies here too (see TvPosterRow /
    // TvHomeSpec): FIRST_ROW_TOP_PAD under the hero when
    // Continue Watching leads the list.
    val topPad = if (isFirstRow) TvHomeSpec.FIRST_ROW_TOP_PAD else TvHomeSpec.ROW_TOP_PAD
    // Glow room (Patch E): as TvPosterRow — title gap
    // becomes top content padding, container start
    // widens by the room given back, gap widens; poster,
    // title and section height keep their places. Both
    // toggles off is the shipped geometry exactly.
    val glowRoom =
        com.xanyme.app.ui.theme.AppearanceStore.glowRoom
    val glowPadU = if (glowRoom) 14f else 0f
    val glowPadPx = with(density) { du(glowPadU).roundToPx() }
    // 1.23.13 scroll fix: same distinct memo the
    // poster rows already have; the CW row rebuilt
    // the distinct list on every recomposition.
    val distinctCwItems = remember(items) {
        items.distinctBy { it.first.id }
    }
    Column(modifier = Modifier.padding(top = du(topPad))) {
        TvSectionTitle("Continue Watching")
        Spacer(
            modifier = Modifier.height(
                du(TvHomeSpec.SECTION_TITLE_GAP - glowPadU)
            )
        )
        LazyRow(
            state = rowState,
            modifier = Modifier
                .fillMaxWidth()
                // Start only — the right edge bleeds to
                // the window's rim, as in the mockup (see
                // TvPosterRow).
                .padding(
                    start = du(
                        TvHomeSpec.SECTION_TITLE_PAD_L - glowPadU
                    ) + safeH
                )
                .onSizeChanged { viewportW = it.width },
            contentPadding = PaddingValues(
                start = du(glowPadU),
                top = du(glowPadU),
                end = du(glowPadU)
            ),
            horizontalArrangement = Arrangement.spacedBy(
                du(
                    TvHomeSpec.CW_GAP +
                        if (glowRoom) 7f else 0f
                )
            )
        ) {
            itemsIndexed(distinctCwItems, key = { _, it -> "cw-${it.first.id}" }, contentType = { _, _ -> "poster" }) { index, (media, cwEntry) ->
                val cardTarget = remember(media.id) { FocusGate() }
                LaunchedEffect(cardTarget) { onPosterGate(media.id, cardTarget) }
                // 1.22.15 (row 129): column scroll + row
                // scroll + guarded claim from the page scope
                // (see TvPosterRow's copy).
                // Restore generation/cancel guard
                // (P1-3): a newer invocation cancels
                // this card's previous restore outright.
                val restoreGeneration = remember(cardTarget) {
                    intArrayOf(0)
                }
                val restoreJob = remember(cardTarget) {
                    arrayOfNulls<kotlinx.coroutines.Job>(1)
                }
                LaunchedEffect(cardTarget, index, columnIndex) {
                    cardTarget.restoreLive = restoreAlive
                    cardTarget.restoreAction = {
                        val generation =
                            ++restoreGeneration[0]
                        restoreJob[0]?.cancel()
                        val coordinator = shellFocus
                        val token = coordinator?.entryToken
                        val origin =
                            coordinator?.entryOrigin
                        val mintedAtMs =
                            coordinator?.tokenMintedAtMs ?: 0L
                        val railGeneration =
                            coordinator?.railFocusGeneration
                        // Scroll road: entry scroll law +
                        // same token + viewer not already
                        // in the page. Focus-nowhere
                        // recovery still scrolls so the
                        // poster composes for the host
                        // ladder.
                        fun scrollAllowed(): Boolean =
                            generation ==
                                restoreGeneration[0] &&
                                (coordinator == null ||
                                    (!coordinator
                                        .activePageHasFocus &&
                                        coordinator.entryToken ==
                                        token &&
                                        token != null &&
                                        origin != null &&
                                        com.xanyme.app.ui.tv
                                            .tvEntryScrollAllowed(
                                                origin,
                                                coordinator
                                                    .railFocused,
                                                coordinator
                                                    .wasCancelledByUserRailInput(
                                                        token
                                                    ),
                                                android.os
                                                    .SystemClock
                                                    .uptimeMillis(),
                                                mintedAtMs,
                                                com.xanyme.app
                                                    .ui.tv
                                                    .TV_HOME_CLAIM_CAP_MS
                                            ) &&
                                        (!coordinator
                                            .railFocused ||
                                            coordinator
                                                .railFocusGeneration ==
                                                railGeneration)))
                        // Claim road (P1-3): still waiting
                        // on the SAME rail item, same
                        // token, not cancelled, and the
                        // arrival deadline still open —
                        // a restore can never land a
                        // seconds-late steal.
                        fun stillWaiting(): Boolean =
                            generation ==
                                restoreGeneration[0] &&
                                (coordinator == null ||
                                    (coordinator.railFocused &&
                                        coordinator
                                            .railFocusGeneration ==
                                            railGeneration &&
                                        coordinator.entryToken ==
                                        token &&
                                        token != null &&
                                        origin != null &&
                                        !coordinator
                                            .wasCancelledByUserRailInput(
                                                token
                                            ) &&
                                        com.xanyme.app.ui.tv
                                            .tvArrivalWindowOpen(
                                                origin,
                                                coordinator
                                                    .railFocused,
                                                android.os
                                                    .SystemClock
                                                    .uptimeMillis(),
                                                mintedAtMs,
                                                com.xanyme.app
                                                    .ui.tv
                                                    .TV_HOME_CLAIM_CAP_MS
                                            )))
                        fun attachBudgetMs(): Long {
                            if (coordinator == null) {
                                return 1_200L
                            }
                            // Inside the claim cap, every
                            // origin and focus state: the
                            // restore scroll starts at
                            // mint, so attach lands inside
                            // the hard deadline or the
                            // fallback/rail already owns
                            // focus — never a late steal.
                            val remaining =
                                com.xanyme.app.ui.tv
                                    .tvClaimHardDeadlineMs(
                                        mintedAtMs,
                                        com.xanyme.app.ui.tv
                                            .TV_HOME_CLAIM_CAP_MS
                                    ) -
                                    android.os.SystemClock
                                        .uptimeMillis()
                            return remaining
                                .coerceAtLeast(0L)
                        }
                        restoreJob[0] =
                            (columnScope ?: scope).launch {
                                if (!scrollAllowed()) {
                                    return@launch
                                }
                                if (columnIndex >= 0) {
                                    runCatching {
                                        columnListState
                                            ?.scrollToItem(
                                                columnIndex
                                            )
                                    }
                                }
                                if (!scrollAllowed()) {
                                    return@launch
                                }
                                runCatching {
                                    rowState.scrollToItem(index)
                                }
                                cardTarget.awaitAttached(
                                    attachBudgetMs()
                                )
                                if (stillWaiting()) {
                                    cardTarget
                                        .tryRequestFocus()
                                }
                            }
                    }
                }
                if (isFirstRow && index == 0) {
                    // Keyed on the gate, not Unit: a data
                    // republish swapping the first card
                    // must re-report its entry gate, or
                    // the host keeps naming the disposed
                    // card's detached gate.
                    LaunchedEffect(cardTarget) {
                        onFirstRowEntry(cardTarget)
                    }
                }
                TvContinueWatchingCard(
                    media = media,
                    entry = cwEntry,
                    cwTracker = cwTracker,
                    index = index,
                    replayKey = "Continue Watching",
                    focusTarget = cardTarget,
                    upTarget = if (isFirstRow) firstRowUpTarget else null,
                    leftTarget = if (index == 0) {
                        LocalTvShellFocus.current?.railGateFor("home")
                    } else {
                        null
                    },
                    rightCancel = index == distinctCwItems.lastIndex,
                    onFocused = {
                        onFocusGain()
                        // Identity memory (1.22.15): this row +
                        // poster is the place a return restores.
                        onFocusIdentity(rowKey, media.id)
                        if (isFirstRow) onFirstRowEntry(cardTarget)
                        // Centring with the same end clamp
                        // as the poster rows (Part A2), as
                        // the row's one horizontal driver on
                        // the short ease-out tween.
                        if (viewportW > 0) {
                            scope.launch {
                                rowState.centreFocusedRowItem(
                                    index, distinctCwItems.size,
                                    viewportW, cwCardPx, glowPadPx
                                )
                            }
                        }
                    },
                    onClick = { onOpenDetails(media.id) },
                    onLongClick = { onPosterLongClick(media) }
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TvContinueWatchingCard(
    media: Media,
    entry: CwEntry,
    cwTracker: String? = null,
    index: Int,
    replayKey: Any?,
    focusTarget: FocusGate,
    upTarget: FocusGate?,
    leftTarget: FocusGate? = null,
    rightCancel: Boolean = false,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val focusReporter = LocalTvFocusReporter.current
    val roundnessDp = com.xanyme.app.ui.theme.AppearanceStore.cardRoundnessDp
    val cwRadius = du(roundnessDp.toFloat())
    val artShape = remember(cwRadius) { RoundedCornerShape(cwRadius) }
    val glowColorHex = media.coverImage?.color
    val dynamicPosterOn = com.xanyme.app.ui.theme.AppearanceStore.dynamicPosterColor
    val currentAccent = com.xanyme.app.ui.theme.AccentStore.current.color
    val cardGlowColor = remember(glowColorHex, dynamicPosterOn, currentAccent) {
        com.xanyme.app.ui.theme.heroAccentColor(glowColorHex)
    }
    val exact = entry.progress
    val fraction = remember(exact?.positionMs, exact?.durationMs) {
        if (exact != null && exact.durationMs > 0) {
            (exact.positionMs.toFloat() / exact.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    }
    val artUrls = remember(media.id, media.bannerImage) {
        listOf(media.bannerImage, media.coverUrl())
    }
    val titleText = remember(media.id) { media.titleText() }
    val placeholderKey = remember(media.id) { posterPlaceholderCacheKey(media.coverUrl()) }
    // Row entrance (1.16.0, Part B): the pack's stagger, as
    // on the poster cards.
    Column(
        modifier = Modifier
            .width(du(TvHomeSpec.CW_W))
            .tvEnterStagger(index, "$replayKey:${media.id}")
    ) {
        Box(
            modifier = Modifier
                .size(du(TvHomeSpec.CW_W), du(TvHomeSpec.CW_H))
                .focusGate(focusTarget)
                // Glow order (1.22.21): tvFloatFocus's shadow
                // must sit OUTSIDE the clip — clip-first
                // clipped the glow to the card bounds and it
                // never showed.
                .tvFloatFocus(
                    1.05f, artShape,
                    glowColor = cardGlowColor,
                    glowRing = true
                )
                .clip(artShape)
                .background(TvColors.Surface2)
                .focusLink(
                    upTarget = upTarget,
                    leftTarget = leftTarget,
                    rightCancel = rightCancel
                )
                .combinedClickable(
                    onClick = {
                        // Instant shell stash (see PosterCard).
                        DetailsPartialSeedCache.put(media)
                        onClick()
                    },
                    onLongClick = onLongClick
                )
                .onFocusChanged { state ->
                    if (state.isFocused) {
                        focusReporter?.invoke(focusTarget)
                        onFocused()
                    }
                }
        ) {
            // Banner -> cover -> title placeholder, capped at
            // 480x270 (4x less decode/RAM than 960x540 per card).
            ArtImageWithFallback(
                urls = artUrls,
                title = titleText,
                decodeWidthPx = 480,
                decodeHeightPx = 270,
                modifier = Modifier.fillMaxSize(),
                placeholderBackground = TvColors.Surface2,
                placeholderText = TvColors.Secondary,
                placeholderCacheKey = placeholderKey,
                placeholderFontSize = su(14f),
                imageModifier = { loaded ->
                    Modifier.tvImageReveal(loaded)
                }
            )
            // The progress bar (§3.3): 5u high, pinned to
            // the card's base; track black 55%, fill the
            // accent.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(du(TvHomeSpec.CW_PROGRESS_H))
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .background(AccentStore.current.color)
                )
            }
        }
        if (com.xanyme.app.ui.theme.AppearanceStore.cardTitle) {
        Spacer(modifier = Modifier.height(du(TvHomeSpec.CW_TITLE_GAP)))
        Text(
            text = media.titleText(),
            color = TvColors.Text,
            fontSize = su(TvHomeSpec.CW_TITLE),
            fontWeight = FontWeight.W700,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        }
        Text(
            text = cwCardLabel(entry, cwTracker, tv = true),
            color = TvColors.Secondary,
            fontSize = su(TvHomeSpec.CW_SUB),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * A skeleton row at the new frame's geometry, while its
 * list is in flight: the real section title + shimmering
 * card skeletons. Never focusable.
 */
@Composable
private fun TvRowError(title: String, onRetry: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier = Modifier.padding(horizontal = du(28f), vertical = du(10f))) {
        Text(title, color = TvColors.Text, fontSize = su(18f), fontWeight = FontWeight.Bold)
        Text(
            "Couldn't load this row. Check the connection and try again.",
            color = TvColors.Secondary,
            fontSize = su(14f),
            modifier = Modifier.padding(top = du(4f))
        )
        Box(
            modifier = Modifier
                .padding(top = du(10f))
                // Cleaner pill (1.23.9), same size/focus.
                .clip(RoundedCornerShape(percent = 50))
                .background(
                    if (focused) TvColors.Text else TvColors.Text.copy(alpha = 0.14f)
                )
                .onFocusChanged { focused = it.isFocused }
                .clickable { onRetry() }
                .padding(horizontal = du(22f), vertical = du(10f))
        ) {
            Text(
                "Retry",
                color = if (focused) TvColors.Bg else TvColors.Text,
                fontSize = su(15f),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun TvSkeletonRow(
    title: String,
    posterScale: Float,
    landscape: Boolean,
    firstRow: Boolean = false
) {
    val cardW = if (landscape) TvHomeSpec.CW_W else TvHomeSpec.POSTER_W * posterScale
    val cardH = if (landscape) TvHomeSpec.CW_H else TvHomeSpec.POSTER_H * posterScale
    val radius = if (landscape) TvHomeSpec.CW_RADIUS else TvHomeSpec.POSTER_RADIUS
    // A skeleton standing in the first row's place keeps
    // the first row's top pad, so the frame doesn't jump
    // when the real row lands (see TvHomeSpec's gap split).
    val topPad = if (firstRow) TvHomeSpec.FIRST_ROW_TOP_PAD else TvHomeSpec.ROW_TOP_PAD
    Column(modifier = Modifier.padding(top = du(topPad))) {
        TvSectionTitle(title)
        Spacer(modifier = Modifier.height(du(TvHomeSpec.SECTION_TITLE_GAP)))
        Row(
            // 1.17.2: the skeleton stands inside the same
            // clipped container as the real rows (start at
            // the content-start line, bleeding to the
            // window's right edge) so the loading face and
            // the landed rows share one geometry.
            modifier = Modifier
                .padding(
                    start = du(TvHomeSpec.SECTION_TITLE_PAD_L) +
                        LocalTvSafeFrame.current.insetHDp.dp
                )
                .clipToBounds(),
            horizontalArrangement = Arrangement.spacedBy(du(TvHomeSpec.POSTER_GAP))
        ) {
            repeat(5) { index ->
                Box(
                    modifier = Modifier
                        .size(du(cardW), du(cardH))
                        .clip(RoundedCornerShape(du(radius)))
                        .background(TvColors.Text.copy(alpha = 0.07f))
                        .tvHomeShimmer(delayMillis = index * 90)
                )
            }
        }
    }
}

/**
 * The loading face (kept, adapted to the new geometry):
 * the header skeleton, the branded lockup centred in the
 * hero box's place, and the first row's skeleton, on the
 * flat background. The lockup pulses (1.8 s) above a
 * sweeping bar; the face lifts by crossfade (see
 * TvHomeScreen for the timing rule).
 */
@Composable
fun TvHomeLoading(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.background(TvColors.Bg)) {
        // D2 (1.16.0): the skeleton hero stands at the same
        // height as the real hero (see TvHomeScreen) — no
        // content-box fraction here either. 1.17.2: the
        // basis is the WINDOW height, like the real hero's.
        // 1.17.3: measured at THIS root, exactly like the
        // real hero's (see TvHomeScreen) — a fraction of
        // the measured window, never a provided value.
        val heroH = maxHeight * TvHomeSpec.HERO_HEIGHT_FRACTION
        Column(modifier = Modifier.fillMaxSize()) {
            // The hero skeleton with the lockup centred
            // (1.17.0: full-bleed like the hero itself — no
            // header row above it, no card, no pads).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroH)
                    .background(TvColors.Surface2),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Patch D: pulse/bar loops exist only in
                    // On; Reduced/Off rest static (no clock
                    // runs on the 2 GB box then).
                    val loopOn = com.xanyme.app.ui.theme
                        .MotionPolicy.loopAllowed(
                            com.xanyme.app.ui.theme.XMotion.mode
                        )
                    if (loopOn) {
                        val pulse = rememberInfiniteTransition(label = "lockupPulse")
                        val pulseScale by pulse.animateFloat(
                            initialValue = 1f,
                            targetValue = 1.05f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(1800, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "pulseScale"
                        )
                        val pulseAlpha by pulse.animateFloat(
                            initialValue = 0.92f,
                            targetValue = 1f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(1800, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "pulseAlpha"
                        )
                        Image(
                            painter = painterResource(R.drawable.splash_mark),
                            contentDescription = null,
                            modifier = Modifier
                                .size(du(72f))
                                .graphicsLayer {
                                    scaleX = pulseScale
                                    scaleY = pulseScale
                                    alpha = pulseAlpha
                                }
                        )
                    } else {
                        Image(
                            painter = painterResource(R.drawable.splash_mark),
                            contentDescription = null,
                            modifier = Modifier.size(du(72f))
                        )
                    }
                    Spacer(modifier = Modifier.height(du(24f)))
                    val trackW = du(240f)
                    var trackPx by remember { mutableStateOf(0) }
                    Box(
                        modifier = Modifier
                            .width(trackW)
                            .height(du(4f))
                            .onSizeChanged { trackPx = it.width }
                            .clip(CircleShape)
                            .background(TvColors.Text.copy(alpha = 0.07f))
                    ) {
                        if (loopOn) {
                            val bar = rememberInfiniteTransition(label = "lockupBar")
                            val barT by bar.animateFloat(
                                initialValue = 0f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(1300, easing = CubicBezierEasing(0.5f, 0f, 0.3f, 1f))
                                ),
                                label = "barT"
                            )
                            val segmentPx = trackPx * 0.38f
                            Box(
                                modifier = Modifier
                                    .width(trackW * 0.38f)
                                    .fillMaxHeight()
                                    .offset {
                                        IntOffset(
                                            (segmentPx * (-1.10f + 4.00f * barT)).roundToInt(),
                                            0
                                        )
                                    }
                                    .clip(CircleShape)
                                    .background(TvColors.Text.copy(alpha = 0.35f))
                            )
                        } else {
                            // Still segment, centred: loading
                            // reads, nothing moves.
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .width(trackW * 0.38f)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(TvColors.Text.copy(alpha = 0.35f))
                            )
                        }
                    }
                }
            }
            TvSkeletonRow(title = "Top Airing", posterScale = 1f, landscape = false)
        }
    }
}

/**
 * The shimmer (kept): a 220%-wide white gradient
 * (7% → 16% → 7%) sliding across the element in 1.4 s,
 * linear, with an optional per-item stagger.
 */
@Composable
private fun Modifier.tvHomeShimmer(delayMillis: Int = 0): Modifier =
    // Patch D: one shimmer system — On only, static in
    // Reduced/Off (no loop on the 2 GB box then).
    motionShimmer(delayMs = delayMillis)

/**
 * Full Bleed backdrop (plan Step 4, direction A): the hero show's
 * artwork is the screen's base layer — it fills the whole screen and
 * is cropped ONLY by the screen edges. Requested at 1280x720 (the
 * AniList banner's real resolution class), not a thumbnail, so the
 * art reads as art; crossfaded when the focused show changes.
 * Scrims (left, bottom, and a top band under the nav) guarantee
 * text always sits on a scrim, never on raw art.
 *
 * 1.14.0 (spec §3): the UNIFORM veil layer is GONE from here —
 * the bright-art wash is band-scoped now and lives in TvHero,
 * which reads the same HomeBackdropState.veilTarget this
 * function still measures and publishes (the measurement and
 * the publication are unchanged; only the layer moved). The
 * text-column floor (1.13.3) is deleted with it — its zone
 * was re-derived to y 15–51% and its floor layer no longer
 * exists (BackdropVeil's column functions are deleted).
 * What stays here is the art (BackdropArtwork) + the two
 * scrims, exactly as shipped.
 */
@Composable
fun FullBleedBackdrop(media: Media?) {
    val context = LocalContext.current
    val url = media?.bannerImage ?: media?.coverUrl()
    // The adaptive veil (bright-art wash fix, post-1.3.0 — see
    // BackdropVeil for the full reasoning): the 1.2.1 scrim caps
    // were tuned on dark art, so a bright banner (the owner's
    // daytime-sky photo) floods the screen and thins the white
    // hero text. The hero bitmap's text-zone luma is measured
    // once per URL (a 48x27 Coil request through the same
    // loader — disk-cache served, cached per URL) and the veil
    // answers in proportion: 0 for dark art, so the proven
    // at-rest screen is pixel-identical, up to 0.50 for a white
    // banner. The target is published to HomeBackdropState so
    // TvHero (its band-scoped veil layer) and MainActivity
    // (the TopBar's scrim peak) read the same signal. A failed
    // measurement leaves the veil at 0 — the proven screen.
    var veilTarget by remember { mutableStateOf(0f) }
    LaunchedEffect(url) {
        val target = if (url == null) {
            0f
        } else {
            withContext(Dispatchers.Default) {
                com.xanyme.app.ui.components.BackdropVeil
                    .measureTextZoneLuma(context, url)
                    ?.let { com.xanyme.app.ui.components.BackdropVeil.veilFor(it) }
                    ?: 0f
            }
        }
        veilTarget = target
        com.xanyme.app.ui.components.HomeBackdropState.veilTarget = target
    }
    Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
        // The artwork itself (banner crop-fill, or the portrait
        // treatment for cover-only shows) lives in BackdropArtwork
        // (1.7.0 shape rule — see its KDoc); the scrims below
        // are unchanged and sit over either shape.
        BackdropArtwork(media = media)
        // Left scrim: the hero text lives low-left. THE CAPS ARE
        // SET BY SURVIVAL ARITHMETIC, not by eye (post-1.2.0
        // investigation, owner's "Find full bleed" photo): scrims
        // over one backdrop MULTIPLY. At the shipped 1.2.0 caps
        // (left 0.74 × vertical-top 0.18 × TopBar 0.55) the
        // top-left corner kept (0.26)(0.82)(0.45) ≈ 10% of the
        // art's brightness and the bottom-left ≈ 15% — the hero
        // gate's own CI render measured g=23 and g=34 of a 220
        // source (10% / 15%), matching the product to the point.
        // On a solid 220 test colour that still classifies as
        // "art family"; on a real photographic banner, whose edge
        // regions sit at 40–120 brightness, 10–15% survival lands
        // at 4–18 — black on the TV. The layout was never the
        // remaining fault; the art was being multiplied away.
        // Caps now: left 0.45, so the worst corner (with the
        // TopBar's 0.35) keeps ≈ (0.55)(0.65) ≈ 36% and the
        // bottom-left ≈ (0.55)(0.75) ≈ 41% — photographic art
        // stays VISIBLE at every edge, and the white hero type
        // (48sp bold, over the scrim's strongest zone) keeps its
        // legibility scrim where the text actually sits.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.45f to Color.Black.copy(alpha = 0.16f),
                            1f to Color.Transparent
                        )
                    )
                )
        )
        // Bottom scrim (behind the rows): darkens for row
        // readability but capped at 0.25 (was 0.42 — see the
        // survival note above). There is deliberately NO top stop
        // here any more: the top bar carries the one nav scrim
        // (0.35→0), and a second top gradient only multiplies
        // the top corners toward black.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.25f)
                        )
                    )
                )
        )
    }
}

/**
 * The backdrop's artwork layer (extracted from [FullBleedBackdrop]
 * in 1.7.0 so the shape rule below is composable — and gateable —
 * on its own, without the veil/scrims that sit over it).
 *
 * SHAPE RULE (owner, 1.7.0): the treatment follows the SHAPE of
 * the art the show actually has.
 *  - Wide banner art ([Media.bannerImage] present): sharp
 *    full-bleed crop-fill, exactly as shipped since 1.1.4. The
 *    Crossfade MUST carry fillMaxSize itself (1.1.4, measured —
 *    see HeroBackdropProofTest): a modifier-less Crossfade sizes
 *    to its content, and its content is an AsyncImage whose
 *    request size is 1280x720 — so the whole backdrop, image
 *    included, was laid out at 1280x720 in the top-left of a
 *    1920x1080 screen and the canvas showed below it. With the
 *    Crossfade pinned to the full screen (and the image wrapped
 *    in a full-size Box), the art is cropped only by the screen
 *    edges, as designed.
 *  - Portrait-only art (no banner, only a cover): the cover is
 *    NEVER crop-filled — crop-filling a 2:3 poster to 16:9 blows
 *    a face up across the whole TV. Instead the SAME cover,
 *    blurred and darkened at bitmap level ([blurredDarkenedBitmap]),
 *    fills the whole backdrop, and the sharp cover sits over it
 *    at its natural aspect (ContentScale.Fit — no crop on either
 *    axis), centred, at 85% of the backdrop height.
 * The Crossfade behaviour is the shipped one for both shapes
 * (420 ms on the target URL — 1.14.0, spec §3: the hero's
 * 400 ms veil tween and the art's 420 ms crossfade step
 * together, so the veil never leads the art).
 */
@Composable
internal fun BackdropArtwork(media: Media?) {
    val bannerUrl = media?.bannerImage
    val coverUrl = media?.coverUrl()
    val targetUrl = bannerUrl ?: coverUrl
    // Portrait-only: a cover with no banner behind it. Decided
    // from the media (not the crossfading URL) so the treatment
    // cannot flip mid-fade.
    val portraitOnly = bannerUrl == null && coverUrl != null
    androidx.compose.animation.Crossfade(
        targetState = targetUrl,
        modifier = Modifier.fillMaxSize(),
        animationSpec = com.xanyme.app.ui.theme.XMotion.enter(com.xanyme.app.ui.theme.MotionPolicy.HERO_MS),
        label = "fullBleedBackdrop"
    ) { target ->
        Box(modifier = Modifier.fillMaxSize()) {
            if (target != null) {
                // Fallback chain + INEXACT capped decode
                // (1.22.15, row 123): banner -> cover (wide)
                // or cover -> banner (portrait), then the
                // title over the backdrop's own base colour —
                // never a silent blank. Placeholder bg is
                // transparent so the blurred fill / base and
                // scrims keep their shipped look.
                if (portraitOnly) {
                    BlurredCoverFill(url = target)
                    ArtImageWithFallback(
                        urls = listOf(coverUrl, bannerUrl),
                        title = media?.titleText() ?: "",
                        decodeWidthPx = 720,
                        decodeHeightPx = 1080,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxHeight(0.85f)
                            .fillMaxWidth(),
                        // Fit, never Crop: the sharp cover keeps
                        // its intrinsic aspect whole.
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.Center,
                        placeholderBackground = Color.Transparent,
                        placeholderText = TextSecondary,
                        placeholderCacheKey =
                            posterPlaceholderCacheKey(coverUrl)
                    )
                } else {
                    ArtImageWithFallback(
                        urls = listOf(bannerUrl, coverUrl),
                        title = media?.titleText() ?: "",
                        decodeWidthPx = 1280,
                        decodeHeightPx = 720,
                        modifier = Modifier.fillMaxSize(),
                        placeholderBackground = Color.Transparent,
                        placeholderText = TextSecondary,
                        placeholderCacheKey =
                            posterPlaceholderCacheKey(coverUrl)
                    )
                }
            }
        }
    }
}
/**
 * The portrait backdrop's fill layer: the cover itself, blurred
 * and darkened, crop-filled over the whole backdrop BEHIND the
 * sharp cover (see [BackdropArtwork]). The bitmap is produced
 * off the main thread by [loadBlurredBackdropBitmap]; until it
 * lands, the backdrop's own BackgroundDark base shows — a brief
 * dark frame on a focus change, never a crop-filled face.
 */
@Composable
private fun BlurredCoverFill(url: String) {
    val context = LocalContext.current
    var blurred by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(url) {
        blurred = withContext(Dispatchers.Default) {
            loadBlurredBackdropBitmap(context, url)
        }
    }
    val bmp = blurred
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Loads [url] through the app's own Coil loader (software
 *  bitmap, modest size — the fill is blurred anyway) and returns
 *  its blurred/darkened form, or null on any failure (the caller
 *  then simply shows the dark base under the sharp cover). */
private suspend fun loadBlurredBackdropBitmap(
    context: android.content.Context,
    url: String
): android.graphics.Bitmap? {
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(480, 720)
        // INEXACT (1.22.15): the cover source is ~460x650;
        // EXACT upscale-decoded it for a blurred fill.
        .precision(Precision.INEXACT)
        .memoryCacheKey("$url@480x720")
        .allowHardware(false)
        .build()
    val result = try {
        coil.Coil.imageLoader(context).execute(request)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return null
    }
    val source = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
        ?: return null
    return blurredDarkenedBitmap(source)
}

/**
 * Bitmap-level blur + darken for the portrait backdrop fill —
 * the API-26-safe route: the box is Android 11 (API 30) and
 * minSdk is 26, so RenderEffect / createBlurEffect (API 31+)
 * does not exist there. Downscaling the bitmap hard (to 1/16 in
 * each dimension, bilinear) and upscaling it back is a cheap box
 * blur: every output pixel averages a ~16x16 source block, which
 * is all a background fill needs. A 45%-alpha black pass then
 * darkens it, so the fill reads as atmosphere behind the sharp
 * cover and under the (unchanged) BackdropVeil scrims, never as
 * a second picture. The source bitmap is Coil's and is NOT
 * recycled or mutated; the returned bitmap is a fresh one.
 */
internal fun blurredDarkenedBitmap(source: android.graphics.Bitmap): android.graphics.Bitmap {
    val divisor = 16
    val smallW = (source.width / divisor).coerceAtLeast(1)
    val smallH = (source.height / divisor).coerceAtLeast(1)
    val small = android.graphics.Bitmap.createScaledBitmap(source, smallW, smallH, true)
    val up = android.graphics.Bitmap.createScaledBitmap(small, source.width, source.height, true)
    if (small !== source && small !== up) small.recycle()
    val out = if (up.isMutable) {
        up
    } else {
        up.copy(android.graphics.Bitmap.Config.ARGB_8888, true) ?: up
    }
    if (out !== up) up.recycle()
    android.graphics.Canvas(out).drawColor(android.graphics.Color.argb(115, 0, 0, 0))
    return out
}

/**
 * The facts line (1.14.0, spec §3.2): "★ 8.4 · 2024 ·
 * 24 episodes · Action, Adventure, Fantasy" — the
 * separator is the middot and the count reads
 * "episodes". The hero's AnnotatedString
 * ([heroMetaAnnotated]) carries the same facts
 * restyled; the phone banner reads this string.
 */
private fun mediaMetaLine(media: Media): String = listOfNotNull(
    media.scoreText()?.let { "★ $it" },
    media.seasonYear?.toString(),
    media.episodes?.let { "$it episodes" },
    // Genres ONCE (1.22.7, row 68): chips carry them; the meta
    // line only names them when chips are switched off.
    if (com.xanyme.app.ui.theme.AppearanceStore.heroChips) {
        null
    } else {
        media.genres?.take(3)?.joinToString(", ")
    }
).joinToString(" · ")

/**
 * The phone hero (1.11.0, mobile beauty pass), verbatim:
 * composed FOR portrait instead of carrying the TV
 * banner's shape at a smaller size. A tall art block
 * (340dp) melting into the page background, content
 * bottom-anchored on the 16dp text line — FEATURED
 * eyebrow, the title at phone scale, one meta line, a
 * two-line synopsis, and the two settled pills (Play
 * filled, More Info outline). The top of the art
 * carries a light scrim for the phone top bar
 * (MainActivity overlays the wordmark on the hero;
 * the old Settings gear there was removed in 1.18.3). 1.12.0: Home's phone branch pages this
 * banner over the whole trending list — swipe to change
 * it by hand, or it advances by itself every 7 seconds
 * — and the button row trails the page dots
 * (mobile-pass design) so the reader can see where
 * they are in the set. HeroBanner's only caller is
 * Home's phone branch; the TV hero is TvHero.
 */
@Composable
fun HeroBanner(
    media: Media,
    isTv: Boolean,
    onPlay: () -> Unit,
    onMoreInfo: () -> Unit,
    pageCount: Int = 1,
    currentPage: Int = 0,
    inList: Boolean = false,
    onToggleList: (() -> Unit)? = null,
    onPrev: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    onDot: ((Int) -> Unit)? = null,
    onBrowseGenre: (String) -> Unit = {},
    onTouchingChanged: (Boolean) -> Unit = {}
) {
    // TV hero behaviour copied to mobile (1.22.1, owner:
    // "TV hero does it better"): backdrop + copy swap through
    // TvHeroStage (700ms art crossfade, text rises/fades with
    // 160ms lag); brand, buttons and dots are STATIC siblings
    // outside the stage — they never slide/ghost with the
    // slide change. Swipe left/right changes the slide.
    // Premium swipe (1.22.2): art+copy follow the finger at
    // 35% (damped), spring back on release; past threshold
    // the slide changes and the offset springs home. Buttons
    // and dots are siblings, so they never move. Transform
    // only — cheap on low devices; reduced motion = no follow.
    // Disposal (scroll-away / tab leave) while touching
    // never delivers pressed=false; reset the hoisted
    // flag here or auto-advance pauses forever (P1).
    DisposableEffect(Unit) {
        onDispose { onTouchingChanged(false) }
    }
    val dragOffset = remember { Animatable(0f) }
    val heroScope = rememberCoroutineScope()
    var dragTotal by remember { mutableStateOf(0f) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(560.dp)
            // Premium Spring hero rise on the tab clock.
            .motionIncoming(
                "home-hero", isTv = false, riseDp = 26.dp
            )
            .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            .background(com.xanyme.app.ui.components.Pack.Card)
            // Observe (never consume) finger down/up on
            // the whole hero incl. buttons, so
            // auto-advance pauses while touching.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(
                            androidx.compose.ui.input
                                .pointer.PointerEventPass
                                .Initial
                        )
                        onTouchingChanged(
                            event.changes.any { it.pressed }
                        )
                    }
                }
            }
            .clickable { onMoreInfo() }
            .pointerInput(pageCount, currentPage) {
                detectHorizontalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragTotal += dragAmount
                        if (!TvMotion.reduced) {
                            heroScope.launch {
                                dragOffset.snapTo(dragTotal * 0.35f)
                            }
                        }
                    },
                    onDragEnd = {
                        if (dragTotal < -80f) onNext?.invoke()
                        else if (dragTotal > 80f) onPrev?.invoke()
                        dragTotal = 0f
                        heroScope.launch {
                            if (TvMotion.reduced) {
                                dragOffset.snapTo(0f)
                            } else {
                                dragOffset.animateTo(
                                    0f,
                                    com.xanyme.app.ui.theme.XMotion.springSettle() // row 327: no overshoot
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        dragTotal = 0f
                        heroScope.launch {
                            if (TvMotion.reduced) {
                                dragOffset.snapTo(0f)
                            } else {
                                dragOffset.animateTo(
                                    0f,
                                    com.xanyme.app.ui.theme.XMotion.springSettle() // row 327: no overshoot
                                )
                            }
                        }
                    }
                )
            }
    ) {
        TvHeroStage(
            item = media,
            contentKey = { it.id },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                translationX = dragOffset.value
            },
            backdrop = { stageMedia ->
                // 1.22.55 patch 1: NO art settle scale.
                // The 1.02 -> 1 zoom ran on every Home
                // entry and every hero change over the
                // full-bleed backdrop — with the cold
                // composition dropping frames it read as
                // the page zooming/ghosting. The stage
                // crossfade alone carries the change.
                Box(modifier = Modifier.fillMaxSize()) {
                    // 1.22.17 (owner verdict on 1.22.16):
                    // REVERTED to the previous premium
                    // full-bleed crop look. The Fit-over-blur
                    // treatment made every hero ugly (poster
                    // strip + huge blurred empty area) when
                    // only one poster was faulty. Portrait
                    // cover first, banner fallback, Crop
                    // TopCenter fills the 560dp hero; the
                    // 1.22.15 fallback chain + capped INEXACT
                    // decode stay, so a faulty poster falls
                    // back cover -> banner -> title, never
                    // blank. Settle scale rides the art.
                    Box(modifier = Modifier.fillMaxSize()) {
                        ArtImageWithFallback(
                            urls = listOf(
                                stageMedia.coverUrl(),
                                stageMedia.bannerImage
                            ),
                            // No title placeholder in hero
                            // art (1.23.0 fix-all double-
                            // title ghost); cards keep theirs.
                            title = "",
                            decodeWidthPx = 720,
                            decodeHeightPx = 1080,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            placeholderBackground =
                                com.xanyme.app.ui.components.Pack.Card,
                            placeholderText =
                                com.xanyme.app.ui.components.Pack.Muted,
                            placeholderCacheKey = posterPlaceholderCacheKey(
                                stageMedia.coverUrl()
                            ),
                            placeholderFontSize = 20.sp
                        )
                    }
                    // Premium melt restored (1.22.17):
                    // top scrim for brand, art clear in the
                    // middle, Bg gathers over the title/
                    // chrome zone and melts opaque at the
                    // bottom edge into the page.
                    // Ambient artwork tint (step 4, phone
                    // Aperture-style home): the poster's
                    // own colour washes the lower hero so
                    // art and page melt together. Weak
                    // devices stay matte (no extra layer).
                    if (!com.xanyme.app.ui.theme.DeviceTier.weak) {
                        Box(
                            modifier = Modifier.fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.45f to Color.Transparent,
                                            0.85f to com.xanyme.app.ui
                                                .theme.heroAccentColor(
                                                    stageMedia
                                                        .coverImage
                                                        ?.color
                                                ).copy(alpha = 0.20f),
                                            1f to Color.Transparent
                                        )
                                    )
                                )
                        )
                    }
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0f to Color.Black.copy(alpha = 0.48f),
                                    0.22f to Color.Transparent,
                                    0.55f to Color.Transparent,
                                    0.72f to com.xanyme.app.ui.components.Pack.Bg.copy(alpha = 0.30f),
                                    0.88f to com.xanyme.app.ui.components.Pack.Bg.copy(alpha = 0.60f),
                                    1f to com.xanyme.app.ui.components.Pack.Bg
                                )
                            )
                        )
                    )
                }
            },
            content = { stageMedia ->
                // Hero copy is OPAQUE every frame
                // (1.23.0 fix-all): the old title/meta
                // alpha 0->1 fade ran over the still-
                // crossfading backdrop — text blending
                // by construction, the ghost the owner
                // filmed. No copy alpha, no copy rise;
                // the stage cuts text opaque and only
                // the art crossfades underneath.
                Box(modifier = Modifier.fillMaxSize()) {
                    // Bottom reserve = buttons 54 + bottom 20 +
                    // dots 52 (when paging) + genre chips 44
                    // (when shown) + 26 gap. The fixed 152dp
                    // ignored the chip row and the chips grew
                    // into the meta line (row 68).
                    val heroChipsShown =
                        com.xanyme.app.ui.theme.AppearanceStore.heroChips &&
                            !media.genres.isNullOrEmpty()
                    val heroBottomReserve = 20.dp + 54.dp + 26.dp +
                        (if (pageCount > 1) 52.dp else 0.dp) +
                        (if (heroChipsShown) 44.dp else 0.dp)
                    // Feathered title & action scrim: strong enough
                    // to keep white title/chips/buttons crisp over
                    // bright artwork while staying full-bleed.
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(290.dp + (if (pageCount > 1) 40.dp else 0.dp) + (if (heroChipsShown) 36.dp else 0.dp))
                            .background(Brush.verticalGradient(colorStops = arrayOf(
                                0f to Color.Transparent,
                                0.30f to com.xanyme.app.ui.components.Pack.Bg.copy(alpha = 0.45f),
                                0.62f to com.xanyme.app.ui.components.Pack.Bg.copy(alpha = 0.78f),
                                1f to com.xanyme.app.ui.components.Pack.Bg.copy(alpha = 0.94f)
                            )))
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(
                                start = 20.dp, end = 20.dp,
                                bottom = heroBottomReserve
                            )
                    ) {
                        Text(
                            text = stageMedia.titleText(),
                            color = com.xanyme.app.ui.components.Pack.Text, fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold, lineHeight = 33.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        val info = mediaMetaLine(stageMedia)
                        // ONE meta line only (1.22.2): it
                        // already carries score + genres —
                        // the separate score chip and genre
                        // line duplicated both (owner video).
                        if (info.isNotEmpty()) {
                            Text(
                                info,
                                color = com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.85f),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }
                }
            }
        )
        // Static brand row (never moves with slides).
        Row(
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth()
                .statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(12.dp))
                    .background(AccentStore.current.color),
                contentAlignment = Alignment.Center
            ) {
                Text("X", color = AccentStore.onColor, fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold)
            }
            Text("Xanyme", color = Color.White, fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(start = 8.dp))
        }
        // Static buttons + dots (TV pattern: outside stage).
        Column(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
        ) {
            // Genre chips (1.22.5): tappable -> genre browse.
            // Static sibling like the buttons, so slide
            // changes never ghost them; genres follow media.
            if (com.xanyme.app.ui.theme.AppearanceStore.heroChips &&
                !media.genres.isNullOrEmpty()
            ) {
                // Overflow guard (1.22.5 doubt-review): long
                // genre names scroll sideways instead of
                // pushing chips off the hero, and each chip
                // ellipsizes past a sane width.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 12.dp)
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    media.genres.take(3).forEach { g ->
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(14.dp))
                                .background(com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.18f))
                                .clickable { onBrowseGenre(g) }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                g, color = com.xanyme.app.ui.components.Pack.Text, fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 160.dp)
                            )
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Dynamic poster colour (1.22.11): Play takes
                // the poster's AniList colour when the option
                // is on; off = the picked accent, as shipped.
                val heroAccent = com.xanyme.app.ui.theme
                    .heroAccentColor(media.coverImage?.color)
                Box(
                    modifier = Modifier.weight(1.25f).height(46.dp)
                        .clip(RoundedCornerShape(23.dp))
                        .background(heroAccent)
                        .clickable { onPlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("▶  Play",
                        color = com.xanyme.app.ui.theme.onColorFor(heroAccent),
                        fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, softWrap = false)
                }
                if (onToggleList != null) {
                    Box(
                        modifier = Modifier.weight(1f).height(46.dp)
                            .clip(RoundedCornerShape(23.dp))
                            .background(com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.18f))
                            .clickable { onToggleList() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (inList) "✓ My List" else "+ My List",
                            color = com.xanyme.app.ui.components.Pack.Text, fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1, softWrap = false)
                    }
                }
                Box(
                    modifier = Modifier.weight(1f).height(46.dp)
                        .clip(RoundedCornerShape(23.dp))
                        .background(com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.18f))
                        .clickable { onMoreInfo() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("More Info", color = com.xanyme.app.ui.components.Pack.Text, fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1, softWrap = false)
                }
            }
            if (pageCount > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(14.dp))
                            .background(com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.12f))
                            .clickable { onPrev?.invoke() },
                        contentAlignment = Alignment.Center
                    ) { Text("‹", color = com.xanyme.app.ui.components.Pack.Text, fontSize = 20.sp) }
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val dotStart = (currentPage - 3)
                            .coerceIn(0, maxOf(0, pageCount - 7))
                        val dotEnd = minOf(pageCount, dotStart + 7)
                        for (index in dotStart until dotEnd) {
                            // Premium dots (1.22.2): fixed slot,
                            // width morphs by animated scaleX +
                            // alpha (transform only, no layout).
                            val dotP by animateFloatAsState(
                                targetValue = if (index == currentPage) 1f else 0f,
                                // Patch D hero indicator: spring
                                // On, 80 ms alpha Reduced, snap Off.
                                animationSpec = com.xanyme.app.ui.theme
                                    .XMotion.colorSpring(),
                                label = "heroDotMorph"
                            )
                            // Tap target stays the full fixed
                            // slot; only the visual morphs.
                            Box(
                                modifier = Modifier.width(24.dp).height(24.dp)
                                    .clickable { onDot?.invoke(index) },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().height(8.dp)
                                        .graphicsLayer {
                                            scaleX = if (
                                                com.xanyme.app.ui.theme
                                                    .XMotion.isOn
                                            ) {
                                                0.34f + 0.66f * dotP
                                            } else {
                                                // Reduced/Off: width
                                                // state without travel.
                                                if (index == currentPage) {
                                                    1f
                                                } else {
                                                    0.34f
                                                }
                                            }
                                            alpha = 0.35f + 0.65f * dotP
                                        }
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(AccentStore.current.color)
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(14.dp))
                            .background(com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.12f))
                            .clickable { onNext?.invoke() },
                        contentAlignment = Alignment.Center
                    ) { Text("›", color = com.xanyme.app.ui.components.Pack.Text, fontSize = 20.sp) }
                }
            }
        }
    }
}

/**
 * Continue Watching (1.14.0 — PHONE ONLY): the TV rail
 * is gone with the fixed stage (TvRows owns the TV
 * row now). What stays is the phone's landscape row
 * (1.11.0, mobile beauty pass), verbatim: a 172x97 art
 * card with the progress bar pinned to the art's bottom
 * edge and the words under it (the show's name, then
 * "Episode N • time left"). A tap opens Details and a
 * long press opens the same actions dialog as the
 * poster cards — the doors are the same; only the card
 * shape is the phone's.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ContinueWatchingRow(
    items: List<Pair<Media, CwEntry>>,
    cwTracker: String? = null,
    cardW: androidx.compose.ui.unit.Dp,
    cardH: androidx.compose.ui.unit.Dp,
    sidePad: androidx.compose.ui.unit.Dp,
    onOpen: (Int) -> Unit,
    onPosterFocused: (Media) -> Unit = {},
    onPosterLongClick: (Media) -> Unit = {}
) {
    Column {
        SectionTitle(
            text = "Continue Watching",
            isTv = false,
            modifier = Modifier.padding(start = sidePad, end = sidePad)
        )
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        // Glow room (Patch E, Library pattern): wider gap
        // and top/bottom padding so every card's glow
        // shows whole; the spacer after the row gives the
        // extra height back (homeRowsItems), so the
        // section height does not jump when toggling.
        // Both toggles off is the shipped geometry.
        val glowRoom =
            com.xanyme.app.ui.theme.AppearanceStore.glowRoom
        androidx.compose.foundation.lazy.LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(
                if (glowRoom) 18.dp else 12.dp
            ),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = sidePad, end = sidePad,
                top = if (glowRoom) 22.dp else 16.dp,
                bottom = if (glowRoom) 22.dp else 16.dp
            )
        ) {
            itemsIndexed(items.distinctBy { it.first.id }, key = { _, it -> "cw2-${it.first.id}" }, contentType = { _, _ -> "poster" }) { cwIndex, (m, p) ->
                val cwScale = PosterSizeSetting.scaleFactor(
                    PosterSizeSetting.current(
                        androidx.compose.ui.platform.LocalContext.current
                    )
                )
                val cwShape = RoundedCornerShape(
                    com.xanyme.app.ui.theme.AppearanceStore
                        .cardRoundnessDp.dp
                )
                Column(
                    modifier = Modifier
                        .motionStagger(
                            cwIndex, "cw:${m.id}", isTv = false
                        )
                        .width(232.dp * cwScale)
                ) {
                    Box(
                        modifier = Modifier
                            .width(232.dp * cwScale)
                            .height(130.dp * cwScale)
                            // Card glow + ring (Patch E),
                            // outside the clip below.
                            .cardGlowShadow(
                                cwShape,
                                color = com.xanyme.app.ui.theme
                                    .heroAccentColor(m.coverImage?.color),
                                elevation = 20.dp,
                                alpha = 0.75f
                            )
                            .clip(cwShape)
                            .background(com.xanyme.app.ui.theme.SurfaceFill)
                            .combinedClickable(
                                onClick = {
                                    DetailsPartialSeedCache.put(m)
                                    onOpen(m.id)
                                },
                                onLongClick = { onPosterLongClick(m) }
                            )
                    ) {
                        // Banner -> cover -> title placeholder,
                        // never blank (1.22.15, row 123);
                        // INEXACT decode capped at 688x388 (the
                        // EXACT request upscale-decoded the
                        // banner's ~400px height), row cover
                        // decode as the instant placeholder.
                        ArtImageWithFallback(
                            urls = listOf(m.bannerImage, m.coverUrl()),
                            title = m.titleText(),
                            decodeWidthPx = 688,
                            decodeHeightPx = 388,
                            modifier = Modifier.fillMaxSize(),
                            placeholderBackground =
                                com.xanyme.app.ui.components.Pack.Card,
                            placeholderText =
                                com.xanyme.app.ui.components.Pack.Muted,
                            placeholderCacheKey =
                                posterPlaceholderCacheKey(m.coverUrl())
                        )
                        val exact = p.progress
                        if (exact != null && exact.durationMs > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .background(Color.White.copy(alpha = 0.25f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth((exact.positionMs.toFloat() / exact.durationMs.toFloat()).coerceIn(0f, 1f))
                                        .height(4.dp)
                                        .background(AccentStore.current.color)
                                )
                            }
                        }
                    }
                    if (com.xanyme.app.ui.theme.AppearanceStore.cardTitle) {
                        Text(
                            m.titleText(),
                            color = com.xanyme.app.ui.components.Pack.Text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    Text(
                        cwCardLabel(p, cwTracker, tv = false),
                        color = com.xanyme.app.ui.theme.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}

/**
 * The honest Continue Watching card label. An exact saved
 * position exists only on this device and says so; a
 * tracker-derived next episode names the tracker it came
 * from and claims no position. Pure, so tests pin it.
 */
internal fun cwCardLabel(entry: CwEntry, trackerName: String?, tv: Boolean): String {
    val sep = if (tv) " · " else "  •  "
    return when (entry.kind) {
        CwKind.EXACT_LOCAL -> buildString {
            append(if (tv) "E${entry.episode}" else "Episode ${entry.episode}")
            entry.progress?.let {
                timeLeftText(it.positionMs, it.durationMs)
                    ?.let { left -> append(sep).append(left) }
            }
            append(sep).append("on this device")
        }
        CwKind.UP_NEXT -> buildString {
            append(
                if (tv) "Up next E${entry.episode}"
                else "Up next Episode ${entry.episode}"
            )
            if (trackerName != null) {
                append(sep).append("from ").append(trackerName)
            }
        }
    }
}

/**
 * "12 min left" / "1h 5m left" for a Continue Watching card
 * (1.3.0, C1) — the words beside the progress bar. Null when
 * there is nothing honest to say: unknown duration, or nothing
 * left. Remaining time rounds UP to the minute, so a card never
 * claims "0 min left" over a half-watched episode.
 */
internal fun timeLeftText(positionMs: Long, durationMs: Long): String? {
    if (durationMs <= 0 || positionMs < 0) return null
    val remainingMs = durationMs - positionMs
    if (remainingMs <= 0) return null
    val totalMin = (remainingMs + 59_999L) / 60_000L
    return if (totalMin < 60) {
        "$totalMin min left"
    } else {
        "${totalMin / 60}h ${totalMin % 60}m left"
    }
}

/**
 * The C4 line's count: how many sources failed their check when
 * SOME — but not all — of the checked sources failed. Zero (no
 * line) when nothing failed, when nothing was checked, and when
 * everything failed (that state is the all-down banner's).
 */
internal fun partialFailureCount(failing: Int, withVerdicts: Int): Int =
    if (withVerdicts > 0 && failing in 1 until withVerdicts) failing else 0

/**
 * One catalogue row (1.14.0 — PHONE ONLY): the TV rail
 * is gone with the fixed stage (TvRows owns the TV rows
 * now). What stays is the phone's LazyRow of PosterCards,
 * verbatim: the heading, the 16dp rail, the focus
 * system's own bring-into-view as the only scroll
 * driver (1.9.0, A4).
 */
@Composable
fun HomeRow(
    title: String,
    items: List<Media>,
    cardW: androidx.compose.ui.unit.Dp,
    cardH: androidx.compose.ui.unit.Dp,
    sidePad: androidx.compose.ui.unit.Dp,
    onOpenDetails: (Int) -> Unit,
    onPosterFocused: (Media) -> Unit = {},
    onPosterLongClick: (Media) -> Unit = {},
    // Step 4: Trending shows a big rank numeral behind
    // each poster (phone Aperture-style home). Other
    // rows unchanged.
    ranked: Boolean = false
) {
    // Poster-speed: warm the first screenful-plus (see
    // prefetchPosterArt) so swiping never waits cold.
    val prefetchContext = LocalContext.current
    val prefetchDensity = androidx.compose.ui.platform.LocalDensity.current
    DisposableEffect(items, cardW) {
        val slotPx = with(prefetchDensity) { cardW.roundToPx() }
        val (dw, dh) = posterDecodeBucket(slotPx)
        val prefetches = prefetchPosterArt(
            prefetchContext, items.map { it.coverUrl() }, dw, dh,
            skip = 3, limit = 6
        )
        onDispose { prefetches.forEach { it.dispose() } }
    }
    Column {
        SectionTitle(
            text = title,
            isTv = false,
            modifier = Modifier.padding(start = sidePad, end = sidePad)
        )
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        // Glow room (Patch E): as ContinueWatchingRow —
        // wider gap/top/bottom, spacer after the row
        // compensates, both off is shipped exactly.
        val glowRoom =
            com.xanyme.app.ui.theme.AppearanceStore.glowRoom
        androidx.compose.foundation.lazy.LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(
                if (glowRoom) 22.dp else 16.dp
            ),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = sidePad, end = sidePad,
                top = if (glowRoom) 22.dp else 16.dp,
                bottom = if (glowRoom) 22.dp else 16.dp
            )
        ) {
            itemsIndexed(items.distinctBy { it.id }, key = { _, it -> "row-${it.id}" }, contentType = { _, _ -> "poster" }) { index, m ->
              if (ranked) {
                Box(
                    modifier = Modifier.width(cardW + 30.dp)
                ) {
                    Text(
                        "${index + 1}",
                        color = AccentStore.current.color
                            .copy(alpha = 0.55f),
                        fontSize = 72.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(bottom = 34.dp)
                    )
                    Box(
                        modifier = Modifier
                            .padding(start = 30.dp)
                    ) {
                        PosterCard(
                            media = m,
                            width = cardW,
                            height = cardH,
                            staggerIndex = index,
                            staggerKey = "home:$title:${m.id}",
                            onClick = { onOpenDetails(m.id) },
                            bringIntoViewOnFocus = false,
                            isTv = false,
                            onFocused = { onPosterFocused(m) },
                            onLongClick = { onPosterLongClick(m) }
                        )
                    }
                }
              } else {
                PosterCard(
                    media = m,
                    width = cardW,
                    height = cardH,
                    staggerIndex = index,
                    staggerKey = "home:$title:${m.id}",
                    onClick = { onOpenDetails(m.id) },
                    // Home's rows: the focus system's own
                    // bring-into-view is the only scroll driver
                    // (1.9.0, A4).
                    bringIntoViewOnFocus = false,
                    isTv = false,
                    onFocused = { onPosterFocused(m) },
                    onLongClick = { onPosterLongClick(m) }
                )
              }
            }
        }
    }
}

/**
 * Home's shared rows block (1.14.0 — PHONE ONLY): the
 * all-sources-down banner, the update notice, Continue
 * Watching and the three catalogue rows, in the shipped
 * order — composed by the phone's single column (after
 * its pager hero). The TV face no longer calls this:
 * TvRows owns the TV rows, the banner and the notice
 * (with their focus wiring). Top Rated is gone from
 * both faces (spec §4.2): the load, the seam and the
 * row are deleted, and the last row (Popular This
 * Season) keeps the shipped 48dp bottom breathing
 * room. The 32dp spacer before Continue Watching is
 * the shipped phone shape.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.homeRowsItems(
    // Row toggles (1.22.11): keys the viewer left on; a
    // hidden row composes nothing, not even its error/retry.
    visibleRowKeys: Set<String>,
    sidePad: androidx.compose.ui.unit.Dp,
    cardW: androidx.compose.ui.unit.Dp,
    cardH: androidx.compose.ui.unit.Dp,
    allSourcesDown: Boolean,
    updateAvailable: String?,
    updateCurrentLabel: String,
    continueItems: List<Pair<Media, CwEntry>>,
    cwTracker: String? = null,
    trending: List<Media>,
    topAiring: List<Media>,
    popularSeason: List<Media>,
    upcoming: List<Media> = emptyList(),
    recommendations: List<Media> = emptyList(),
    genreRows: List<Pair<String, List<Media>>> = emptyList(),
    pendingRows: Set<String> = emptySet(),
    failedRows: Set<String> = emptySet(),
    onRetryRow: (String) -> Unit = {},
    onOpenDiagnostics: () -> Unit,
    onDismissUpdate: () -> Unit,
    onOpenDetails: (Int) -> Unit,
    onPosterLongClick: (Media, Boolean) -> Unit
) {
    // All-sources-down banner (1.2.0, R4): when every loaded
    // source failed its last check, Home says so in plain
    // words with a door to Diagnostics — instead of the app
    // quietly failing one tap at a time.
    if (allSourcesDown) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = sidePad)
                    .clip(RoundedCornerShape(16.dp))
                    .background(com.xanyme.app.ui.theme.SurfaceDark)
                    .padding(20.dp)
            ) {
                Text(
                    "Your sources aren't answering right now",
                    color = com.xanyme.app.ui.components.Pack.Text,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Every installed source failed its last check. You can see what each one said in Report a problem.",
                    color = com.xanyme.app.ui.theme.TextSecondary,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Button(
                    onClick = onOpenDiagnostics,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .padding(top = 14.dp)
                        .height(48.dp)
                        .tvFocus(false, RoundedCornerShape(12.dp))
                ) {
                    Text("Report a problem", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    // (The some-sources-down slim line that once sat in this
    // flow is removed from Home entirely — owner ruling
    // 2026-12-02, see the note at the health state in
    // HomeScreen.)
    // New-version notice (1.3.0): one slim dismissible line.
    // Dismissing silences this version only; the next
    // release still gets its line.
    if (updateAvailable != null) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = sidePad, vertical = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(com.xanyme.app.ui.theme.SurfaceDark)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Xanyme $updateAvailable is available — you have $updateCurrentLabel",
                    color = com.xanyme.app.ui.components.Pack.Text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = onDismissUpdate,
                    modifier = Modifier.tvFocus(false, RoundedCornerShape(20.dp))
                ) {
                    Text("Dismiss", color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    item { Spacer(modifier = Modifier.height(28.dp)) }
    // Continue Watching (first row, when there is progress).
    // A tap opens the show's Details page (owner ruling,
    // 1.1.9) — never direct play; playback continues from the
    // Details resume-aware button.
    if (continueItems.isNotEmpty() && "cw" in visibleRowKeys) {
        item {
            ContinueWatchingRow(
                items = continueItems,
                cwTracker = cwTracker,
                cardW = cardW,
                cardH = cardH,
                sidePad = sidePad,
                onOpen = onOpenDetails,
                onPosterLongClick = { onPosterLongClick(it, true) }
            )
        }
        // Patch E: the row's glow padding adds 12dp;
        // this spacer gives it back (28 -> 16) so the
        // section height is the same glow on or off.
        item {
            Spacer(
                modifier = Modifier.height(
                    if (com.xanyme.app.ui.theme
                            .AppearanceStore.glowRoom
                    ) {
                        16.dp
                    } else {
                        28.dp
                    }
                )
            )
        }
    }
    // Rows: keyed, per-row honest (fresh review) — a
    // failed row shows its own Retry on phone too; an
    // empty row rests with nothing.
    fun phoneRow(
        key: String, title: String, items: List<Media>,
        ranked: Boolean = false
    ) {
        if (key !in visibleRowKeys) return
        if (items.isNotEmpty()) {
            item(key = "row-$key") {
                HomeRow(
                    title, items, cardW, cardH, sidePad, onOpenDetails,
                    onPosterLongClick = { onPosterLongClick(it, false) },
                    ranked = ranked
                )
            }
            // Patch E spacer compensation, as above.
            item(key = "row-$key-gap") {
                Spacer(
                    modifier = Modifier.height(
                        if (com.xanyme.app.ui.theme
                                .AppearanceStore.glowRoom
                        ) {
                            16.dp
                        } else {
                            28.dp
                        }
                    )
                )
            }
        } else if (key in failedRows && key !in pendingRows) {
            item(key = "row-$key-error") {
                Column(
                    modifier = Modifier.padding(horizontal = sidePad, vertical = 8.dp)
                ) {
                    Text(
                        title, color = com.xanyme.app.ui.components.Pack.Text, fontSize = 17.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                    Text(
                        "Couldn't load this row. Check the connection and try again.",
                        color = com.xanyme.app.ui.components.Pack.Muted, fontSize = 14.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Button(shape = RoundedCornerShape(12.dp), 
                        onClick = { onRetryRow(key) },
                        modifier = Modifier.padding(top = 10.dp).height(44.dp)
                    ) { Text("Retry", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                }
            }
            item(key = "row-$key-error-gap") { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
    val airingTodayItems = airingTodayOf(topAiring + trending + popularSeason)
    val phoneOrderedKeys = com.xanyme.app.ui.theme.AppearanceStore.orderHomeRows(
        listOf(
            "airingToday", "trending", "airing", "season",
            HomeLoads.KEY_RECOMMEND, HomeLoads.KEY_UPCOMING
        )
    ) { it }
    for (rowKey in phoneOrderedKeys) {
        when (rowKey) {
            "airingToday" -> phoneRow("airingToday", "Airing today", airingTodayItems)
            "trending" -> phoneRow("trending", "Trending Now", trending, ranked = true)
            "airing" -> phoneRow("airing", "Top Airing", topAiring)
            "season" -> phoneRow("season", "Popular This Season", popularSeason)
            HomeLoads.KEY_RECOMMEND -> phoneRow(HomeLoads.KEY_RECOMMEND, "Recommended for You", recommendations)
            HomeLoads.KEY_UPCOMING -> phoneRow(HomeLoads.KEY_UPCOMING, "Upcoming", upcoming)
        }
    }
    val genreByName = genreRows.toMap()
    for (genre in HOME_GENRES) {
        phoneRow(
            HomeLoads.genreRowKey(genre), genre,
            genreByName[genre] ?: emptyList()
        )
    }
    if (pendingRows.isNotEmpty()) {
        item(key = "rows-loading-more") {
            Text(
                "Loading more rows…",
                color = com.xanyme.app.ui.components.Pack.Muted,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = sidePad, vertical = 8.dp)
            )
        }
    }
    item { Spacer(modifier = Modifier.height(16.dp)) }
}

/** KuroX use-now (1.22.74): shows whose next episode
 *  airs today (device-local day), from Media already
 *  loaded for Home rows — pure, deduped, soonest first.
 *  No new network request. */
internal fun airingTodayOf(
    items: List<Media>,
    nowSec: Long = System.currentTimeMillis() / 1000,
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
): List<Media> {
    val today = java.time.Instant.ofEpochSecond(nowSec)
        .atZone(zone).toLocalDate()
    return items.distinctBy { it.id }
        .filter { m ->
            val at = m.nextAiringEpisode?.airingAt ?: return@filter false
            at > 0 && java.time.Instant.ofEpochSecond(at)
                .atZone(zone).toLocalDate() == today
        }
        .sortedBy { it.nextAiringEpisode?.airingAt ?: Long.MAX_VALUE }
}
