package com.xanyme.app.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.tv.TvWindowInfo
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.SurfaceFill
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The Diagnostics screen (1.1.9): every source failure the app has
 * saved — the install check, a title load, a playback attempt —
 * with the source, the stage, the time, a plain-words summary and,
 * one tap in, the FULL error text. Reachable from Settings and
 * linked from the player's error views. This is the owner's
 * "can't always refer to you" answer: when something fails, the
 * evidence is already here, readable and copyable.
 */
@Composable
fun DiagnosticsScreen(
    isTv: Boolean,
    db: AppDatabase,
    onBack: () -> Unit
) {
    // Own Back handling (1.17.9): until now this screen —
    // like Schedule, Source details, Source browse and
    // Details — carried NO BackHandler and relied solely on
    // the NavController's dispatcher callback to pop it.
    // On the owner's box that single framework callback did
    // not fire here and the press fell through to the
    // activity default: Back on Diagnostics EXITED THE APP.
    // The TV shell's doc has always said full-screen routes
    // "keep their own Back handling"; this is that handling,
    // wired to the same onBack the Back button calls. An
    // open dialog's own dispatcher callback is registered
    // after this one, so dialogs still get Back first.
    BackHandler { onBack() }
    val entries by db.diagnostics().recent().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var expandedId by remember { mutableStateOf<Long?>(null) }
    // Filter chips + summary counts (Aperture small
    // borrowing): All / Playback / Sources / System.
    var diagFilter by remember { mutableStateOf("All") }
    val visibleEntries = if (diagFilter == "All") {
        entries
    } else {
        entries.filter {
            com.xanyme.app.data.Diagnostics.categoryOf(it.stage) ==
                diagFilter
        }
    }
    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(
        androidx.compose.ui.platform.LocalContext.current, isTv
    )
    val timeFormat = remember { SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isTv) Modifier.fillMaxWidth(0.82f) else Modifier.fillMaxWidth())
            .padding(horizontal = sidePad),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            bottom = if (isTv) 0.dp else com.xanyme.app.ui.components.rememberPhoneNavClearance()
        )
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Report a problem",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = if (isTv) 32.sp else 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        com.xanyme.app.data.Diagnostics
                            .summaryCounts(entries.map { it.stage }) +
                            " — newest first",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    // The measured window (1.16.0): the same facts
                    // the TV shell writes as its cold-start Window
                    // entry, shown here so a size problem can be
                    // read off this screen directly. TvWindowInfo
                    // is published by the TV shell, so on the phone
                    // (no TV shell) it is null and this line simply
                    // does not appear.
                    TvWindowInfo.current?.let { window ->
                        Text(
                            "Window: ${window.widthPx}×${window.heightPx} px · " +
                                "${windowDpText(window.widthDp)}×${windowDpText(window.heightDp)} dp · " +
                                "density ${window.density}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    // The last crash (1.17.3): the recorder's
                    // one line — time + exception headline —
                    // read from app storage. Absent when no
                    // crash is on record. (A process kill
                    // leaves no record; see LastCrash.)
                    com.xanyme.app.data.LastCrash.read(
                        androidx.compose.ui.platform.LocalContext.current
                    )?.let { crash ->
                        Text(
                            "Last crash: $crash",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    // The crash's summary line (1.17.7): WHERE
                    // it was thrown from — the top focus /
                    // framework frame and the first app frame —
                    // under the headline. The full stack trace
                    // stays in the recorder's file; the card
                    // never dumps it.
                    com.xanyme.app.data.LastCrash.readSummary(
                        androidx.compose.ui.platform.LocalContext.current
                    )?.let { crashSummary ->
                        Text(
                            "Crash from: $crashSummary",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    // The Home-at-open probe (1.17.4): one
                    // line per launch, recorded by the TV
                    // Home screen after it first settles —
                    // the hero's measured height and window
                    // top, the column's resting scroll and
                    // where focus landed. Absent until Home
                    // has settled once this launch (and on
                    // the phone, where there is no TV Home).
                    com.xanyme.app.ui.tv.HomeOpenProbe.current?.let { probe ->
                        Text(
                            probe,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    // The probe's second snapshot (1.17.7):
                    // the same four values ~2.5 s later — the
                    // pair says whether the page moved after
                    // settling or never settled at all.
                    com.xanyme.app.ui.tv.HomeOpenProbe.currentSecond?.let { probeSecond ->
                        Text(
                            probeSecond,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
                // Phone: buttons stack at the end so the
                // title column keeps its width (1.18.3
                // audit: side-by-side crushed it). TV keeps
                // the shipped inline pair.
                val headerButtons: @Composable () -> Unit = {
                    if (entries.isNotEmpty()) {
                        OutlinedButton(shape = RoundedCornerShape(12.dp), 
                            onClick = {
                                scope.launch { db.diagnostics().clear() }
                            },
                            modifier = Modifier.tvFocus(
                                isTv, RoundedCornerShape(12.dp)
                            )
                        ) { Text("Clear all", maxLines = 1, softWrap = false) }
                    }
                    Button(
                        onClick = onBack,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = com.xanyme.app.ui.theme
                                .SurfaceVariantDark,
                            // SurfaceVariantDark flips light in
                            // Light theme; content follows it.
                            contentColor = com.xanyme.app.ui.theme.TextPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .then(
                                if (isTv) Modifier.tvInitialFocus()
                                else Modifier
                            )
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) { Text("Back") }
                }
                if (isTv) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) { headerButtons() }
                } else {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(start = 12.dp)
                    ) { headerButtons() }
                }
            }
        }
        item {
            val clipboard =
                androidx.compose.ui.platform
                    .LocalClipboardManager.current
            var copiedLatest by remember {
                mutableStateOf(false)
            }
            Button(
                onClick = {
                    val latest = entries.firstOrNull()
                    val report = if (latest != null) {
                        com.xanyme.app.data.Diagnostics
                            .copyableReport(
                                appVersion = com.xanyme.app
                                    .BuildConfig.VERSION_NAME,
                                sourceName = latest.sourceName,
                                stage = latest.stage,
                                summary = latest.summary,
                                detail = latest.detail
                            )
                    } else {
                        "Xanyme " + com.xanyme.app
                            .BuildConfig.VERSION_NAME +
                            " diagnostics\nNo saved report yet."
                    }
                    clipboard.setText(
                        androidx.compose.ui.text
                            .AnnotatedString(report)
                    )
                    copiedLatest = true
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .tvFocus(isTv, RoundedCornerShape(12.dp))
            ) {
                Text(
                    if (copiedLatest) {
                        "Latest report copied"
                    } else {
                        "Copy latest report"
                    }
                )
            }
        }
        if (entries.isNotEmpty()) {
            item {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    com.xanyme.app.data.Diagnostics.FILTERS.forEach { name ->
                        val selected = diagFilter == name
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(percent = 50))
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        SurfaceFill
                                    }
                                )
                                .tvFocus(
                                    isTv,
                                    RoundedCornerShape(percent = 50)
                                )
                                .clickable { diagFilter = name }
                                .padding(
                                    horizontal = 16.dp, vertical = 8.dp
                                )
                        ) {
                            Text(
                                name,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onBackground
                                },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
        if (entries.isEmpty()) {
            item {
                Text(
                    "Nothing saved yet. When a source check, a title load or a playback attempt fails, its full details land here automatically.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 24.dp)
                )
            }
        }
        items(visibleEntries, key = { it.id }) { entry ->
            val expanded = expandedId == entry.id
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceFill)
                    .clickable { expandedId = if (expanded) null else entry.id }
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.sourceName,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        timeFormat.format(Date(entry.at)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
                Text(
                    entry.stage,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    com.xanyme.app.data.Diagnostics
                        .plainVerdict(
                            entry.stage, entry.summary,
                            entry.detail
                        ),
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(
                    entry.summary,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Text(
                    if (expanded) "Hide full details ▴" else "Full details ▾",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 8.dp)
                )
                if (expanded) {
                    val clipboard =
                        androidx.compose.ui.platform
                            .LocalClipboardManager.current
                    var copied by remember(entry.id) {
                        mutableStateOf(false)
                    }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(
                                androidx.compose.ui.text
                                    .AnnotatedString(
                                        com.xanyme.app.data
                                            .Diagnostics
                                            .copyableReport(
                                                appVersion =
                                                    com.xanyme
                                                        .app
                                                        .BuildConfig
                                                        .VERSION_NAME,
                                                sourceName =
                                                    entry
                                                        .sourceName,
                                                stage =
                                                    entry.stage,
                                                summary =
                                                    entry
                                                        .summary,
                                                detail =
                                                    entry.detail
                                            )
                                    )
                            )
                            copied = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .tvFocus(
                                isTv,
                                RoundedCornerShape(12.dp)
                            )
                    ) {
                        Text(
                            if (copied) {
                                "Copied — paste in GitHub " +
                                    "issue / Telegram"
                            } else {
                                "Copy report"
                            }
                        )
                    }
                    SelectionContainer {
                        Text(
                            entry.detail,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                        )
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(48.dp)) }
    }
}

/** Whole dp values without a trailing ".0" (see TvShell's copy). */
private fun windowDpText(v: Float): String =
    if (v % 1f == 0f) v.toInt().toString() else v.toString()
