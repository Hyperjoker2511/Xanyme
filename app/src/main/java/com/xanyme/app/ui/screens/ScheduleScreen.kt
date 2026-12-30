package com.xanyme.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.xanyme.app.data.AiringScheduleEntry
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.Media
import androidx.compose.ui.focus.onFocusChanged
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.tv.LocalTvFocusReporter
import com.xanyme.app.ui.tv.LocalTvShellFocus
import com.xanyme.app.ui.tv.TvPageFocusHost
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.theme.SurfaceFill
import com.xanyme.app.ui.theme.SurfaceVariantDark
import com.xanyme.app.ui.tv.TvColors
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.su
import com.xanyme.app.ui.tv.tvFloatFocus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * The Airing Schedule page (1.7.0): every episode airing from
 * today through the next seven days, grouped by day, in the
 * device's own time. Reached from the Library's "Airing this
 * week" door.
 *
 * Library first: shows the viewer is Watching lead the page —
 * today's airings of those shows are lifted into a pinned
 * "Your shows today" section at the top, and inside every day
 * the Watching entries sort ahead of the rest and carry the
 * accent highlight, so the viewer's own week is readable at a
 * glance from the couch.
 *
 * A row opens the show's ordinary Details screen: a schedule
 * entry's media IS an AniList [Media] (the same shape Library's
 * AniList entries open), so [onOpenDetails] hands it straight
 * over and the coordinator wires it to the details route.
 */
@Composable
fun ScheduleScreen(
    isTv: Boolean,
    db: AppDatabase,
    onBack: () -> Unit,
    onOpenDetails: (Media) -> Unit = {}
) {
    // Own Back handling (1.17.9): see DiagnosticsScreen —
    // full-screen routes carry their own handler instead of
    // relying on the NavController's dispatcher callback
    // alone (on the box, Back on Diagnostics exited the app).
    BackHandler { onBack() }
    val library by db.library().all().collectAsState(initial = emptyList())
    val watchingIds = remember(library) {
        library.filter { it.status == "WATCHING" }.map { it.mediaId }.toSet()
    }
    val sidePad = SafeMargins.margin(LocalContext.current, isTv)
    val zone = remember { ZoneId.systemDefault() }

    // Load state: entries == null && !failed is "still loading";
    // failed is kept separate from an empty result so a broken
    // connection never reads as "nothing airing" (the same
    // unknown-vs-none discipline as the Library's NEW badge).
    var entries by remember { mutableStateOf<List<AiringScheduleEntry>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    LaunchedEffect(reloadKey) {
        entries = null
        failed = false
        val (start, end) = airingWindow(Instant.now(), zone)
        val result = AniListApi.airingSchedule(start, end)
        if (result == null) {
            failed = true
        } else {
            entries = result
        }
    }

    if (isTv) {
        // TV Schedule in the Zangetsu frame (spec §3.6 as
        // corrected by C-B12/C-B13): Anime / My List chips, the
        // "From your list" rail, a 7-day strip and per-day rails.
        // The phone page below is untouched.
        TvScheduleContent(
            entries = entries,
            failed = failed,
            watchingIds = watchingIds,
            zone = zone,
            onRetry = { reloadKey++ },
            onOpenDetails = onOpenDetails
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header, composed outside the scrolling list (the
        // Diagnostics arrangement): the title and the way back
        // stay put while the week scrolls under them.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad)
                .padding(top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Airing this week",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = if (isTv) 32.sp else 28.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "New episodes over the next seven days, in your time",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Button(
                onClick = onBack,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceVariantDark,
                    contentColor = com.xanyme.app.ui.theme.TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    // First focus on a fresh visit — except on the
                    // error state, where Retry below is the
                    // primary action and takes the claim instead.
                    .tvInitialFocusIf(isTv && !failed)
                    .tvFocus(isTv, RoundedCornerShape(12.dp))
            ) { Text("Back") }
        }

        when {
            failed -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = sidePad),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        "We couldn't load the airing schedule.",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = if (isTv) 20.sp else 18.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Check your connection and try again.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { reloadKey++ },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .then(if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text("Try again", fontSize = 16.sp) }
                }
            }

            entries == null -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    com.xanyme.app.ui.theme.MotionProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Loading this week's schedule…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }
            }

            entries.isNullOrEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = sidePad),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        "Nothing airing this week for the shows we found.",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = if (isTv) 20.sp else 18.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            else -> {
                val today = remember { LocalDate.now(zone) }
                val sections = remember(entries, watchingIds) {
                    buildScheduleSections(entries.orEmpty(), watchingIds, today, zone)
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = sidePad),
                    contentPadding = androidx.compose.foundation.layout
                        .PaddingValues(bottom = if (isTv) 36.dp else com.xanyme.app.ui.components.rememberPhoneNavClearance())
                ) {
                    if (sections.pinnedToday.isNotEmpty()) {
                        item {
                            SectionTitle(
                                "Your shows today",
                                isTv,
                                modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
                            )
                        }
                        itemsIndexed(
                            sections.pinnedToday,
                            key = { i, e -> "pinned-$i-${e.media?.id}-${e.episode}-${e.airingAt}" }
                        ) { _, entry ->
                            ScheduleRow(entry, isWatching = true, isTv = isTv, onOpenDetails = onOpenDetails)
                        }
                        item { Spacer(modifier = Modifier.height(24.dp)) }
                    }
                    for (day in sections.days) {
                        item {
                            SectionTitle(
                                day.label,
                                isTv,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )
                        }
                        itemsIndexed(
                            day.entries,
                            key = { i, e -> "${day.date}-$i-${e.media?.id}-${e.episode}-${e.airingAt}" }
                        ) { _, entry ->
                            ScheduleRow(
                                entry,
                                isWatching = entry.media?.id?.let { it in watchingIds } == true,
                                isTv = isTv,
                                onOpenDetails = onOpenDetails
                            )
                        }
                        item { Spacer(modifier = Modifier.height(24.dp)) }
                    }
                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }
}

/**
 * One airing: cover thumb, title, episode number and the local
 * airing time. A Watching show's row wears the accent — a tinted
 * fill plus a "Watching" chip in the accent (white by default) —
 * on top of the focus ring every row gets.
 */
@Composable
private fun ScheduleRow(
    entry: AiringScheduleEntry,
    isWatching: Boolean,
    isTv: Boolean,
    onOpenDetails: (Media) -> Unit
) {
    val media = entry.media ?: return
    val shape = RoundedCornerShape(12.dp)
    val zone = remember { ZoneId.systemDefault() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .tvRowFocus(isTv, shape)
            .clip(shape)
            .background(
                if (isWatching) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                    SurfaceFill
                }
            )
            .clickable { onOpenDetails(media) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val density = LocalDensity.current
        val thumbW = if (isTv) 54.dp else 46.dp
        val thumbH = if (isTv) 81.dp else 69.dp
        Box(
            modifier = Modifier
                .size(thumbW, thumbH)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceFill)
        ) {
            // Sized, no-crossfade request, as on PosterCard: the
            // TV box's small GPU stays smooth while the week scrolls.
            val thumbUrl = remember(media.id, media.coverImage) { media.coverUrl().orEmpty() }
            val thumbWpx = with(density) { thumbW.roundToPx() }
            val thumbHpx = with(density) { thumbH.roundToPx() }
            val thumbCtx = LocalContext.current
            val thumbRequest = remember(thumbUrl, thumbWpx, thumbHpx) {
                ImageRequest.Builder(thumbCtx)
                    .data(thumbUrl)
                    .size(thumbWpx, thumbHpx)
                    .precision(Precision.EXACT)
                    .memoryCacheKey("$thumbUrl@${thumbWpx}x$thumbHpx")
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = thumbRequest,
                contentDescription = media.titleText(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp)
        ) {
            Text(
                text = media.titleText(),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = if (isTv) 19.sp else 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = entry.episode?.let { "Episode $it" } ?: "New episode",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (isTv) 16.sp else 14.sp
                )
                Text(
                    text = "  •  ${airingTimeText(entry.airingAt ?: 0L, zone)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (isTv) 16.sp else 14.sp
                )
                if (isWatching) {
                    Box(
                        modifier = Modifier
                            .padding(start = 10.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            "Watching",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

// ---- TV Schedule (1.15.0, spec §3.6 + C-B12/C-B13) ----

/**
 * The air pill's label, TEMPORAL ONLY (C-B13): no LIVE /
 * airing-now treatment exists in the frame. Pure so the
 * thresholds are pinned off-device: passed → "Aired";
 * under 60 min → "Soon"; under 24 h → "in {h}h"; beyond →
 * "in {d}d".
 */
internal fun airPillLabel(airingAtSec: Long, nowSec: Long): String {
    val diff = airingAtSec - nowSec
    return when {
        diff < 0 -> "Aired"
        diff < 3600 -> "Soon"
        diff < 86400 -> "in ${diff / 3600}h"
        else -> "in ${diff / 86400}d"
    }
}

@Composable
private fun TvScheduleContent(
    entries: List<AiringScheduleEntry>?,
    failed: Boolean,
    watchingIds: Set<Int>,
    zone: ZoneId,
    onRetry: () -> Unit,
    onOpenDetails: (Media) -> Unit
) {
    val accent = AccentStore.current.color
    val today = remember { LocalDate.now(zone) }
    var myListTab by remember { mutableStateOf(false) }
    var selectedDate by remember { mutableStateOf(today) }
    val nowSec = remember { Instant.now().epochSecond }

    // 1.17.10: the "Anime" tab chip's counted gate — the
    // page host's preferred AND fallback target. (The
    // brief named the day-selector chip; the day strip
    // only composes in the loaded state, so the anchor
    // that is ALWAYS composed is the tab chip — named
    // deviation, see BUILD-1.17.10.)
    val chipGate = remember { FocusGate() }
    val focusReporter = LocalTvFocusReporter.current
    val shellFocus = LocalTvShellFocus.current
    val scheduleBody: @Composable () -> Unit = {
    Column(modifier = Modifier.fillMaxSize().background(TvColors.Bg)) {
        // Title: 22u/600 in an H48u row, top gap 16u.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = du(0f), top = du(4f), end = du(0f))
                .height(du(48f)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Airing this week",
                color = TvColors.Text,
                fontSize = su(22f),
                fontWeight = FontWeight.SemiBold
            )
        }
        // Tab chips: Anime / My List only (Movies & TV is CUT,
        // C-B12). H20/V10 padding, radius 20u, border 2u;
        // selected = accent 18% fill + accent border + accent
        // text; rest Surface2 + Secondary; label 15u.
        Row(
            modifier = Modifier.padding(start = du(0f), top = du(4f)),
            horizontalArrangement = Arrangement.spacedBy(du(12f))
        ) {
            for ((label, mine) in listOf("Anime" to false, "My List" to true)) {
                val selected = myListTab == mine
                val chipShape = RoundedCornerShape(du(20f))
                Box(
                    modifier = Modifier
                        .clip(chipShape)
                        .background(if (selected) accent.copy(alpha = 0.18f) else TvColors.Surface2)
                        .border(du(2f), if (selected) accent else TvColors.Surface2, chipShape)
                        // Selected = accent tint/border/text:
                        // the focus ring must not be accent too.
                        .tvFloatFocus(
                            1.0f,
                            ringColor = if (selected) {
                                TvColors.FocusRing
                            } else {
                                accent
                            }
                        )
                        .then(if (!mine) Modifier.focusGate(chipGate) else Modifier)
                        .onFocusChanged { state ->
                            if (!mine && state.isFocused) focusReporter?.invoke(chipGate)
                        }
                        .clickable { myListTab = mine }
                        .padding(horizontal = du(20f), vertical = du(10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = if (selected) accent else TvColors.Secondary,
                        fontSize = su(15f),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        when {
            failed -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        "We couldn't load the airing schedule.",
                        color = TvColors.Text,
                        fontSize = su(20f),
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Check your connection and try again.",
                        color = TvColors.Secondary,
                        fontSize = su(15f),
                        modifier = Modifier.padding(top = du(8f))
                    )
                    Spacer(modifier = Modifier.height(du(16f)))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(du(20f)))
                            .background(accent)
                            .tvFloatFocus(1.0f, ringColor = AccentStore.onColor)
                            .clickable { onRetry() }
                            .padding(horizontal = du(20f), vertical = du(10f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Try again", color = AccentStore.onColor, fontSize = su(15f), fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            entries == null -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    com.xanyme.app.ui.theme.MotionProgressIndicator(color = accent)
                    Text(
                        "Loading this week's schedule…",
                        color = TvColors.Secondary,
                        fontSize = su(15f),
                        modifier = Modifier.padding(top = du(16f))
                    )
                }
            }

            entries.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Nothing airing this week for the shows we found.",
                        color = TvColors.Text,
                        fontSize = su(20f),
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            else -> {
                val sections = remember(entries, watchingIds) {
                    buildScheduleSections(entries, watchingIds, today, zone)
                }
                fun isWatching(e: AiringScheduleEntry) =
                    e.media?.id?.let { it in watchingIds } == true
                // My List = the same day schedule filtered to
                // Watching library entries (C-B12).
                val days = sections.days.map { day ->
                    if (myListTab) day.copy(entries = day.entries.filter { isWatching(it) }) else day
                }
                // "From your list" rail (C-B13): today's Watching
                // entries — the live pinnedToday — as a rail ABOVE
                // the day strip, in frame metrics.
                if (sections.pinnedToday.isNotEmpty()) {
                    Text(
                        "From your list",
                        color = TvColors.Text,
                        fontSize = su(20f),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = du(0f), top = du(20f), bottom = du(10f))
                    )
                    LazyRow(
                        modifier = Modifier.height(du(264f)),
                        contentPadding = PaddingValues(start = du(0f), end = du(24f)),
                        horizontalArrangement = Arrangement.spacedBy(du(16f))
                    ) {
                        itemsIndexed(
                            sections.pinnedToday,
                            key = { i, e -> "pinned-$i-${e.media?.id}-${e.episode}-${e.airingAt}" }
                        ) { _, entry ->
                            TvScheduleCard(entry, nowSec, zone) { entry.media?.let { onOpenDetails(it) } }
                        }
                    }
                }
                // Day strip: height 64u, H40u padding, item gap
                // 12u, 7 days from today.
                val week = remember(today) { (0..6).map { today.plusDays(it.toLong()) } }
                LazyRow(
                    modifier = Modifier.height(du(64f)),
                    contentPadding = PaddingValues(horizontal = du(40f)),
                    horizontalArrangement = Arrangement.spacedBy(du(12f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(week, key = { d -> d.toString() }) { date ->
                        val selected = date == selectedDate
                        val chipShape = RoundedCornerShape(du(20f))
                        Box(
                            modifier = Modifier
                                .clip(chipShape)
                                .background(if (selected) accent else TvColors.Surface2)
                                .tvFloatFocus(
                                    1.0f,
                                    ringColor = if (selected) {
                                        AccentStore.onColor
                                    } else {
                                        accent
                                    }
                                )
                                .clickable { selectedDate = date }
                                .padding(horizontal = du(20f), vertical = du(10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${scheduleDayLabel(date, today)} ${date.dayOfMonth}",
                                color = if (selected) com.xanyme.app.ui.theme.AccentStore.onColor else TvColors.Secondary,
                                fontSize = su(15f),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                // The selected day's rail: height 264u (poster
                // 190 + gap 6 + line ≈15 + focus/shadow ≈34 +
                // slack ≈19, C-B2).
                val dayEntries = days.firstOrNull { it.date == selectedDate }?.entries ?: emptyList()
                if (dayEntries.isEmpty()) {
                    Text(
                        if (myListTab) "None of your shows air this day."
                        else "Nothing airing this day.",
                        color = TvColors.Secondary,
                        fontSize = su(15f),
                        modifier = Modifier.padding(start = du(0f), top = du(16f))
                    )
                } else {
                    LazyRow(
                        modifier = Modifier.height(du(264f)),
                        contentPadding = PaddingValues(start = du(0f), end = du(24f)),
                        horizontalArrangement = Arrangement.spacedBy(du(16f))
                    ) {
                        itemsIndexed(
                            dayEntries,
                            key = { i, e -> "${selectedDate}-$i-${e.media?.id}-${e.episode}-${e.airingAt}" }
                        ) { _, entry ->
                            TvScheduleCard(entry, nowSec, zone) { entry.media?.let { onOpenDetails(it) } }
                        }
                    }
                }
            }
        }
    }
    }
    // 1.17.10: the page host owns entry focus.
    if (shellFocus != null) {
        TvPageFocusHost(
            route = "schedule",
            coordinator = shellFocus,
            preferredTargetGate = chipGate,
            fallbackAnchorGate = chipGate,
            modifier = Modifier.fillMaxSize()
        ) { _ ->
            scheduleBody()
        }
    } else {
        scheduleBody()
    }
}

/**
 * One Schedule rail card (spec §3.6): 134u wide, poster
 * 134×190u radius 10u, tvFloatFocus 1.06, the temporal air pill
 * at the poster's top-left (6/6u), and ONE 11u line under the
 * poster (gap 6u) — "Ep {n} · {time}". No title under the card;
 * the title is the card's content description (focus label).
 */
@Composable
private fun TvScheduleCard(
    entry: AiringScheduleEntry,
    nowSec: Long,
    zone: ZoneId,
    onClick: () -> Unit
) {
    val media = entry.media ?: return
    val accent = AccentStore.current.color
    val pillLabel = airPillLabel(entry.airingAt ?: 0L, nowSec)
    Column(modifier = Modifier.width(du(134f))) {
        Box(
            modifier = Modifier
                .size(du(134f), du(190f))
                // Dynamic glow reaches Schedule cards too
                // (their AniList colour is already fetched).
                .tvFloatFocus(
                    1.05f,
                    glowColor = com.xanyme.app.ui.theme
                        .heroAccentColor(media.coverImage?.color),
                    glowRing = true
                )
                .clip(RoundedCornerShape(du(10f)))
                .background(TvColors.Surface2)
                .clickable { onClick() }
        ) {
            val density = LocalDensity.current
            val cellUrl = remember(media.id, media.coverImage) { media.coverUrl().orEmpty() }
            val cellWpx = with(density) { du(134f).roundToPx() }
            val cellHpx = with(density) { du(190f).roundToPx() }
            val cellCtx = LocalContext.current
            val cellRequest = remember(cellUrl, cellWpx, cellHpx) {
                ImageRequest.Builder(cellCtx)
                    .data(cellUrl)
                    .size(cellWpx, cellHpx)
                    .precision(Precision.EXACT)
                    .memoryCacheKey("$cellUrl@${cellWpx}x$cellHpx")
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = cellRequest,
                contentDescription = media.titleText(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Air pill: poster top-left 6/6u, padding H7/V3u,
            // radius 999, 10.5u/800 — temporal only (C-B13).
            val pillBg: Color
            val pillFg: Color
            when (pillLabel) {
                "Aired" -> { pillBg = Color.Black.copy(alpha = 0.54f); pillFg = TvColors.Tertiary }
                "Soon" -> { pillBg = accent; pillFg = AccentStore.onColor }
                else -> { pillBg = Color.Black.copy(alpha = 0.54f); pillFg = Color.White }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = du(6f), top = du(6f))
                    .clip(RoundedCornerShape(du(12f)))
                    .background(pillBg)
                    .padding(horizontal = du(7f), vertical = du(3f))
            ) {
                Text(
                    pillLabel,
                    color = pillFg,
                    fontSize = su(10.5f),
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Spacer(modifier = Modifier.height(du(6f)))
        Text(
            "Ep ${entry.episode ?: "?"} · ${airingTimeText(entry.airingAt ?: 0L, zone)}",
            color = TvColors.Secondary,
            fontSize = su(11f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ---- Pure schedule shaping (contract-tested off-device) ----

/** One day of the week page: its date, its heading, its airings. */
internal data class ScheduleDay(
    val date: LocalDate,
    val label: String,
    val entries: List<AiringScheduleEntry>
)

/**
 * The page's shape: today's Watching airings lifted out into
 * [pinnedToday], and everything else in [days], day by day.
 */
internal data class ScheduleSections(
    val pinnedToday: List<AiringScheduleEntry>,
    val days: List<ScheduleDay>
)

/**
 * The query window: today at 00:00 local through the start of
 * the seventh day after it — seven full days, in epoch seconds
 * for AniList's airingAt_greater / airingAt_lesser.
 */
internal fun airingWindow(now: Instant, zone: ZoneId): Pair<Long, Long> {
    val today = now.atZone(zone).toLocalDate()
    val start = today.atStartOfDay(zone).toEpochSecond()
    val end = today.plusDays(7).atStartOfDay(zone).toEpochSecond()
    return start to end
}

/** "Today", "Tomorrow", then the weekday's own name. */
internal fun scheduleDayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
}

/** An airing time in the viewer's own time zone, e.g. "4:30 PM". */
internal fun airingTimeText(epochSec: Long, zone: ZoneId): String =
    DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
        .format(Instant.ofEpochSecond(epochSec).atZone(zone))

/**
 * Shapes raw airings into the page, pure so the ordering rules
 * are pinned off-device:
 *
 *  1. Entries with no time or no show are dropped — there is
 *     nothing truthful to draw for them.
 *  2. Today's airings of Watching shows are lifted into the
 *     pinned section (sorted by time) and leave the day groups,
 *     so a show is never drawn twice.
 *  3. Days run in calendar order; inside a day, Watching shows
 *     come first, then everything by airing time.
 */
internal fun buildScheduleSections(
    entries: List<AiringScheduleEntry>,
    watchingIds: Set<Int>,
    today: LocalDate,
    zone: ZoneId
): ScheduleSections {
    val valid = entries.filter { it.airingAt != null && it.media != null }
    fun isWatching(e: AiringScheduleEntry) = e.media?.id?.let { it in watchingIds } == true
    fun dateOf(e: AiringScheduleEntry) =
        Instant.ofEpochSecond(e.airingAt!!).atZone(zone).toLocalDate()

    val pinned = valid
        .filter { isWatching(it) && dateOf(it) == today }
        .sortedBy { it.airingAt }
    val pinnedSet = pinned.toSet()
    val days = valid
        .filterNot { it in pinnedSet }
        .groupBy { dateOf(it) }
        .toSortedMap()
        .map { (date, dayEntries) ->
            ScheduleDay(
                date = date,
                label = scheduleDayLabel(date, today),
                entries = dayEntries.sortedWith(
                    compareBy<AiringScheduleEntry> { if (isWatching(it)) 0 else 1 }
                        .thenBy { it.airingAt }
                )
            )
        }
    return ScheduleSections(pinnedToday = pinned, days = days)
}
