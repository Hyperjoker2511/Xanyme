package com.xanyme.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xanyme.app.data.UpdateNotice
import com.xanyme.app.ui.theme.MotionBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The update-available prompt (1.23.0): one shared state
 * the automatic daily check and Settings' manual Check
 * both raise; MainActivity renders the sheet over the
 * tabs (never over player/Details). Later snoozes the
 * version for ~1 day; Back means Later.
 */
object UpdatePrompt {
    var release by mutableStateOf<UpdateNotice.ReleaseInfo?>(null)
        private set

    fun show(release: UpdateNotice.ReleaseInfo) {
        this.release = release
    }

    fun hide() {
        release = null
    }
}

private val SheetViolet = Color(0xFF8B5CF6)
private val SheetBg = Color(0xFF050507)
private val SheetCard = Color(0xFF14141A)
private val SheetText = Color(0xFFF4F2FA)
private val SheetMuted = Color(0xFFA7A3B8)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun UpdateAvailableSheet(
    isTv: Boolean,
    currentVersion: String,
    release: UpdateNotice.ReleaseInfo,
    onLater: () -> Unit,
    // Skip this version (Aperture small borrowing): silence
    // only this version; the next release prompts again.
    onSkip: () -> Unit = onLater
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember(release.version) {
        mutableStateOf(false)
    }
    var progress by remember(release.version) {
        mutableStateOf(-1)
    }
    var status by remember(release.version) {
        mutableStateOf<String?>(null)
    }
    val downloadFocus = remember { FocusRequester() }
    val laterFocus = remember { FocusRequester() }
    val skipFocus = remember { FocusRequester() }
    var downloadFocused by remember(release.version) {
        mutableStateOf(false)
    }
    // TV: Download holds focus first; the sheet may
    // still be travelling in, so retry briefly.
    LaunchedEffect(isTv, release.version) {
        if (isTv) {
            repeat(12) {
                if (downloadFocused) return@LaunchedEffect
                runCatching { downloadFocus.requestFocus() }
                delay(90L)
            }
        }
    }

    fun later() {
        if (!downloading) onLater()
    }

    fun download() {
        if (downloading) return
        downloading = true
        progress = -1
        status = "Downloading…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    UpdateNotice.downloadAndInstall(
                        context, release
                    ) { pct ->
                        scope.launch { progress = pct }
                    }
                }.getOrNull()
            }
            downloading = false
            status = when (result) {
                UpdateNotice.InstallResult.InstallerOpened ->
                    "Opening the installer…"
                UpdateNotice.InstallResult
                    .NeedsInstallPermission ->
                    "Allow Xanyme to install updates, " +
                        "then tap Download & Install again."
                UpdateNotice.InstallResult.NoApkAsset -> {
                    // Honest wording (P2): only claim the
                    // release page is opening when there
                    // is a page and it really opened.
                    val opened = release.htmlUrl?.let { url ->
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(url)
                                )
                            )
                            true
                        }.getOrDefault(false)
                    } ?: false
                    if (opened) {
                        "No install file in this release — " +
                            "opening the release page."
                    } else {
                        "No install file in this release."
                    }
                }
                else ->
                    "Download didn't finish — check the " +
                        "connection and try again."
            }
        }
    }

    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(
                    RoundedCornerShape(
                        topStart = 28.dp, topEnd = 28.dp,
                        bottomStart = if (isTv) 28.dp else 0.dp,
                        bottomEnd = if (isTv) 28.dp else 0.dp
                    )
                )
                .background(SheetCard)
                .border(
                    1.dp, SheetViolet.copy(alpha = 0.45f),
                    RoundedCornerShape(
                        topStart = 28.dp, topEnd = 28.dp,
                        bottomStart = if (isTv) 28.dp else 0.dp,
                        bottomEnd = if (isTv) 28.dp else 0.dp
                    )
                )
                .padding(
                    horizontal = 24.dp,
                    vertical = 22.dp
                )
        ) {
            Text(
                "Update available",
                color = SheetText,
                fontSize = if (isTv) 30.sp else 24.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement =
                    Arrangement.spacedBy(10.dp)
            ) {
                VersionChip(
                    currentVersion.ifBlank { "—" },
                    filled = false
                )
                Text(
                    "→",
                    color = SheetViolet,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                VersionChip(
                    release.version
                        .removePrefix("v")
                        .removePrefix("V"),
                    filled = true
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "What's new",
                color = SheetText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            release.notes.forEach { note ->
                Row(
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Text(
                        "•  ",
                        color = SheetViolet,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        note,
                        color = SheetMuted,
                        fontSize = 15.sp
                    )
                }
            }
            if (downloading) {
                Spacer(Modifier.height(10.dp))
                if (progress in 0..100) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        color = SheetViolet,
                        trackColor =
                            SheetViolet.copy(alpha = 0.25f),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(
                        color = SheetViolet,
                        trackColor =
                            SheetViolet.copy(alpha = 0.25f),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            status?.let { line ->
                Spacer(Modifier.height(10.dp))
                Text(
                    line,
                    color = SheetMuted,
                    fontSize = 14.sp
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement =
                    Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { later() },
                    enabled = !downloading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .focusRequester(laterFocus)
                        .focusProperties {
                            right = downloadFocus
                            down = skipFocus
                        }
                        .tvFocus(
                            isTv, RoundedCornerShape(14.dp)
                        )
                ) {
                    Text("Later", color = SheetText)
                }
                Button(
                    onClick = { download() },
                    enabled = !downloading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SheetViolet,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(52.dp)
                        .focusRequester(downloadFocus)
                        .onFocusChanged {
                            downloadFocused = it.isFocused
                        }
                        .focusProperties {
                            left = laterFocus
                            down = skipFocus
                        }
                        .tvFocus(
                            isTv, RoundedCornerShape(14.dp)
                        )
                ) {
                    Text(
                        if (downloading) {
                            "Downloading…"
                        } else {
                            "Download & Install"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            androidx.compose.material3.TextButton(
                onClick = { if (!downloading) onSkip() },
                enabled = !downloading,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .focusRequester(skipFocus)
                    .focusProperties { up = downloadFocus }
                    .tvFocus(isTv, RoundedCornerShape(14.dp))
            ) {
                Text("Skip this version", color = SheetMuted)
            }
        }
    }

    if (isTv) {
        // Centred sheet on TV; Back = Later — except
        // while downloading, when Back/outside are
        // no-ops so the sheet (and its progress) can
        // never vanish into an invisible modal (P0-1).
        Dialog(
            onDismissRequest = { later() },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = !downloading,
                dismissOnClickOutside = !downloading
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Color.Black.copy(alpha = 0.62f)
                    )
                    .padding(horizontal = 48.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .background(SheetBg)
                ) {
                    content()
                }
            }
        }
    } else {
        MotionBottomSheet(
            isTv = false,
            onDismiss = { later() },
            // While downloading, scrim/Back are no-ops
            // inside the sheet itself (P0-1): it stays
            // visible with its progress, never an
            // invisible modal trap.
            dismissible = !downloading
        ) {
            content()
        }
    }
}

@Composable
private fun VersionChip(text: String, filled: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (filled) {
                    SheetViolet
                } else {
                    Color.White.copy(alpha = 0.10f)
                }
            )
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text,
            color = SheetText,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
