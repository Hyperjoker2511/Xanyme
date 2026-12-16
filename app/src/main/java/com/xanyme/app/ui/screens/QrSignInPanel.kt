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
 * is mandatory. TV shows the QR; phone approves AniList +
 * MyAnimeList in its browser and forwards one-time codes
 * encrypted over the home Wi-Fi; the TV exchanges them,
 * confirms the username, stores its own tokens, then sync
 * starts automatically (on login, on open, after watching).
 */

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
    onDismiss: () -> Unit,
    onAuthChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember(context) { AppDatabase.get(context) }
    var regenerateTick by remember { mutableStateOf(0) }
    val host = remember { lanIpv4() }
    val session = remember(regenerateTick) {
        QrSession(
            nonce = QrCrypto.randomNonce(),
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
                status = "That QR expired. Make a new one, or sign in on this TV instead."
                break
            }
            delay(1000)
        }
    }

    fun handlePayload(kind: String, code: String?, state: String?, backup: String?) {
        // One payload at a time: while a confirm is waiting
        // on the TV, further payloads do not queue behind
        // it or replace it.
        if (confirm != null) {
            status = "Confirm on this TV first, then send the next one."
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
                        val token = exchangeAniListCode(code) { detail = it }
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
                            code, session.malPending.verifier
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
                    status = "Couldn't start pairing on this TV — sign in on this TV instead."
                }
            server = created
        } else {
            status = "This TV isn't on Wi-Fi, so a phone can't reach it. " +
                "Connect both to the same Wi-Fi, or sign in on this TV instead."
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
                                AniListSync.syncNow(context, full = true)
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

    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Sign in with your phone",
                fontSize = 28.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Optional — you can also sign in on this TV, or paste a code. " +
                    "Scan with your phone camera, check the numbers match, " +
                    "approve AniList and MyAnimeList on the phone. " +
                    "Your password never touches Xanyme, and this TV gets its own sign-in. " +
                    "Phone and TV must be on the same Wi-Fi.",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            val qrText = server?.takeIf { secondsLeft > 0 }?.qrText()
            val bmp = remember(qrText) { qrText?.let { qrBitmap(it) } }
            if (bmp != null) {
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(16.dp))
                        .background(Color.White).padding(16.dp)
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Pairing QR code",
                        modifier = Modifier.size(if (isTv) 320.dp else 260.dp)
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
                        "Copy library, history and settings from your phone to this TV? " +
                            "It merges — nothing here is deleted."
                    } else {
                        "Sign in on this TV to $name?"
                    },
                    fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { finishConfirm() },
                        modifier = Modifier.height(52.dp)
                            .tvInitialFocusIf(isTv)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text(
                            if (pending is QrConfirm.Backup) "Yes, copy" else "Yes, sign in",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            confirm = null
                            status = "Cancelled — nothing was saved."
                        },
                        modifier = Modifier.height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) { Text("Cancel") }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { regenerateTick++ },
                    modifier = Modifier.height(52.dp)
                        .tvFocus(isTv, RoundedCornerShape(24.dp))
                ) { Text("New QR") }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.height(52.dp)
                        .tvFocus(isTv, RoundedCornerShape(24.dp))
                ) { Text("Done", fontWeight = FontWeight.Bold) }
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
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var copyLibrary by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        QrPairingBus.phoneActive = true
        onDispose { QrPairingBus.phoneActive = false }
    }
    BackHandler { onDismiss() }

    fun send(kind: String, code: String? = null, state: String? = null, backup: String? = null) {
        if (!linkValid) {
            status = "That pairing link isn't valid — scan the QR on your TV again."
            return
        }
        if (System.currentTimeMillis() > expiresAt) {
            status = "That QR expired — make a new one on the TV."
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
                        response.body?.string().orEmpty()
                    }
                }.getOrNull()
            }
            busy = false
            status = result?.ifBlank { null }
                ?: "Couldn't reach the TV — check both are on the same Wi-Fi, then try again."
        }
    }

    // MAL approve returns here via xanyme://oauth: forward
    // the one-time code to the TV instead of signing in here.
    val busRedirect by MalRedirectBus.redirects.collectAsState()
    LaunchedEffect(busRedirect) {
        val redirect = busRedirect ?: return@LaunchedEffect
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

    fun openBrowser(url: String, failLine: String) {
        if (!linkValid) {
            status = "That pairing link isn't valid — scan the QR on your TV again."
            return
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (t: Throwable) {
            status = failLine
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
                "Sign your TV in",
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
                "Approve each account in your browser (you're probably already " +
                    "signed in there). Codes go to the TV encrypted over your Wi-Fi; " +
                    "the TV signs in itself and syncs automatically. " +
                    "This is optional — signing in on the TV or pasting a code also works.",
                fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = {
                    openBrowser(
                        AniListAuth.AUTHORIZE_URL,
                        "No browser found — sign in on the TV instead."
                    )
                    status = "Approve AniList, copy the code it shows, come back and tap Send."
                },
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) { Text("1. Approve AniList in browser", fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(
                        Context.CLIPBOARD_SERVICE
                    ) as? ClipboardManager
                    val text = runCatching {
                        clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.coerceToText(context)?.toString()
                    }.getOrNull().orEmpty()
                    val code = extractCodeFromPinPageText(text)
                    if (code.isNullOrBlank()) {
                        status = "No AniList code copied yet — approve first, copy the code, then tap Send."
                    } else {
                        status = "Sending AniList sign-in to your TV…"
                        send("anilist", code = code)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) { Text("2. Send copied AniList code to TV") }
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = {
                    val pending = MalAuth.PendingAuth(
                        verifier = malChallenge, state = malState
                    )
                    openBrowser(
                        MalAuth.authorizeUrl(pending),
                        "No browser found — sign in on the TV instead."
                    )
                    status = "Approve MyAnimeList — you'll come back here and it sends itself to the TV."
                },
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) { Text("Approve MyAnimeList in browser", fontWeight = FontWeight.Bold) }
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
                Switch(checked = copyLibrary, onCheckedChange = { copyLibrary = it })
            }
            if (copyLibrary) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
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
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) { Text("Close") }
        }
    }
}
