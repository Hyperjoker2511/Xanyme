package com.xanyme.app.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.xanyme.app.ui.theme.Accent
import com.xanyme.app.ui.theme.AccentDarkText
import com.xanyme.app.ui.theme.BackgroundDark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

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
        LazyColumn(modifier = Modifier.fillMaxSize()) {
        // Hero
        if (tv) {
            hero?.let { h ->
                item {
                    FullBleedHero(
                        media = h,
                        inList = heroInList,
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
                            containerColor = Accent,
                            contentColor = com.xanyme.app.ui.theme.AccentDarkText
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
                    onPosterLongClick = { actionMedia = it }
                )
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        // Rows
        if (trending.isNotEmpty()) {
            item { HomeRow("Trending Now", trending, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it }) }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (topAiring.isNotEmpty()) {
            item { HomeRow("Top Airing", topAiring, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it }) }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (popularSeason.isNotEmpty()) {
            item { HomeRow("Popular This Season", popularSeason, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it }) }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (topRated.isNotEmpty()) {
            item { HomeRow("Top Rated", topRated, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it }) }
            item { Spacer(modifier = Modifier.height(48.dp)) }
        }
        }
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
                onDetails = { onOpenDetails(am.id) }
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
    Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
        // The Crossfade MUST carry fillMaxSize itself (1.1.4,
        // measured — see HeroBackdropProofTest): a modifier-less
        // Crossfade sizes to its content, and its content is an
        // AsyncImage whose request size is 1280x720 — so the whole
        // backdrop, image included, was laid out at 1280x720 in the
        // top-left of a 1920x1080 screen and the canvas showed below
        // it. That layout bound, not the scrims, was the hard edge
        // in the owner's photos. With the Crossfade pinned to the
        // full screen (and the image wrapped in a full-size Box),
        // the art is cropped only by the screen edges, as designed.
        Crossfade(
            targetState = url,
            modifier = Modifier.fillMaxSize(),
            animationSpec = tween(durationMillis = 400),
            label = "fullBleedBackdrop"
        ) { target ->
            Box(modifier = Modifier.fillMaxSize()) {
                if (target != null) {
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
    rotationCount: Int = 0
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
                color = Color.White,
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
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = AccentDarkText),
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
                color = Accent,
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
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = AccentDarkText),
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
                    subtitle = "Episode ${p.episode}",
                    isTv = isTv,
                    onFocused = { onPosterFocused(m) },
                    onLongClick = { onPosterLongClick(m) },
                    modifier = if (isTv) Modifier.tvRestoreFocus(m.id) else Modifier
                )
            }
        }
    }
}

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
