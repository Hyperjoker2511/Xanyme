package com.xanyme.app.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xanyme.app.data.SourceWebUnlock
import com.xanyme.app.data.UnlockGate
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.delay

/**
 * The WebView unlock overlay (Cloudflare / gateway solver),
 * mounted once at the app root like the QR phone panel.
 * Any screen asks through [SourceWebUnlock.request]; this
 * shows the source's own site, the viewer passes whatever
 * check the site puts up (Cloudflare, DDoS-Guard, an age or
 * login gate — the panel does not care which), and the
 * cookies earned are captured into the shared extension
 * cookie jar so the source's HTTP reuses them.
 *
 * Finish rules (row 304 — the old panel auto-closed on a
 * stale seeded clearance before the site's verification
 * loop had earned anything, and the catalog 403'd again):
 *  - Before the site loads, the host's stale clearance is
 *    cleared from jar + CookieManager and never seeded
 *    back in; only clearance freshly earned this session
 *    counts.
 *  - [com.xanyme.app.data.UnlockGate] decides the pass:
 *    fresh clearance held unchanged on a loaded non-check
 *    page for its stability window. A check page coming
 *    back (success → verifying again) restarts the wait.
 *    Only then are cookies captured and the panel closes
 *    by itself, after showing the plain result.
 *  - Done before a pass warns first ("still verifying,
 *    no clearance yet"); a second tap finishes anyway,
 *    honestly labelled, for gates with no clearance
 *    cookie. Past the gate's bounded wait the panel says
 *    "still not passed" and leaves the choice open — it
 *    never auto-closes or reloads by itself.
 *  - Close/Back cancels: ordinary cookies are captured
 *    (a half-finished login may matter) but an unverified
 *    clearance is not, and the source is not marked
 *    unlocked, so no screen retries into the same wall.
 *
 * The WebView runs with the SAME User-Agent extension
 * requests carry: clearance cookies are bound to the UA
 * that earned them, and a mismatched UA is the classic
 * reason a solved check "doesn't stick".
 */
@Composable
fun WebUnlockOverlay(isTv: Boolean) {
    val request by SourceWebUnlock.pending.collectAsState()
    request?.let { req ->
        // Keyed by source+url: a new request for another
        // source never inherits this page's WebView state.
        androidx.compose.runtime.key(req.sourceId, req.url, req.session) {
            WebUnlockPanel(request = req, isTv = isTv)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebUnlockPanel(
    request: SourceWebUnlock.UnlockRequest,
    isTv: Boolean
) {
    // Saveable (patch5 reviewer): a rotation mid-session
    // must not reset the warn/finished/result state — and
    // clearStaleClearance below is session-cached, so the
    // recomposed panel never re-clears clearance already
    // earned this session either.
    var status by rememberSaveable(request.session) {
        mutableStateOf(
            if (request.sessionDoor) {
                "Play an episode here once — Xanyme " +
                    "finishes by itself when the site " +
                    "saves its session."
            } else {
                "Verifying with the site — please wait. " +
                    "This can take up to a minute."
            }
        )
    }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var webViewFailed by rememberSaveable(request.session) { mutableStateOf(false) }
    var finished by rememberSaveable(request.session) { mutableStateOf(false) }
    var warned by rememberSaveable(request.session) { mutableStateOf(false) }
    var timedOut by rememberSaveable(request.session) { mutableStateOf(false) }
    // Cookies captured, result showing, completion pending:
    // Back during that beat completes at once instead of
    // sitting dead until the delay runs out.
    var pendingResultCount by rememberSaveable(request.session) {
        mutableStateOf<Int?>(null)
    }
    var pageLoading by remember { mutableStateOf(true) }
    // Watch session saved in the page's own storage
    // (session door): probed by JS below, value never
    // leaves the page — only yes/no reaches Kotlin.
    var sessionEarned by remember(request.session) {
        mutableStateOf(false)
    }
    // Reviewer P1: a session key that ALREADY stood
    // in storage when the panel opened (earned last
    // time, maybe expired, or an analytics *_ws_*
    // key) must not auto-pass before the viewer can
    // play anything — that trapped the door in a
    // pass/fail loop. Only a session that appears or
    // changes on the same origin while the panel is
    // up is the earned true pass. Baseline is a hash
    // made in the page; the value never leaves it.
    var sessionBaseline by remember(request.session) {
        mutableStateOf<String?>(null)
    }
    // Fullscreen video custom view (site player going
    // fullscreen): shown over the WebView, Back leaves
    // fullscreen first.
    var customView by remember {
        mutableStateOf<Pair<View, WebChromeClient.CustomViewCallback>?>(
            null
        )
    }
    // Main-frame HTTP status of the current navigation
    // (null = no error status reported): the exact-
    // target probe must never pass on a 401/403/429/5xx
    // error page, however clean its title looks.
    var mainFrameHttpStatus by remember {
        mutableStateOf<Int?>(null)
    }
    // Every URL the page has visited: a gateway may bounce
    // www → bare → check host → back, and the cookie that
    // unlocks can be set on any hop. Capture probes all.
    // Kept in the session (SourceWebUnlock), so rotation
    // does not forget the hops.
    fun noteVisited(url: String) = SourceWebUnlock.noteVisited(url)
    fun visitedUrls(): Set<String> {
        val all = SourceWebUnlock.visitedUrls() + request.url
        val markerHost = request.videoServerHost
            ?: return all
        // Video-server road: capture ONLY the marker
        // host and its www twin. A gateway hop to some
        // other host may be navigated (https), but its
        // cookies are not the clearance this door
        // earned and must not ride into the shared jar.
        return all.filter { url ->
            com.xanyme.app.data.UnlockHostMarker
                .isMarkerHostOrTwin(
                    markerHost,
                    android.net.Uri.parse(url).host
                )
        }.toSet() + request.url
    }
    // Row 304: clear the host's stale clearance BEFORE the
    // site loads (remember runs in composition, ahead of
    // the AndroidView factory), and hand the gate the
    // stale fingerprints so a leftover copy can never be
    // mistaken for a fresh pass.
    val gate = remember {
        UnlockGate(
            SourceWebUnlock.clearStaleClearance(
                request.url, request.doorNonce
            )
        )
    }

    // Capture into the shared jar (same UA the WebView
    // earned clearance under — extension HTTP replays
    // from this jar), show the plain result, then close
    // and let the blocked screen retry once.
    fun finishUnlocked(verified: Boolean) {
        if (finished) return
        finished = true
        webView?.url?.let { noteVisited(it) }
        val count = SourceWebUnlock.captureCookies(
            visitedUrls(), includeClearance = true
        )
        val clearance = SourceWebUnlock.clearanceFor(request.url)
        // A second-domain unlock retries the same
        // episode on the same source; the catalog road
        // retries the source's own pages. Same capture
        // either way — clearance stays in CookieManager
        // for the source to seed from, and rides into
        // the shared jar beside it.
        val retryWords = if (request.videoServerHost != null) {
            "Retrying the same episode…"
        } else {
            "Retrying this source…"
        }
        status = when {
            verified && request.sessionDoor && sessionEarned ->
                "Session saved — " + retryWords
            verified ->
                "Check passed — saved $count cookies " +
                    "(clearance: ${if (clearance) "yes" else "no"}). " +
                    retryWords
            clearance ->
                "Saved $count cookies (clearance: yes), but " +
                    "the check had not fully passed — the " +
                    "site may check again. Retrying…"
            else ->
                "No clearance yet — saved $count cookies " +
                    "(clearance: no). The site may still " +
                    "block this source. Retrying…"
        }
        // Long enough to read the result; the retry waits
        // for it instead of closing unseen. The effect
        // below owns the delay, so rotation re-arms it and
        // Back can cut it short (completeNow).
        pendingResultCount = count
    }

    fun completeNow() {
        val count = pendingResultCount ?: return
        pendingResultCount = null
        SourceWebUnlock.complete(request, count)
    }

    LaunchedEffect(pendingResultCount) {
        if (pendingResultCount != null) {
            delay(1_400)
            completeNow()
        }
    }

    fun onDoneTapped() {
        if (finished) return
        // Timeout already told the viewer this tap tries
        // anyway: one tap, no second warning — including
        // after a rotation rebuilt the gate (timedOut is
        // saveable, the gate is not).
        if (timedOut) {
            finishUnlocked(verified = false)
            return
        }
        when (gate.doneDecision()) {
            UnlockGate.DoneDecision.WARN -> {
                warned = true
                status =
                    "Still verifying — the check hasn't " +
                        "fully passed yet, so Done now " +
                        "would likely fail again. " +
                        "Keep waiting, or tap \"Use anyway\" " +
                        "to try with what the site set so far."
            }
            UnlockGate.DoneDecision.FINISH ->
                finishUnlocked(verified = true)
            UnlockGate.DoneDecision.FINISH_ANYWAY ->
                finishUnlocked(verified = false)
        }
    }

    fun closeWithoutUnlock() {
        if (finished) return
        finished = true
        // Cancel keeps ordinary cookies but never imports
        // an unverified clearance as if it were earned.
        SourceWebUnlock.captureCookies(
            visitedUrls(), includeClearance = false
        )
        SourceWebUnlock.dismiss()
    }

    // Back cancels the overlay FIRST (the sign-in panels'
    // rule) — never the screen underneath it. The screen
    // underneath stays composed, so focus returns to the
    // control that opened Unlock.
    BackHandler {
        // Fullscreen site video: Back leaves fullscreen
        // first, never the whole panel.
        customView?.let { (view, callback) ->
            runCatching {
                (view.parent as? ViewGroup)?.removeView(view)
            }
            runCatching { callback.onCustomViewHidden() }
            customView = null
            return@BackHandler
        }
        // Result already earned and showing: Back finishes
        // now, never a dead 1.4 s wait. Otherwise Back
        // cancels as before.
        if (pendingResultCount != null) completeNow()
        else closeWithoutUnlock()
    }

    // Poll the gate while the panel is up. CookieManager
    // is the live truth; page callbacks alone miss cookies
    // set by the check's own script between navigations.
    // One read per 900 ms tick, no reloads, no retries —
    // waiting is the whole job here.
    LaunchedEffect(Unit) {
        val startedAt = System.currentTimeMillis()
        while (!finished) {
            delay(900)
            if (finished) break
            val view = webView ?: continue
            val currentUrl = view.url ?: continue
            noteVisited(currentUrl)
            val elapsedMs = System.currentTimeMillis() - startedAt
            val elapsedSec = (elapsedMs / 1_000).toInt()
            // Merge EVERY spelling's clearance, per cookie
            // name: a stale www copy must not mask a fresh
            // bare-host twin, and a stale subset must not
            // read as fresh (patch5 reviewer P1).
            // Patch 4 reviewer: on the video-server
            // road the gate may only read clearance
            // from the marker host (request URL + its
            // www/bare variants). Reading the CURRENT
            // page's host let a gateway/other-host
            // clearance auto-pass the door while the
            // marker host earned nothing — capture then
            // saved no clearance and the retry failed:
            // a false pass. The catalog road keeps
            // reading the page it is verifying.
            val probeUrls = if (
                request.videoServerHost != null
            ) {
                listOf(request.url) +
                    SourceWebUnlock.hostVariants(request.url)
            } else {
                listOf(currentUrl) +
                    SourceWebUnlock.hostVariants(currentUrl)
            }
            val fingerprints = SourceWebUnlock.mergeFingerprints(
                probeUrls.map { probe ->
                    SourceWebUnlock.clearanceFingerprints(
                        runCatching {
                            CookieManager.getInstance()
                                .getCookie(probe)
                        }.getOrNull()
                    )
                }
            )
            val challenge = SourceWebUnlock.isChallengePage(
                currentUrl, view.title
            )
            // Exact-target probe: the exact failing page
            // itself loading clean (same host/path, no
            // check page, no refusal status) is a true
            // pass beside fresh clearance, held through
            // the gate's stability window. A homepage
            // bounce or an error page never passes.
            val exactProbe = request.exactTargetUrl?.let {
                com.xanyme.app.data.UnlockHostMarker
                    .exactTargetProbePassed(
                        targetUrl = it,
                        currentUrl = currentUrl,
                        challengePage = challenge,
                        mainFrameHttpStatus =
                            mainFrameHttpStatus
                    )
            } ?: false
            // Watch-session probe (session door): the
            // site saves its session in page storage
            // after an episode plays / its check passes
            // (AniChan: localStorage anichan_ws_n). The
            // JS answers origin + a hash only; the
            // session value never leaves the page.
            // Probed even while the page still loads
            // (a playing episode can hold loading open);
            // the gate itself still needs a loaded,
            // non-check page before passing.
            if (request.sessionDoor && !sessionEarned) {
                runCatching {
                    view.evaluateJavascript(
                        "(function(){try{" +
                            "var r=/(_ws_|watch.?session" +
                            "|session.?watch)/i;" +
                            "var h=5381,found=false;" +
                            "for(var i=0;i<localStorage" +
                            ".length;i++){" +
                            "var k=localStorage.key(i);" +
                            "if(k&&r.test(k)){" +
                            "var v=localStorage" +
                            ".getItem(k);" +
                            "if(v&&v.length>0){" +
                            "found=true;" +
                            "var t=k+'='+v;" +
                            "for(var j=0;j<t.length;" +
                            "j++){h=((h<<5)+h+" +
                            "t.charCodeAt(j))>>>0;}}}}" +
                            "return location.origin+'|'" +
                            "+(found?h:'none');" +
                            "}catch(e){return 'none';}})()"
                    ) { raw ->
                        val answer = raw?.trim()
                            ?.trim('"').orEmpty()
                        if (answer.contains("|")) {
                            val baseline = sessionBaseline
                            when {
                                baseline == null ->
                                    sessionBaseline = answer
                                baseline.substringBefore("|") !=
                                    answer.substringBefore("|") ->
                                    // New origin: its
                                    // standing storage is
                                    // the new baseline,
                                    // never an earned pass.
                                    sessionBaseline = answer
                                answer != baseline &&
                                    !answer.endsWith("|none") ->
                                    sessionEarned = true
                            }
                        }
                    }
                }
            }
            when (
                gate.observe(
                    elapsedMs = elapsedMs,
                    clearanceFingerprints = fingerprints,
                    challengePage = challenge,
                    pageLoaded = !pageLoading,
                    exactTargetProbePassed = exactProbe,
                    sessionEarned = request.sessionDoor &&
                        sessionEarned
                )
            ) {
                UnlockGate.Phase.PASSED ->
                    finishUnlocked(verified = true)
                // Status keeps updating after the warn step
                // too (patch5 reviewer): freezing it hid the
                // confirming/timeout progress behind the
                // warning the viewer already read.
                UnlockGate.Phase.TIMED_OUT -> {
                    timedOut = true
                    status =
                        "Still not passed after ${elapsedSec}s. " +
                            (if (request.sessionDoor) {
                                "If the episode played, tap " +
                                    "\"Use anyway\" — the " +
                                    "session may already be " +
                                    "saved. Or keep waiting, " +
                                    "or Close."
                            } else {
                                "You can keep waiting, tap " +
                                    "\"Use anyway\" to try " +
                                    "with what the site set " +
                                    "so far, or Close — " +
                                    "nothing was saved as " +
                                    "unlocked."
                            })
                }
                UnlockGate.Phase.VERIFYING -> {
                    status = when {
                        gate.confirming && request.sessionDoor ->
                            "Session saved — confirming… " +
                                "(${elapsedSec}s)"
                        gate.confirming ->
                            "Check looks passed — confirming " +
                                "it stays passed… (${elapsedSec}s)"
                        warned ->
                            "Still verifying — the check " +
                                "hasn't fully passed yet " +
                                "(${elapsedSec}s). Keep " +
                                "waiting, or tap \"Use " +
                                "anyway\" to try with what " +
                                "the site set so far."
                        challenge ->
                            "The site is verifying your " +
                                "browser — please wait, this " +
                                "can take up to a minute. " +
                                "(${elapsedSec}s)"
                        request.sessionDoor ->
                            "Play an episode here once — " +
                                "Xanyme finishes by itself " +
                                "when the site saves its " +
                                "session. (${elapsedSec}s)"
                        else ->
                            "Verifying with the site — " +
                                "please wait, don't tap Done " +
                                "yet. (${elapsedSec}s)"
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            customView?.let { (view, callback) ->
                runCatching {
                    (view.parent as? ViewGroup)?.removeView(view)
                }
                runCatching { callback.onCustomViewHidden() }
            }
            customView = null
            // Free the WebView on the way out (2 GB TV):
            // cookies live in CookieManager + the jar, not
            // in the view.
            webView?.let { view ->
                runCatching {
                    view.stopLoading()
                    view.webChromeClient = WebChromeClient()
                    view.webViewClient = WebViewClient()
                    view.destroy()
                }
            }
            webView = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    // Second-domain road names the door the
                    // viewer tapped; the host under it is
                    // the marker's host, never a hardcoded
                    // site. Catalog road keeps its title.
                    if (request.sessionDoor) {
                        "Unlock ${request.sourceName}"
                    } else if (request.videoServerHost != null) {
                        "Unlock video server"
                    } else {
                        "Unlock ${request.sourceName}"
                    },
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    request.host,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(shape = RoundedCornerShape(12.dp),
                onClick = {
                    // Manual only, never automatic: a reload
                    // restarts the gate's stability window.
                    gate.resetStability()
                    webView?.reload()
                },
                enabled = !webViewFailed,
                modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
            ) {
                Text(
                    "Reload",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp
                )
            }
            OutlinedButton(
                onClick = { closeWithoutUnlock() },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .padding(start = 8.dp)
                    .height(40.dp)
                    .tvFocus(isTv, RoundedCornerShape(12.dp))
            ) { Text("Close", maxLines = 1, softWrap = false) }
            Button(
                onClick = { onDoneTapped() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .padding(start = 8.dp)
                    .height(40.dp)
                    .tvInitialFocusIf(isTv)
                    .tvFocus(
                        isTv,
                        RoundedCornerShape(12.dp),
                        ringColor = MaterialTheme.colorScheme.onPrimary
                    )
            ) {
                Text(
                    // Same button, same focus: the warn step
                    // relabels it instead of moving focus.
                    if (warned || timedOut) "Use anyway" else "Done — use this site",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Text(
            status,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.5.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
        )
        if (webViewFailed) {
            Text(
                "This device can't show the site's page, so " +
                    "the check can't be passed here. Try " +
                    "another source, or this one again later.",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                modifier = Modifier.padding(24.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
            AndroidView(
                factory = { ctx ->
                    try {
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            // Same UA as extension HTTP — see
                            // the panel comment. A WebView-
                            // flavoured UA also draws harder
                            // checks than the plain one.
                            settings.userAgentString = runCatching {
                                NetworkHelper.get()
                                    .defaultUserAgentProvider()
                            }.getOrNull() ?: settings.userAgentString
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            // Site video sound-no-video fix
                            // (owner 1.22.52: episode played
                            // with sound, no picture):
                            // hardware layer for the video
                            // surface, media may start
                            // without a gesture gate, mixed
                            // content compatible (https page
                            // + http stream leg), content
                            // access for player blobs.
                            setLayerType(
                                View.LAYER_TYPE_HARDWARE, null
                            )
                            settings
                                .mediaPlaybackRequiresUserGesture =
                                false
                            settings.mixedContentMode =
                                WebSettings
                                    .MIXED_CONTENT_COMPATIBILITY_MODE
                            settings.allowContentAccess = true
                            settings
                                .javaScriptCanOpenWindowsAutomatically =
                                true
                            isFocusable = true
                            isFocusableInTouchMode = true
                            val cookies = CookieManager.getInstance()
                            cookies.setAcceptCookie(true)
                            cookies.setAcceptThirdPartyCookies(this, true)
                            webChromeClient =
                                object : WebChromeClient() {
                                    // Fullscreen site video:
                                    // show the custom view
                                    // over the panel (the
                                    // default client drops
                                    // it — sound, no picture).
                                    override fun onShowCustomView(
                                        view: View?,
                                        callback:
                                            CustomViewCallback?
                                    ) {
                                        if (view == null ||
                                            callback == null
                                        ) {
                                            return
                                        }
                                        customView =
                                            view to callback
                                    }

                                    override fun onHideCustomView() {
                                        customView?.let {
                                                (view, callback) ->
                                            runCatching {
                                                (view.parent
                                                    as? ViewGroup)
                                                    ?.removeView(view)
                                            }
                                            runCatching {
                                                callback
                                                    .onCustomViewHidden()
                                            }
                                        }
                                        customView = null
                                    }

                                    // Protected-media
                                    // permission from the
                                    // site player only
                                    // (reviewer P1: never
                                    // grant camera/mic a
                                    // site asks for here).
                                    override fun onPermissionRequest(
                                        request: PermissionRequest?
                                    ) {
                                        runCatching {
                                            val wanted = request
                                                ?.resources
                                                ?.filter {
                                                    it == PermissionRequest
                                                        .RESOURCE_PROTECTED_MEDIA_ID
                                                }
                                                ?.toTypedArray()
                                            if (!wanted
                                                    .isNullOrEmpty()
                                            ) {
                                                request.grant(wanted)
                                            } else {
                                                request?.deny()
                                            }
                                        }
                                    }
                                }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    req: WebResourceRequest?
                                ): Boolean {
                                    val url = req?.url?.toString()
                                        ?: return false
                                    // Only web pages stay in the
                                    // unlock view; a site trying
                                    // to bounce into another app
                                    // or a file is refused, not
                                    // followed.
                                    val scheme = req.url.scheme
                                        ?.lowercase()
                                    if (scheme != "http" &&
                                        scheme != "https"
                                    ) {
                                        return true
                                    }
                                    // Navigation guard, BOTH
                                    // roads (Patch 4 reviewer:
                                    // the catalog road had
                                    // none): no redirect to a
                                    // private/loopback host,
                                    // no http downgrade off
                                    // the anchor host (marker
                                    // host, else the catalog
                                    // request host). Https
                                    // gateway hops stay open.
                                    val anchorHost =
                                        request.videoServerHost
                                            ?: android.net.Uri
                                                .parse(request.url)
                                                .host
                                    if (anchorHost != null &&
                                        !com.xanyme.app.data
                                            .UnlockHostMarker
                                            .videoServerNavigationAllowed(
                                                anchorHost,
                                                scheme,
                                                req.url.host
                                            )
                                    ) {
                                        return true
                                    }
                                    noteVisited(url)
                                    return false
                                }

                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: android.graphics.Bitmap?
                                ) {
                                    super.onPageStarted(
                                        view, url, favicon
                                    )
                                    if (url != null) noteVisited(url)
                                    pageLoading = true
                                    mainFrameHttpStatus = null
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    req: WebResourceRequest?,
                                    errorResponse:
                                        WebResourceResponse?
                                ) {
                                    super.onReceivedHttpError(
                                        view, req, errorResponse
                                    )
                                    if (req?.isForMainFrame ==
                                        true
                                    ) {
                                        mainFrameHttpStatus =
                                            errorResponse
                                                ?.statusCode
                                    }
                                }

                                override fun onPageFinished(
                                    view: WebView?,
                                    url: String?
                                ) {
                                    super.onPageFinished(view, url)
                                    if (url != null) noteVisited(url)
                                    pageLoading = false
                                    // No capture on landing
                                    // (row 304): cookies are
                                    // captured only after the
                                    // gate's true pass, an
                                    // honest Done-anyway, or a
                                    // cancel without clearance.
                                    // Capturing here imported
                                    // stale/unverified clearance
                                    // and refreshed its TTL.
                                }
                            }
                            // Session/login cookies ride in;
                            // clearance never does — it was
                            // cleared above and must be earned
                            // fresh this session (row 304).
                            SourceWebUnlock.seedWebViewCookies(request.url)
                            loadUrl(request.url)
                            webView = this
                        }
                    } catch (t: Throwable) {
                        // No working WebView on this box:
                        // plain words, Close still works.
                        webViewFailed = true
                        android.view.View(ctx)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            // Fullscreen custom view over the WebView.
            customView?.let { (view, _) ->
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            setBackgroundColor(
                                android.graphics.Color.BLACK
                            )
                            (view.parent as? ViewGroup)
                                ?.removeView(view)
                            addView(
                                view,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams
                                        .MATCH_PARENT,
                                    ViewGroup.LayoutParams
                                        .MATCH_PARENT
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        }
    }
}
