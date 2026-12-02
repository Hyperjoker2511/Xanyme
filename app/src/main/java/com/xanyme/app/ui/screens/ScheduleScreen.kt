package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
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
import com.xanyme.app.data.AiringScheduleEntry
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.Media
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.SurfaceFill
import com.xanyme.app.ui.theme.SurfaceVariantDark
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
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    // First focus on a fresh visit — except on the
                    // error state, where Retry below is the
                    // primary action and takes the claim instead.
                    .tvInitialFocusIf(isTv && !failed)
                    .tvFocus(isTv, RoundedCornerShape(24.dp))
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
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .then(if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) { Text("Try again", fontSize = 16.sp) }
                }
            }

            entries == null -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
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
                        .padding(horizontal = sidePad)
                ) {
                    if (sections.pinnedToday.isNotEmpty()) {
                        item {
                            SectionTitle(
                                "Your shows today",
                                isTv,
                                modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
                            )
                        }
                        items(
                            sections.pinnedToday,
                            key = { e -> "pinned-${e.media?.id}-${e.episode}-${e.airingAt}" }
                        ) { entry ->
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
                        items(
                            day.entries,
                            key = { e -> "${day.date}-${e.media?.id}-${e.episode}-${e.airingAt}" }
                        ) { entry ->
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
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(media.coverUrl().orEmpty())
                    .size(with(density) { thumbW.roundToPx() }, with(density) { thumbH.roundToPx() })
                    .crossfade(false)
                    .build(),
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
