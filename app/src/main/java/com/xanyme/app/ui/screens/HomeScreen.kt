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
fun HomeScreen(isTv: Boolean, db: AppDatabase, onOpenDetails: (Int) -> Unit, onPlay: (Int, Int) -> Unit, onBrowseGenre: (String?) -> Unit = {}) {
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
    val sidePad = if (tv) 48.dp else 16.dp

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
        if (tv) {
            FullBleedBackdrop(media = hero)
        }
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
                        onGenreClick = onBrowseGenre,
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
        item { Spacer(modifier = Modifier.height(32.dp)) }
        // Continue Watching (first row, when there is progress)
        if (continueItems.isNotEmpty()) {
            item {
                ContinueWatchingRow(
                    items = continueItems,
                    cardW = cardW,
                    cardH = cardH,
                    sidePad = sidePad,
                    isTv = tv,
                    onPlay = onPlay,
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
        // Left scrim: the hero text lives low-left.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.85f),
                            0.55f to Color.Black.copy(alpha = 0.38f),
                            1f to Color.Transparent
                        )
                    )
                )
        )
        // Top scrim (under the nav) + bottom scrim (behind the rows).
        // The bottom scrim darkens for row readability but must NEVER
        // reach the opaque canvas colour: the moment it did (it used to
        // end at 1f to BackgroundDark), the artwork was erased well
        // before the bottom edge and Home read as a hero band over a
        // black void. Capped at 50% black, the art stays visible —
        // darkened, but present — all the way to the bottom edge.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.55f),
                            0.15f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.5f)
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
    onGenreClick: (String?) -> Unit = {},
    // Rotation indicator (1.1.6): while the featured hero is still
    // auto-rotating (before the viewer's first key press), the dots
    // show which of the rotating titles is up. -1 / 0 = not rotating.
    rotationIndex: Int = -1,
    rotationCount: Int = 0
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(modifier = Modifier.height(290.dp))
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
                OutlinedButton(
                    onClick = onMoreInfo,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.height(56.dp).tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                ) {
                    Text("More Info", fontSize = 16.sp, color = Color.White)
                }
                OutlinedButton(
                    onClick = onToggleList,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.height(56.dp).tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                ) {
                    Text(if (inList) "✓  My List" else "+  My List", fontSize = 16.sp, color = Color.White)
                }
            }
            // Genre chips under the hero actions (1.1.5, Anilumos
            // Home adoption): "All" + the hero title's own genres.
            // The hero follows focus, so the chips are the focused
            // show's genres; a chip opens Browse filtered to it
            // ("All" opens Browse unfiltered).
            val heroGenres = m.genres.orEmpty()
            if (heroGenres.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.padding(top = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        GenreChip("All", selected = true) { onGenreClick(null) }
                    }
                    items(heroGenres) { g ->
                        GenreChip(g, selected = false) { onGenreClick(g) }
                    }
                }
            }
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

/** A pill chip in the hero's genre row: big enough for TV, focus ring via tvFocus. */
@Composable
private fun GenreChip(label: String, selected: Boolean, onClick: () -> Unit) {
    // Readability (1.1.6): up to 1.1.5 the unselected chip was a
    // TRANSLUCENT WHITE fill (SurfaceFillRaised = white at 12%,
    // shown at 0.85 alpha) over the banner art. Over a bright
    // banner it washed out to a pale smudge carrying white text —
    // unreadable at TV distance (owner's 1.1.5 box proof: "the
    // genres titles can't read"). The chip is now a SOLID dark
    // pill with a light edge and 16sp semibold white text, so it
    // reads the same over any artwork, bright or dark.
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Accent else Color(0xFF14141C))
            .border(
                1.dp,
                if (selected) Accent else Color.White.copy(alpha = 0.35f),
                RoundedCornerShape(20.dp)
            )
            .clickable { onClick() }
            .tvFocus(true, RoundedCornerShape(20.dp), focusedScale = 1.08f)
            .padding(horizontal = 20.dp, vertical = 11.dp)
    ) {
        Text(
            label,
            color = if (selected) AccentDarkText else Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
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
    onPlay: (Int, Int) -> Unit,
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
                    onClick = { onPlay(m.id, p.episode) },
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
