package com.xanyme.app.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.AniListSync
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.BackupStore
import com.xanyme.app.data.MalApi
import com.xanyme.app.data.MalAuth
import com.xanyme.app.data.MalRedirectBus
import com.xanyme.app.data.MalSync
import com.xanyme.app.data.QrCrypto
import com.xanyme.app.data.QrPairingBus
import com.xanyme.app.data.QrPairingServer
import com.xanyme.app.data.QrSession
import com.xanyme.app.data.extractCodeFromPinPageText
import com.xanyme.app.data.isValidPairUri
import com.xanyme.app.data.lanIpv4
import com.xanyme.app.ui.components.tvFocus
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.xanyme.app.ui.components.tvInitialFocusIf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * QR sign-in (1.22.10): an OPTIONAL door beside signing in
 * on this device (WebView/browser) and code paste — none
 * is mandatory. TV shows the QR; phone approves in its
 * browser and forwards a one-time code encrypted over the
 * home Wi-Fi; the TV exchanges it, confirms the username,
 * stores its own tokens, then sync starts automatically
 * (on login, on open, after watching).
 *
 * Scoped per tracker (1.22.15, owner TV proof): AniList
 * sign-in has its OWN QR option and MyAnimeList its own —
 * there is no combined QR door. A QR made from AniList
 * sign-in can only sign in to AniList, and a MyAnimeList
 * QR only to MyAnimeList: the phone panel shows only that
 * tracker, and this panel refuses the other tracker's
 * code outright (including from the no-app browser page,
 * which QrPairing now scopes the same way — 1.22.16: the
 * page shows only that tracker, auto-opens the app, and
 * hides its copy-code form in a fallback).
 *
 * How the scope reaches the phone: the pairing server and
 * its deep link live in data/QrPairing.kt and carry no
 * scope field, but they treat the session nonce as opaque
 * and pass it through verbatim (QR -> browser page ->
 * xanyme://pair deep link -> phone panel). So the scope
 * rides as a nonce prefix minted here and read back by
 * [QrPhonePanel] — both ends are in this file. The prefix
 * is not a secret and changes nothing about the nonce's
 * job: the random part is untouched, and every check
 * (server nonce match, encryption, expiry) uses the whole
 * string on both sides.
 */
enum class QrTracker(val kind: String, val displayName: String) {
    ANILIST("anilist", "AniList"),
    MAL("mal", "MyAnimeList");

    /** Nonce prefix carrying this scope to the phone. */
    val noncePrefix: String get() = "$kind-"

    val other: QrTracker get() = if (this == ANILIST) MAL else ANILIST
}

/** Scope minted into a pairing nonce, or null for a QR
 *  made before scoping existed (phone shows both then,
 *  exactly as it used to). */
private fun qrTrackerFromNonce(nonce: String): QrTracker? =
    QrTracker.entries.firstOrNull { nonce.startsWith(it.noncePrefix) }

private sealed interface QrConfirm {
    data class Ani(val token: String, val userId: Int, val username: String) : QrConfirm
    data class Mal(val exchanged: MalApi.Exchanged) : QrConfirm
    // Backup copy import is NEVER automatic (fresh
    // review HIGH): it waits for an explicit Yes on TV.
    data class Backup(val json: String) : QrConfirm
}

private fun qrBitmap(text: String, size: Int = 640): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
    for (x in 0 until size) for (y in 0 until size) {
        bmp.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
    bmp
}.getOrNull()

@Composable
fun QrSignInPanel(
    isTv: Boolean,
    tracker: QrTracker,
    onDismiss: () -> Unit,
    onAuthChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember(context) { AppDatabase.get(context) }
    var regenerateTick by remember { mutableStateOf(0) }
    val host = remember { lanIpv4() }
    // This panel now opens from each tracker's sign-in on
    // BOTH faces; on a phone another phone does the
    // approving, so the plain lines name the right device.
    val deviceWord = if (isTv) "TV" else "phone"
    val session = remember(regenerateTick) {
        QrSession(
            // Scope prefix + the same random nonce as
            // before (see QrTracker): the phone panel
            // reads the scope back off this string.
            nonce = tracker.noncePrefix + QrCrypto.randomNonce(),
            match = QrCrypto.matchDigits(),
            expiresAtMs = System.currentTimeMillis() + 5 * 60_000L,
            keyPair = QrCrypto.generateKeyPair(),
            // MAL verifier generated HERE on the TV.
            // In-memory only: never clobbers a normal MAL
            // sign-in attempt stored on this TV.
            malPending = MalAuth.newPendingAuth()
        )
    }
    var status by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<QrConfirm?>(null) }
    var busy by remember { mutableStateOf(false) }
    var secondsLeft by remember(session) { mutableStateOf(300) }
    var server by remember(session) { mutableStateOf<QrPairingServer?>(null) }

    BackHandler { onDismiss() }

    LaunchedEffect(session) {
        while (true) {
            secondsLeft = ((session.expiresAtMs - System.currentTimeMillis()) / 1000)
                .toInt().coerceAtLeast(0)
            if (secondsLeft == 0) {
                status = "That QR expired. Make a new one, or sign in on this $deviceWord instead."
                break
            }
            delay(1000)
        }
    }

    fun handlePayload(kind: String, code: String?, state: String?, backup: String?) {
        // Scoped QR (1.22.15): this QR signs in to ONE
        // tracker only. The other tracker's code is
        // refused here even if it arrives, whatever road
        // it came by. The library copy ("backup") is not a
        // sign-in and stays available from either QR.
        if (kind == tracker.other.kind) {
            status = "This QR is only for ${tracker.displayName} sign-in. " +
                "For ${tracker.other.displayName}, open its sign-in and use its own QR."
            return
        }
        // Match-digits / too-short guard (1.22.16, owner
        // proof: the 4 match numbers were pasted as the
        // AniList code and reached the token exchange,
        // HTTP 400): refuse here in plain words — such a
        // code NEVER goes to the exchange, whichever road
        // (app or browser page) it arrived by. The server
        // refuses the same shapes before forwarding.
        if (kind == "anilist" || kind == "mal") {
            val trimmed = code?.trim().orEmpty()
            val name = if (kind == "mal") "MyAnimeList" else "AniList"
            if (trimmed == session.match) {
                status = "Those are the match numbers, not the $name " +
                    "code — nothing was sent. Approve $name on the " +
                    "phone, copy the long code it shows, and send that."
                return
            }
            if (trimmed.isNotEmpty() && trimmed.length < 16) {
                status = "That code is too short to be the $name " +
                    "code — nothing was sent. Approve $name on the " +
                    "phone, copy the whole long code it shows, and " +
                    "send that."
                return
            }
        }
        // One payload at a time: while a confirm is waiting
        // on the TV, further payloads do not queue behind
        // it or replace it.
        if (confirm != null) {
            status = "Confirm on this $deviceWord first, then send the next one."
            return
        }
        scope.launch {
            busy = true
            try {
                when (kind) {
                    "anilist" -> {
                        if (code.isNullOrBlank()) {
                            status = "No AniList code arrived — approve on the phone and send again."
                            return@launch
                        }
                        var detail = ""
                        val token = exchangeAniListCode(code.trim()) { detail = it }
                        if (token == null) {
                            status = "AniList didn't finish sign-in — approve again on the phone. ($detail)"
                            return@launch
                        }
                        when (val viewer = fetchAniListViewer(token)) {
                            is AniListViewerResult.Ok ->
                                confirm = QrConfirm.Ani(token, viewer.userId, viewer.username)
                            is AniListViewerResult.Rejected ->
                                status = "AniList didn't confirm that code — try again."
                        }
                    }
                    "mal" -> {
                        if (code.isNullOrBlank()) {
                            status = "No MyAnimeList code arrived — approve on the phone and send again."
                            return@launch
                        }
                        if (state != null && state != session.malPending.state) {
                            status = "That MyAnimeList code belongs to a different attempt — scan the QR again."
                            return@launch
                        }
                        val (exchanged, failed) = MalApi.exchangeCode(
                            code.trim(), session.malPending.verifier
                        )
                        if (exchanged != null) {
                            confirm = QrConfirm.Mal(exchanged)
                        } else {
                            status = failed?.plainLine
                                ?: "MyAnimeList didn't finish sign-in — try again."
                        }
                    }
                    "backup" -> {
                        if (backup.isNullOrBlank()) {
                            status = "No copy arrived from the phone."
                            return@launch
                        }
                        // Hold for TV confirm; import only
                        // after an explicit Yes (finishConfirm).
                        confirm = QrConfirm.Backup(backup)
                        status = "A copy arrived from your phone." 
                    }
                    else -> status = "That didn't look like a sign-in code — try again."
                }
            } finally {
                busy = false
            }
        }
    }

    DisposableEffect(session, host) {
        var created: QrPairingServer? = null
        if (host != null) {
            created = QrPairingServer(session, host) { kind, code, state, backup, _ ->
                handlePayload(kind, code, state, backup)
            }
            runCatching { created.start() }
                .onFailure {
                    status = "Couldn't start pairing on this $deviceWord — sign in on this $deviceWord instead."
                }
            server = created
        } else {
            status = "This $deviceWord isn't on Wi-Fi, so the other phone can't reach it. " +
                "Connect both to the same Wi-Fi, or sign in on this $deviceWord instead."
        }
        onDispose {
            runCatching { created?.stop() }
            server = null
        }
    }

    fun finishConfirm() {
        val pending = confirm ?: return
        confirm = null
        scope.launch {
            busy = true
            try {
                when (pending) {
                    is QrConfirm.Ani -> {
                        val previousUserId = AniListAuth.userId(context)
                        val hasSyncRows = withContext(Dispatchers.IO) {
                            runCatching { db.anilistSync().all().isNotEmpty() }
                                .getOrDefault(false)
                        }
                        if ((previousUserId != null && previousUserId != pending.userId) ||
                            (previousUserId == null && hasSyncRows)
                        ) {
                            withContext(Dispatchers.IO) {
                                runCatching { db.anilistSync().clear() }
                            }
                        }
                        AniListAuth.saveSession(
                            context, pending.token, pending.userId, pending.username
                        )
                        onAuthChanged()
                        AniListSync.onSignedIn(context)
                        status = "Signed in to AniList as ${pending.username}. " +
                            "Syncing automatically now — and on open and after watching."
                        CoroutineScope(Dispatchers.IO).launch {
                            val summary = runCatching {
                                AniListSync.syncNow(context, full = true, manual = true)
                            }.getOrNull()
                            if (!summary.isNullOrBlank()) {
                                status = "AniList as ${pending.username}: $summary"
                            }
                        }
                    }
                    is QrConfirm.Backup -> {
                        val result = withContext(Dispatchers.IO) {
                            BackupStore.importJson(context, db, pending.json)
                        }
                        status = when (result) {
                            is BackupStore.ImportResult.Done -> {
                                val base = "Copied ${result.libraryCount} library shows and " +
                                    "${result.progressCount} saved positions from your phone. Nothing here was deleted."
                                if (result.reinstallNames.isEmpty()) base
                                else "$base Reinstall these sources here: ${result.reinstallNames.joinToString(", ")}"
                            }
                            else -> "That copy couldn't be read — nothing was changed."
                        }
                    }
                    is QrConfirm.Mal -> {
                        val ex = pending.exchanged
                        MalAuth.saveSession(
                            context = context,
                            accessToken = ex.tokens.accessToken,
                            refreshToken = ex.tokens.refreshToken,
                            expiresInSeconds = ex.tokens.expiresInSeconds,
                            userId = ex.userId,
                            username = ex.username
                        )
                        onAuthChanged()
                        MalSync.onSignedIn(context)
                        status = "Signed in to MyAnimeList as ${ex.username}. " +
                            "Syncing automatically now — and on open and after watching."
                        CoroutineScope(Dispatchers.IO).launch {
                            val summary = runCatching {
                                MalSync.syncNow(context, full = true, manual = true)
                            }.getOrNull()
                            if (!summary.isNullOrBlank()) {
                                status = "MyAnimeList as ${ex.username}: $summary"
                            }
                        }
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    // Layout (1.22.15, owner TV proof: "QR cut off bottom
    // can't scroll"): the old single column was taller
    // than a TV viewport and nothing held D-pad focus, so
    // the bottom buttons could never be reached. TV is
    // now two columns that fit the viewport — QR and match
    // numbers left, words and buttons right — Done holds
    // initial focus, and the surface still scrolls as a
    // safety net on smaller/overscanned screens (focus
    // movement scrolls the focused button into view).
    // Phone keeps the single scrolling column.
    val qrText = server?.takeIf { secondsLeft > 0 }?.qrText()
    val bmp = remember(qrText) { qrText?.let { qrBitmap(it) } }

    val headerBlock: @Composable () -> Unit = {
        Text(
            if (isTv) "${tracker.displayName} sign-in with your phone"
            else "${tracker.displayName} sign-in with another phone",
            fontSize = 28.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (isTv) {
                "Optional — you can also sign in on this TV, or paste a code. " +
                    "Scan with your phone camera, check the numbers match, " +
                    "approve ${tracker.displayName} on the phone. " +
                    "This QR signs in to ${tracker.displayName} only. " +
                    "Your password never touches Xanyme, and this TV gets its own sign-in. " +
                    "Phone and TV must be on the same Wi-Fi."
            } else {
                "Optional — you can also sign in on this phone, or paste a code. " +
                    "Scan this with another phone's camera, check the numbers match, " +
                    "approve ${tracker.displayName} there. " +
                    "This QR signs in to ${tracker.displayName} only. " +
                    "Your password never touches Xanyme, and this phone gets its own sign-in. " +
                    "Both phones must be on the same Wi-Fi."
            },
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    val qrBlock: @Composable () -> Unit = {
        if (bmp != null) {
            Box(
                modifier = Modifier.clip(RoundedCornerShape(16.dp))
                    .background(Color.White).padding(14.dp)
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "${tracker.displayName} pairing QR code",
                    modifier = Modifier.size(if (isTv) 248.dp else 240.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Match numbers: ${session.match}",
            fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            if (secondsLeft > 0) "QR works for ${secondsLeft / 60}:${"%02d".format(secondsLeft % 60)}"
            else "QR expired",
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    val actionsBlock: @Composable () -> Unit = {
        if (busy) {
            Spacer(Modifier.height(8.dp))
            Text("Working…", fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
        }
        status?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
        }
        confirm?.let { pending ->
            val name = when (pending) {
                is QrConfirm.Ani -> "AniList as ${pending.username}"
                is QrConfirm.Mal -> "MyAnimeList as ${pending.exchanged.username}"
                is QrConfirm.Backup -> "the library copy from your phone"
            }
            Spacer(Modifier.height(16.dp))
            Text(
                if (pending is QrConfirm.Backup) {
                    "Copy library, history and settings from your phone to this $deviceWord? " +
                        "It merges — nothing here is deleted."
                } else {
                    "Sign in on this $deviceWord to $name?"
                },
                fontSize = 20.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(shape = RoundedCornerShape(12.dp), 
                    onClick = { finishConfirm() },
                    modifier = Modifier.height(52.dp)
                        .tvInitialFocusIf(isTv)
                        .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Text(
                        if (pending is QrConfirm.Backup) "Yes, copy" else "Yes, sign in",
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp), 
                    onClick = {
                        confirm = null
                        status = "Cancelled — nothing was saved."
                    },
                    modifier = Modifier.height(52.dp)
                        .tvFocus(isTv, RoundedCornerShape(12.dp))
                ) { Text("Cancel") }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(shape = RoundedCornerShape(12.dp), 
                onClick = { regenerateTick++ },
                modifier = Modifier.height(52.dp)
                    .tvFocus(isTv, RoundedCornerShape(12.dp))
            ) { Text("New QR") }
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = onDismiss,
                modifier = Modifier.height(52.dp)
                    // Initial D-pad focus (and focus return
                    // after a confirm closes): without a
                    // focused button the remote could not
                    // scroll this panel at all.
                    .tvInitialFocusIf(isTv && confirm == null)
                    .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
            ) { Text("Done", fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(8.dp))
    }

    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    ) {
        if (isTv) {
            Row(
                modifier = Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 40.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(36.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(0.9f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) { qrBlock() }
                Column(modifier = Modifier.weight(1.1f)) {
                    headerBlock()
                    actionsBlock()
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                headerBlock()
                Spacer(Modifier.height(16.dp))
                qrBlock()
                actionsBlock()
            }
        }
    }
}

/** Phone side: opened by scanning the TV QR (xanyme://pair). */
@Composable
fun QrPhonePanel(uriText: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember(context) { AppDatabase.get(context) }
    val uri = remember(uriText) { Uri.parse(uriText) }
    val host = uri.getQueryParameter("host").orEmpty()
    val port = uri.getQueryParameter("port").orEmpty()
    val nonce = uri.getQueryParameter("nonce").orEmpty()
    val match = uri.getQueryParameter("match").orEmpty()
    val pub = uri.getQueryParameter("pub").orEmpty()
    val malChallenge = uri.getQueryParameter("mc").orEmpty()
    val malState = uri.getQueryParameter("ms").orEmpty()
    val expiresAt = uri.getQueryParameter("exp")?.toLongOrNull() ?: 0L
    val linkValid = remember(uriText) { isValidPairUri(uriText) }
    // Which tracker this QR is for (1.22.15): minted into
    // the nonce by QrSignInPanel. Null only for a QR made
    // before scoping existed — both trackers show then,
    // as they used to.
    val tracker = remember(nonce) { qrTrackerFromNonce(nonce) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var copyLibrary by remember { mutableStateOf(false) }
    // AniList one-button road (1.22.16): Approve opens the
    // browser; on return the copied code sends itself —
    // there is no step-2 button to find. The clipboard
    // code from BEFORE Approve is remembered so a stale
    // code already sitting there is never sent (auto or
    // manual), and the last sent code is remembered so
    // returning again does not re-send it — unless the
    // send never landed (network failure or a TV
    // refusal), which unlatches it for a same-code retry.
    // awaitingAniListReturn is the consent window for
    // reading the clipboard on resume: it closes when a
    // return brings no new code (like AniListSignInPanel),
    // so later resumes never re-read the clipboard. The
    // small manual fallback is separate: it appears only
    // once Approve has actually opened the browser, and
    // stays after the window closes so a code copied
    // late can still be sent by hand.
    var awaitingAniListReturn by remember { mutableStateOf(false) }
    var aniListFallbackVisible by remember { mutableStateOf(false) }
    var aniListReturnCheckRunning by remember { mutableStateOf(false) }
    var aniListClipboardBefore by remember { mutableStateOf<String?>(null) }
    var lastSentAniListCode by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        QrPairingBus.phoneActive = true
        onDispose { QrPairingBus.phoneActive = false }
    }
    BackHandler { onDismiss() }

    fun send(
        kind: String,
        code: String? = null,
        state: String? = null,
        backup: String? = null,
        // True only when the TV accepted the payload
        // (HTTP success with its answer). A network
        // failure, a TV refusal (non-2xx) and the local
        // refusals below all report false, so the caller
        // can restore its retry road.
        onDone: ((Boolean) -> Unit)? = null
    ) {
        // Scoped QR: never even send the other tracker's
        // code (the TV would refuse it anyway). The
        // library copy is not a sign-in and still sends.
        if (tracker != null && kind == tracker.other.kind) {
            status = "This QR is only for ${tracker.displayName} sign-in. " +
                "For ${tracker.other.displayName}, open its sign-in on the TV and scan its own QR."
            onDone?.invoke(false)
            return
        }
        if (!linkValid) {
            status = "That pairing link isn't valid — scan the QR on your TV again."
            onDone?.invoke(false)
            return
        }
        if (System.currentTimeMillis() > expiresAt) {
            status = "That QR expired — make a new one on the TV."
            onDone?.invoke(false)
            return
        }
        busy = true
        scope.launch {
            val plain = JSONObject()
                .put("nonce", nonce)
                .put("kind", kind)
                .apply {
                    if (code != null) put("code", code)
                    if (state != null) put("state", state)
                    if (backup != null) put("backup", backup)
                }.toString()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val encrypted = QrCrypto.encrypt(pub, nonce, plain)
                    val request = Request.Builder()
                        .url("http://$host:$port/encrypted")
                        .post(encrypted.toRequestBody("application/json".toMediaType()))
                        .build()
                    OkHttpClient().newCall(request).execute().use { response ->
                        // Keep the HTTP verdict beside the
                        // words: a TV refusal answers with
                        // plain text too, and must not read
                        // as success to the retry logic.
                        response.body?.string().orEmpty() to response.isSuccessful
                    }
                }.getOrNull()
            }
            busy = false
            status = result?.first?.ifBlank { null }
                ?: "Couldn't reach the TV — check both are on the same Wi-Fi, then try again."
            onDone?.invoke(
                result != null && result.second && result.first.isNotBlank()
            )
        }
    }

    /** The AniList code on the clipboard, if what is there
     *  is one — never the match digits, never a short
     *  string. Read only on return from Approve or on the
     *  viewer's explicit fallback tap. */
    fun clipboardAniListCode(): String? {
        val clipboard = context.getSystemService(
            Context.CLIPBOARD_SERVICE
        ) as? ClipboardManager ?: return null
        val text = runCatching {
            clipboard.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(context)?.toString()
        }.getOrNull().orEmpty()
        return extractCodeFromPinPageText(text)
            ?.trim()
            ?.takeIf { it != match && it.length >= 16 }
    }

    /**
     * Send the copied AniList code, if a new one is there.
     * Returns true when there is nothing more to look for
     * (a send started, or the code is already sent), false
     * when no new code was found — the resume check uses
     * that to retry a few times while window focus settles.
     * [lastRetry] marks the final automatic look: only then
     * does an empty/stale clipboard close the consent
     * window (awaiting stops, like AniListSignInPanel), so
     * later resumes never re-read the clipboard. The manual
     * fallback stays visible after that (it is gated on
     * Approve having been tapped, not on awaiting), but it
     * refuses the stale pre-Approve code just like the
     * automatic road.
     */
    fun sendCopiedAniListCode(manual: Boolean, lastRetry: Boolean = true): Boolean {
        if (busy) return true
        val code = clipboardAniListCode()
        if (code == null || code == aniListClipboardBefore) {
            // Nothing copied, or only the code that was
            // already on the clipboard before Approve —
            // not the new one. Never send either.
            when {
                manual -> status = if (code == null) {
                    "No AniList code copied yet — approve first, " +
                        "copy the long code it shows, then tap this again."
                } else {
                    "That is the code from before you tapped Approve — " +
                        "approve AniList, copy the new long code it " +
                        "shows, then tap this again."
                }
                lastRetry -> {
                    awaitingAniListReturn = false
                    status = "No new AniList code copied yet — approve " +
                        "AniList, copy the long code it shows, come " +
                        "back and tap \"Send copied code to TV\"."
                }
                // Earlier retries stay silent: the clipboard
                // may simply not be readable yet (focus).
            }
            return false
        }
        if (code == lastSentAniListCode) {
            awaitingAniListReturn = false
            if (manual) {
                status = "That code was already sent — check your TV " +
                    "screen. If it didn't work, approve AniList again " +
                    "for a new code."
            }
            return true
        }
        lastSentAniListCode = code
        awaitingAniListReturn = false
        status = "Sending AniList sign-in to your TV…"
        send("anilist", code = code) { accepted ->
            if (accepted) {
                // Landed: the fallback has done its job.
                // Approve again reopens it for a new code.
                aniListFallbackVisible = false
            } else if (lastSentAniListCode == code) {
                // Network failure or a TV refusal: unlatch
                // the same code and restore both roads —
                // awaiting (so coming back retries by
                // itself) and the manual fallback — instead
                // of stranding the viewer with a spent latch
                // and no button. An expired/invalid QR is
                // the exception: retrying cannot help, so
                // the consent window stays closed.
                lastSentAniListCode = null
                if (linkValid && System.currentTimeMillis() <= expiresAt) {
                    awaitingAniListReturn = true
                    aniListFallbackVisible = true
                    status = (status?.plus(" ") ?: "") +
                        "Tap \"Send copied code to TV\" to try the same code again."
                }
            }
        }
        return true
    }

    // Returning from the AniList browser approval: the
    // copied code sends itself, no second tap (1.22.16).
    DisposableEffect(context) {
        val activity = context as? ComponentActivity
        if (activity == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME &&
                    awaitingAniListReturn && !busy &&
                    !aniListReturnCheckRunning
                ) {
                    // A few looks, spaced out, for window
                    // focus: Android only lets the focused
                    // app read the clipboard, and ON_RESUME
                    // can land just before focus does — one
                    // early read sees an empty clipboard and
                    // would close the consent window on a
                    // code that IS copied. Only the last
                    // look may stop awaiting. Leaving again
                    // mid-check abandons it quietly; the
                    // next resume starts a fresh check.
                    aniListReturnCheckRunning = true
                    scope.launch {
                        try {
                            val waitsMs = listOf(400L, 500L, 800L, 1_200L)
                            for ((index, waitMs) in waitsMs.withIndex()) {
                                delay(waitMs)
                                if (!awaitingAniListReturn || busy) break
                                if (!activity.lifecycle.currentState
                                        .isAtLeast(Lifecycle.State.RESUMED)
                                ) break
                                val settled = sendCopiedAniListCode(
                                    manual = false,
                                    lastRetry = index == waitsMs.lastIndex
                                )
                                if (settled) break
                            }
                        } finally {
                            aniListReturnCheckRunning = false
                        }
                    }
                }
            }
            activity.lifecycle.addObserver(observer)
            onDispose { activity.lifecycle.removeObserver(observer) }
        }
    }

    // MAL approve returns here via xanyme://oauth: forward
    // the one-time code to the TV instead of signing in here.
    val busRedirect by MalRedirectBus.redirects.collectAsState()
    LaunchedEffect(busRedirect) {
        val redirect = busRedirect ?: return@LaunchedEffect
        // AniList-scoped QR: a MyAnimeList redirect is not
        // this pairing's to forward or consume.
        if (tracker == QrTracker.ANILIST) return@LaunchedEffect
        MalRedirectBus.consume()
        if (redirect.denied || redirect.code == null) {
            status = "MyAnimeList approval was cancelled — tap Approve to try again."
        } else if (redirect.state != null && redirect.state != malState) {
            status = "That MyAnimeList approval was for a different attempt — scan the TV QR again."
        } else {
            status = "Sending MyAnimeList sign-in to your TV…"
            send("mal", code = redirect.code, state = redirect.state ?: malState)
        }
    }

    fun openBrowser(url: String, failLine: String): Boolean {
        if (!linkValid) {
            status = "That pairing link isn't valid — scan the QR on your TV again."
            return false
        }
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            true
        } catch (t: Throwable) {
            status = failLine
            false
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
        ) {
            Text(
                if (tracker != null) {
                    "Sign your TV in to ${tracker.displayName}"
                } else {
                    "Sign your TV in"
                },
                fontSize = 26.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Check these numbers match your TV:",
                fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                match, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (!linkValid) {
                Text(
                    "That pairing link isn't valid — scan the QR on your TV again.",
                    fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(10.dp))
            }
            Text(
                when (tracker) {
                    QrTracker.ANILIST ->
                        "Tap Approve, copy the long code AniList shows, then " +
                            "come back here — it sends to your TV by itself. " +
                            "The match numbers above are only for checking, " +
                            "never a code. The code goes to the TV encrypted " +
                            "over your Wi-Fi; the TV signs in itself and syncs " +
                            "automatically. This QR is for AniList only — " +
                            "MyAnimeList has its own QR in its sign-in."
                    QrTracker.MAL ->
                        "Tap Approve MyAnimeList — you'll come back here and " +
                            "it sends to your TV by itself. The code goes to " +
                            "the TV encrypted over your Wi-Fi; the TV signs " +
                            "in itself and syncs automatically. This QR is " +
                            "for MyAnimeList only — AniList has its own QR " +
                            "in its sign-in."
                    null ->
                        "Approve each account in your browser (you're probably " +
                            "already signed in there). Codes go to the TV " +
                            "encrypted over your Wi-Fi; the TV signs in " +
                            "itself and syncs automatically. " +
                            "This is optional — signing in on the TV or " +
                            "pasting a code also works."
                },
                fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (tracker != QrTracker.MAL) {
            Spacer(Modifier.height(18.dp))
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = {
                    // Remember any stale clipboard code so the
                    // return auto-send only fires for the code
                    // copied during THIS approval.
                    aniListClipboardBefore = clipboardAniListCode()
                    awaitingAniListReturn = true
                    val opened = openBrowser(
                        AniListAuth.AUTHORIZE_URL,
                        "No browser found — sign in on the TV instead."
                    )
                    if (opened) {
                        // The manual fallback exists only from
                        // here: Approve tapped and the browser
                        // actually opened. It outlives the
                        // awaiting window (an empty return
                        // closes that, not this).
                        aniListFallbackVisible = true
                        status = "Approve AniList, copy the long code it " +
                            "shows, then come back here — it sends to " +
                            "your TV by itself."
                    } else {
                        awaitingAniListReturn = false
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) { Text("Approve AniList in browser", fontWeight = FontWeight.Bold) }
            if (aniListFallbackVisible) {
                // Small fallback only (1.22.16): the copied
                // code normally sends itself on return.
                TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = { sendCopiedAniListCode(manual = true) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Send copied code to TV") }
            }
            }
            if (tracker != QrTracker.ANILIST) {
            Spacer(Modifier.height(18.dp))
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = {
                    val pending = MalAuth.PendingAuth(
                        verifier = malChallenge, state = malState
                    )
                    if (openBrowser(
                            MalAuth.authorizeUrl(pending),
                            "No browser found — sign in on the TV instead."
                        )
                    ) {
                        status = "Approve MyAnimeList — you'll come back here and it sends itself to the TV."
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) { Text("Approve MyAnimeList in browser", fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Also copy library, history and settings to TV",
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        "One-time copy, merged — nothing on the TV is deleted. " +
                            "Installed sources are named for reinstall, never copied.",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                com.xanyme.app.ui.theme.MotionSwitch(checked = copyLibrary, onCheckedChange = { copyLibrary = it })
            }
            if (copyLibrary) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(shape = RoundedCornerShape(12.dp), 
                    onClick = {
                        busy = true
                        scope.launch {
                            val json = withContext(Dispatchers.IO) {
                                runCatching {
                                    BackupStore.buildJsonForTransfer(context, db)
                                }.getOrNull()
                            }
                            busy = false
                            if (json == null) {
                                status = "Couldn't prepare the copy — nothing was sent."
                            } else {
                                status = "Sending copy to your TV…"
                                send("backup", backup = json)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) { Text("Send copy to TV") }
            }
            if (busy) {
                Spacer(Modifier.height(10.dp))
                Text("Working…", color = MaterialTheme.colorScheme.onBackground)
            }
            status?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
            }
            Spacer(Modifier.height(20.dp))
            OutlinedButton(shape = RoundedCornerShape(12.dp), 
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) { Text("Close") }
        }
    }
}
