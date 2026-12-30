package com.xanyme.app.ui.screens


import androidx.compose.foundation.background
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.size.Precision
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.HistoryEntry
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.focus.onFocusChanged
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.tvClaimFocusUntilDelivered
import com.xanyme.app.ui.components.cardGlowShadow
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.tv.LocalTvFocusReporter
import com.xanyme.app.ui.tv.LocalTvShellFocus
import com.xanyme.app.ui.tv.TvPageFocusHost
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.theme.SurfaceFill
import com.xanyme.app.ui.tv.TvColors
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.su
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The History page (1.17.9 — the owner's ruling: "It should
 * have history bar on nav bar. Continue watching is only for
 * some recent viewed anime — can't dump on it all history").
 *
 * Continue Watching on Home stays what it is — the recent
 * few, in progress. THIS page is the full record: every
 * anime the viewer has watched, newest first, one row per
 * anime carrying its poster, its title, the last episode
 * watched and when, and the saved position of that episode
 * when one exists. A tap opens the anime's Details, where
 * Play resumes exactly as the Continue Watching card does.
 *
 * The data is the history table the player already writes
 * on every persist (a row per episode play, written when
 * playback starts counting — including plays that run to
 * the end: the end-of-episode persist inserts it too), so
 * finished watches and dropped-off watches are both here;
 * the table is not an in-progress list. Rows are grouped
 * per anime here, at read time — the stored rows keep
 * their per-episode grain.
 */
/** History watch-totals header (Aperture adopt), pure. */
internal fun historyTotalsLabel(episodes: Int, shows: Int): String =
    if (episodes <= 0) {
        "Watched on this device, newest first — history doesn't sync"
    } else {
        "$episodes episode${if (episodes == 1) "" else "s"} · " +
            "$shows show${if (shows == 1) "" else "s"} watched on this device"
    }

/**
 * One row per (mediaId, episode), newest first
 * (1.23.17). Defence in depth behind the unique
 * index + migration: even a pre-migration duplicate
 * set renders once, keeping the newest time and the
 * newest non-blank title/cover among its twins.
 */
internal fun dedupeHistoryEntries(
    rows: List<HistoryEntry>
): List<HistoryEntry> =
    rows.groupBy { it.mediaId to it.episode }
        .values
        .map { twins ->
            val newest = twins.maxByOrNull { it.watchedAt }!!
            val byNewest = twins.sortedByDescending { it.watchedAt }
            newest.copy(
                title = byNewest.firstOrNull { it.title.isNotBlank() }
                    ?.title ?: newest.title,
                coverUrl = byNewest.firstOrNull {
                    !it.coverUrl.isNullOrBlank()
                }?.coverUrl ?: newest.coverUrl
            )
        }
        .sortedByDescending { it.watchedAt }

/** Blank title/cover heal from the Library; the row
 *  never renders empty — last resort is the episode. */
internal fun healHistoryEntry(
    entry: HistoryEntry,
    libraryTitle: String?,
    libraryCover: String?
): HistoryEntry = entry.copy(
    title = entry.title.ifBlank {
        libraryTitle?.takeIf { it.isNotBlank() }
            ?: "Episode ${entry.episode}"
    },
    coverUrl = entry.coverUrl?.takeIf { it.isNotBlank() }
        ?: libraryCover
)

@Composable
fun HistoryScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenDetails: (Int) -> Unit,
    // 1.17.10: the empty state's door (TV) — wired by
    // MainActivity to the Search tab.
    onBrowse: () -> Unit = {},
    // Patch 5 sweep: a source-only show (synthetic
    // negative id, no AniList match) watched from its
    // source page wrote a history row that could never
    // open — phone row showed a play icon, TV row was
    // focusable pass-through. It opens its source page
    // now, exactly like Library's openEntry.
    onOpenSourceShow: (String) -> Unit = {},
    // Resume door (1.23.17): play this exact episode
    // (saved progress resumes the place). Card tap
    // still opens Details.
    onResumeEpisode: (Int, Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val navClearance =
        com.xanyme.app.ui.components.rememberPhoneNavClearance()
    val rawHistory by db.history().all().collectAsState(initial = emptyList())
    val progressRows by db.progress().recentFlow().collectAsState(initial = emptyList())
    val libraryRows by db.library().all().collectAsState(initial = emptyList())
    // Self-heal on open (1.23.17): episodes whose
    // progress saved but whose history row was skipped
    // (owner's Demon Slayer E19) come back; blank
    // rows heal from the Library. Backfill runs ONCE
    // (flagged): running it every open would resurrect
    // rows the viewer removed / cleared, because their
    // progress rows still exist. Heal is safe to repeat.
    LaunchedEffect(db) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val prefs = android.preference.PreferenceManager
                    .getDefaultSharedPreferences(context)
                if (!prefs.getBoolean("history_backfill_v8_done", false)) {
                    db.history().backfillFromProgress()
                    prefs.edit()
                        .putBoolean("history_backfill_v8_done", true)
                        .apply()
                }
                db.history().healBlankFromLibrary()
            }
        }
    }
    val history: List<HistoryEntry> = remember(rawHistory, libraryRows) {
        val libraryById = libraryRows.associateBy { it.mediaId }
        val deduped = dedupeHistoryEntries(rawHistory)
        deduped.map { entry ->
            val lib = libraryById[entry.mediaId]
            // Sibling heal before any placeholder: another
            // episode of the same show may carry the title.
            val sibling = deduped
                .filter { it.mediaId == entry.mediaId }
                .sortedByDescending { it.watchedAt }
            healHistoryEntry(
                entry,
                lib?.title ?: sibling.firstOrNull {
                    it.title.isNotBlank()
                }?.title,
                lib?.coverUrl ?: sibling.firstOrNull {
                    !it.coverUrl.isNullOrBlank()
                }?.coverUrl
            )
        }
    }
    // 1.22.2: TvShell already insets tab content inside the
    // safe frame; adding sidePad again shrank TV History.
    val sidePad = if (isTv) 0.dp else SafeMargins.margin(context, isTv)
    val timeFormat = remember { SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH) }

    // One row per anime: its newest history entry, newest
    // first. The progress join is by (mediaId, that episode)
    // first, then the anime's newest progress of any episode.
    val animeRows: List<HistoryEntry> = remember(history) {
        history.groupBy { it.mediaId }
            .values
            .mapNotNull { rows ->
                val newest = rows.maxByOrNull { it.watchedAt }
                    ?: return@mapNotNull null
                // A blank-titled newest episode heals from
                // any sibling episode of the same show.
                val siblingTitle = rows.sortedByDescending { it.watchedAt }
                    .firstOrNull {
                        it.title.isNotBlank() &&
                            !it.title.startsWith("Episode ")
                    }?.title
                val siblingCover = rows.sortedByDescending { it.watchedAt }
                    .firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl
                healHistoryEntry(newest, siblingTitle, siblingCover)
            }
            .sortedByDescending { it.watchedAt }
    }
    val progressByMedia = remember(progressRows) {
        progressRows.groupBy { it.mediaId }
    }
    val historyScope =
        androidx.compose.runtime.rememberCoroutineScope()
    fun openEntry(entry: HistoryEntry) {
        if (entry.mediaId > 0) {
            // Instant shell (1.22.74): history row stub.
            com.xanyme.app.data.DetailsPartialSeedCache.put(
                com.xanyme.app.data.Media(
                    id = entry.mediaId,
                    title = com.xanyme.app.data.MediaTitle(
                        english = entry.title
                    ),
                    coverImage = com.xanyme.app.data.CoverImage(
                        large = entry.coverUrl
                    )
                )
            )
            onOpenDetails(entry.mediaId)
            return
        }
        historyScope.launch {
            val ref = db.sourceShow()
                .refForTitle(entry.mediaId)
            val source = ref?.let {
                com.xanyme.app.data.LoadedExtensions
                    .byId(it.sourceId)
            }
            if (ref != null && source != null) {
                val token = com.xanyme.app.data
                    .SourceShowStore.put(
                        source,
                        eu.kanade.tachiyomi.animesource
                            .model.SAnime.create().apply {
                                url = ref.animeUrl
                                if (ref.animeTitle
                                        .isNotBlank()
                                ) {
                                    title = ref.animeTitle
                                }
                            }
                    )
                onOpenSourceShow(token)
            } else {
                android.widget.Toast.makeText(
                    context,
                    "This entry can't be opened — " +
                        "its source isn't installed " +
                        "any more.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    if (!isTv) {
        PhoneHistory(
            history = history,
            progressByMedia = progressByMedia,
            sidePad = sidePad,
            onOpenEntry = { openEntry(it) },
            onResumeEpisode = onResumeEpisode,
            onBrowse = onBrowse,
            onRemove = { e ->
                kotlinx.coroutines.CoroutineScope(
                    kotlinx.coroutines.Dispatchers.IO
                ).launch { db.history().deleteOne(e.mediaId, e.episode) }
            },
            onClearAll = {
                kotlinx.coroutines.CoroutineScope(
                    kotlinx.coroutines.Dispatchers.IO
                ).launch { db.history().clearAll() }
            }
        )
        return
    }

    // 1.17.10: the page host's targets — the first row's
    // gate when rows exist, the empty state's button gate
    // when they don't (both always composed in their case).
    val firstRowGate = remember { FocusGate() }
    val emptyGate = remember { FocusGate() }
    // Distinct host fallback (fresh review): preferred and
    // fallback were the SAME gate, so a claimant that never
    // composed left the ladder with no second rung. The
    // fallback gate rides the first row (always composed
    // when rows exist, made focusable below) whenever the
    // claimant is deeper in the list.
    val fallbackRowGate = remember { FocusGate() }
    // Claimant row (1.22.8): first focusable row, not
    // blindly row 0 (a mediaId<=0 first row stranded it).
    val claimIndex = historyClaimIndex(animeRows.map { it.mediaId })
    val shellFocus = LocalTvShellFocus.current
    // Claimant below the fold (fresh review): many
    // unopenable rows first can push the claimant past the
    // first screenful, uncomposed, its gate never attaching.
    // Scroll it into composition once on entry (only when it
    // is not already visible, so the normal top-of-list
    // landing never jumps); the host claim then lands on a
    // composed row, with the first-row fallback behind it.
    val listState = rememberLazyListState()
    var claimScrollDone by remember { mutableStateOf(false) }
    LaunchedEffect(claimIndex, animeRows.size) {
        if (claimIndex > 0 && !claimScrollDone) {
            var frames = 0
            while (listState.layoutInfo.visibleItemsInfo.isEmpty() &&
                frames < 30
            ) {
                withFrameNanos { }
                frames++
            }
            // Lazy index: header item, then the rows (the
            // empty-state item only composes when claim < 0).
            val claimantLazyIndex = 1 + claimIndex
            val visible = listState.layoutInfo.visibleItemsInfo
                .map { it.index }
            if (visible.isNotEmpty() &&
                claimantLazyIndex !in visible
            ) {
                listState.scrollToItem(claimantLazyIndex)
            }
            claimScrollDone = true
        }
    }

    val historyList: @Composable () -> Unit = {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = sidePad),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            bottom = if (isTv) 0.dp else navClearance
        )
    ) {
        item {
            if (isTv) {
                Column(modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)) {
                    Text(
                        "History",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = su(32f),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        historyTotalsLabel(history.size, animeRows.size),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = su(15f),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            } else {
                // Mobile redesign (1.21.0).
                com.xanyme.app.ui.components.MobileHeader(
                    title = "History",
                    subtitle = "Watched on this device, newest first — history doesn't sync",
                    chip = "${animeRows.size} shows",
                    modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)
                )
            }
        }
        if (animeRows.isEmpty() || claimIndex < 0) {
            item {
                Column {
                    Text(
                        if (animeRows.isEmpty()) {
                            "Nothing here yet. Anime you watch will appear in this list."
                        } else {
                            "These entries can't be opened from here."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = if (isTv) su(15f) else 15.sp,
                        modifier = Modifier.padding(top = 24.dp)
                    )
                    // 1.17.10 (audit: an empty TV History
                    // had NO focusable element at all): a
                    // real button, in plain words — it is
                    // also the page host's fallback anchor.
                    // 1.18.3: the phone gets the same door
                    // (its empty page was a dead end).
                    run {
                        Button(shape = RoundedCornerShape(12.dp), 
                            onClick = onBrowse,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .padding(top = 16.dp)
                                .focusGate(emptyGate)
                        ) { Text("Find something to watch") }
                    }
                }
            }
        }
        itemsIndexed(
            animeRows,
            key = { _, e -> "hist-tv-${e.mediaId}" }
        ) { index, entry ->
            val progress = progressByMedia[entry.mediaId]?.let { rows ->
                rows.firstOrNull { it.episode == entry.episode } ?: rows.firstOrNull()
            }
            HistoryRow(
                entry = entry,
                progress = progress,
                watchedLabel = timeFormat.format(Date(entry.watchedAt)),
                isTv = isTv,
                claimFocus = isTv && index == claimIndex,
                gate = when {
                    isTv && index == claimIndex -> firstRowGate
                    // First row carries the distinct fallback
                    // gate while the claimant sits deeper.
                    isTv && index == 0 && claimIndex > 0 ->
                        fallbackRowGate
                    else -> null
                },
                onClick = { openEntry(entry) }
            )
        }
        item { Spacer(modifier = Modifier.height(48.dp)) }
    }
    }
    // 1.17.10: the page host owns entry focus on TV.
    if (isTv && shellFocus != null) {
        TvPageFocusHost(
            route = "history",
            coordinator = shellFocus,
            preferredTargetGate = if (claimIndex < 0) emptyGate else firstRowGate,
            // Always a DISTINCT gate from the preferred one:
            // first-row fallback when the claimant is deep,
            // otherwise the other state's gate (unattached
            // then, and the host-group rung covers entry).
            fallbackAnchorGate = when {
                claimIndex > 0 -> fallbackRowGate
                claimIndex == 0 -> emptyGate
                else -> firstRowGate
            },
            modifier = Modifier.fillMaxSize()
        ) { _ ->
            historyList()
        }
    } else {
        historyList()
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    progress: com.xanyme.app.data.WatchProgress?,
    watchedLabel: String,
    isTv: Boolean,
    claimFocus: Boolean,
    onClick: (() -> Unit)?,
    // 1.17.10: the first row's counted gate (the page
    // host's target); null on every other row.
    gate: FocusGate? = null
) {
    val focusReporter = LocalTvFocusReporter.current
    val posterW = if (isTv) du(64f) else 62.dp
    val posterH = if (isTv) du(96f) else 93.dp
    val shape = RoundedCornerShape(if (isTv) du(14f) else 20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .then(
                if (claimFocus) {
                    Modifier.tvClaimFocusUntilDelivered(true)
                } else {
                    Modifier
                }
            )
            .then(if (gate != null) Modifier.focusGate(gate) else Modifier)
            .onFocusChanged { state ->
                if (state.isFocused && gate != null) focusReporter?.invoke(gate)
            }
            .cardGlowShadow(shape)
            .tvRowFocus(isTv, shape)
            .clip(shape)
            .background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        SurfaceFill
                    )
                )
            )
            .then(
                when {
                    onClick != null ->
                        Modifier.clickable { onClick() }
                    // Fallback-gate row (unopenable entry):
                    // focusable so the host fallback can land
                    // and D-pad travel can pass through it to
                    // the real rows below.
                    gate != null -> Modifier.focusable()
                    else -> Modifier
                }
            )
            .padding(if (isTv) du(12f) else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(posterW, posterH)
                .clip(RoundedCornerShape(if (isTv) du(6f) else 6.dp))
                .background(TvColors.Surface2)
        ) {
            if (entry.coverUrl != null) {
                AsyncImage(
                    model = coil.request.ImageRequest.Builder(
                        androidx.compose.ui.platform.LocalContext.current
                    ).data(
                        com.xanyme.app.data.upgradeAniListCoverUrl(entry.coverUrl)
                    ).size(216, 312)
                        .precision(coil.size.Precision.EXACT)
                        .memoryCacheKey(
                            "${com.xanyme.app.data.upgradeAniListCoverUrl(entry.coverUrl)}@216x312"
                        ).crossfade(false).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(modifier = Modifier.width(if (isTv) du(14f) else 14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = if (isTv) su(17f) else 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "Episode ${entry.episode}  •  $watchedLabel",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = if (isTv) su(14f) else 14.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
            if (progress != null && progress.durationMs > 0) {
                val fraction = (progress.positionMs.toFloat() / progress.durationMs.toFloat())
                    .coerceIn(0f, 1f)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = if (isTv) du(8f) else 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .then(
                                if (isTv) Modifier.width(du(180f))
                                else Modifier.weight(1f)
                            )
                            .height(if (isTv) du(5f) else 5.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction)
                                .background(AccentStore.current.color)
                        )
                    }
                    Spacer(modifier = Modifier.width(if (isTv) du(10f) else 10.dp))
                    Text(
                        "Left at ${historyClock(progress.positionMs)} of ${historyClock(progress.durationMs)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = if (isTv) su(13f) else 13.sp
                    )
                }
            }
        }
        // Visual Resume door (1.23.17): the row itself
        // stays the one focusable/clickable target, so
        // D-pad travel is exactly as before.
        Spacer(modifier = Modifier.width(if (isTv) du(14f) else 14.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(if (isTv) du(14f) else 14.dp))
                .background(MaterialTheme.colorScheme.primary)
                .padding(
                    horizontal = if (isTv) du(16f) else 16.dp,
                    vertical = if (isTv) du(9f) else 9.dp
                )
        ) {
            Text(
                "▶ Open",
                color = MaterialTheme.colorScheme.onPrimary,
                fontSize = if (isTv) su(14f) else 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

/** First row that can take focus: every row opens now
 *  (Patch 5 sweep — source-only rows open their source
 *  page, unopenable ones say so), so the claimant is
 *  simply the first row, or -1 when the list is empty. */
internal fun historyClaimIndex(mediaIds: List<Int>): Int =
    if (mediaIds.isEmpty()) -1 else 0

private fun historyClock(ms: Long): String {
    if (ms <= 0) return "0:00"
    val sec = (ms / 1000).toInt()
    return "%d:%02d".format(sec / 60, sec % 60)
}

/** Pack History (1.22.0, phone): ScreenTitle + clear door,
 *  search pill, All/In progress/Finished chips, date groups
 *  (Today/Yesterday/date), landscape-thumb cards r22 with
 *  progress + remove-one. Real history rows only. */
@Composable
private fun PhoneHistory(
    history: List<HistoryEntry>,
    progressByMedia: Map<Int, List<com.xanyme.app.data.WatchProgress>>,
    sidePad: androidx.compose.ui.unit.Dp,
    onOpenEntry: (HistoryEntry) -> Unit,
    onResumeEpisode: (Int, Int) -> Unit,
    onBrowse: () -> Unit,
    onRemove: (HistoryEntry) -> Unit,
    onClearAll: () -> Unit
) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val navClearance =
        com.xanyme.app.ui.components.rememberPhoneNavClearance()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var clearOpen by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH) }
    fun dayLabel(ts: Long): String {
        val cal = java.util.Calendar.getInstance()
        val today = cal.get(java.util.Calendar.DAY_OF_YEAR) to
            cal.get(java.util.Calendar.YEAR)
        cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        val yesterday = cal.get(java.util.Calendar.DAY_OF_YEAR) to
            cal.get(java.util.Calendar.YEAR)
        val d = java.util.Calendar.getInstance()
            .apply { timeInMillis = ts }
        val key = d.get(java.util.Calendar.DAY_OF_YEAR) to
            d.get(java.util.Calendar.YEAR)
        return when (key) {
            today -> "Today"
            yesterday -> "Yesterday"
            else -> SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH)
                .format(Date(ts))
        }
    }
    // Mark-watched pick (Patch F3) rules Finished here
    // too — one threshold everywhere.
    val finishedFraction = PlayerPrefs.markWatchedFraction(
        android.preference.PreferenceManager
            .getDefaultSharedPreferences(
                androidx.compose.ui.platform.LocalContext.current
            )
    )
    val shown = history.filter { e ->
        val prog = progressByMedia[e.mediaId]
            ?.firstOrNull { it.episode == e.episode }
        val finished = prog != null && prog.durationMs > 0 &&
            prog.positionMs >= prog.durationMs * finishedFraction
        when (filter) {
            "progress" -> !finished
            "done" -> finished
            else -> true
        } && (query.isBlank() ||
            e.title.contains(query.trim(), ignoreCase = true))
    }
    val groups = shown.groupBy { dayLabel(it.watchedAt) }
    LazyColumn(
        modifier = Modifier.fillMaxSize()
            .background(com.xanyme.app.ui.components.Pack.Bg),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = ad.gutter, end = ad.gutter, bottom = navClearance
        ),
        verticalArrangement = Arrangement.spacedBy(ad.dp(10f))
    ) {
        item {
            com.xanyme.app.ui.components.MobileHeader(
                title = "History",
                subtitle = if (history.isEmpty())
                    "Everything you watch on this device shows up here"
                else historyTotalsLabel(
                    history.size,
                    history.map { it.mediaId }.distinct().size
                ),
                right = if (history.isNotEmpty()) {
                    {
                        Box(
                            modifier = Modifier.size(ad.dp(44f))
                                .clip(RoundedCornerShape(12.dp))
                                .background(com.xanyme.app.ui.components.Pack.Card2)
                                .clickable { clearOpen = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("🗑", color = Color.White, fontSize = ad.sp(17f))
                        }
                    }
                } else null
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().height(ad.dp(48f))
                    .clip(RoundedCornerShape(12.dp))
                    .background(com.xanyme.app.ui.components.Pack.Card)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("⌕", color = com.xanyme.app.ui.components.Pack.Muted,
                    fontSize = ad.sp(19f))
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        color = com.xanyme.app.ui.components.Pack.Text, fontSize = ad.sp(15f)
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(com.xanyme.app.ui.components.Pack.Text),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.padding(start = 10.dp)) {
                            if (query.isEmpty()) {
                                Text("Search your history",
                                    color = com.xanyme.app.ui.components.Pack.Muted,
                                    fontSize = ad.sp(15f))
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                if (query.isNotEmpty()) {
                    Text("✕", color = com.xanyme.app.ui.components.Pack.Muted,
                        fontSize = ad.sp(16f),
                        modifier = Modifier.clickable { query = "" }
                            .padding(6.dp))
                }
            }
            Row(
                modifier = Modifier.padding(top = ad.dp(12f)),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "all" to "All", "progress" to "In progress",
                    "done" to "Finished"
                ).forEach { (key, label) ->
                    com.xanyme.app.ui.components.MobileChip(
                        label = label, selected = filter == key,
                        onClick = { filter = key }
                    )
                }
            }
        }
        if (shown.isEmpty()) {
            item {
                com.xanyme.app.ui.components.MobileEmpty(
                    title = if (history.isEmpty()) "No history yet"
                    else "No matches",
                    text = if (history.isEmpty())
                        "Start an episode and it will be saved here, so you can pick up where you left off."
                    else "Try another word or filter.",
                    actionLabel = if (history.isEmpty()) "Go to Home" else null,
                    onAction = if (history.isEmpty()) onBrowse else null
                )
            }
        }
        groups.forEach { (label, entries) ->
            item(key = "day-$label") {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(top = ad.dp(16f), bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(label, color = com.xanyme.app.ui.components.Pack.Text,
                        fontSize = ad.sp(17f), fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.width(ad.dp(8f)))
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                            .padding(horizontal = ad.dp(8f), vertical = ad.dp(2f))
                    ) {
                        Text(
                            "${entries.size} episode${if (entries.size == 1) "" else "s"}",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = ad.sp(11.5f),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            itemsIndexed(entries, key = { _, e ->
                "hist-${e.mediaId}-${e.episode}"
            }) { _, entry ->
                val prog = progressByMedia[entry.mediaId]
                    ?.firstOrNull { it.episode == entry.episode }
                val fraction = if (prog != null && prog.durationMs > 0) {
                    (prog.positionMs.toFloat() / prog.durationMs)
                        .coerceIn(0f, 1f)
                } else 0f
                val finished = fraction >= finishedFraction.toFloat()
                // Beautiful card (1.23.17, owner: "History
                // also not good ui it's just plain"): real
                // portrait poster with glow, soft gradient
                // card in the current theme, episode + %
                // pills, clear progress, big Resume door.
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .cardGlowShadow(RoundedCornerShape(24.dp))
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(
                                    com.xanyme.app.ui.components.Pack.Card2,
                                    com.xanyme.app.ui.components.Pack.Card
                                )
                            )
                        )
                        .clickable { onOpenEntry(entry) }
                        .padding(ad.dp(12f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.width(ad.dp(76f)).height(ad.dp(110f))
                            .cardGlowShadow(RoundedCornerShape(16.dp))
                            .clip(RoundedCornerShape(16.dp))
                            .background(com.xanyme.app.ui.components.Pack.Card2),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!entry.coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = coil.request.ImageRequest.Builder(
                                    androidx.compose.ui.platform.LocalContext.current
                                ).data(
                                    com.xanyme.app.data.upgradeAniListCoverUrl(entry.coverUrl)
                                ).size(228, 330)
                                    .precision(coil.size.Precision.EXACT)
                                    .memoryCacheKey(
                                        "${com.xanyme.app.data.upgradeAniListCoverUrl(entry.coverUrl)}@228x330"
                                    ).crossfade(false).build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier.fillMaxSize()
                                    .background(
                                        androidx.compose.ui.graphics.Brush.verticalGradient(
                                            listOf(
                                                Color.Transparent,
                                                Color.Black.copy(alpha = 0.45f)
                                            )
                                        )
                                    )
                            )
                        } else {
                            Text("▶", color = com.xanyme.app.ui.components.Pack.Muted,
                                fontSize = ad.sp(22f))
                        }
                        Box(
                            modifier = Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = ad.dp(8f))
                                .size(ad.dp(34f))
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.92f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("▶", color = Color.Black, fontSize = ad.sp(13f))
                        }
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = ad.dp(14f))) {
                        Row(verticalAlignment = Alignment.Top) {
                            Text(entry.title, color = com.xanyme.app.ui.components.Pack.Text,
                                fontSize = ad.sp(16.5f),
                                fontWeight = FontWeight.Bold, maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f))
                            Text("✕", color = com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.5f),
                                fontSize = ad.sp(16f),
                                modifier = Modifier.clickable { onRemove(entry) }
                                    .padding(ad.dp(10f)))
                        }
                        Row(
                            modifier = Modifier.padding(top = ad.dp(6f)),
                            horizontalArrangement = Arrangement.spacedBy(ad.dp(6f))
                        ) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                                    .padding(horizontal = ad.dp(8f), vertical = ad.dp(3f))
                            ) {
                                Text("Episode ${entry.episode}",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = ad.sp(11.5f),
                                    fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = ad.dp(8f), vertical = ad.dp(3f))
                            ) {
                                Text(
                                    when {
                                        finished -> "Finished"
                                        fraction > 0f -> "${(fraction * 100).toInt()}% watched"
                                        else -> "Watched"
                                    },
                                    color = com.xanyme.app.ui.components.Pack.Muted,
                                    fontSize = ad.sp(11.5f),
                                    fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                        if (fraction > 0f) {
                            Box(
                                modifier = Modifier.fillMaxWidth()
                                    .padding(top = ad.dp(10f))
                                    .height(ad.dp(5f))
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxWidth(fraction)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .padding(top = ad.dp(10f)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(fmt.format(Date(entry.watchedAt)),
                                color = com.xanyme.app.ui.components.Pack.Muted,
                                fontSize = ad.sp(12f), maxLines = 1,
                                modifier = Modifier.weight(1f))
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable {
                                        if (entry.mediaId > 0) {
                                            onResumeEpisode(
                                                entry.mediaId, entry.episode
                                            )
                                        } else {
                                            onOpenEntry(entry)
                                        }
                                    }
                                    .padding(
                                        horizontal = ad.dp(14f),
                                        vertical = ad.dp(7f)
                                    )
                            ) {
                                Text(
                                    when {
                                        entry.mediaId <= 0 -> "▶ Open"
                                        finished -> "Watch again"
                                        else -> "▶ Resume"
                                    },
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontSize = ad.sp(12.5f),
                                    fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
    if (clearOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { clearOpen = false },
            containerColor = com.xanyme.app.ui.components.Pack.Card,
            title = { Text("Clear all history?", color = com.xanyme.app.ui.components.Pack.Text) },
            text = {
                com.xanyme.app.ui.theme.MotionDialogWindow()
                Text(
                    "This removes your watch record on this phone. " +
                        "Your Library and tracker lists stay as they are.",
                    color = com.xanyme.app.ui.components.Pack.Muted
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(shape = RoundedCornerShape(12.dp), onClick = {
                    clearOpen = false; onClearAll()
                }) { Text("Clear history", color = com.xanyme.app.ui.theme.SemanticColors.Error) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = { clearOpen = false }
                ) { Text("Keep it", color = com.xanyme.app.ui.components.Pack.Text) }
            }
        )
    }
}
