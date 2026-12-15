package com.xanyme.app.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
    var webViewFailed by remember { mutableStateOf(false) }
    var manualVisible by remember { mutableStateOf(false) }
    var statusLine by remember { mutableStateOf<String?>(null) }
    var codeField by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var captureHandled by remember { mutableStateOf(false) }

    BackHandler { onDismiss() }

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
        scope.launch {
            when (val result = MalApi.exchangeCodeAndSignIn(context, code, pending.verifier)) {
                is MalApi.SignInResult.Ok -> {
                    captureHandled = true
                    busy = false
                    onSignedIn()
                    // First full sync + the library watcher, in
                    // the app scope, non-blocking — the panel has
                    // already returned to Settings.
                    MalSync.onAppOpen(context)
                    CoroutineScope(Dispatchers.IO).launch {
                        runCatching { MalSync.syncNow(context, full = true) }
                    }
                }
                is MalApi.SignInResult.Failed -> {
                    busy = false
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

    @SuppressLint("SetJavaScriptEnabled")
    fun openWebView() {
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
            webViewFailed = true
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
        if (showWebView && webView != null) {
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
                    TextButton(
                        onClick = { showWebView = false },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isTv) 64.dp else 24.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "Sign in to MyAnimeList",
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = if (isTv) 28.sp else 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Text(
                    "AniList stays your main tracker unless you change it in Settings. " +
                        "MyAnimeList is a second list Xanyme keeps in step: " +
                        "your progress goes to both, and the higher episode count wins.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = if (isTv) 18.sp else 16.sp
                    )
                )
                Text(
                    "Sign in here with your MyAnimeList username and password. " +
                        "Signing in with Google won't work on this screen — " +
                        "if your MyAnimeList account only uses Google, " +
                        "use the code option below instead.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = if (isTv) 18.sp else 16.sp
                    )
                )
                if (receivedCode != null) {
                    Text(
                        "A MyAnimeList sign-in code arrived on this device. " +
                            "Copy it to the TV or phone where you started signing in, " +
                            "and paste it there soon — codes don't last long:",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = if (isTv) 18.sp else 16.sp
                        )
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
                                copyText(
                                    "MyAnimeList sign-in code",
                                    receivedCode.first,
                                    "Code copied"
                                )
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .tvFocus(isTv, RoundedCornerShape(24.dp))
                        ) {
                            Text("Copy code", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        if (receivedCode.second == null ||
                            receivedCode.second == pending.state
                        ) {
                            Button(
                                onClick = {
                                    exchangeAndFinish(receivedCode.first, receivedCode.second)
                                },
                                enabled = !busy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .height(52.dp)
                                    .tvFocus(isTv, RoundedCornerShape(24.dp))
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
                if (webViewFailed) {
                    Text(
                        "This device can't show the MyAnimeList sign-in page",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                if (statusLine != null) {
                    Text(
                        statusLine!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = if (isTv) 17.sp else 15.sp
                        )
                    )
                }
                Button(
                    onClick = { openWebView() },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .tvFocus(isTv, RoundedCornerShape(24.dp))
                        .then(if (isTv) Modifier.tvInitialFocusIf(true) else Modifier)
                ) {
                    Text(
                        if (busy) "Checking with MyAnimeList…"
                        else "Sign in with MyAnimeList",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(
                    onClick = { manualVisible = !manualVisible },
                    modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
                ) {
                    Text(
                        if (manualVisible) "Hide the code option"
                        else "Use a code instead (Google sign-in works this way)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 16.sp
                    )
                }
                if (manualVisible) {
                    Text(
                        "1. Open this link in a real browser — on your phone or " +
                            "computer — and log in to MyAnimeList there " +
                            "(Google sign-in works in a real browser). " +
                            "2. MyAnimeList sends you to an address starting " +
                            "xanyme://oauth — copy the code from it, or the whole " +
                            "address. If that opens Xanyme instead, the app shows " +
                            "the code for copying. " +
                            "3. Paste it here soon after logging in — " +
                            "codes don't last long.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = if (isTv) 16.sp else 15.sp
                        )
                    )
                    Text(
                        MalAuth.authorizeUrl(pending),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                copyText(
                                    "MyAnimeList sign-in link",
                                    MalAuth.authorizeUrl(pending),
                                    "Link copied"
                                )
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .tvFocus(isTv, RoundedCornerShape(24.dp))
                        ) {
                            Text("Copy link", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = {
                                pending = MalAuth.beginPendingAuth(context)
                                statusLine = "Fresh link made — codes from the old link " +
                                    "won't work here any more"
                            },
                            enabled = !busy,
                            modifier = Modifier
                                .height(52.dp)
                                .tvFocus(isTv, RoundedCornerShape(24.dp))
                        ) {
                            Text(
                                "Start again with a fresh link",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 16.sp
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
                            val candidate = codeField.trim()
                            // The field is cleared after EVERY
                            // attempt, success or failure.
                            codeField = ""
                            val parsed = parseMalRedirect(candidate)
                            if (parsed == null) {
                                statusLine =
                                    "That doesn't look like a MyAnimeList code — " +
                                        "paste the code, or the whole xanyme://oauth address"
                                recordFailure(
                                    "That doesn't look like a MyAnimeList code",
                                    "Pasted text carried no code"
                                )
                            } else {
                                exchangeAndFinish(parsed.first, parsed.second)
                            }
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text("Connect", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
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
