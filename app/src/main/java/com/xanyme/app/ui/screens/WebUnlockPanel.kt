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
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xanyme.app.data.SourceWebUnlock
import com.xanyme.app.data.UnlockGate
import com.xanyme.app.data.UnlockReplay
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
 * Surface (Patch 4, Phase B): a full-screen OPAQUE
 * dialog window of its own — never a panel composed
 * over the settings dialog or the player. The source
 * settings dialog is unmounted while this is up
 * (SourcesScreen), so no settings text can ghost over
 * the site while scrolling, and D-pad/touch cannot
 * reach anything underneath. Where a player is alive
 * it is paused and released before this opens
 * (PlayerScreen.openUnlockDoor). Focus restore to the
 * same settings row is the settings panel's snapshot
 * (SourceSettingsPanel), consumed on remount.
 *
 * Finish rules (row 304 — the old panel auto-closed on a
 * stale seeded clearance before the site's verification
 * loop had earned anything, and the catalog 403'd again):
 *  - Before the site loads, the host's stale clearance is
 *    cleared from jar + CookieManager and never seeded
 *    back in; only clearance freshly earned this session
 *    counts.
 *  - [com.xanyme.app.data.UnlockGate] decides the pass,
 *    and since Patch 4 the proof is the true-pass
 *    replay: the exact failing request replayed through
 *    OkHttp with the captured cookies + exact UA must
 *    answer non-challenge (UnlockReplay), held stable
 *    on a loaded non-check page. Page-finished /
 *    challenge-text-gone alone never passes; the
 *    session-key probe is an additional signal beside
 *    the replay, never the sole pass. A check page
 *    coming back (success → verifying again) restarts
 *    the wait and voids a replay pass. Only then are
 *    cookies captured, the captured UA remembered for
 *    that host (UA lockstep), and the panel closes by
 *    itself, after showing the plain result.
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
    // The panel registers its Back logic here so the
    // dialog window's own Back road (dismiss request)
    // and the activity BackHandler road run the SAME
    // close — fullscreen first, result-beat finish,
    // else cancel without unverified clearance.
    var dismissHandler by remember {
        mutableStateOf<(() -> Unit)?>(null)
    }
    request?.let { req ->
        // Full-screen opaque surface (Patch 4): its own
        // dialog window above everything, no platform
        // width cap, no window animation to ghost, Back
        // owned by the panel's own BackHandler (never a
        // bare dismiss that would skip cookie capture).
        Dialog(
            onDismissRequest = {
                dismissHandler?.invoke()
            },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = false
            )
        ) {
            NoDialogWindowAnimation()
            // Keyed by source+url: a new request for
            // another source never inherits this page's
            // WebView state.
            androidx.compose.runtime.key(
                req.sourceId, req.url, req.session
            ) {
                WebUnlockPanel(
                    request = req,
                    isTv = isTv,
                    onRegisterDismiss = { handler ->
                        dismissHandler = handler
                    }
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebUnlockPanel(
    request: SourceWebUnlock.UnlockRequest,
    isTv: Boolean,
    onRegisterDismiss: (() -> Unit) -> Unit = {}
) {
    // Saveable (patch5 reviewer): a rotation mid-session
    // must not reset the warn/finished/result state — and
    // clearStaleClearance below is session-cached, so the
    // recomposed panel never re-clears clearance already
    // earned this session either.
    // Purpose: clearance gate only on proven
    // challenge; capture-learn has no countdown.
    // A challenge appearing mid-capture upgrades
    // purpose in place (poll loop below).
    var purposeName by rememberSaveable(request.session) {
        mutableStateOf(request.purpose.name)
    }
    val purpose = runCatching {
        SourceWebUnlock.UnlockPurpose
            .valueOf(purposeName)
    }.getOrDefault(request.purpose)
    val assistedMode = purpose ==
        SourceWebUnlock.UnlockPurpose.ASSISTED_RESOLVE
    val captureMode = purpose ==
        SourceWebUnlock.UnlockPurpose.CAPTURE_LEARN ||
        assistedMode
    val viewMode = purpose ==
        SourceWebUnlock.UnlockPurpose.VIEW
    var desktopUa by rememberSaveable(request.session) {
        mutableStateOf(false)
    }
    // Fresh capture session (1.22.61): stale
    // shapes from an older session are cleared
    // once, so synthesis judges only this run.
    // Rotation must not re-clear (saveable flag).
    var captureSessionBegun by rememberSaveable(
        request.session
    ) { mutableStateOf(false) }
    LaunchedEffect(request.session) {
        if (captureMode && !captureSessionBegun) {
            captureSessionBegun = true
            com.xanyme.app.data.LearnedCapture
                .beginSession(request.sourceId)
            com.xanyme.app.data.LearnedCapture
                .recordUaMode(
                    request.sourceId, "MOBILE"
                )
        }
    }
    var status by rememberSaveable(request.session) {
        mutableStateOf(
            when (request.purpose) {
                SourceWebUnlock.UnlockPurpose
                    .ASSISTED_RESOLVE ->
                    "Assisted play — " +
                        (request.assistedServer
                            .ifBlank { "server" }) +
                        " selected here. Play " +
                        "it, then tap Done and " +
                        "Xanyme plays it."
                SourceWebUnlock.UnlockPurpose
                    .CAPTURE_LEARN ->
                    "Learning this site's " +
                        "request shapes — play " +
                        "an episode here once, " +
                        "then Done."
                SourceWebUnlock.UnlockPurpose.VIEW ->
                    "Viewing the site — this does " +
                        "not unlock playback."
                else ->
                    if (request.sessionDoor) {
                        "Play an episode here once — " +
                            "Xanyme finishes by " +
                            "itself when the site " +
                            "saves its session."
                    } else {
                        "Verifying with the site — " +
                            "please wait. This can " +
                            "take up to a minute."
                    }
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
    // Capture live pills refresh tick (poll loop).
    var captureTick by remember {
        mutableIntStateOf(0)
    }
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
    // True-pass replay (Patch 4): the exact failing
    // request, replayed through OkHttp with captured
    // cookies + the exact UA below. Bounded attempts
    // with a cooldown; a 429 stops replaying outright.
    val replayPlan = remember(request.session) {
        UnlockReplay.plan(
            exactTargetUrl = request.exactTargetUrl,
            openedUrl = request.url,
            sessionDoor = request.sessionDoor,
            looksSigned = {
                com.xanyme.app.data.SourceDomain
                    .looksSigned(it)
            }
        )
    }
    var capturedUserAgent by remember(request.session) {
        mutableStateOf<String?>(null)
    }
    var replayPassed by remember(request.session) {
        mutableStateOf(false)
    }
    var replayRunning by remember(request.session) {
        mutableStateOf(false)
    }
    var replayRateLimited by remember(request.session) {
        mutableStateOf(false)
    }
    var replayAttempts by remember(request.session) {
        mutableStateOf(0)
    }
    var lastReplayMs by remember(request.session) {
        mutableStateOf(0L)
    }
    // Clearance fingerprints the standing replay pass
    // was proved with (hashes only): if clearance
    // rotates/lands after the replay, that pass no
    // longer presents the cookies the retry will —
    // void it and re-prove with the new set.
    var replayFingerprintKey by remember(request.session) {
        mutableStateOf<String?>(null)
    }
    val replayScope = rememberCoroutineScope()
    // Every URL the page has visited: a gateway may bounce
    // www → bare → check host → back, and the cookie that
    // unlocks can be set on any hop. Capture probes all.
    // Kept in the session (SourceWebUnlock), so rotation
    // does not forget the hops.
    // Page URL snapshot for the capture observer
    // (1.22.60 ROOT CAUSE): shouldInterceptRequest
    // runs OFF the UI thread, and touching
    // view.url there throws IllegalStateException
    // ("WebView methods on wrong thread"). The old
    // code read view?.url inside runCatching
    // BEFORE LearnedCapture.record, so every
    // request died silently and capture stayed at
    // zero while the page/video played (owner
    // 1.22.59 Anistream proof; the DOM probe, on
    // the UI thread, still lit the Player pill).
    // The observer now reads only this snapshot,
    // updated on the UI thread.
    val pageUrlRef = remember(request.session) {
        java.util.concurrent.atomic.AtomicReference(
            request.url
        )
    }
    fun noteVisited(url: String) {
        if (url.isNotBlank()) pageUrlRef.set(url)
        SourceWebUnlock.noteVisited(url)
    }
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
            // View/capture never destroys existing
            // clearance (reviewer P0): only a proven
            // clearance door clears stale clearance.
            if (request.purpose ==
                SourceWebUnlock.UnlockPurpose.CLEARANCE
            ) {
                SourceWebUnlock.clearStaleClearance(
                    request.url, request.doorNonce
                )
            } else {
                emptyMap()
            }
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
        // UA lockstep: OkHttp replays the exact UA this
        // clearance was earned under, for these hosts.
        // Reviewer fix: only when a pass was verified
        // or a clearance actually stands — an
        // unverified "Use anyway" that earned nothing
        // must not pin this UA over a source's own UA
        // on every visited host.
        if (verified || clearance) {
            SourceWebUnlock.rememberCapturedUserAgent(
                visitedUrls() + request.url,
                capturedUserAgent
            )
        }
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
        SourceWebUnlock.complete(
            request, count, purpose
        )
    }

    LaunchedEffect(pendingResultCount) {
        if (pendingResultCount != null) {
            delay(1_400)
            completeNow()
        }
    }

    var postPulled by rememberSaveable(
        request.session
    ) { mutableStateOf(false) }

    fun finishCapture() {
        if (finished) return
        // Pull POST shapes once at Done (guided
        // capture only), then finish. Raw buffer
        // is parsed into safe shapes and dropped.
        if (!postPulled && purpose ==
            SourceWebUnlock.UnlockPurpose
                .CAPTURE_LEARN
        ) {
            postPulled = true
            val view = webView
            if (view != null) {
                runCatching {
                    view.evaluateJavascript(
                        com.xanyme.app.data
                            .LEARNED_POST_PULL_SCRIPT
                    ) { pulled ->
                        runCatching {
                            val json = runCatching {
                                com.google.gson
                                    .JsonParser
                                    .parseString(
                                        pulled.orEmpty()
                                    ).asString
                            }.getOrDefault("")
                            val seed = com.xanyme
                                .app.data
                                .LearnedCapture
                                .seedFor(
                                    request.sourceId
                                )
                            val lineage =
                                mutableMapOf<
                                    String, String
                                    >()
                            if (seed.showId
                                    .isNotBlank()
                            ) {
                                lineage[seed.showId] =
                                    "{id}"
                            }
                            if (seed.slug
                                    .isNotBlank()
                            ) {
                                lineage[seed.slug] =
                                    "{slug}"
                                lineage[seed.slug
                                    .replace(
                                        '-', ' '
                                    )] = "{query}"
                            }
                            if (seed.episode
                                    .isNotBlank()
                            ) {
                                lineage[seed.episode] =
                                    "{ep}"
                            }
                            if (seed.selectedServer
                                    .isNotBlank()
                            ) {
                                lineage[
                                    seed.selectedServer
                                ] = "{server}"
                                lineage[
                                    seed.selectedServer
                                        .lowercase()
                                ] = "{server}"
                            }
                            val shapes = com.xanyme
                                .app.data
                                .parseLearnedPostShapes(
                                    json,
                                    "https://" +
                                        request.host,
                                    lineage
                                )
                            com.xanyme.app.data
                                .LearnedCapture
                                .recordPostShapes(
                                    request.sourceId,
                                    shapes.map {
                                        it.encode()
                                    }
                                )
                            // Zero is evidence too
                            // (1.22.63): plain reason,
                            // GraphQL/opaque stays
                            // assisted/portal, never
                            // fake native.
                            com.xanyme.app.data
                                .LearnedCapture
                                .recordEvidence(
                                    request.sourceId,
                                    "post-shapes=" +
                                        shapes.size +
                                        " replayable=" +
                                        shapes.count {
                                            it.replayable
                                        } + when {
                                            shapes.isEmpty() ->
                                                " reason=" +
                                                "none-seen-" +
                                                "or-refused-" +
                                                "(secret/" +
                                                "opaque/" +
                                                "early-POST); " +
                                                "assisted/" +
                                                "portal road"
                                            shapes.none {
                                                it.replayable
                                            } ->
                                                " reason=" +
                                                "opaque-body-" +
                                                "(GraphQL/" +
                                                "long-string) " +
                                                "unreplayable; " +
                                                "assisted/" +
                                                "portal road"
                                            else -> ""
                                        }
                                )
                        }
                        finishCapture()
                    }
                    return
                }
            }
        }
        finished = true
        webView?.url?.let {
            noteVisited(it)
            // Done hands Learn the played page
            // seed (shape-safe path only).
            com.xanyme.app.data.LearnedCapture
                .recordPageContext(
                    request.sourceId, it
                )
        }
        com.xanyme.app.data.LearnedCapture
            .recordUaMode(
                request.sourceId,
                if (desktopUa) {
                    "DESKTOP"
                } else {
                    "MOBILE"
                }
            )
        // Never import unverified clearance on a
        // capture Done; existing clearance in the
        // jar stays untouched.
        val count = SourceWebUnlock.captureCookies(
            visitedUrls(), includeClearance = false
        )
        val clearance =
            SourceWebUnlock.clearanceFor(request.url)
        if (clearance || sessionEarned) {
            SourceWebUnlock.rememberCapturedUserAgent(
                visitedUrls() + request.url,
                capturedUserAgent
            )
        }
        val summary = com.xanyme.app.data
            .LearnedCapture.summaryFor(request.sourceId)
        status = when {
            viewMode ->
                "Done viewing. Nothing was unlocked."
            sessionEarned ->
                "Session saved. $summary " +
                    "Learning again…"
            else ->
                "$summary Learning again with " +
                    "what the site stated…"
        }
        pendingResultCount = count
    }

    // Explicit teardown BEFORE completion:
    // Media3 must never run beside the WebView
    // renderer on a low-RAM TV (Tier-2 rule).
    fun destroyWebViewNow() {
        customView?.let { (view, callback) ->
            runCatching {
                (view.parent as? ViewGroup)
                    ?.removeView(view)
            }
            runCatching {
                callback.onCustomViewHidden()
            }
        }
        customView = null
        webView?.let { view ->
            runCatching {
                view.stopLoading()
                view.onPause()
                view.webChromeClient =
                    WebChromeClient()
                view.webViewClient = WebViewClient()
                (view.parent as? ViewGroup)
                    ?.removeView(view)
                view.removeAllViews()
                view.clearHistory()
                view.destroy()
            }
        }
        webView = null
    }

    fun finishAssisted() {
        if (finished) return
        finished = true
        webView?.url?.let { noteVisited(it) }
        val count = SourceWebUnlock.captureCookies(
            visitedUrls(), includeClearance = false
        )
        // Teardown first, then complete: the
        // waiting play call resumes only after
        // the renderer is gone.
        destroyWebViewNow()
        SourceWebUnlock.complete(
            request, count,
            SourceWebUnlock.UnlockPurpose
                .ASSISTED_RESOLVE
        )
    }

    fun onDoneTapped() {
        if (finished) return
        if (assistedMode) {
            finishAssisted()
            return
        }
        if (captureMode || viewMode) {
            finishCapture()
            return
        }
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
        if (assistedMode) {
            com.xanyme.app.data.LearnedCapture
                .disarmAssisted(request.sourceId)
            destroyWebViewNow()
        }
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
    fun onBackPressed() {
        // Fullscreen site video: Back leaves fullscreen
        // first, never the whole panel.
        customView?.let { (view, callback) ->
            runCatching {
                (view.parent as? ViewGroup)?.removeView(view)
            }
            runCatching { callback.onCustomViewHidden() }
            customView = null
            return
        }
        // Result already earned and showing: Back finishes
        // now, never a dead 1.4 s wait. Otherwise Back
        // cancels as before. Both Back roads (activity
        // dispatcher + dialog dismiss) land here; the
        // finished/pending guards make a double-fire
        // harmless.
        if (pendingResultCount != null) completeNow()
        else closeWithoutUnlock()
    }
    SideEffect { onRegisterDismiss { onBackPressed() } }
    BackHandler { onBackPressed() }

    // Poll the gate while the panel is up. CookieManager
    // is the live truth; page callbacks alone miss cookies
    // set by the check's own script between navigations.
    // One read per 900 ms tick, no reloads, no retries —
    // waiting is the whole job here.
    LaunchedEffect(Unit) {
        val startedAt = System.currentTimeMillis()
        var clearanceOffsetMs = 0L
        var pollTicks = 0
        while (!finished) {
            delay(900)
            if (finished) break
            pollTicks++
            val view = webView ?: continue
            val currentUrl = view.url ?: continue
            noteVisited(currentUrl)
            val elapsedMs = System.currentTimeMillis() - startedAt
            val elapsedSec = (elapsedMs / 1_000).toInt()
            // Live purpose each tick: LaunchedEffect
            // captured the initial booleans, so a
            // challenge upgrade must be read from
            // state here or the gate never runs.
            val livePurpose = runCatching {
                SourceWebUnlock.UnlockPurpose
                    .valueOf(purposeName)
            }.getOrDefault(request.purpose)
            val assistedMode = livePurpose ==
                SourceWebUnlock.UnlockPurpose
                    .ASSISTED_RESOLVE
            val captureMode = livePurpose ==
                SourceWebUnlock.UnlockPurpose
                    .CAPTURE_LEARN || assistedMode
            val viewMode = livePurpose ==
                SourceWebUnlock.UnlockPurpose.VIEW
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
            // Capture/view road: no gate, no
            // countdown. Challenge evidence upgrades
            // to clearance in place; session earned
            // finishes; otherwise status shows what
            // capture has learned so far.
            if (captureMode || viewMode) {
                if (challenge && !viewMode &&
                    !assistedMode) {
                    clearanceOffsetMs = elapsedMs
                    purposeName =
                        SourceWebUnlock.UnlockPurpose
                            .CLEARANCE.name
                    status =
                        "The site put up a check — " +
                            "verifying it now. " +
                            "Please wait."
                } else {
                    if (request.sessionDoor &&
                        sessionEarned && !finished
                    ) {
                        finishCapture()
                    } else if (pollTicks % 2 == 0) {
                        captureTick++
                        val summary =
                            com.xanyme.app.data
                                .LearnedCapture
                                .summaryFor(
                                    request.sourceId
                                )
                        // Latest probe only: early
                        // no-player never sticks
                        // while video plays.
                        val capture = com.xanyme.app
                            .data.LearnedCapture
                        val noPlayer =
                            capture.latestProbeFor(
                                request.sourceId
                            ).isNotBlank() &&
                                !capture
                                    .latestProbeSawPlayer(
                                        request.sourceId
                                    )
                        capture.recordPageContext(
                            request.sourceId,
                            currentUrl
                        )
                        val guided = com.xanyme.app
                            .data.learnedGuidedStep(
                                capture.shapesFor(
                                    request.sourceId
                                ).map { it.phase }
                                    .toSet(),
                                com.xanyme.app.data
                                    .learnedPhaseFromUrl(
                                        currentUrl
                                    )
                            )
                        status = if (assistedMode) {
                            "Assisted play — " +
                                request.assistedServer
                                    .ifBlank {
                                        "server"
                                    } +
                                " on this exact " +
                                "episode. Play it, " +
                                "then Done. $summary"
                        } else if (viewMode) {
                            "Viewing the site — this " +
                                "does not unlock " +
                                "playback. $summary"
                        } else if (capture
                                .latestProbeSawPlayer(
                                    request.sourceId
                                )
                        ) {
                            "Player seen. $guided. " +
                                "$summary"
                        } else if (noPlayer) {
                            "No player found on this " +
                                "page yet. Try the " +
                                "Desktop button above, " +
                                "or tap a server on " +
                                "the site. $guided. " +
                                "$summary"
                        } else {
                            "$guided. $summary"
                        }
                    }
                    // POST shape recorder: guided
                    // capture only, exact origin
                    // only, visible in status.
                    // Pull-only at Done, no bridge.
                    if (livePurpose ==
                        SourceWebUnlock
                            .UnlockPurpose
                            .CAPTURE_LEARN &&
                        pollTicks % 4 == 1
                    ) {
                        val host = runCatching {
                            android.net.Uri
                                .parse(currentUrl).host
                        }.getOrNull().orEmpty()
                        if (host.equals(
                                request.host, true
                            )
                        ) {
                            runCatching {
                                view.evaluateJavascript(
                                    com.xanyme.app.data
                                        .learnedPostRecorderScript(
                                            "https://" +
                                                request.host
                                        ),
                                    null
                                )
                            }
                        }
                    }
                    // Assisted: select the stated
                    // server + Sub/Dub by exact
                    // label text. Pull/action only,
                    // no JS bridge; a miss leaves
                    // the viewer to tap it plainly.
                    if (assistedMode &&
                        pollTicks % 4 == 2
                    ) {
                        val server = request
                            .assistedServer
                        val side = request
                            .assistedSubDub
                        if (server.isNotBlank() ||
                            side.isNotBlank()
                        ) {
                            runCatching {
                                view.evaluateJavascript(
                                    assistedClickScript(
                                        server, side
                                    ),
                                    null
                                )
                            }
                        }
                    }
                    // DOM player probe (counts only)
                    // every ~6s: evidence for a
                    // player that never renders.
                    if (pollTicks % 7 == 0) {
                        runCatching {
                            view.evaluateJavascript(
                                "(function(){try{" +
                                    "var v=document" +
                                    ".querySelectorAll" +
                                    "('video').length;" +
                                    "var f=document" +
                                    ".querySelectorAll" +
                                    "('iframe').length;" +
                                    "var c=document" +
                                    ".querySelectorAll" +
                                    "('canvas').length;" +
                                    "var p=document" +
                                    ".querySelectorAll" +
                                    "('[id*=player i]," +
                                    "[class*=player i]')" +
                                    ".length;" +
                                    "var big=0;" +
                                    "document" +
                                    ".querySelectorAll" +
                                    "('iframe')" +
                                    ".forEach(function(e){" +
                                    "var r=e" +
                                    ".getBoundingClientRect" +
                                    "();if(r.width>=200&&" +
                                    "r.height>=120)big++;});" +
                                    "var labels=[];var selected='';" +
                                    "var subDub='';" +
                                    "function txt(e){return" +
                                    " (e.getAttribute(" +
                                    "'data-server')||" +
                                    "e.textContent||'')" +
                                    ".replace(/\\s+/g,' ')" +
                                    ".trim();}" +
                                    "function isSel(e){var c=" +
                                    "(e.className||'')+' ';" +
                                    "return /\\b(active|" +
                                    "selected|current)\\b/i" +
                                    ".test(c)||e" +
                                    ".getAttribute(" +
                                    "'aria-selected')===" +
                                    "'true'||e.getAttribute(" +
                                    "'aria-pressed')===" +
                                    "'true';}" +
                                    "function addLabel(t,sel){" +
                                    "if(t.length>=2&&" +
                                    "t.length<=24&&" +
                                    "labels.length<24&&" +
                                    "labels.indexOf(t)<0)" +
                                    "labels.push(t);" +
                                    "if(sel&&t.length>=2&&" +
                                    "t.length<=24)" +
                                    "selected=t;}" +
                                    "document" +
                                    ".querySelectorAll" +
                                    "('[class*=server i] " +
                                    "button,[class*=server i] a," +
                                    "[id*=server i] button," +
                                    "[id*=server i] a," +
                                    "[class*=host i] button," +
                                    "[class*=source i] button," +
                                    "[data-server],[data-host]," +
                                    "button[class*=server i]," +
                                    "a[class*=server i]')" +
                                    ".forEach(function(e){" +
                                    "addLabel(txt(e)," +
                                    "isSel(e));});" +
                                    // Widened (1.22.61):
                                    // repeated sibling
                                    // short plain buttons
                                    // near a Sub/Dub
                                    // control or player
                                    // (Anistream Yuki/
                                    // Ciro/Amini shape).
                                    // Nav/header/footer
                                    // groups refused;
                                    // Kotlin stopwords
                                    // still filter.
                                    "var hasPlayer=v>0||f>0" +
                                    "||p>0;var hasSubDub=" +
                                    "false;document" +
                                    ".querySelectorAll" +
                                    "('button,a,[role=" +
                                    "button]')" +
                                    ".forEach(function(e){" +
                                    "var t=txt(e);" +
                                    "if(/^(sub|dub)$/i" +
                                    ".test(t)){hasSubDub=" +
                                    "true;if(isSel(e))" +
                                    "subDub=t;}});" +
                                    "if(hasPlayer||" +
                                    "hasSubDub){var groups=" +
                                    "new Map();document" +
                                    ".querySelectorAll" +
                                    "('button,a,[role=" +
                                    "button]')" +
                                    ".forEach(function(e){" +
                                    "var t=txt(e);if(" +
                                    "t.length<2||" +
                                    "t.length>24||" +
                                    "!/^[A-Za-z0-9][A-Za-z" +
                                    "0-9 _-]*$/.test(t))" +
                                    "return;if(e.closest(" +
                                    "'nav,header,footer'))" +
                                    "return;var par=" +
                                    "e.parentElement;if(" +
                                    "!par)return;if(!groups" +
                                    ".has(par))groups.set" +
                                    "(par,[]);groups.get" +
                                    "(par).push(e);});" +
                                    "groups.forEach(" +
                                    "function(list){if(" +
                                    "list.length>=3&&" +
                                    "list.length<=16)list" +
                                    ".forEach(function(e){" +
                                    "addLabel(txt(e)," +
                                    "isSel(e));});});}" +
                                    "var vid=document" +
                                    ".querySelector" +
                                    "('video');" +
                                    "function host(u){try{" +
                                    "return new URL(u)" +
                                    ".hostname;}catch(e){" +
                                    "return '';}}" +
                                    "var mh=vid?host(vid" +
                                    ".currentSrc||vid.src" +
                                    "||''):'';" +
                                    "var eh=[];document" +
                                    ".querySelectorAll" +
                                    "('iframe')" +
                                    ".forEach(function(e){" +
                                    "var h=host(e.src||'');" +
                                    "if(h&&eh.length<4&&" +
                                    "eh.indexOf(h)<0)" +
                                    "eh.push(h);});" +
                                    "var tr=document" +
                                    ".querySelectorAll" +
                                    "('track').length+" +
                                    "(vid&&vid.textTracks?" +
                                    "vid.textTracks.length" +
                                    ":0);" +
                                    "return 'player probe: '" +
                                    "+'video='+v" +
                                    "+' iframe='+f" +
                                    "+' canvas='+c" +
                                    "+' playerEls='+p" +
                                    "+' playerIframe='+big" +
                                    "+' servers='" +
                                    "+labels.join('|')" +
                                    "+' selected='" +
                                    "+selected" +
                                    "+' subDub='+subDub" +
                                    "+' ready='+" +
                                    "document.readyState" +
                                    "+(vid?(' videoReady='" +
                                    "+vid.readyState" +
                                    "+' paused='" +
                                    "+vid.paused):'')" +
                                    "+' tracks='+tr" +
                                    "+' mediaHost='+mh" +
                                    "+' embedHosts='" +
                                    "+eh.join(',');" +
                                    "}catch(e){return '';" +
                                    "}})()"
                            ) { raw ->
                                val line = raw?.trim()
                                    ?.trim('"').orEmpty()
                                if (line.isNotBlank()) {
                                    val capture =
                                        com.xanyme.app
                                            .data
                                            .LearnedCapture
                                    capture.recordProbe(
                                        request.sourceId,
                                        line
                                    )
                                    // Labels end at
                                    // " ready=" — the
                                    // old split glued
                                    // the last server
                                    // name to the
                                    // probe tail and
                                    // it was rejected.
                                    val labels = line
                                        .substringAfter(
                                            "servers=", ""
                                        )
                                        .substringBefore(
                                            " selected="
                                        ).split('|')
                                    fun word(
                                        key: String
                                    ) = Regex(
                                        "$key=([^\\s]*)"
                                    ).find(line)
                                        ?.groupValues
                                        ?.getOrNull(1)
                                        .orEmpty()
                                    capture
                                        .recordServerLabels(
                                            request
                                                .sourceId,
                                            labels,
                                            selected = word(
                                                "selected"
                                            ),
                                            subDub = word(
                                                "subDub"
                                            )
                                        )
                                    fun field(
                                        key: String
                                    ) = Regex(
                                        "$key=([^\\s]*)"
                                    ).find(line)
                                        ?.groupValues
                                        ?.getOrNull(1)
                                        .orEmpty()
                                    capture
                                        .recordDomEvidence(
                                            request
                                                .sourceId,
                                            field(
                                                "mediaHost"
                                            ),
                                            field(
                                                "embedHosts"
                                            ).split(',')
                                                .filter {
                                                    it
                                                        .isNotBlank()
                                                },
                                            field("tracks")
                                                .toIntOrNull()
                                                ?: 0
                                        )
                                }
                            }
                        }
                    }
                    // Session probe still runs below
                    // only on clearance road; capture
                    // session check:
                    if (request.sessionDoor &&
                        !sessionEarned
                    ) {
                        // fall through to session
                        // probe by not continuing
                    } else {
                        continue
                    }
                }
            }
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
            if (captureMode || viewMode) {
                // Session probe above is the only
                // gate-adjacent work capture needs.
                if (sessionEarned && !finished) {
                    finishCapture()
                }
                continue
            }
            // A check page coming back voids a replay
            // pass (verification loop): the exact page
            // must prove itself again after it settles.
            if (challenge && replayPassed) {
                replayPassed = false
            }
            if (replayPassed &&
                replayFingerprintKey != null &&
                replayFingerprintKey !=
                fingerprints.toString()
            ) {
                replayPassed = false
            }
            // True-pass replay trigger: a candidate
            // signal stands (fresh clearance, exact page
            // clean, session earned) on a settled
            // non-check page — or, for a gate that sets
            // no cookie and shows no session, a bounded
            // periodic probe after 25 s. Never while the
            // check page is up, never past the attempt
            // budget/cooldown, never after a 429.
            val replayCandidate =
                gate.clearanceEligibleNow || exactProbe ||
                    sessionEarned || elapsedMs >= 25_000L
            if (replayPlan.required && !replayPassed &&
                !replayRunning && !challenge &&
                !pageLoading && replayCandidate &&
                UnlockReplay.mayReplay(
                    attempts = replayAttempts,
                    lastAttemptMs = lastReplayMs,
                    nowMs = elapsedMs,
                    rateLimited = replayRateLimited
                )
            ) {
                replayRunning = true
                replayAttempts++
                lastReplayMs = elapsedMs
                replayFingerprintKey =
                    fingerprints.toString()
                val ua = capturedUserAgent
                replayScope.launch {
                    val verdict = withContext(
                        Dispatchers.IO
                    ) {
                        SourceWebUnlock.replayExactRequest(
                            replayPlan, ua
                        )
                    }
                    replayRunning = false
                    if (!finished) {
                        when (verdict) {
                            UnlockReplay.Verdict.PASSED ->
                                replayPassed = true
                            UnlockReplay
                                .Verdict.RATE_LIMITED ->
                                replayRateLimited = true
                            else -> Unit
                        }
                    }
                }
            }
            when (
                gate.observe(
                    elapsedMs = elapsedMs -
                        clearanceOffsetMs,
                    clearanceFingerprints = fingerprints,
                    challengePage = challenge,
                    pageLoaded = !pageLoading,
                    exactTargetProbePassed = exactProbe,
                    sessionEarned = request.sessionDoor &&
                        sessionEarned,
                    replayPassed = replayPassed,
                    replayRequired = replayPlan.required,
                    replayExact = replayPlan.exact,
                    sessionRequired = request.sessionDoor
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
                            (if (replayRateLimited) {
                                "The site is asking us to " +
                                    "slow down (too many " +
                                    "requests), so Xanyme " +
                                    "stopped checking. "
                            } else if (
                                replayPlan.required &&
                                replayAttempts > 0 &&
                                !replayPassed
                            ) {
                                "The exact page still " +
                                    "answers with a check " +
                                    "on the app's road. "
                            } else {
                                ""
                            }) +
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
                        replayRateLimited ->
                            "The site is asking us to slow " +
                                "down (too many requests) — " +
                                "waiting, not retrying. " +
                                "(${elapsedSec}s)"
                        replayRunning ->
                            "Check looks passed — proving " +
                                "it on the exact page… " +
                                "(${elapsedSec}s)"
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
            runCatching {
                ServiceWorkerController.getInstance()
                    .setServiceWorkerClient(null)
            }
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
                // Clean destroy (low-RAM boxes): stop,
                // pause, detach from its parent, drop
                // history/views, then destroy — a
                // WebView left attached or merely
                // stopped keeps its renderer alive.
                runCatching {
                    view.stopLoading()
                    view.onPause()
                    view.webChromeClient = WebChromeClient()
                    view.webViewClient = WebViewClient()
                    (view.parent as? ViewGroup)
                        ?.removeView(view)
                    view.removeAllViews()
                    view.clearHistory()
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    // Second-domain road names the door the
                    // viewer tapped; the host under it is
                    // the marker's host, never a hardcoded
                    // site. Catalog road keeps its title.
                    if (assistedMode) {
                        "Assisted play · " +
                            request.assistedServer
                                .ifBlank { "Server" }
                    } else if (captureMode) {
                        "Learn from ${request.sourceName}"
                    } else if (viewMode) {
                        request.sourceName
                    } else if (request.sessionDoor) {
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
            if (captureMode) {
                TextButton(
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        // UA A/B on evidence: some
                        // players render only for
                        // desktop. User-visible,
                        // reloads, lockstep follows
                        // the captured UA on finish.
                        desktopUa = !desktopUa
                        val view = webView
                        if (view != null) {
                            view.settings.userAgentString =
                                if (desktopUa) {
                                    "Mozilla/5.0 (X11; " +
                                        "Linux x86_64) " +
                                        "AppleWebKit/537.36 " +
                                        "(KHTML, like " +
                                        "Gecko) Chrome/126.0" +
                                        " Safari/537.36"
                                } else {
                                    runCatching {
                                        NetworkHelper.get()
                                            .defaultUserAgentProvider()
                                    }.getOrNull()
                                        ?: view.settings
                                            .userAgentString
                                }
                            capturedUserAgent =
                                view.settings
                                    .userAgentString
                            // Kanzen evidence: UA
                            // mode actually tried,
                            // in Copy report.
                            com.xanyme.app.data
                                .LearnedCapture
                                .recordUaMode(
                                    request.sourceId,
                                    if (desktopUa) {
                                        "DESKTOP"
                                    } else {
                                        "MOBILE"
                                    }
                                )
                            com.xanyme.app.data
                                .LearnedCapture
                                .recordEvidence(
                                    request.sourceId,
                                    "ua=" + if (
                                        desktopUa
                                    ) {
                                        "desktop"
                                    } else {
                                        "mobile"
                                    } + " (toggle)"
                                )
                            status =
                                if (desktopUa) {
                                    "Desktop view — " +
                                        "reloading. Play " +
                                        "an episode once, " +
                                        "then Done."
                                } else {
                                    "Mobile view — " +
                                        "reloading. Play " +
                                        "an episode once, " +
                                        "then Done."
                                }
                            view.reload()
                        }
                    },
                    modifier = Modifier.tvFocus(
                        isTv, RoundedCornerShape(12.dp)
                    )
                ) {
                    Text(
                        if (desktopUa) {
                            "Mobile"
                        } else {
                            "Desktop"
                        },
                        fontSize = 15.sp
                    )
                }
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
            ) {
                Text(
                    if (captureMode) {
                        "Cancel"
                    } else {
                        "Close"
                    },
                    maxLines = 1,
                    softWrap = false
                )
            }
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
                    if (assistedMode) {
                        "Done — play in Xanyme"
                    } else if (captureMode || viewMode) {
                        "Done"
                    } else if (warned || timedOut) {
                        "Use anyway"
                    } else {
                        "Done — use this site"
                    },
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
        if (captureMode) {
            // Live capture pills: what was seen,
            // plain words. captureTick refresh.
            val tick = captureTick
            val capture = com.xanyme.app.data
                .LearnedCapture
            val counts = capture.countersFor(
                request.sourceId
            )
            // Pills light from classified
            // requests OR real page shapes
            // (DOM video/iframe/track evidence),
            // never from a guess.
            val pills = listOf(
                "Player" to capture
                    .latestProbeSawPlayer(
                        request.sourceId
                    ),
                "Servers" to capture
                    .serverNamesFor(request.sourceId)
                    .isNotEmpty(),
                "API" to (
                    (counts["kind:API_GET"] ?: 0) > 0 ||
                        capture.hasShape(
                            request.sourceId,
                            com.xanyme.app.data
                                .LearnedCaptureKind
                                .API_GET
                        )
                    ),
                "Stream" to (
                    (counts["kind:MEDIA"] ?: 0) > 0 ||
                        (counts["kind:SEGMENT"]
                            ?: 0) > 0 ||
                        capture.hasShape(
                            request.sourceId,
                            com.xanyme.app.data
                                .LearnedCaptureKind
                                .MEDIA
                        )
                    ),
                "Subs" to (
                    (counts["kind:SUBTITLE"]
                        ?: 0) > 0 ||
                        (counts["dom:tracks"]
                            ?: 0) > 0 ||
                        capture.hasShape(
                            request.sourceId,
                            com.xanyme.app.data
                                .LearnedCaptureKind
                                .SUBTITLE
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 16.dp,
                        vertical = 4.dp
                    )
            ) {
                pills.forEach { (label, seen) ->
                    Text(
                        (if (seen) "● " else "○ ") +
                            label,
                        color = if (seen) {
                            MaterialTheme.colorScheme
                                .primary
                        } else {
                            MaterialTheme.colorScheme
                                .onSurfaceVariant
                        },
                        fontSize = 13.sp,
                        fontWeight = if (seen) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Normal
                        },
                        modifier = Modifier.padding(
                            end = 14.dp
                        )
                    )
                }
                // Live observer count: the owner
                // sees recording working, or sees
                // entry stay 0 and knows the
                // observer never fired.
                Text(
                    "seen " + capture.entryFor(
                        request.sourceId
                    ),
                    color = MaterialTheme
                        .colorScheme
                        .onSurfaceVariant,
                    fontSize = 13.sp
                )
                if (tick < 0) {
                    Text("", fontSize = 1.sp)
                }
            }
        }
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
                        // Low-RAM: free the poster memory
                        // cache before the WebView renderer
                        // starts (disk cache kept — posters
                        // return from disk, not network).
                        runCatching {
                            coil.Coil.imageLoader(ctx)
                                .memoryCache?.clear()
                        }
                        WebView(ctx).apply {
                            // Opaque surface: transparent
                            // page areas show this, never
                            // whatever composed underneath.
                            setBackgroundColor(
                                android.graphics.Color.WHITE
                            )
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
                            // Captured UA: the exact string
                            // clearance is earned under,
                            // replayed by the true-pass
                            // check and remembered for
                            // OkHttp lockstep on finish.
                            capturedUserAgent =
                                settings.userAgentString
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
                            settings.loadsImagesAutomatically = true
                            settings.blockNetworkImage = false
                            settings.blockNetworkLoads = false
                            settings.setSupportMultipleWindows(false)
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            // No file road out of the unlock
                            // page (security boundary): the
                            // site gets web access only.
                            settings.allowFileAccess = false
                            @Suppress("DEPRECATION")
                            val noFileUrls = run {
                                settings
                                    .allowFileAccessFromFileURLs =
                                    false
                                settings
                                    .allowUniversalAccessFromFileURLs =
                                    false
                            }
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

                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: android.os.Message?
                                    ): Boolean {
                                        // Popups/ads never open
                                        // a second window.
                                        return false
                                    }

                                    override fun onConsoleMessage(
                                        message:
                                            android.webkit
                                                .ConsoleMessage?
                                    ): Boolean {
                                        // Redacted error
                                        // evidence only.
                                        if (message?.messageLevel() ==
                                            android.webkit
                                                .ConsoleMessage
                                                .MessageLevel
                                                .ERROR
                                        ) {
                                            com.xanyme.app
                                                .data
                                                .LearnedCapture
                                                .recordEvidence(
                                                    request
                                                        .sourceId,
                                                    "console: " +
                                                        message
                                                            .message()
                                                            .orEmpty()
                                                )
                                        }
                                        return true
                                    }

                                    override fun onJsAlert(
                                        view: WebView?,
                                        url: String?,
                                        message: String?,
                                        result: android.webkit.JsResult?
                                    ): Boolean {
                                        result?.confirm()
                                        return true
                                    }

                                    override fun onJsConfirm(
                                        view: WebView?,
                                        url: String?,
                                        message: String?,
                                        result: android.webkit.JsResult?
                                    ): Boolean {
                                        result?.cancel()
                                        return true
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
                            setDownloadListener { _, _, _, _, _ ->
                                // Downloads from an unlock
                                // page are refused silently;
                                // no external launch.
                            }
                            webViewClient = object : WebViewClient() {
                                // Observe-only capture for
                                // learned sites: shapes
                                // only, return null so the
                                // page fetches once. Never
                                // block, rewrite, or store
                                // signed URLs/secrets.
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    req: WebResourceRequest?
                                ): WebResourceResponse? {
                                    // Entry counter FIRST,
                                    // before anything that
                                    // can throw (1.22.60).
                                    // NEVER touch view here:
                                    // this runs off the UI
                                    // thread and view.url
                                    // throws there — that
                                    // silently zeroed all
                                    // capture in 1.22.59.
                                    // Page URL comes from
                                    // the UI-thread snapshot.
                                    val capture =
                                        com.xanyme.app.data
                                            .LearnedCapture
                                    capture.noteInterceptEntry(
                                        request.sourceId,
                                        "MAIN"
                                    )
                                    try {
                                        val url = req?.url
                                            ?.toString()
                                            .orEmpty()
                                        val pageUrl =
                                            pageUrlRef.get()
                                                ?: request.url
                                        val segs = android.net.Uri
                                            .parse(pageUrl)
                                            .pathSegments
                                            .orEmpty()
                                        val showId = segs
                                            .firstOrNull {
                                                it.all { c ->
                                                    c.isDigit()
                                                }
                                            }.orEmpty()
                                        val slug = if (
                                            showId.isBlank()
                                        ) {
                                            ""
                                        } else {
                                            segs.getOrNull(
                                                segs.indexOf(
                                                    showId
                                                ) + 1
                                            ).orEmpty()
                                        }
                                        val ep = segs
                                            .lastOrNull {
                                                it.all { c ->
                                                    c.isDigit()
                                                }
                                            }.orEmpty()
                                        capture.record(
                                            request.sourceId,
                                            req?.method
                                                .orEmpty(),
                                            url,
                                            showId,
                                            slug,
                                            ep,
                                            headers = req
                                                ?.requestHeaders
                                                .orEmpty(),
                                            origin = "MAIN",
                                            phase = com
                                                .xanyme.app
                                                .data
                                                .learnedPhaseFromUrl(
                                                    pageUrl
                                                ),
                                            pageHost =
                                                android.net.Uri
                                                    .parse(
                                                        pageUrl
                                                    ).host
                                                    .orEmpty()
                                        )
                                    } catch (t: Throwable) {
                                        capture
                                            .noteInterceptError(
                                                request
                                                    .sourceId,
                                                "MAIN",
                                                t
                                            )
                                    }
                                    return null
                                }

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
                                    // POST recorder at
                                    // page start (1.22.63):
                                    // guided capture only,
                                    // exact origin only,
                                    // pull-only at Done,
                                    // no JS bridge. Early
                                    // SPA POSTs are seen.
                                    if (request.purpose ==
                                        SourceWebUnlock
                                            .UnlockPurpose
                                            .CAPTURE_LEARN &&
                                        url != null &&
                                        android.net.Uri
                                            .parse(url).host
                                            ?.equals(
                                                request.host,
                                                true) == true) {
                                        runCatching {
                                            view
                                                ?.evaluateJavascript(
                                                    com.xanyme
                                                        .app.data
                                                        .learnedPostRecorderScript(
                                                            "https://" +
                                                                request.host
                                                        ),
                                                    null
                                                )
                                        }
                                    }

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
                                    // Kanzen evidence:
                                    // HTTP status + host
                                    // only, no URL values.
                                    runCatching {
                                        com.xanyme.app.data
                                            .LearnedCapture
                                            .recordEvidence(
                                                request
                                                    .sourceId,
                                                "http: " +
                                                    (errorResponse
                                                        ?.statusCode
                                                        ?: 0) +
                                                    " host=" +
                                                    (req?.url
                                                        ?.host
                                                        ?: "")
                                            )
                                    }
                                }

                                override fun onPageFinished(
                                    view: WebView?,
                                    url: String?
                                ) {
                                    super.onPageFinished(view, url)
                                    if (url != null) noteVisited(url)
                                    pageLoading = false
                                    // POST recorder at
                                    // page start (1.22.63):
                                    // guided capture only,
                                    // exact origin only,
                                    // pull-only at Done,
                                    // no JS bridge. Early
                                    // SPA POSTs are seen.
                                    if (request.purpose ==
                                        SourceWebUnlock
                                            .UnlockPurpose
                                            .CAPTURE_LEARN &&
                                        url != null &&
                                        android.net.Uri
                                            .parse(url).host
                                            ?.equals(
                                                request.host,
                                                true) == true) {
                                        runCatching {
                                            view
                                                ?.evaluateJavascript(
                                                    com.xanyme
                                                        .app.data
                                                        .learnedPostRecorderScript(
                                                            "https://" +
                                                                request.host
                                                        ),
                                                    null
                                                )
                                        }
                                    }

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
                            // Service-worker gap-fill:
                            // SW-served requests bypass
                            // shouldInterceptRequest.
                            // Observe-only, active
                            // capture session only.
                            runCatching {
                                ServiceWorkerController
                                    .getInstance()
                                    .setServiceWorkerClient(
                                        object :
                                            ServiceWorkerClient() {
                                            override fun shouldInterceptRequest(
                                                req: WebResourceRequest?
                                            ): WebResourceResponse? {
                                                val capture =
                                                    com.xanyme
                                                        .app.data
                                                        .LearnedCapture
                                                capture
                                                    .noteInterceptEntry(
                                                        request
                                                            .sourceId,
                                                        "SW"
                                                    )
                                                try {
                                                    capture.record(
                                                        request
                                                            .sourceId,
                                                        req?.method
                                                            .orEmpty(),
                                                        req?.url
                                                            ?.toString()
                                                            .orEmpty(),
                                                        headers = req
                                                            ?.requestHeaders
                                                            .orEmpty(),
                                                        origin = "SW"
                                                    )
                                                } catch (
                                                    t: Throwable
                                                ) {
                                                    capture
                                                        .noteInterceptError(
                                                            request
                                                                .sourceId,
                                                            "SW",
                                                            t
                                                        )
                                                }
                                                return null
                                            }
                                        }
                                    )
                            }
                            // Kanzen evidence:
                            // WebView package/version
                            // + UA mode, counts only.
                            runCatching {
                                val pkg = android.webkit
                                    .WebView
                                    .getCurrentWebViewPackage()
                                com.xanyme.app.data
                                    .LearnedCapture
                                    .recordEvidence(
                                        request.sourceId,
                                        "webview: " +
                                            (pkg?.packageName
                                                ?: "unknown") +
                                            " " +
                                            (pkg?.versionName
                                                ?: "") +
                                            " ua=mobile"
                                    )
                            }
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


/** Exact-label click script for assisted
 *  resolve: buttons/links whose trimmed text
 *  equals the stated server (then Sub/Dub).
 *  No bridge, no return channel, nav/header/
 *  footer refused. Pure string builder. */
internal fun assistedClickScript(
    server: String,
    side: String
): String {
    fun esc(v: String) = v.replace("\\", "")
        .replace("'", "").replace("\n", " ")
        .take(24)
    return "(function(){try{" +
        "function clickExact(t){" +
        "if(!t)return false;" +
        "var els=document.querySelectorAll(" +
        "'button,a,[role=button],li,span,div');" +
        "for(var i=0;i<els.length;i++){" +
        "var e=els[i];" +
        "if(e.closest('header,nav,footer'))" +
        "continue;" +
        "var txt=(e.innerText||e.textContent||'')" +
        ".trim();" +
        "if(txt.toLowerCase()===t.toLowerCase()){" +
        "e.click();return true;}}" +
        "return false;}" +
        "clickExact('" + esc(side) + "');" +
        "return clickExact('" + esc(server) +
        "')?'ok':'miss';" +
        "}catch(e){return 'err';}})()"
}
