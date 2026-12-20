package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xanyme.app.data.ImportState
import com.xanyme.app.data.SourcePackImport
import com.xanyme.app.data.signerShort
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.SurfaceDark
import com.xanyme.app.ui.theme.SurfaceVariantDark
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Add source from files — the dialogs (1.22.43).
 *
 * One clean sheet per step, rounded-square, plain labels,
 * nothing buried: TV file browser (Downloads/USB, big
 * D-pad rows) → preview with New/Update/Same/Older and
 * checkboxes (downgrade unticked) → sequential install
 * progress → plain result. A single plugin file carries
 * its warning in the preview itself, signer shown.
 * Back closes the sheet and focus returns to the
 * "Add source from files" button (the caller claims it).
 */

enum class ImportPhase { Browser, Reading, Preview, Installing, Result, Error }

private fun sizeText(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes < 1024L * 1024 -> "${(bytes / 1024).coerceAtLeast(1)} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
}

private fun dateText(ms: Long): String =
    if (ms <= 0L) {
        ""
    } else {
        SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(ms))
    }

@Composable
private fun ImportSheet(
    isTv: Boolean,
    onDismiss: () -> Unit,
    dismissable: Boolean = true,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = { if (dismissable) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissable,
            dismissOnClickOutside = dismissable,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceDark,
            modifier = Modifier
                .fillMaxWidth(if (isTv) 0.62f else 0.94f)
                .heightIn(max = if (isTv) 520.dp else 640.dp)
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = if (isTv) 22.dp else 18.dp,
                    vertical = if (isTv) 18.dp else 16.dp
                )
            ) {
                content()
            }
        }
    }
}

@Composable
private fun SheetTitle(isTv: Boolean, title: String, sub: String = "") {
    Text(
        title,
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = if (isTv) 20.sp else 18.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
    if (sub.isNotBlank()) {
        Text(
            sub,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = if (isTv) 13.sp else 13.5.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun SheetButtons(
    isTv: Boolean,
    primaryLabel: String?,
    primaryEnabled: Boolean = true,
    primaryInitialFocus: Boolean = false,
    onPrimary: () -> Unit = {},
    secondaryLabel: String?,
    secondaryInitialFocus: Boolean = false,
    onSecondary: () -> Unit = {}
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (secondaryLabel != null) {
        OutlinedButton(
            onClick = onSecondary,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
                .height(if (isTv) 46.dp else 48.dp)
                .then(
                    if (isTv && secondaryInitialFocus) {
                        Modifier.tvInitialFocus()
                    } else {
                        Modifier
                    }
                )
                .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.02f)
        ) {
            Text(
                secondaryLabel,
                fontSize = if (isTv) 14.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
        }
        if (primaryLabel != null) {
            Button(
                // Never disabled on TV: a disabled stop drops
                // D-pad focus. Busy/unavailable = dimmed +
                // guarded in onClick, still focusable.
                onClick = { if (primaryEnabled) onPrimary() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                        .copy(alpha = if (primaryEnabled) 1f else 0.45f),
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1.4f)
                    .height(if (isTv) 46.dp else 48.dp)
                    .then(
                        if (isTv && primaryInitialFocus) {
                            Modifier.tvInitialFocus()
                        } else {
                            Modifier
                        }
                    )
                    .tvFocus(
                        isTv, RoundedCornerShape(12.dp),
                        focusedScale = 1.02f,
                        ringColor = MaterialTheme.colorScheme.onPrimary
                    )
            ) {
                Text(
                    primaryLabel,
                    fontSize = if (isTv) 14.sp else 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/** TV in-app file browser: Downloads + USB .apk files as
 *  big D-pad rows, system picker as the backup road. */
@Composable
fun ImportBrowserDialog(
    isTv: Boolean,
    candidates: List<SourcePackImport.ImportFileCandidate>,
    loading: Boolean,
    focusEpoch: Int = 0,
    // Row 306: Android 11+ boxes hide other apps' APKs
    // from the automatic scan until all-files access is
    // granted — the sheet offers that one settings road
    // plainly instead of just saying "no APK found".
    needsStorageAccess: Boolean = false,
    storageFocusEpoch: Int = 0,
    onPick: (SourcePackImport.ImportFileCandidate) -> Unit,
    onSystemPicker: () -> Unit,
    onAllowStorageAccess: () -> Unit = {},
    onRefresh: () -> Unit,
    onClose: () -> Unit
) {
    // Focus-steal guard (reviewer P1): the first file
    // claims focus only on the dialog's first landing,
    // before any stop has held focus. A Refresh, a
    // late-arriving list or a new first file never
    // yanks focus from wherever the viewer drove to.
    // Returning from the system picker (focusEpoch)
    // deliberately re-lands on the picker button.
    var focusSeen by remember { mutableStateOf(false) }
    var initialClaimed by remember { mutableStateOf(false) }
    val firstGate = remember { FocusGate() }
    val systemGate = remember { FocusGate() }
    val allowGate = remember { FocusGate() }
    var claimedStorageEpoch by remember { mutableStateOf(0) }
    LaunchedEffect(loading, candidates.isEmpty()) {
        if (isTv && !loading && !initialClaimed && !focusSeen) {
            initialClaimed = true
            if (candidates.isNotEmpty()) {
                firstGate.claim(1_500L)
            } else if (needsStorageAccess) {
                allowGate.claim(1_500L)
            } else {
                systemGate.claim(1_500L)
            }
        }
    }
    LaunchedEffect(focusEpoch) {
        if (isTv && focusEpoch > 0) {
            systemGate.claim(1_500L)
        }
    }
    // Back from the all-files settings screen: the list
    // rescans, then focus lands on the first file found
    // (or back on the Allow button if still hidden) —
    // never nowhere, never a jump to an unrelated stop.
    LaunchedEffect(
        storageFocusEpoch, loading, candidates.isEmpty()
    ) {
        if (isTv && storageFocusEpoch > 0 && !loading &&
            claimedStorageEpoch != storageFocusEpoch
        ) {
            claimedStorageEpoch = storageFocusEpoch
            initialClaimed = true
            when {
                candidates.isNotEmpty() -> firstGate.claim(1_500L)
                needsStorageAccess -> allowGate.claim(1_500L)
                else -> systemGate.claim(1_500L)
            }
        }
    }
    ImportSheet(isTv, onClose) {
        SheetTitle(
            isTv,
            "Add source from files",
            "Pick our sources pack, or one source APK, from this TV's storage or a USB drive."
        )
        Spacer(modifier = Modifier.height(12.dp))
        when {
            loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 18.dp)
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp
                )
                Text(
                    "Looking in Downloads, storage and USB…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 12.dp)
                )
            }
            candidates.isEmpty() -> Column {
                Text(
                    if (needsStorageAccess) {
                        "No APK file can be seen yet. This TV's Android " +
                            "hides files sent by other apps until storage " +
                            "access is allowed — tap Allow storage access, " +
                            "turn it on for Xanyme, and come back. The " +
                            "system picker below works without it."
                    } else {
                        "No APK file found in Downloads, storage or on a " +
                            "USB drive. Send the pack file to this TV " +
                            "(or plug in a USB stick with it), then tap " +
                            "Refresh — or use the system picker below."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
                if (needsStorageAccess) {
                    Button(
                        onClick = onAllowStorageAccess,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                            .height(48.dp)
                            .then(
                                if (isTv) {
                                    Modifier.focusGate(allowGate)
                                } else {
                                    Modifier
                                }
                            )
                            .onFocusChanged {
                                if (it.isFocused) focusSeen = true
                            }
                            .tvFocus(
                                isTv, RoundedCornerShape(12.dp),
                                focusedScale = 1.02f,
                                ringColor = MaterialTheme
                                    .colorScheme.onPrimary
                            )
                    ) {
                        Text(
                            "Allow storage access",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            else -> LazyColumn(
                modifier = Modifier.heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(candidates, key = {
                    (it.uri?.toString() ?: it.file?.absolutePath ?: it.name) +
                        "|" + it.size
                }) { candidate ->
                    val first = candidate == candidates.first()
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .tvRowFocus(isTv, RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceVariantDark)
                            .then(
                                if (isTv && first) {
                                    Modifier.focusGate(firstGate)
                                } else {
                                    Modifier
                                }
                            )
                            .onFocusChanged {
                                if (it.isFocused || it.hasFocus) {
                                    focusSeen = true
                                }
                            }
                            .clickable { onPick(candidate) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    MaterialTheme.colorScheme.onBackground
                                        .copy(alpha = 0.10f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "APK",
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f)
                                .padding(start = 12.dp)
                        ) {
                            Text(
                                candidate.name,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOf(
                                    candidate.place,
                                    sizeText(candidate.size),
                                    dateText(candidate.modifiedMs)
                                ).filter { it.isNotBlank() }
                                    .joinToString("  •  "),
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                                fontSize = 12.5.sp,
                                maxLines = 1
                            )
                        }
                        Text(
                            "Pick ›",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        if (!loading && candidates.isNotEmpty() &&
            needsStorageAccess
        ) {
            // Some files are visible but the pack may still
            // be hidden by scoped storage — same road,
            // one plain D-pad stop under the list.
            OutlinedButton(
                onClick = onAllowStorageAccess,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
                    .padding(top = 10.dp)
                    .height(44.dp)
                    .then(
                        if (isTv) {
                            Modifier.focusGate(allowGate)
                        } else {
                            Modifier
                        }
                    )
                    .onFocusChanged {
                        if (it.isFocused) focusSeen = true
                    }
                    .tvFocus(
                        isTv, RoundedCornerShape(12.dp),
                        focusedScale = 1.02f
                    )
            ) {
                Text(
                    "Can't see your file? Allow storage access",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onClose,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(46.dp)
                    .onFocusChanged {
                        if (it.isFocused) focusSeen = true
                    }
                    .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.02f)
            ) { Text("Cancel", fontWeight = FontWeight.SemiBold) }
            OutlinedButton(
                onClick = onRefresh,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(46.dp)
                    .onFocusChanged {
                        if (it.isFocused) focusSeen = true
                    }
                    .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.02f)
            ) { Text("Refresh", fontWeight = FontWeight.SemiBold) }
            Button(
                onClick = onSystemPicker,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1.3f).height(46.dp)
                    .then(
                        if (isTv) {
                            Modifier.focusGate(systemGate)
                        } else {
                            Modifier
                        }
                    )
                    .onFocusChanged {
                        if (it.isFocused) focusSeen = true
                    }
                    .tvFocus(
                        isTv, RoundedCornerShape(12.dp),
                        focusedScale = 1.02f,
                        ringColor = MaterialTheme.colorScheme.onPrimary
                    )
            ) {
                Text(
                    "System picker",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private fun stateWords(item: SourcePackImport.ImportItem): String =
    if (item.damagedReason.isNotBlank()) {
        "Damaged in pack — won't install"
    } else when (item.state) {
        ImportState.New -> "New  •  v${item.version}"
        ImportState.Update ->
            if (item.installedVersion.isNotBlank()) {
                "Update  •  v${item.installedVersion} → v${item.version}"
            } else {
                "Update  •  v${item.version}"
            }
        ImportState.Same -> "Already same  •  v${item.version}"
        ImportState.Older ->
            "Older than installed  •  v${item.version}" +
                if (item.installedVersion.isNotBlank()) {
                    " (installed v${item.installedVersion}) — downgrade"
                } else {
                    " — downgrade"
                }
    }

/** Reading / preview / installing / result / error — one
 *  sheet, no flicker between steps. */
@Composable
fun ImportFlowDialog(
    isTv: Boolean,
    phase: ImportPhase,
    preview: SourcePackImport.ImportPreview?,
    selected: Set<String>,
    progressText: String,
    results: List<SourcePackImport.ImportResult>,
    errorText: String?,
    onToggle: (String) -> Unit,
    onInstall: () -> Unit,
    onCancelBusy: () -> Unit = {},
    onClose: () -> Unit
) {
    val busy = phase == ImportPhase.Reading ||
        phase == ImportPhase.Installing
    // Busy sheets are dismissable through their own
    // Cancel/Stop button (reviewer P1): Back/outside
    // stay guarded so a stray press cannot abandon a
    // half-finished install, but the viewer is never
    // trapped with no focusable stop.
    ImportSheet(isTv, onClose, dismissable = !busy) {
        when (phase) {
            ImportPhase.Reading -> {
                SheetTitle(isTv, "Add source from files")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 20.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp
                    )
                    Text(
                        "Reading and checking the file…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.5.sp,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
                SheetButtons(
                    isTv = isTv,
                    primaryLabel = null,
                    secondaryLabel = "Cancel",
                    secondaryInitialFocus = true,
                    onSecondary = onCancelBusy
                )
            }
            ImportPhase.Installing -> {
                SheetTitle(
                    isTv,
                    if (preview?.kind == SourcePackImport.Kind.Pack) {
                        "Installing our sources pack"
                    } else {
                        "Installing source"
                    },
                    "One source at a time. Stop finishes the current source, then stops."
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 20.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp
                    )
                    Text(
                        progressText.ifBlank { "Installing…" },
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
                SheetButtons(
                    isTv = isTv,
                    primaryLabel = null,
                    secondaryLabel = "Stop after this source",
                    secondaryInitialFocus = true,
                    onSecondary = onCancelBusy
                )
            }
            ImportPhase.Error -> {
                SheetTitle(isTv, "Couldn't add that file")
                Column(
                    modifier = Modifier.padding(top = 10.dp)
                        .heightIn(max = if (isTv) 300.dp else 380.dp)
                        .verticalScroll(rememberScrollState())
                        .then(
                            if (isTv) Modifier.focusable()
                            else Modifier
                        )
                ) {
                    Text(
                        errorText ?: "That file couldn't be used.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.5.sp
                    )
                }
                SheetButtons(
                    isTv = isTv,
                    primaryLabel = null,
                    secondaryLabel = "Close",
                    secondaryInitialFocus = true,
                    onSecondary = onClose
                )
            }
            ImportPhase.Result -> {
                val done = results.filter {
                    it.outcome != SourcePackImport.Outcome.Failed
                }
                val failed = results.filter {
                    it.outcome == SourcePackImport.Outcome.Failed
                }
                SheetTitle(
                    isTv,
                    when {
                        results.size < selected.size ->
                            "Stopped — installed ${done.size} of ${selected.size} sources"
                        failed.isEmpty() && done.size == 1 ->
                            "${done.first().item.name} is ready"
                        failed.isEmpty() ->
                            "Installed ${done.size} sources"
                        done.isEmpty() -> "Nothing installed"
                        else -> "Installed ${done.size} of ${results.size} sources"
                    },
                    "Each source now checks itself in the background — its row shows Working when it passes."
                )
                Column(
                    modifier = Modifier.padding(top = 12.dp)
                        .heightIn(max = if (isTv) 280.dp else 360.dp)
                        .verticalScroll(rememberScrollState())
                        .then(
                            if (isTv) Modifier.focusable()
                            else Modifier
                        ),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (result in results) {
                        Text(
                            when (result.outcome) {
                                SourcePackImport.Outcome.Installed ->
                                    "✓ ${result.item.name} installed — v${result.item.version}"
                                SourcePackImport.Outcome.Updated ->
                                    "✓ ${result.item.name} updated to v${result.item.version}"
                                SourcePackImport.Outcome.Reinstalled ->
                                    "✓ ${result.item.name} already up to date — v${result.item.version}"
                                SourcePackImport.Outcome.Downgraded ->
                                    "✓ ${result.item.name} changed to older v${result.item.version}"
                                SourcePackImport.Outcome.Failed ->
                                    "✗ ${result.item.name} — ${result.reason}"
                            },
                            color = if (
                                result.outcome ==
                                SourcePackImport.Outcome.Failed
                            ) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                            fontSize = 14.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                SheetButtons(
                    isTv = isTv,
                    primaryLabel = "Done",
                    primaryInitialFocus = true,
                    onPrimary = onClose,
                    secondaryLabel = null
                )
            }
            else -> {
                // Preview (Browser never reaches this dialog).
                val pack = preview?.kind == SourcePackImport.Kind.Pack
                SheetTitle(
                    isTv,
                    if (pack) {
                        "Our sources pack ${preview?.packVersion.orEmpty()}"
                    } else {
                        preview?.items?.firstOrNull()?.name
                            ?: "Add source from files"
                    },
                    if (pack) {
                        val damagedCount = preview?.items
                            ?.count { it.damagedReason.isNotBlank() }
                            ?: 0
                        if (damagedCount > 0) {
                            "$damagedCount damaged in this pack — " +
                                "the rest can still install. " +
                                "Same-version and downgrades start unticked."
                        } else {
                            "Tick the sources to install. " +
                                "Same-version and downgrades start unticked."
                        }
                    } else {
                        preview?.fileName.orEmpty()
                    }
                )
                if (!pack && preview != null) {
                    // Single-plugin warning, plain and first.
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .padding(top = 12.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceVariantDark)
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Text(
                            "This file is not our sources pack. Installing it runs its code inside Xanyme. Install only if you trust where it came from.",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "Signed by " + preview.signerSha256
                                .split(',').filter { it.isNotBlank() }
                                .joinToString(", ") { signerShort(it) },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.heightIn(
                        max = when {
                            pack && isTv -> 300.dp
                            pack -> 360.dp
                            isTv -> 210.dp
                            else -> 280.dp
                        }
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        preview?.items.orEmpty(),
                        key = { it.pkg }
                    ) { item ->
                        val damaged = item.damagedReason.isNotBlank()
                        val ticked = !damaged && item.pkg in selected
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .alpha(if (damaged) 0.55f else 1f)
                                .heightIn(min = if (isTv) 56.dp else 60.dp)
                                .tvRowFocus(isTv, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceVariantDark)
                                // Phone: tap anywhere on the row.
                                // TV: the checkbox is the row's
                                // ONE focus stop (a clickable
                                // container around it would make
                                // it unreachable by D-pad — the
                                // installed-row lesson); the row
                                // ring still shows where you are.
                                .then(
                                    if (isTv || damaged) {
                                        Modifier
                                    } else {
                                        Modifier.clickable {
                                            onToggle(item.pkg)
                                        }
                                    }
                                )
                                .padding(
                                    horizontal = 10.dp,
                                    vertical = 8.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = ticked,
                                onCheckedChange = {
                                    if (!damaged) onToggle(item.pkg)
                                },
                                modifier = Modifier.tvFocus(
                                    isTv, RoundedCornerShape(8.dp),
                                    focusedScale = 1f
                                )
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment =
                                        Alignment.CenterVertically
                                ) {
                                    Text(
                                        item.name,
                                        color = MaterialTheme.colorScheme
                                            .onBackground,
                                        fontSize = if (isTv) 15.sp else 15.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(
                                            1f, fill = false
                                        )
                                    )
                                    if (pack) {
                                        OurSourceChip(
                                            Modifier.padding(start = 8.dp)
                                        )
                                    }
                                }
                                Text(
                                    stateWords(item) +
                                        if (item.language.isNotBlank()) {
                                            "  •  ${item.language.uppercase()}"
                                        } else {
                                            ""
                                        },
                                    color = if (
                                        damaged ||
                                        item.state == ImportState.Older
                                    ) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    },
                                    fontSize = 12.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                SheetButtons(
                    isTv = isTv,
                    primaryLabel = when {
                        !pack -> "Install anyway"
                        selected.size == 1 -> "Install 1 source"
                        else -> "Install ${selected.size} sources"
                    },
                    primaryEnabled = selected.isNotEmpty(),
                    // Pack: Install is the safe primary. Single
                    // plugin: focus starts on Cancel — the
                    // warning is never one stray press away.
                    primaryInitialFocus = pack,
                    onPrimary = onInstall,
                    secondaryLabel = "Cancel",
                    secondaryInitialFocus = !pack,
                    onSecondary = onClose
                )
            }
        }
    }
}
