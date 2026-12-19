package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.AccentStore
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.MalApi
import com.xanyme.app.data.MalAuth
import com.xanyme.app.data.MalRedirectBus
import com.xanyme.app.data.MalSync
import com.xanyme.app.data.parseMalRedirect
import com.xanyme.app.data.plainReason
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The MyAnimeList sign-in panel (Round 1, owner ruling
 * 2026-12-13), following AniListSignInPanel's pattern:
 *
 *  - PRIMARY: MAL's own sign-in page in an in-app SYSTEM
 *    WebView — the app never leaves the foreground (a 2 GB TV
 *    can kill a backgrounded app during an external-browser
 *    login) and never sees the password. The WebView intercepts
 *    the `xanyme://oauth?code=...&state=...` redirect, verifies
 *    `state` against the pending attempt, and exchanges the
 *    code (PKCE plain — see MalAuth).
 *  - Google sign-in will NOT work inside the WebView (Google
 *    blocks its OAuth pages in embedded WebViews), and the
 *    panel says so in plain words up front instead of letting
 *    the viewer hit Google's error. The user-agent is NOT
 *    spoofed to dodge that.
 *  - MANUAL option, always offered: the app holds the pending
 *    verifier/state; the viewer opens the shown link in a real
 *    browser (Google works there — on a phone or computer),
 *    then pastes back the code, or the whole
 *    `xanyme://oauth?...` text. Codes are short-lived, so the
 *    panel says to paste soon after logging in. If the browser
 *    device has Xanyme installed, the redirect may open the app
 *    instead of showing the code — when this panel finds such a
 *    redirect in the activity intent, it displays the code big
 *    for copying to the TV (and offers to use it right here
 *    when its state matches this device's pending attempt).
 *
 * A code is never stored on faith: MalApi exchanges it and
 * proves the tokens with `GET /users/@me` before saving. The
 * code and tokens are never logged or written to Diagnostics.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MalSignInPanel(
    isTv: Boolean,
    onDismiss: () -> Unit,
    onSignedIn: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember(context) { AppDatabase.get(context) }

    // One pending attempt, persisted in MalAuth so the manual
    // road survives this panel (or the app) being recreated
    // between copying the link and pasting the code.
    var pending by remember {
        mutableStateOf(MalAuth.pendingAuth(context) ?: MalAuth.beginPendingAuth(context))
    }
    // A redirect that opened the app itself (manual road on a
    // phone with Xanyme installed): show its code for copying.
    // Consumed once: the intent data is cleared as it is read,
    // so leaving and reopening this panel never re-shows the
    // same (by then expired) code as if it had just arrived.
    val receivedCode = remember {
        val activity = context as? Activity
        val data = activity?.intent?.data
        if (data != null && data.scheme == "xanyme" && data.host == "oauth") {
            val parsed = parseMalRedirect(data.toString())
            activity?.intent?.data = null
            parsed
        } else {
            null
        }
    }

    var webView by remember { mutableStateOf<WebView?>(null) }
    var showWebView by remember { mutableStateOf(false) }
    var manualVisible by remember { mutableStateOf(false) }
    var statusLine by remember { mutableStateOf<String?>(null) }
    var codeField by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var captureHandled by remember { mutableStateOf(false) }
    // Codes are single-use: the same redirect can arrive by
    // two roads (bus + activity intent on a cold start), and
    // exchanging twice would burn the good code's success
    // into an invalid_grant failure. Remember the last code
    // handed to the exchange and never send it again.
    var lastExchangedCode by remember { mutableStateOf<String?>(null) }
    // MyAnimeList's OWN QR option (1.22.15, owner: each
    // tracker gets its own QR; tapping Sign in shows ALL
    // options plus QR). Scoped to MyAnimeList only — see
    // QrTracker. qrSignedIn remembers a QR sign-in so
    // leaving the QR screen afterwards closes this panel
    // to Settings, whose card then reads signed-in.
    var showQr by remember { mutableStateOf(false) }
    var qrSignedIn by remember { mutableStateOf(false) }

    fun closeQr() {
        showQr = false
        if (qrSignedIn) onSignedIn()
    }

    // Back closes the WebView FIRST (1.22.8), then the
    // panel — one press must not throw away the whole
    // sign-in when only the web page is in the way. The
    // QR screen is the same: Back returns to these options
    // (the QR panel's own BackHandler says the same, so
    // whichever handler wins, one press peels one layer).
    BackHandler {
        when {
            showQr -> closeQr()
            showWebView -> showWebView = false
            else -> onDismiss()
        }
    }

    fun recordFailure(summary: String, detail: String) {
        scope.launch {
            Diagnostics.record(db, "MyAnimeList", "mal", "Sign in", summary, detail)
        }
    }

    fun copyText(label: String, text: String, doneLine: String) {
        val copied = runCatching {
            val clipboard =
                context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
            clipboard != null
        }.getOrDefault(false)
        statusLine = if (copied) {
            doneLine
        } else {
            "Copying isn't available here — the text is shown above to type by hand"
        }
    }

    /** Exchange a code from either road, then finish sign-in. */
    fun exchangeAndFinish(code: String, state: String?) {
        if (busy || captureHandled) return
        if (code == lastExchangedCode) return
        // The DURABLY stored pending attempt is the authority,
        // not this panel's memory: after a process death in
        // the browser the panel is recreated, and only the
        // stored verifier matches the code MAL just issued.
        val stored = MalAuth.pendingAuth(context)
        if (stored != null) pending = stored
        if (state != null && state != pending.state) {
            statusLine =
                "That code belongs to a different sign-in attempt — " +
                    "use the link shown here and paste the new code"
            recordFailure(
                "That code belongs to a different sign-in attempt",
                "Redirect state did not match the pending attempt"
            )
            return
        }
        busy = true
        lastExchangedCode = code
        val verifier = pending.verifier
        scope.launch {
            when (val result = MalApi.exchangeCodeAndSignIn(context, code, verifier)) {
                is MalApi.SignInResult.Ok -> {
                    captureHandled = true
                    busy = false
                    onSignedIn()
                    // First full sync + the library watcher, in
                    // the app scope, non-blocking — the panel has
                    // already returned to Settings.
                    MalSync.onSignedIn(context)
                    CoroutineScope(Dispatchers.IO).launch {
                        runCatching { MalSync.syncNow(context, full = true, manual = true) }
                    }
                }
                is MalApi.SignInResult.Failed -> {
                    busy = false
                    // Allow a manual retry of the same code
                    // (e.g. the exchange never reached MAL);
                    // the double-road guard only needs to
                    // cover the in-flight exchange.
                    lastExchangedCode = null
                    showWebView = false
                    statusLine = result.plainLine
                    manualVisible = true
                    recordFailure(result.plainLine, result.detail)
                }
            }
        }
    }

    /** A navigation the WebView must never load: our redirect. */
    fun handleRedirect(url: String): Boolean {
        if (!url.startsWith(MalAuth.REDIRECT_URI)) return false
        if (url.contains("error=")) {
            statusLine = "MyAnimeList sign-in was cancelled or refused — try again"
            showWebView = false
            return true
        }
        val parsed = parseMalRedirect(url)
        if (parsed == null) {
            statusLine = "MyAnimeList didn't send a code back — try signing in again"
            showWebView = false
            recordFailure(
                "MyAnimeList didn't send a code back",
                "Redirect carried no code parameter"
            )
        } else {
            exchangeAndFinish(parsed.first, parsed.second)
        }
        return true
    }

    // Phone browser road (1.19.0): the redirect deep-links
    // back here and sign-in completes on its own.
    val busRedirect by MalRedirectBus.redirects.collectAsState()
    LaunchedEffect(busRedirect) {
        val r = busRedirect ?: return@LaunchedEffect
        // QR pairing owns this redirect (forward to TV).
        if (com.xanyme.app.data.QrPairingBus.phoneActive) return@LaunchedEffect
        MalRedirectBus.consume()
        // A stale redirect (panel opened long after the code
        // landed) is dropped silently — exchanging it could
        // only fail. TV never auto-exchanges a phone code.
        if (!isTv && r.isFresh()) {
            if (r.denied || r.code == null) {
                statusLine = "MyAnimeList sign-in was cancelled " +
                    "or refused — tap Sign in to try again"
                recordFailure(
                    "MyAnimeList sign-in was cancelled or refused",
                    "Redirect carried an error, no code"
                )
            } else {
                exchangeAndFinish(r.code, r.state)
            }
        }
    }
    // No second auto-exchange from the activity intent: the
    // bus above already carries the same redirect (published
    // in MainActivity.onCreate/onNewIntent) with a freshness
    // stamp. receivedCode stays for the TV copy display. A
    // code is single-use — one road only.

    /** Phone: MAL in the phone browser (already logged in
     *  there for most viewers — direct login, Google works);
     *  the xanyme://oauth redirect returns and completes. */
    fun openBrowser() {
        // Fresh attempt per authorization request (MAL: a
        // unique verifier for every request), committed to
        // disk BEFORE leaving for the browser, so it survives
        // this process being killed while backgrounded.
        pending = MalAuth.beginPendingAuth(context)
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(MalAuth.authorizeUrl(pending)))
            )
            statusLine = "Finish signing in in your browser — " +
                "Xanyme will complete it when you come back"
        } catch (t: Throwable) {
            statusLine = "No browser found on this phone — use a code instead"
            manualVisible = true
            recordFailure("No browser found for MAL sign-in", plainReason(t))
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun openWebView() {
        pending = MalAuth.beginPendingAuth(context)
        if (webView != null) {
            showWebView = true
            webView?.loadUrl(MalAuth.authorizeUrl(pending))
            return
        }
        try {
            val created = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val url = request?.url?.toString() ?: return false
                        return handleRedirect(url)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        url: String?
                    ): Boolean = url != null && handleRedirect(url)
                }
                loadUrl(MalAuth.authorizeUrl(pending))
            }
            webView = created
            showWebView = true
        } catch (t: Throwable) {
            manualVisible = true
            statusLine = "This device can't show the MyAnimeList sign-in page — " +
                "use the code option below"
            recordFailure(
                "This device can't show the MyAnimeList sign-in page",
                plainReason(t)
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (showQr) {
            QrSignInPanel(
                isTv = isTv,
                tracker = QrTracker.MAL,
                onDismiss = { closeQr() },
                onAuthChanged = { qrSignedIn = true }
            )
        } else if (showWebView && webView != null) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Sign in to MyAnimeList with your MAL username and password",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(shape = RoundedCornerShape(12.dp), 
                        onClick = { showWebView = false },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            "Cancel",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 16.sp
                        )
                    }
                }
                AndroidView(
                    factory = { webView!! },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        } else {
            // Simple one-button screen (owner verdict
            // 2026-12-15: the old instructions wall, raw URL
            // and code paste were too complicated). Phone:
            // browser. TV: in-app WebView (no external
            // browser on TV). Code paste hides behind a
            // small option.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isTv) 64.dp else 24.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Login redesign (1.21.0, AnymeX-shaped): one
                // clear button, one plain line, code fallback
                // small underneath.
                Spacer(modifier = Modifier.height(24.dp))
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF2E51A2)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("MAL", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    "MyAnimeList",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = if (isTv) 34.sp else 30.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (isTv) {
                        "Sign in here in the app with your MyAnimeList account."
                    } else {
                        "Approve in your browser and come back — Xanyme finishes on its own."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (isTv) 18.sp else 16.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (isTv && receivedCode != null) {
                    Text(
                        "A sign-in code arrived on this device:",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        receivedCode.first,
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                if (busy) return@Button
                                copyText(
                                    "MyAnimeList sign-in code",
                                    receivedCode.first,
                                    "Code copied"
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .alpha(if (busy) 0.55f else 1f)
                                .height(52.dp)
                                .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                        ) {
                            Text("Copy code", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        if (receivedCode.second == null ||
                            receivedCode.second == pending.state
                        ) {
                            Button(
                                onClick = {
                                    if (!busy) {
                                        exchangeAndFinish(
                                            receivedCode.first,
                                            receivedCode.second
                                        )
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .alpha(if (busy) 0.55f else 1f)
                                    .height(52.dp)
                                    .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                            ) {
                                Text(
                                    if (busy) "Checking with MyAnimeList…"
                                    else "Use this code here",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                if (statusLine != null) {
                    Text(
                        statusLine!!,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = if (isTv) 17.sp else 15.sp
                        )
                    )
                }
                // Busy never disables (fresh review): the
                // TV claimant keeps focus, click is guarded,
                // the button dims.
                Button(
                    onClick = {
                        if (!busy) {
                            if (isTv) openWebView() else openBrowser()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentStore.current.color,
                        contentColor = AccentStore.onColor
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .alpha(if (busy) 0.55f else 1f)
                        .height(60.dp)
                        .fillMaxWidth()
                        .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = AccentStore.onColor)
                        .then(if (isTv) Modifier.tvInitialFocusIf(true) else Modifier)
                ) {
                    Text(
                        if (busy) "Checking with MyAnimeList…"
                        else "Sign in with MyAnimeList",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                // QR option, always visible with the other
                // options (1.22.15) — never buried. On TV a
                // phone approves; on a phone another phone
                // approves this one.
                OutlinedButton(
                    onClick = { if (!busy) showQr = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .alpha(if (busy) 0.55f else 1f)
                        .fillMaxWidth()
                        .height(54.dp)
                        .tvFocus(isTv, RoundedCornerShape(12.dp))
                ) {
                    Text(
                        if (isTv) "Sign in with phone QR"
                        else "Show QR — approve on another phone",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = { manualVisible = !manualVisible },
                    modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
                ) {
                    Text(
                        if (manualVisible) "Hide code option" else "Use a code instead",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                }
                if (manualVisible) {
                    Text(
                        "Log in to MyAnimeList in a browser, then paste the " +
                            "code it gives you here — soon after logging in, " +
                            "codes don't last long.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (busy) return@Button
                                // Each copied link is a fresh
                                // attempt (unique verifier),
                                // committed before it leaves.
                                pending = MalAuth.beginPendingAuth(context)
                                copyText(
                                    "MyAnimeList sign-in link",
                                    MalAuth.authorizeUrl(pending),
                                    "Link copied — open it in a browser"
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .alpha(if (busy) 0.55f else 1f)
                                .height(48.dp)
                                .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                        ) {
                            Text("Copy sign-in link", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        TextButton(shape = RoundedCornerShape(12.dp), 
                            onClick = {
                                if (busy) return@TextButton
                                pending = MalAuth.beginPendingAuth(context)
                                statusLine = "Fresh link made"
                            },
                            modifier = Modifier
                                .alpha(if (busy) 0.55f else 1f)
                                .height(48.dp)
                                .tvFocus(isTv, RoundedCornerShape(12.dp))
                        ) {
                            Text(
                                "Start again",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 15.sp
                            )
                        }
                    }
                    OutlinedTextField(
                        value = codeField,
                        onValueChange = { codeField = it },
                        singleLine = true,
                        label = { Text("Code from MyAnimeList") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (busy) return@Button
                            val candidate = codeField.trim()
                            codeField = ""
                            val parsed = parseMalRedirect(candidate)
                            if (parsed == null) {
                                statusLine =
                                    "That doesn't look like a MyAnimeList code"
                                recordFailure(
                                    "That doesn't look like a MyAnimeList code",
                                    "Pasted text carried no code"
                                )
                            } else {
                                exchangeAndFinish(parsed.first, parsed.second)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .alpha(if (busy) 0.55f else 1f)
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text("Connect", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = onDismiss,
                    modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
                ) {
                    Text(
                        "Cancel",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 16.sp
                    )
                }
            }
        }
    }
}
