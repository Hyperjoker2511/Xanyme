package com.xanyme.app.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.Media
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.components.ErrorView
import com.xanyme.app.ui.components.LoadingRow
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.PosterCard
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRestoreFocus
import com.xanyme.app.ui.theme.BackgroundDark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun HomeScreen(isTv: Boolean, db: AppDatabase, onOpenDetails: (Int) -> Unit, onPlay: (Int, Int) -> Unit, onBrowseGenre: (String?) -> Unit = {}, onOpenDiagnostics: () -> Unit = {}) {
    // TV-class hardening: MainActivity decides isTv from the UI mode
    // alone, and some TV boxes (the Jio box is the primary target)
    // report a non-television UI mode. The Leanback system feature is
    // the second signal — if either says TV, the boxed phone hero
    // branch below is unreachable and Full Bleed is used.
    val context = LocalContext.current
    val tv = isTv || remember {
        context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
    }
    var featured by remember { mutableStateOf<Media?>(null) }
    var trending by remember { mutableStateOf<List<Media>>(emptyList()) }
    var topAiring by remember { mutableStateOf<List<Media>>(emptyList()) }
    var popularSeason by remember { mutableStateOf<List<Media>>(emptyList()) }
    var topRated by remember { mutableStateOf<List<Media>>(emptyList()) }
    var continueItems by remember { mutableStateOf<List<Pair<Media, WatchProgress>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    // Bumped by the error retry so the load effect actually reloads.
    var reloadKey by remember { mutableStateOf(0) }
    // The hero's show — ONE state drives both the hero block and the
    // full-bleed backdrop (1.1.5). Up to 1.1.4 the backdrop followed
    // focus through a two-step chain (focusedMedia -> 150 ms debounce
    // -> backdropMedia) feeding a derived hero value that ALSO had a
    // second source (the rotating heroIndex), and on the owner's box
    // the backdrop stayed on the first title while navigating. The
    // chain is now a single hop with no intermediate state and no
    // debounce: a poster's focus callback writes heroMedia directly,
    // and the backdrop's Crossfade (400 ms) is the only smoothing.
    // Auto-advance (1.1.1) writes the same state: the featured title
    // rotates every ~8 s until the viewer's first D-pad move anywhere
    // on Home (userMoved, set by the root key handler), which stops
    // rotation permanently for this visit — after that, focus rules.
    var heroMedia by remember { mutableStateOf<Media?>(null) }
    var userMoved by remember { mutableStateOf(false) }
    LaunchedEffect(userMoved, trending) {
        if (!userMoved && trending.size > 1) {
            var idx = 0
            while (true) {
                kotlinx.coroutines.delay(8000)
                idx = (idx + 1) % minOf(5, trending.size)
                heroMedia = trending[idx]
            }
        }
    }
    // Long-press / Menu-key poster actions target.
    var actionMedia by remember { mutableStateOf<Media?>(null) }
    // Whether the long-pressed poster came from the Continue
    // Watching row — only those cards offer "Remove from
    // Continue Watching" in the menu (1.3.0).
    var actionFromCw by remember { mutableStateOf(false) }
    // New-version notice (1.3.0): the once-a-day GitHub releases
    // check; a newer tag shows one dismissible line on Home.
    // Information only — no install action (the box grants no
    // installer). A failed check is silent by design.
    val noticeContext = LocalContext.current
    var updateAvailable by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        updateAvailable = withContext(Dispatchers.IO) {
            com.xanyme.app.data.UpdateNotice.check(noticeContext)
        }
    }
    var actionInList by remember { mutableStateOf(false) }
    LaunchedEffect(actionMedia) {
        actionInList = actionMedia?.let { db.library().get(it.id) != null } ?: false
    }

    LaunchedEffect(reloadKey) {
        loading = true; error = false
        try {
            coroutineScope {
                val t = async { AniListApi.trending(1, 12) }
                val a = async { AniListApi.topAiring(1, 12) }
                val s = async { AniListApi.popularThisSeason(1, 12) }
                val r = async { AniListApi.topRated(1, 12) }
                trending = t.await()
                topAiring = a.await()
                popularSeason = s.await()
                topRated = r.await()
            }
            featured = trending.firstOrNull()
            if (heroMedia == null || !userMoved) heroMedia = featured
            error = trending.isEmpty() && topAiring.isEmpty() && popularSeason.isEmpty() && topRated.isEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Honest failure: the ErrorView below offers a working retry.
            error = true
        } finally {
            loading = false
        }
    }

    // Continue Watching: newest progress first, one card per show.
    // Ids whose media lookup fails are skipped, never fatal.
    LaunchedEffect(reloadKey) {
        val recent = try {
            db.progress().recent()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val picks = recent.distinctBy { it.mediaId }.take(10)
        val loaded = mutableListOf<Pair<Media, WatchProgress>>()
        for (p in picks) {
            val m = try {
                AniListApi.mediaById(p.mediaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (m != null) loaded += m to p
        }
        continueItems = loaded
    }

    val cardW = if (tv) 180.dp else 120.dp
    val cardH = if (tv) 270.dp else 180.dp
    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(
        androidx.compose.ui.platform.LocalContext.current, tv
    )
    // All-sources-down state (1.2.0, R4): at least one source is
    // loaded and EVERY loaded source's last check failed.
    val healthStatuses by com.xanyme.app.data.SourceHealth.statuses
        .collectAsState()
    val allSourcesDown = run {
        val loaded = com.xanyme.app.data.LoadedExtensions.all()
        loaded.isNotEmpty() && loaded.all {
            healthStatuses[it.id] is com.xanyme.app.data.SourceStatus.Failed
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

    if (loading) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = sidePad)
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(if (tv) 460.dp else 220.dp).clip(RoundedCornerShape(12.dp)).background(com.xanyme.app.ui.theme.SurfaceFill))
            Spacer(modifier = Modifier.height(32.dp))
            LoadingRow(cardW, cardH)
        }
        return
    }
    if (error) {
        ErrorView("Couldn't load anime. Check your connection.") { reloadKey++ }
        return
    }

    // The hero's show (hero block + backdrop): the single heroMedia
    // state — the focused poster's show once the viewer navigates,
    // the rotating featured title before that, the featured (first
    // trending) show as the floor.
    val hero = heroMedia ?: featured

    // Publish the hero to the app-root backdrop layer (1.2.0,
    // hygiene item 9): MainActivity composes FullBleedBackdrop at
    // the screen's ROOT — behind the top nav and every content
    // row, sized by the screen itself. Pre-1.2.0 the backdrop
    // lived in this screen's content box, bounded by the
    // Scaffold's content padding, so the art never reached behind
    // the nav or the screen edges, and the compounded scrims
    // (full-height left 0.85 × bottom 0.5) left the lower-left at
    // ~7% art visibility — the owner's "No bleed full" photo.
    LaunchedEffect(hero?.id, hero?.bannerImage, hero?.coverUrl()) {
        if (tv) com.xanyme.app.ui.components.HomeBackdropState.media = hero
    }

    // My List state for the hero's show, re-checked whenever it changes.
    val scope = rememberCoroutineScope()
    var heroInList by remember { mutableStateOf(false) }
    LaunchedEffect(hero?.id) {
        heroInList = hero?.let { db.library().get(it.id) != null } ?: false
    }
    // Play takes first focus on open — once per Home visit, and never
    // when focus is being restored to a poster returning from Details.
    var initialFocusClaimed by remember { mutableStateOf(false) }

    // Top fading edge (post-1.2.1 investigation, owner's "Cheat
    // grant is cutted from above"): the content viewport's top IS
    // the transparent nav's bottom edge (the Scaffold's top padding
    // puts it there), so when D-pad navigation scrolls the hero
    // item up, the two-line title is SLICED at that edge — its
    // first line ("The Laid-Off") exits the viewport while the
    // ellipsized second line ("Cheat-Granting Mage …") stays
    // visible hard under the nav, over bright art, reading as a
    // title cut from above. At rest nothing is clipped (the block
    // is auto-height, no clip ancestor, no inherited line height —
    // all verified against the shipped dex and the pinned library
    // sources); the slice exists only in the scrolled states,
    // for scroll offsets of roughly one to two title lines. The
    // repair is a fading edge, not a scrim change: the backdrop
    // scrims and the TopBar gradient are untouched, and at rest
    // the fade's alpha is 0, so the proven at-rest screen is
    // pixel-identical. The fade reaches full strength over the
    // first 56dp of scroll (one title line), well before any glyph
    // can reach the clip edge.
    //
    // 1.3.0 BOX ADDENDUM (owner's first 1.3.0 photo): the build
    // shipped the fade as a derivedStateOf read by a sibling
    // overlay (HeroScrollFade). The code and the shipped dex were
    // verified verbatim-correct (one listState, the derived lambda
    // at these very lines, the overlay called as the column's
    // sibling), and the harness gate passed — yet on the box the
    // photographed scrolled frame (offset ≈300dp, Continue
    // Watching visible) shows NO fade band: the band below the
    // nav measures bright art (blue channel 230–252), where a
    // live fade reads near-black. Mid-animation cannot explain
    // it: the fade's alpha is a pure function of the same frame's
    // offset, and at any offset where Continue Watching is
    // visible (>147dp) alpha is already 1 — a settled photo
    // cannot catch it at 0. The failure therefore lives in the
    // derived-state → sibling-recomposition link under the box's
    // FOCUS-DRIVEN scroll — the one scroll driver the harness
    // cannot exercise (it scrolls the state programmatically;
    // Robolectric focus delivery into lazy rows is dead). The
    // mechanism is now one that cannot lose that link: the fade
    // is painted by the fade modifier (heroTopFade; renamed
    // heroTopDissolve in the 1.5.0 repair below) INSIDE the
    // LazyColumn's own draw pass, computed at draw time from
    // the same offset values
    // that place the items in that very pass. If the items moved,
    // the fade in the same frame is right — by construction, not
    // by invalidation.
    //
    // 1.5.0 BOX ADDENDUM (owner's two photos, Death Note and
    // Overgeared): the draw-pass mechanism DID fire on the box —
    // and convicted its own target. The fade painted the page
    // colour at 0.98 alpha over the column's top 96dp; over the
    // fixed backdrop that is a black strip under the nav at
    // every scrolled position, and the title dissolved into
    // that black, reading as sliced at the strip's edge. The
    // sticky title's ramp (in over scroll 200→260dp) also ran
    // while the hero title's second line was still mid-band, so
    // the top carried TWO titles, doubled. The repair keeps the
    // draw-pass placement (the part that finally worked) and
    // replaces the target and the hand-over: heroTopDissolve
    // masks the content's alpha so content melts into the art
    // itself, and the sticky's ramp starts only once the hero
    // title's bottom edge (332dp into the item) has passed the
    // top. The standard, in the owner's terms: at every scroll
    // position the top reads as ART + exactly ONE whole title —
    // never a black band, never two titles, never sliced glyphs.
    val listState = rememberLazyListState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                // The first real D-pad move ends hero auto-advance.
                if (event.type == KeyEventType.KeyDown) userMoved = true
                false
            }
    ) {
        // No backdrop here since 1.2.0 — it lives at the app root
        // (MainActivity) so it can fill the whole screen; this
        // screen only publishes the hero (above) and lays its
        // content over the root layer.
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
                .heroStickyTitle(listState, tv, hero?.titleText().orEmpty())
                .heroTopDissolve(listState, tv)
        ) {
        // Hero
        if (tv) {
            hero?.let { h ->
                item {
                    FullBleedHero(
                        media = h,
                        inList = heroInList,
                        // 1.7.0 (owner's "Reincarnated as a
                        // Sword" photo): the hero title no longer
                        // renders inside this dissolved column —
                        // HeroTitleOverlay (below, a sibling of the
                        // column) paints it. See heroTitleAlpha.
                        titlePaintedExternally = true,
                        claimInitialFocus = !initialFocusClaimed && TvFocusMemory.lastDetailsId == null,
                        onInitialFocusClaimed = { initialFocusClaimed = true },
                        onPlay = { onPlay(h.id, 1) },
                        onMoreInfo = { onOpenDetails(h.id) },
                        // Rotation lives in the effect above (8 s
                        // cycle through the first five trending
                        // titles, stopping permanently at the first
                        // key press — the 1.1.1 rule). The dots
                        // mirror it while it runs.
                        rotationCount = if (!userMoved && trending.size > 1) {
                            minOf(5, trending.size)
                        } else {
                            0
                        },
                        rotationIndex = if (!userMoved && trending.size > 1) {
                            trending.indexOf(h).coerceAtLeast(0)
                        } else {
                            -1
                        },
                        onToggleList = {
                            scope.launch {
                                if (heroInList) {
                                    db.library().delete(h.id)
                                    heroInList = false
                                } else {
                                    db.library().upsert(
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
                        }
                    )
                }
            }
        } else {
            featured?.let { f ->
                item {
                    HeroBanner(
                        media = f,
                        isTv = tv,
                        onPlay = { onPlay(f.id, 1) },
                        onMoreInfo = { onOpenDetails(f.id) }
                    )
                }
            }
        }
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
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = if (tv) 19.sp else 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Every installed source failed its last check. You can see what each one said in Diagnostics.",
                        color = com.xanyme.app.ui.theme.TextSecondary,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    Button(
                        onClick = onOpenDiagnostics,
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .padding(top = 14.dp)
                            .height(48.dp)
                            .tvFocus(tv, RoundedCornerShape(24.dp))
                    ) {
                        Text("See Diagnostics", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        // (The some-sources-down slim line that once sat in this
        // flow is removed from Home entirely — owner ruling
        // 2026-12-02, see the note at the health state above.)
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
                        "Xanyme $updateAvailable is available — you have ${com.xanyme.app.data.UpdateNotice.currentVersion(noticeContext)}",
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    androidx.compose.material3.TextButton(
                        onClick = {
                            com.xanyme.app.data.UpdateNotice.dismiss(noticeContext, updateAvailable!!)
                            updateAvailable = null
                        },
                        modifier = Modifier.tvFocus(tv, RoundedCornerShape(20.dp))
                    ) {
                        Text("Dismiss", color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
        // Continue Watching (first row, when there is progress).
        // A tap opens the show's Details page (owner ruling,
        // 1.1.9) — never direct play; playback continues from the
        // Details resume-aware button.
        if (continueItems.isNotEmpty()) {
            item {
                ContinueWatchingRow(
                    items = continueItems,
                    cardW = cardW,
                    cardH = cardH,
                    sidePad = sidePad,
                    isTv = tv,
                    onOpen = onOpenDetails,
                    onPosterFocused = { heroMedia = it },
                    onPosterLongClick = { actionMedia = it; actionFromCw = true }
                )
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        // Rows
        if (trending.isNotEmpty()) {
            item { HomeRow("Trending Now", trending, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it; actionFromCw = false }) }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (topAiring.isNotEmpty()) {
            item { HomeRow("Top Airing", topAiring, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it; actionFromCw = false }) }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (popularSeason.isNotEmpty()) {
            item { HomeRow("Popular This Season", popularSeason, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it; actionFromCw = false }) }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (topRated.isNotEmpty()) {
            item { HomeRow("Top Rated", topRated, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it; actionFromCw = false }) }
            item { Spacer(modifier = Modifier.height(48.dp)) }
        }
        }
        // The hero title overlay (1.7.0): a sibling of the column,
        // OUTSIDE its offscreen dissolve layer, so the melt can
        // never touch the title's pixels. It tracks the scroll in
        // the layout/draw phases (offset + graphicsLayer lambdas
        // reading the list state — no recomposition link of the
        // kind the 1.3.0 sibling fade lost) and fades as ONE whole
        // at a single uniform alpha (see heroTitleAlpha).
        if (tv) {
            HeroTitleOverlay(state = listState, media = hero, enabled = true)
        }
        // The top dissolving edge is NOT a sibling any more — since
        // the 1.3.0 box addendum above it rides the LazyColumn's
        // own draw pass via Modifier.heroTopDissolve (see its KDoc),
        // so no separate composable's recomposition stands
        // between the scroll and the dissolve.
        // Long-press poster actions (Play / My List / Details).
        actionMedia?.let { am ->
            PosterActionsDialog(
                title = am.titleText(),
                isTv = tv,
                onDismiss = { actionMedia = null },
                onPlay = { onPlay(am.id, 1) },
                libraryLabel = if (actionInList) "Remove from My List" else "Add to My List",
                onToggleLibrary = {
                    scope.launch {
                        if (actionInList) {
                            db.library().delete(am.id)
                            actionInList = false
                        } else {
                            db.library().upsert(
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
                onDetails = { onOpenDetails(am.id) },
                onRemoveFromContinueWatching = if (actionFromCw) {
                    {
                        scope.launch {
                            db.progress().deleteForMedia(am.id)
                            reloadKey++
                        }
                    }
                } else {
                    null
                }
            )
        }
    }
}

/**
 * Full Bleed backdrop (plan Step 4, direction A): the hero show's
 * artwork is the screen's base layer — it fills the whole screen and
 * is cropped ONLY by the screen edges. Requested at 1280x720 (the
 * AniList banner's real resolution class), not a thumbnail, so the
 * art reads as art; crossfaded when the focused show changes.
 * Scrims (left, bottom, and a top band under the nav) guarantee
 * text always sits on a scrim, never on raw art.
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
    // banner. The animated value moves on the backdrop's own
    // 400 ms tween, in step with the art Crossfade; the target
    // is published to HomeBackdropState so MainActivity can
    // strengthen the TopBar's peak by the same signal. A failed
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
    val veil by animateFloatAsState(
        targetValue = veilTarget,
        animationSpec = tween(durationMillis = 400),
        label = "backdropVeil"
    )
    Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
        // The artwork itself (banner crop-fill, or the portrait
        // treatment for cover-only shows) lives in BackdropArtwork
        // (1.7.0 shape rule — see its KDoc); the veil and scrims
        // below are unchanged and sit over either shape.
        BackdropArtwork(media = media)
        // The adaptive veil (see the measurement above): ONE
        // uniform black layer over the art, under every scrim,
        // present only when the measured art is bright. It
        // multiplies with the scrims below exactly like another
        // scrim would, so the survival arithmetic in the notes
        // under it still holds — every kept value simply scales
        // by (1 − veil). At veil 0 it composes nothing.
        if (veil > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = veil))
            )
        }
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
 * (400 ms on the target URL).
 */
@Composable
internal fun BackdropArtwork(media: Media?) {
    val context = LocalContext.current
    val bannerUrl = media?.bannerImage
    val coverUrl = media?.coverUrl()
    val targetUrl = bannerUrl ?: coverUrl
    // Portrait-only: a cover with no banner behind it. Decided
    // from the media (not the crossfading URL) so the treatment
    // cannot flip mid-fade.
    val portraitOnly = bannerUrl == null && coverUrl != null
    Crossfade(
        targetState = targetUrl,
        modifier = Modifier.fillMaxSize(),
        animationSpec = tween(durationMillis = 400),
        label = "fullBleedBackdrop"
    ) { target ->
        Box(modifier = Modifier.fillMaxSize()) {
            if (target != null) {
                if (portraitOnly) {
                    BlurredCoverFill(url = target)
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(target)
                            .size(720, 1080)
                            .crossfade(false)
                            .build(),
                        contentDescription = null,
                        // Fit, never Crop: the sharp cover keeps
                        // its intrinsic aspect whole.
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxHeight(0.85f)
                    )
                } else {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(target)
                            .size(1280, 720)
                            .crossfade(false)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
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
 * The Full Bleed hero: giant title low-left over the backdrop
 * artwork, meta line, synopsis (max 2 lines) and Play / More Info /
 * My List. There is deliberately NO fixed-height hero container —
 * the artwork lives in [FullBleedBackdrop] behind the whole screen,
 * so nothing can clip it at a band edge; this block is just a tall
 * spacer plus the text column, and the rows scroll up over the
 * backdrop below it. Play takes the first focus when Home opens.
 */
@Composable
fun FullBleedHero(
    media: Media,
    inList: Boolean,
    claimInitialFocus: Boolean,
    onInitialFocusClaimed: () -> Unit,
    onPlay: () -> Unit,
    onMoreInfo: () -> Unit,
    onToggleList: () -> Unit,
    // Rotation indicator (1.1.6): while the featured hero is still
    // auto-rotating (before the viewer's first key press), the dots
    // show which of the rotating titles is up. -1 / 0 = not rotating.
    rotationIndex: Int = -1,
    rotationCount: Int = 0,
    // 1.7.0 (owner's sliced-title photo): when true, this block
    // lays the title out but paints NO title ink — the real title
    // is painted by HeroTitleOverlay, outside the column's
    // dissolve layer, fading as one whole. The transparent text
    // keeps the hero item's geometry (220dp spacer + the title's
    // own two-line height) byte-for-byte the shipped geometry, so
    // every hand-over landmark (332dp etc.) is unmoved. Home's TV
    // branch passes true; direct compositions (phone, gates that
    // want the in-column title) keep the default.
    titlePaintedExternally: Boolean = false
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // 220dp (was 290): the first row's title must PEEK at the
        // bottom of the screen on the TV (Crunchyroll study A10,
        // 1.1.9) — the hero invites the scroll instead of filling
        // the whole first screen by itself.
        Spacer(modifier = Modifier.height(220.dp))
        // The hero CONTENT crossfades with the backdrop (1.1.6):
        // up to 1.1.5 the backdrop faded over 400 ms while the
        // title/synopsis/buttons snapped instantly, so a rotation
        // or focus change read as two unrelated events. One fade,
        // one motion — Home feels alive instead of jumpy.
        Crossfade(
            targetState = media,
            animationSpec = tween(durationMillis = 400),
            label = "heroContent"
        ) { m ->
        Column(
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .padding(start = 48.dp, end = 16.dp)
        ) {
            Text(
                text = m.titleText(),
                color = if (titlePaintedExternally) Color.Transparent else Color.White,
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val info = mediaMetaLine(m)
            if (info.isNotEmpty()) {
                Text(text = info, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
            }
            val synopsis = m.description
                ?.replace(Regex("<[^>]*>"), "")
                ?.replace(Regex("\\s+"), " ")?.trim()
            if (!synopsis.isNullOrBlank()) {
                Text(
                    text = synopsis,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            // The two-pill action cluster (AniLight reference,
            // adopted 1.1.9): ONE primary pill (Play), and ONE
            // combined secondary pill holding My List and More
            // Info as two focus stops inside a single dark pill —
            // instead of three separate buttons competing with
            // the art.
            Row(modifier = Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val playModifier = if (claimInitialFocus) {
                    LaunchedEffect(Unit) { onInitialFocusClaimed() }
                    Modifier.tvInitialFocus()
                } else {
                    Modifier
                }
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = RoundedCornerShape(28.dp),
                    modifier = playModifier.height(56.dp).tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                ) {
                    Text("▶  Play", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier
                        .height(56.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(28.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .height(56.dp)
                            .tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                            .clickable { onToggleList() }
                            .padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (inList) "✓  My List" else "+  My List", fontSize = 16.sp, color = Color.White)
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(Color.White.copy(alpha = 0.25f))
                    )
                    Box(
                        modifier = Modifier
                            .height(56.dp)
                            .tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                            .clickable { onMoreInfo() }
                            .padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("More Info", fontSize = 16.sp, color = Color.White)
                    }
                }
            }
            // Genre chips REMOVED from the hero (owner ruling,
            // 1.1.8): the hero keeps title, meta, and Play / More
            // Info / My List only — nothing else competes with the
            // art. Genres still live on the Details Overview and in
            // Browse; only the hero row is gone (which also retires
            // the 1.1.6 chip-readability problem on this surface).
            // Rotation dots (1.1.6): while the hero auto-rotates,
            // one dot per rotating title, the current one lit.
            if (rotationCount > 1) {
                Row(
                    modifier = Modifier.padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(rotationCount) { i ->
                        Box(
                            modifier = Modifier
                                .size(if (i == rotationIndex) 10.dp else 8.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(
                                    if (i == rotationIndex) Color.White
                                    else Color.White.copy(alpha = 0.35f)
                                )
                        )
                    }
                }
            }
        }
        }
    }
}

/**
 * The hero title's whole-title fade (1.7.0 — the owner's box
 * photo of "Reincarnated as a Sword" with the title half-eaten
 * by the melt). The 1.6.0 shape carried the title INSIDE the
 * dissolved column, so while it crossed the 96dp melt band the
 * DstIn gradient multiplied its alpha by a different factor at
 * every height — (1 − strength) at the band's top rising to 1
 * at its bottom — and the two-line, ~112dp-tall title (taller
 * than the band itself) read sliced mid-glyph for the whole
 * crossing. No re-timing of the melt can fix that: any
 * height-varying mask over a taller-than-the-band title slices
 * it by construction.
 *
 * The title therefore leaves the melt entirely. It is painted
 * by [HeroTitleOverlay], a sibling ABOVE the column and outside
 * its offscreen layer, and this function gives its ONE alpha:
 * a single scalar applied uniformly to the whole title, so at
 * every scroll offset the title is either fully formed at that
 * alpha or gone — never partially clipped by height.
 *
 * The ramp, in scroll dp (the title's box is item 220→332dp;
 * its TOP edge reaches the viewport top at scroll 220dp):
 *  - 0→64dp: alpha 1 — the title sits whole and untouched
 *    through the first movement (before: it was already losing
 *    its top lines to the band from the first pixels).
 *  - 64→200dp: alpha falls linearly 1→0. The fade completes at
 *    200dp — BEFORE the title's top edge would reach the
 *    viewport top (220dp, where the screen edge itself would
 *    start clipping it by height), and well before the sticky
 *    hand-over point (332dp; the sticky's own 332→364dp ramp is
 *    unchanged). Between 200 and 332dp the top carries art and
 *    no title — a gap, never a doubling and never a slice.
 *  - ≥200dp (and whenever item 0 has scrolled off entirely):
 *    alpha 0.
 */
internal fun heroTitleAlpha(scrollDp: Float): Float =
    (1f - (scrollDp - 64f) / (200f - 64f)).coerceIn(0f, 1f)

/** How far item 0 has scrolled past the column's top, in px —
 *  the same layout snapshot the sticky title reads. A large
 *  sentinel once item 0 is gone entirely. */
private fun heroScrolledPx(state: LazyListState): Float {
    val item0 = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
    return when {
        item0 != null -> (-item0.offset).toFloat()
        state.firstVisibleItemIndex > 0 -> 1_000_000f
        else -> 0f
    }
}

/**
 * The hero title, painted OUTSIDE the dissolved column (1.7.0 —
 * see [heroTitleAlpha] for why it had to leave). A real Compose
 * [Text] with the hero title's exact shipped style (48sp bold,
 * white, 2 lines, ellipsized) in the hero column's exact shipped
 * seat — 62% width, 48dp start / 16dp end padding, its top at
 * the hero item's 220dp mark — so at rest the screen is the
 * proofed screen, pixel for pixel. Two snapshot-reading lambdas
 * move it, both without recomposition (the link the 1.3.0
 * sibling fade lost on the box):
 *  - the offset lambda (layout phase) shifts it up by exactly
 *    the column's scroll, so it travels WITH the hero;
 *  - the graphicsLayer lambda (draw phase) applies
 *    [heroTitleAlpha] as one uniform alpha over the whole title.
 * It carries no click/focus handlers — D-pad travel and touches
 * pass to the column beneath as before. The title string follows
 * the hero state (rotation / focus) exactly as the in-column
 * title did; the backdrop's 400 ms Crossfade remains the motion
 * smoothing for a hero change.
 */
@Composable
fun HeroTitleOverlay(state: LazyListState, media: Media?, enabled: Boolean) {
    if (!enabled || media == null) return
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .padding(start = 48.dp, end = 16.dp)
                .offset {
                    IntOffset(
                        0,
                        (220.dp.toPx() - heroScrolledPx(state)).roundToInt()
                    )
                }
                .graphicsLayer {
                    alpha = heroTitleAlpha(heroScrolledPx(state) / density)
                }
        ) {
            Text(
                text = media.titleText(),
                color = Color.White,
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Home's top dissolving edge (post-1.2.1 investigation; the
 * draw-pass PLACEMENT is the shape the 1.3.0 box photo forced —
 * see the addenda at the listState declaration in HomeScreen —
 * but the 1.5.0 box photos convicted its TARGET, replaced here).
 *
 * The 1.4.0/1.5.0 shape PAINTED a 96dp gradient of the page
 * colour (BackgroundDark #050507 at 0.98 alpha) over the
 * column's top, in the column's own draw pass, at full strength
 * for any scroll past 56dp. Over a FIXED, living backdrop that
 * paint is a black strip: the strip's top is 98% opaque black
 * laid over the artwork, so the bright-art frame shows a black
 * band under the nav across the width, the dark-art frame a
 * solid black field at the top-left, and the hero title
 * dissolves into that black — its remnant reading as glyphs
 * sliced at the strip's edge — instead of into the picture.
 *
 * This shape paints NOTHING. The column renders into an
 * offscreen layer and a DstIn gradient over the same 96dp
 * scales the CONTENT's own alpha from (1 − strength) at the
 * top edge to full at 96dp, so content crossing the band melts
 * into the backdrop art itself and the band zone shows art at
 * every scroll position. The strength is computed at draw time
 * from [state]'s first visible item index / scroll offset —
 * the same snapshot values that place the items in that very
 * pass — so the dissolve cannot lag, skip, or lose an
 * invalidation (the property the 1.3.0 sibling shape lost on
 * the box). At strength 0 (at rest) the mask is the identity
 * and nothing is masked — the at-rest screen is pixel-identical
 * to the build the owner proofed. Readability in the band is
 * carried by the systems that already guard it — the backdrop's
 * veil and scrims and the TopBar's gradient, all untouched, as
 * are the hero gate's survival numbers (this mask touches only
 * the column's own layer, never the backdrop's pixels). A draw
 * modifier intercepts no input: D-pad travel and touches pass
 * straight through.
 */
internal fun Modifier.heroTopDissolve(state: LazyListState, enabled: Boolean): Modifier =
    graphicsLayer {
        // The layer isolates the column's drawing so the DstIn
        // mask below modulates ONLY the content's alpha — on the
        // shared canvas it would eat the backdrop's alpha too
        // and open a black window exactly where the strip was.
        compositingStrategy = CompositingStrategy.Offscreen
    }.drawWithContent {
        drawContent()
        if (enabled) {
            val fadeRangePx = 56.dp.toPx()
            val strength = when {
                state.firstVisibleItemIndex > 0 -> 1f
                else -> (state.firstVisibleItemScrollOffset / fadeRangePx)
                    .coerceIn(0f, 1f)
            }
            if (strength > 0f) {
                val fadeHeightPx = 96.dp.toPx()
                // DstIn: the destination's alpha is multiplied
                // by the brush's alpha — (1 − strength) at the
                // top edge rising to 1 at the band's bottom — so
                // the content's top melts away and the backdrop
                // art behind the (transparent) column shows
                // through the melted zone. Only the band rect is
                // touched; below 96dp the layer is the content,
                // unmodified.
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 1f - strength),
                            Color.White.copy(alpha = 1f)
                        ),
                        startY = 0f,
                        endY = fadeHeightPx
                    ),
                    size = Size(size.width, fadeHeightPx),
                    blendMode = BlendMode.DstIn
                )
            }
        }
    }

/**
 * The sticky hero title (1.5.0 — the owner's item from the
 * 1.4.0 proof: the fade "works" but the scrolled top is "ugly,
 * no title, black top"). While the hero is scrolled and the
 * fade band is active, the band carries the current hero
 * show's title as a slim sticky title, so the top of the
 * screen names what you're browsing instead of sitting empty
 * black.
 *
 * Mechanism — deliberately the fade's own: the title is
 * PAINTED IN THE DRAW PASS from the same layout values that
 * place the items (visibleItemsInfo), never read into a
 * sibling composable's state. The 1.3.0 fade died exactly in
 * that sibling link under the box's focus-driven scroll; this
 * cannot lose it for the same reason the fade cannot. The
 * title string itself is a composition input (it changes when
 * the hero rotates or focus moves to another poster — the
 * same state the backdrop follows), while the ALPHA is a pure
 * draw-time function of item 0's offset:
 *  - in-ramp: the hero title occupies 220→332dp of the hero
 *    item (the 220dp spacer plus two 56dp lines at 48sp). The
 *    shipped 1.5.0 ramp (in over scroll 200→260dp) ran while
 *    the real title's second line was still mid-band — at
 *    260dp that line sits at column y 16–72dp, directly behind
 *    this title's glyph box — and the owner's box photos show
 *    the two titles doubled, the big one half-stuck behind the
 *    small one. The ramp now starts at 332dp, the scroll at
 *    which the real title's bottom edge passes the viewport
 *    top and its last ink has melted out through the dissolve,
 *    and completes over 32dp: at no scroll position do both
 *    titles carry ink in the band. (One-line titles clear the
 *    top at 276dp and hand over a few dozen dp later — a
 *    mid-gesture gap only, never a doubling.)
 *  - exit: as the hero item's bottom edge crosses the 96dp
 *    band, the sticky fades back out with it — by the time
 *    the rows take over the screen, the band is theirs.
 * At rest the alpha is 0 and nothing is painted — the
 * at-rest screen is pixel-identical to the proofed build.
 *
 * CHAIN ORDER MATTERS: this modifier goes OUTSIDE (before)
 * heroTopDissolve in the chain, so its drawContent() runs the
 * dissolve first and the title paints OVER the melted zone —
 * inside the chain its own ink would be masked away by the
 * very dissolve it rides.
 */
@Composable
internal fun Modifier.heroStickyTitle(
    state: LazyListState,
    enabled: Boolean,
    title: String
): Modifier {
    // Painted with the native canvas: this tree's Compose
    // version (ui 1.7.6) carries no DrawScope.drawText, and a
    // one-line draw-time title needs no text-layout machinery
    // — a remembered Paint, ellipsized to the hero column's
    // width, drawn at the band's top inset.
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            typeface = android.graphics.Typeface.create(
                "sans-serif-medium", android.graphics.Typeface.NORMAL
            )
        }
    }
    return drawWithContent {
        drawContent()
        if (enabled && title.isNotBlank()) {
            val item0 = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
            if (item0 != null) {
                val scrolledPx = (-item0.offset).toFloat()
                // Hand-over (1.5.0 conviction — see the KDoc):
                // the in-ramp starts only once the hero title's
                // bottom edge (332dp into the item, the two-line
                // worst case) has passed the viewport top, so
                // this title and the real one never carry ink in
                // the band at the same time.
                val inRamp = ((scrolledPx - 332.dp.toPx()) / 32.dp.toPx()).coerceIn(0f, 1f)
                val exit = ((item0.size + item0.offset) / 96.dp.toPx()).coerceIn(0f, 1f)
                val alpha = inRamp * exit
                if (alpha > 0f) {
                    paint.textSize = 22.sp.toPx()
                    paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
                    val ellipsized = android.text.TextUtils.ellipsize(
                        title,
                        android.text.TextPaint(paint),
                        size.width * 0.62f,
                        android.text.TextUtils.TruncateAt.END
                    ).toString()
                    val baseline = 14.dp.toPx() - paint.fontMetrics.top
                    drawContext.canvas.nativeCanvas.drawText(
                        ellipsized, 48.dp.toPx(), baseline, paint
                    )
                }
            }
        }
    }
}

private fun mediaMetaLine(media: Media): String = listOfNotNull(
    media.scoreText()?.let { "★ $it" },
    media.seasonYear?.toString(),
    media.episodes?.let { "$it Episodes" },
    media.genres?.take(3)?.joinToString(", ")
).joinToString("  •  ")

@Composable
fun HeroBanner(media: Media, isTv: Boolean, onPlay: () -> Unit, onMoreInfo: () -> Unit) {
    val heroH = if (isTv) 460.dp else 220.dp
    val sidePad = if (isTv) 64.dp else 16.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroH)
            .background(BackgroundDark)
    ) {
        AsyncImage(
            model = media.bannerImage ?: media.coverUrl(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, MaterialTheme.colorScheme.background),
                        startY = 0f,
                        endY = Float.POSITIVE_INFINITY
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = sidePad, bottom = if (isTv) 48.dp else 16.dp, end = sidePad)
        ) {
            Text(
                text = "FEATURED",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = media.titleText(),
                color = Color.White,
                fontSize = if (isTv) 48.sp else 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val info = mediaMetaLine(media)
            if (info.isNotEmpty()) {
                Text(text = info, color = Color(0xFFCCCCCC), fontSize = if (isTv) 14.sp else 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
            val synopsis = media.description
                ?.replace(Regex("<[^>]*>"), "")
                ?.replace(Regex("\\s+"), " ")?.trim()
            if (!synopsis.isNullOrBlank()) {
                Text(
                    text = synopsis,
                    color = Color(0xFFCCCCCC),
                    fontSize = if (isTv) 15.sp else 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Row(modifier = Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.height(if (isTv) 56.dp else 44.dp).tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                ) {
                    Text("▶  Play", fontSize = if (isTv) 16.sp else 14.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onMoreInfo,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.height(if (isTv) 56.dp else 44.dp).tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                ) {
                    Text("More Info", fontSize = if (isTv) 16.sp else 14.sp, color = Color.White)
                }
            }
        }
    }
}

@Composable
fun ContinueWatchingRow(
    items: List<Pair<Media, WatchProgress>>,
    cardW: androidx.compose.ui.unit.Dp,
    cardH: androidx.compose.ui.unit.Dp,
    sidePad: androidx.compose.ui.unit.Dp,
    isTv: Boolean,
    onOpen: (Int) -> Unit,
    onPosterFocused: (Media) -> Unit = {},
    onPosterLongClick: (Media) -> Unit = {}
) {
    Column {
        SectionTitle(
            text = "Continue Watching",
            isTv = isTv,
            modifier = Modifier.padding(start = sidePad, bottom = 16.dp)
        )
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = sidePad, end = sidePad)
        ) {
            items(items, key = { it.first.id }) { (m, p) ->
                PosterCard(
                    media = m,
                    width = cardW,
                    height = cardH,
                    onClick = { onOpen(m.id) },
                    progress = if (p.durationMs > 0) (p.positionMs.toFloat() / p.durationMs.toFloat()).coerceIn(0f, 1f) else null,
                    // "Episode N • 12 min left" (1.3.0, C1): the
                    // bar already said "somewhere in the middle";
                    // the words say whether it's a finish-tonight
                    // episode. No time line when the duration is
                    // unknown — the card never guesses.
                    subtitle = "Episode ${p.episode}" +
                        (timeLeftText(p.positionMs, p.durationMs)?.let { "  •  $it" } ?: ""),
                    isTv = isTv,
                    onFocused = { onPosterFocused(m) },
                    onLongClick = { onPosterLongClick(m) },
                    modifier = if (isTv) Modifier.tvRestoreFocus(m.id) else Modifier
                )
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

@Composable
fun HomeRow(title: String, items: List<Media>, cardW: androidx.compose.ui.unit.Dp, cardH: androidx.compose.ui.unit.Dp, sidePad: androidx.compose.ui.unit.Dp, isTv: Boolean, onOpenDetails: (Int) -> Unit, onPosterFocused: (Media) -> Unit = {}, onPosterLongClick: (Media) -> Unit = {}) {
    Column {
        SectionTitle(
            text = title,
            isTv = isTv,
            modifier = Modifier.padding(start = sidePad, bottom = 16.dp)
        )
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = sidePad, end = sidePad)
        ) {
            items(items, key = { it.id }) { m ->
                PosterCard(
                    media = m,
                    width = cardW,
                    height = cardH,
                    onClick = { onOpenDetails(m.id) },
                    isTv = isTv,
                    onFocused = { onPosterFocused(m) },
                    onLongClick = { onPosterLongClick(m) },
                    modifier = if (isTv) Modifier.tvRestoreFocus(m.id) else Modifier
                )
            }
        }
    }
}
