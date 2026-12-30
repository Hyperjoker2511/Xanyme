package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.AccentStore
import android.annotation.SuppressLint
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.AniListSync
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.codeFromRedirectUrl
import com.xanyme.app.data.extractCodeFromPinPageText
import com.xanyme.app.data.extractTokenFromPinPageText
import com.xanyme.app.data.looksLikeJwt
import com.xanyme.app.data.plainReason
import com.xanyme.app.data.tokenFromRedirectUrl
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * The AniList sign-in panel (1.10.0, Package B — spec 190 §3.4 /
 * §4 as amended by the owner's implicit-flow ruling).
 *
 * SIGN-IN HAPPENS ON ANILIST'S OWN PAGE: the panel presents
 * AniList's sign-in/approval page in an in-app WebView; the
 * viewer logs in with their own account there and the app never
 * sees the password. After approval the WebView lands on the
 * PIN page, which displays the access token in the page body;
 * the panel captures it AUTOMATICALLY from the page text (and
 * from the redirect fragment, if AniList ever returns it that
 * way) — there is nothing to type. A typed/pasted token field
 * is ONLY the fallback, shown when automatic capture or the
 * token proof fails.
 *
 * A captured token is never stored on faith: it is proven with
 * the Viewer query first (see [fetchAniListViewer]). On success
 * the session is saved, any sync-state left over from a
 * DIFFERENT AniList account is discarded (identity binding,
 * spec §5.3 gap 1 — library rows are untouched), the panel
 * closes, and the first full sync is triggered in the app
 * scope, non-blocking.
 *
 * The token itself is never logged and never written to
 * Diagnostics detail — failures record only the HTTP status /
 * AniList's error text / the transport reason.
 */

/** The Viewer proof's outcome. [Rejected.detail] is safe for
 *  Diagnostics: it carries a status or an error message, never
 *  token material. */
sealed interface AniListViewerResult {
    data class Ok(val userId: Int, val username: String) : AniListViewerResult

    /** [transport] = AniList never answered (offline/timeout):
     *  the plain line must blame the connection, not the
     *  token, and a retry with the same token stays allowed. */
    data class Rejected(
        val detail: String,
        val transport: Boolean = false
    ) : AniListViewerResult
}

private val viewerClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build()

/**
 * The standalone Viewer proof call (Package B): POSTs
 * `query { Viewer { id name } }` with the Bearer header to the
 * AniList GraphQL endpoint, using OkHttp directly. Deliberately
 * standalone — Package C builds the full authenticated Retrofit
 * service separately; this one call only has to prove a token
 * at sign-in time.
 */
suspend fun fetchAniListViewer(token: String): AniListViewerResult =
    withContext(Dispatchers.IO) {
        try {
            val body = JSONObject()
                .put("query", "query { Viewer { id name } }")
                .toString()
                .toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("https://graphql.anilist.co/")
                .header("Authorization", "Bearer $token")
                .post(body)
                .build()
            viewerClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext AniListViewerResult.Rejected(
                        "AniList answered HTTP ${response.code}"
                    )
                }
                val root = JSONObject(text)
                val viewer = root.optJSONObject("data")?.optJSONObject("Viewer")
                val id = viewer?.optInt("id", 0) ?: 0
                val name = viewer?.optString("name").orEmpty()
                if (id > 0 && name.isNotBlank()) {
                    AniListViewerResult.Ok(id, name)
                } else {
                    val errors = root.optJSONArray("errors")?.toString()
                    AniListViewerResult.Rejected(
                        "AniList returned no viewer" +
                            (errors?.let { ": $it" } ?: "")
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AniListViewerResult.Rejected(plainReason(t), transport = true)
        }
    }


/** Exchange a one-time authorization code for an access
 *  token (1.22.0 code grant): POST form to /oauth/token
 *  with client id + secret + the exact registered redirect.
 *  Returns the token, or null with [onError] detail safe
 *  for Diagnostics (status/error text only, never code or
 *  secret material). */
suspend fun exchangeAniListCode(
    code: String,
    onError: (String) -> Unit
): String? = withContext(Dispatchers.IO) {
    val trimmedCode = code.trim()
    // Short-code guard (1.22.16): a match-digits-length
    // string is never a real code — refuse locally, it
    // never reaches AniList's token endpoint.
    if (trimmedCode.length < 16) {
        onError("code too short — not sent to AniList")
        return@withContext null
    }
    val secret = AniListAuth.clientSecret()
    if (secret.isBlank()) {
        onError("client secret not bundled (owner decision pending)")
        return@withContext null
    }
    try {
        val form = okhttp3.FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("client_id", AniListAuth.CLIENT_ID.toString())
            .add("client_secret", secret)
            .add("redirect_uri", AniListAuth.PIN_PAGE_URL)
            .add("code", trimmedCode)
            .build()
        val request = Request.Builder()
            .url("https://anilist.co/api/v2/oauth/token")
            .header("Accept", "application/json")
            .post(form)
            .build()
        viewerClient.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                // AniList's own error words, sanitized
                // (1.22.16): "HTTP 400" alone told the
                // viewer nothing. The detail never
                // carries the code or the secret.
                val detail = sanitizedAniListError(text, trimmedCode, secret)
                onError(
                    "AniList token exchange HTTP ${response.code}" +
                        if (detail.isBlank()) "" else ": $detail"
                )
                return@withContext null
            }
            val token = runCatching {
                JSONObject(text).optString("access_token")
            }.getOrDefault("")
            if (token.isBlank()) {
                val detail = sanitizedAniListError(text, trimmedCode, secret)
                onError(
                    "AniList token exchange returned no token" +
                        if (detail.isBlank()) "" else ": $detail"
                )
                null
            } else token
        }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        onError(plainReason(t))
        null
    }
}

/**
 * AniList's OAuth error detail ("error" plus its
 * description/message), sanitized for status lines and
 * Diagnostics (1.22.16): the code and the client secret
 * are redacted wherever they appear, any long
 * token-shaped run is redacted, only plain punctuation
 * survives, and the result is length-capped. Empty when
 * the body carries no usable error text.
 */
private fun sanitizedAniListError(
    body: String,
    code: String,
    secret: String
): String {
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return ""
    fun clean(raw: String): String {
        var text = raw
        if (code.isNotBlank()) text = text.replace(code, "[redacted]")
        if (secret.isNotBlank()) text = text.replace(secret, "[redacted]")
        text = Regex("""[A-Za-z0-9_-]{16,}""").replace(text, "[redacted]")
        text = Regex("""[^A-Za-z0-9 ._,:;()'’/-]""").replace(text, " ")
        return Regex("""\s+""").replace(text, " ").trim().take(180)
    }
    val error = clean(root.optString("error"))
    val description = listOf("error_description", "message", "hint")
        .firstNotNullOfOrNull { field ->
            clean(root.optString(field)).ifBlank { null }
        }.orEmpty()
    return when {
        error.isNotBlank() && description.isNotBlank() &&
            description != error -> "$error — $description"
        error.isNotBlank() -> error
        else -> description
    }
}

/** Unquote the JSON string literal evaluateJavascript returns
 *  (the page text arrives JSON-escaped, quotes included). */
private fun unquoteJsString(raw: String?): String {
    if (raw.isNullOrBlank() || raw == "null") return ""
    return runCatching {
        org.json.JSONTokener(raw).nextValue()?.toString() ?: ""
    }.getOrDefault(raw)
}

@Composable
fun AniListSignInPanel(
    isTv: Boolean,
    onDismiss: () -> Unit,
    onSignedIn: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember(context) { AppDatabase.get(context) }

    var webView by remember { mutableStateOf<WebView?>(null) }
    var showWebView by remember { mutableStateOf(false) }
    var webViewFailed by remember { mutableStateOf(false) }
    var fallbackVisible by remember { mutableStateOf(false) }
    var statusLine by remember { mutableStateOf<String?>(null) }
    var tokenField by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var captureHandled by remember { mutableStateOf(false) }
    // H1 latch (1.22.0 re-check): one capture-stop per
    // attempt — shouldOverrideUrlLoading, onPageFinished
    // and the PIN poll can all report the same code.
    var captureStopLatched by remember { mutableStateOf(false) }
    var lastCapturedCode by remember { mutableStateOf<String?>(null) }
    // Phone browser road (1.19.1, owner: "For anilist not
    // opened browser"): AniList's registered redirect for
    // this app is its PIN page, which shows the token in the
    // browser — no deep link back exists, and an external
    // browser's page cannot be read by the app. So: browser
    // for the login (already logged in there), copy the token
    // AniList shows, come back — the panel reads the clipboard
    // ONCE on return and finishes by itself. Paste stays a
    // hidden fallback; the in-app page stays as a secondary
    // road. TV keeps the in-app page only (no external
    // browser on TV).
    var awaitingBrowserReturn by remember { mutableStateOf(false) }
    var lastTriedToken by remember { mutableStateOf<String?>(null) }
    // AniList's OWN QR option (1.22.15, owner: each tracker
    // gets its own QR; tapping Sign in shows ALL options
    // plus QR). Scoped to AniList only — see QrTracker.
    // qrSignedIn remembers a QR sign-in so leaving the QR
    // screen afterwards closes this panel to Settings,
    // whose card then reads signed-in.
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
            Diagnostics.record(db, "AniList", "anilist", "Sign in", summary, detail)
        }
    }

    /** Prove a captured/typed token, then finish sign-in.
     *  [rejectedLine] is the plain-words line for THIS attempt's
     *  origin (automatic capture vs the typed fallback). */
    fun proveAndFinish(token: String, rejectedLine: String) {
        if (busy || captureHandled) return
        if (token == lastTriedToken) return
        lastTriedToken = token
        busy = true
        scope.launch {
            when (val result = fetchAniListViewer(token)) {
                is AniListViewerResult.Ok -> {
                    captureHandled = true
                    // Identity binding (spec §5.3 gap 1): sync
                    // state belongs to the account that made it.
                    // A different account signing in — or any
                    // account signing in over orphaned sync-state
                    // rows (e.g. after a device transfer) — starts
                    // from a clean slate. Library rows untouched.
                    val previousUserId = AniListAuth.userId(context)
                    val hasSyncRows = withContext(Dispatchers.IO) {
                        runCatching { db.anilistSync().all().isNotEmpty() }
                            .getOrDefault(false)
                    }
                    if ((previousUserId != null && previousUserId != result.userId) ||
                        (previousUserId == null && hasSyncRows)
                    ) {
                        withContext(Dispatchers.IO) {
                            runCatching { db.anilistSync().clear() }
                        }
                    }
                    AniListAuth.saveSession(context, token, result.userId, result.username)
                    busy = false
                    onSignedIn()
                    // The first full sync runs in the app scope,
                    // non-blocking (spec §3.3 step 5 as amended):
                    // the panel has already returned to Settings.
                    // Start auto-sync now (1.20.1): without
                    // this, signing in mid-session meant no
                    // auto push after watching until restart.
                    AniListSync.onSignedIn(context)
                    CoroutineScope(Dispatchers.IO).launch {
                        runCatching { AniListSync.syncNow(context, full = true, manual = true) }
                    }
                }
                is AniListViewerResult.Rejected -> {
                    busy = false
                    // A transport failure must not lock this
                    // token out of a manual retry; a real
                    // rejection stays remembered so returning
                    // from the browser does not re-prove a dead
                    // clipboard token on every resume.
                    if (result.transport) lastTriedToken = null
                    val line = if (result.transport) {
                        "Couldn't reach AniList to finish signing " +
                            "in — check your connection and try again"
                    } else {
                        rejectedLine
                    }
                    statusLine = line
                    showWebView = false
                    fallbackVisible = true
                    recordFailure(line, result.detail)
                }
            }
        }
    }

    fun onCapturedToken(token: String) {
        proveAndFinish(
            token,
            rejectedLine = "AniList didn't accept that token — try signing in again"
        )
    }

    /** Code-grant capture: exchange, then prove like any
     *  token. With no bundled secret yet, say so plainly. */
    fun onCapturedCode(code: String) {
        if (busy || captureHandled || captureStopLatched) return
        if (code == lastCapturedCode) return
        lastCapturedCode = code
        if (AniListAuth.clientSecret().isBlank()) {
            // H1: hide the WebView or this line renders
            // behind the PIN page and the viewer is stuck
            // there unexplained (TV/in-app road).
            captureStopLatched = true
            showWebView = false
            statusLine = "AniList approved — but finishing needs " +
                "the app secret setup first. Tell the developer."
            fallbackVisible = true
            recordFailure(
                "AniList code captured, secret not bundled",
                "owner decision pending: supply + approve bundling"
            )
            return
        }
        busy = true
        scope.launch {
            var detail = ""
            val token = exchangeAniListCode(code) { detail = it }
            busy = false
            if (token != null) {
                onCapturedToken(token)
            } else {
                statusLine = "AniList didn't finish sign-in — " +
                    "try signing in again" +
                    if (detail.isBlank()) "" else " ($detail)"
                showWebView = false
                fallbackVisible = true
                recordFailure("AniList code exchange failed", detail)
            }
        }
    }

    /** The token on the clipboard, if what is there is one.
     *  Read ONLY while awaiting the browser return or on the
     *  viewer's explicit finish tap — never in the background. */
    fun clipboardToken(): String? {
        val clipboard = context.getSystemService(
            Context.CLIPBOARD_SERVICE
        ) as? ClipboardManager ?: return null
        val text = runCatching {
            clipboard.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(context)?.toString()
        }.getOrNull()?.trim().orEmpty()
        if (text.isEmpty()) return null
        return extractTokenFromPinPageText(text)
            ?: text.takeIf { looksLikeJwt(it) }
            ?: tokenFromRedirectUrl(text)
    }

    fun clipboardCode(): String? {
        val clipboard = context.getSystemService(
            Context.CLIPBOARD_SERVICE
        ) as? ClipboardManager ?: return null
        val text = runCatching {
            clipboard.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(context)?.toString()
        }.getOrNull()?.trim().orEmpty()
        if (text.isEmpty() || looksLikeJwt(text)) return null
        return extractCodeFromPinPageText(text)
    }
    fun finishFromClipboard(manual: Boolean) {
        val token = clipboardToken()
        if (token != null) {
            awaitingBrowserReturn = false
            onCapturedToken(token)
            return
        }
        val code = clipboardCode()
        if (code != null) {
            awaitingBrowserReturn = false
            onCapturedCode(code)
        } else if (manual) {
            statusLine = "No AniList code on the clipboard yet — " +
                "copy the code AniList showed, then tap finish"
            fallbackVisible = true
        } else {
            // Returned with nothing copied: stop waiting so
            // later resumes don't re-read the clipboard.
            awaitingBrowserReturn = false
        }
    }



    // Returning from the browser: if the copied token is
    // waiting, finish sign-in without another tap.
    DisposableEffect(context) {
        val activity = context as? ComponentActivity
        if (activity == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME &&
                    awaitingBrowserReturn && !busy && !captureHandled
                ) {
                    finishFromClipboard(manual = false)
                }
            }
            activity.lifecycle.addObserver(observer)
            onDispose { activity.lifecycle.removeObserver(observer) }
        }
    }

    /** Phone: AniList in the phone browser (already logged
     *  in there); the PIN page token is copied and Xanyme
     *  finishes on return. */
    fun openBrowser() {
        captureStopLatched = false
        lastCapturedCode = null
        awaitingBrowserReturn = true
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(AniListAuth.AUTHORIZE_URL))
            )
            statusLine = "Approve in your browser, copy the code " +
                "AniList shows, then come back — Xanyme finishes " +
                "on its own"
        } catch (t: Throwable) {
            awaitingBrowserReturn = false
            fallbackVisible = true
            statusLine = "No browser found on this phone — " +
                "sign in inside Xanyme instead"
            recordFailure("No browser found for AniList sign-in", plainReason(t))
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun openWebView() {
        captureStopLatched = false
        lastCapturedCode = null
        if (webView != null) {
            showWebView = true
            webView?.loadUrl(AniListAuth.AUTHORIZE_URL)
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
                        codeFromRedirectUrl(url)?.let { onCapturedCode(it) }
                        tokenFromRedirectUrl(url)?.let { onCapturedToken(it) }
                        return false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        url: String?
                    ): Boolean {
                        if (url != null) {
                            codeFromRedirectUrl(url)?.let { onCapturedCode(it) }
                        tokenFromRedirectUrl(url)?.let { onCapturedToken(it) }
                        }
                        return false
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (url == null) return
                        codeFromRedirectUrl(url)?.let {
                            onCapturedCode(it)
                            return
                        }
                        tokenFromRedirectUrl(url)?.let {
                            onCapturedToken(it)
                            return
                        }
                        // The PIN page carries the token in its
                        // visible body text — read it and capture
                        // automatically; nothing is typed.
                        // ROOT CAUSE of "didn't show a token"
                        // (owner, 2026-12-15): the AUTHORIZE url
                        // itself contains "/oauth/pin" inside its
                        // redirect_uri parameter, so the old
                        // substring test fired on the sign-in
                        // page BEFORE login and declared failure.
                        // Match the page PATH only, then POLL:
                        // the PIN page renders its token after
                        // load (SPA), and the token may sit in
                        // an input value, not innerText.
                        val path = url.substringBefore('?')
                            .substringBefore('#')
                        if (path.endsWith("/oauth/pin")) {
                            val js = "(function(){var t=document.body?" +
                                "document.body.innerText:'';" +
                                "document.querySelectorAll('input,textarea')" +
                                ".forEach(function(e){t+=' '+e.value;});" +
                                "return t+' '+location.href;})()"
                            var attempts = 0
                            fun poll() {
                                if (captureHandled) return
                                attempts++
                                view?.evaluateJavascript(js) { raw ->
                                    if (captureHandled) return@evaluateJavascript
                                    val text = unquoteJsString(raw)
                                    val found =
                                        extractTokenFromPinPageText(text)
                                            ?: tokenFromRedirectUrl(text)
                                    val foundCode =
                                        codeFromRedirectUrl(text)
                                            ?: extractCodeFromPinPageText(text)
                                    when {
                                        found != null -> onCapturedToken(found)
                                        foundCode != null ->
                                            onCapturedCode(foundCode)
                                        attempts < 30 -> view?.postDelayed(
                                            { poll() }, 700
                                        )
                                        else -> {
                                            statusLine =
                                                "AniList didn't show a token " +
                                                    "on that page — try again, " +
                                                    "or paste the token below"
                                            showWebView = false
                                            fallbackVisible = true
                                            recordFailure(
                                                "AniList didn't show a token on that page",
                                                "PIN page polled 30 times with no token-shaped text"
                                            )
                                        }
                                    }
                                }
                            }
                            poll()
                        }
                    }
                }
                loadUrl(AniListAuth.AUTHORIZE_URL)
            }
            webView = created
            showWebView = true
        } catch (t: Throwable) {
            // No web engine on this box: plain words on the
            // panel, the evidence in Diagnostics, and the
            // fallback field offered instead.
            webViewFailed = true
            fallbackVisible = true
            statusLine = "This device can't show the AniList sign-in page"
            recordFailure(
                "This device can't show the AniList sign-in page",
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
                tracker = QrTracker.ANILIST,
                onDismiss = { closeQr() },
                onAuthChanged = { qrSignedIn = true }
            )
        } else if (showWebView && webView != null) {
            // Cancel bar over the sign-in page (1.18.3
            // audit: the WebView filled the screen with no
            // visible way out but Back; MAL already had one).
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Sign in to AniList, then tap Approve",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(shape = RoundedCornerShape(12.dp), 
                        onClick = { showWebView = false },
                        modifier = Modifier.tvFocus(
                            isTv, RoundedCornerShape(12.dp)
                        )
                    ) {
                        Text(
                            "Cancel",
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            fontSize = 16.sp
                        )
                    }
                }
                AndroidView(
                    factory = { webView!! },
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isTv) 64.dp else 24.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Login redesign (1.21.0, AnymeX-shaped): one
                // clear button, one plain line, fallbacks
                // small underneath. No instruction wall.
                Spacer(modifier = Modifier.height(24.dp))
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(com.xanyme.app.ui.theme.SemanticColors.AnilistBlue),
                    contentAlignment = Alignment.Center
                ) {
                    Text("AL", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    "AniList",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = if (isTv) 34.sp else 30.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (isTv) {
                        "Sign in here in the app. Nothing to type — Xanyme finishes on its own."
                    } else {
                        "Approve in your browser, copy the code AniList shows, come back — done."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (isTv) 18.sp else 16.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (webViewFailed) {
                    Text(
                        "This device can't show the AniList sign-in page",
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
                // Busy never disables (fresh review): this
                // button is the TV claimant — disabling it
                // while focused dumped D-pad focus. Guard
                // the click, dim instead, keep focus.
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
                        .fillMaxWidth()
                        .height(60.dp)
                        .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = AccentStore.onColor)
                        .then(if (isTv) Modifier.tvInitialFocusIf(true) else Modifier)
                ) {
                    Text(
                        if (busy) "Checking with AniList…" else "Sign in with AniList",
                        fontSize = 16.sp,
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
                if (!isTv && awaitingBrowserReturn) {
                    Button(
                        onClick = { if (!busy) finishFromClipboard(manual = true) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .alpha(if (busy) 0.55f else 1f)
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text(
                            "I've copied the code — finish",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (!isTv) {
                    TextButton(shape = RoundedCornerShape(12.dp), 
                        onClick = { if (!busy) openWebView() },
                        modifier = Modifier
                            .alpha(if (busy) 0.55f else 1f)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            "Sign in inside Xanyme instead",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp
                        )
                    }
                }
                if (!fallbackVisible) {
                    TextButton(shape = RoundedCornerShape(12.dp), 
                        onClick = { fallbackVisible = true },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            "Use a code instead",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp
                        )
                    }
                }
                if (fallbackVisible) {
                    Text(
                        "Or paste the code AniList showed:",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = tokenField,
                        onValueChange = { tokenField = it },
                        singleLine = true,
                        label = { Text("Code from AniList") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (busy) return@Button
                            val candidate = tokenField.trim()
                            // The field is cleared after EVERY
                            // attempt, success or failure.
                            tokenField = ""
                            when {
                                looksLikeJwt(candidate) -> proveAndFinish(
                                    candidate,
                                    rejectedLine =
                                        "AniList didn't accept that token — try signing in again"
                                )
                                extractCodeFromPinPageText(candidate)
                                    != null -> onCapturedCode(
                                    extractCodeFromPinPageText(candidate)!!
                                )
                                else -> {
                                    statusLine =
                                        "That doesn't look like a complete code — " +
                                            "copy the whole thing AniList showed and try again"
                                    recordFailure(
                                        "That doesn't look like a complete code",
                                        "Typed code failed the local shape check"
                                    )
                                }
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
