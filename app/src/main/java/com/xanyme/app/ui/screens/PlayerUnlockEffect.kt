package com.xanyme.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.xanyme.app.data.SourceWebUnlock
import com.xanyme.app.data.UnlockHostMarker

/**
 * Unlock-finished effect, kept out of PlayerCore:
 * the giant composable's register allocation
 * rejected the whole class with VerifyError at
 * the UnlockDone move. This small effect collects
 * the completion, decides the same-source retry
 * exactly once per nonce, and hands the door to
 * the caller's retry. Signature, remember state
 * and every other PlayerCore helper stay put.
 */
@Composable
internal fun PlayerUnlockDoneEffect(
    unlockDoor: SourceWebUnlock.VideoServerDoor?,
    onRetry: (SourceWebUnlock.VideoServerDoor) -> Unit
) {
    val unlockDone by SourceWebUnlock.completed
        .collectAsState()
    var handledUnlockNonce by remember {
        mutableStateOf(unlockDone?.nonce ?: 0L)
    }
    LaunchedEffect(unlockDone) {
        val done = unlockDone ?: return@LaunchedEffect
        val door = unlockDoor
        val retry = door != null &&
            UnlockHostMarker.shouldRetrySameSource(
                doorSourceId = door.sourceId,
                doorHost = door.host,
                doneSourceId = done.sourceId,
                doneVideoServerHost = done.videoServerHost,
                doneNonce = done.nonce,
                handledNonce = handledUnlockNonce
            )
        handledUnlockNonce = done.nonce
        if (!retry || door == null) return@LaunchedEffect
        onRetry(door)
    }
}
