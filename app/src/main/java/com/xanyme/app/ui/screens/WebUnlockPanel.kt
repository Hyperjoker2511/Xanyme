package com.xanyme.app.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xanyme.app.data.SourceWebUnlock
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
 * Finish rules:
 *  - A known clearance cookie (cf_clearance, __ddg*) seen
 *    on a page that is no longer the check page finishes
 *    by itself — "solve once" should feel like once.
 *  - Any other gate finishes on the viewer's Done tap,
 *    which captures whatever cookies the site set.
 *  - Close/Back captures too (a half-finished login may
 *    already have set the cookie that matters) but does
 *    not mark the source unlocked, so no screen retries
 *    into the same wall unasked.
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
        androidx.compose.runtime.key(req.sourceId, req.url) {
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
    var status by remember {
        mutableStateOf(
            "If the site shows a check, pass it here — " +
                "the app remembers it for this source."
        )
    }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var webViewFailed by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    // Every URL the page has visited: a gateway may bounce
    // www → bare → check host → back, and the cookie that
    // unlocks can be set on any hop. Capture probes all.
    val visited = remember {
        LinkedHashSet<String>().apply { add(request.url) }
    }

    fun capture(): Int = SourceWebUnlock.captureCookies(visited)

    fun finishUnlocked() {
        if (finished) return
        finished = true
        val count = capture()
        status = if (count > 0) {
            "Unlocked — the app saved this site's cookies."
        } else {
            "Done — no cookies were set, so the site may " +
                "check again next time."
        }
        SourceWebUnlock.complete(request, count)
    }

    fun closeWithoutUnlock() {
        if (finished) return
        finished = true
        capture()
        SourceWebUnlock.dismiss()
    }

    // Back closes the overlay FIRST (the sign-in panels'
    // rule) — never the screen underneath it.
    BackHandler { closeWithoutUnlock() }

    // Poll for a clearance cookie while the panel is up.
    // CookieManager is the live truth; page callbacks alone
    // miss cookies set by the check's own script between
    // navigations.
    LaunchedEffect(Unit) {
        while (!finished) {
            delay(900)
            val view = webView ?: continue
            val currentUrl = view.url ?: continue
            visited += currentUrl
            val header = runCatching {
                CookieManager.getInstance().getCookie(currentUrl)
            }.getOrNull()
            val cleared = SourceWebUnlock.hasClearance(header) ||
                SourceWebUnlock.hostVariants(currentUrl).any { variant ->
                    SourceWebUnlock.hasClearance(
                        runCatching {
                            CookieManager.getInstance().getCookie(variant)
                        }.getOrNull()
                    )
                }
            if (cleared &&
                !SourceWebUnlock.isChallengePage(currentUrl, view.title)
            ) {
                // Let the landing page settle a beat so its
                // own cookies are in before capture+close.
                delay(700)
                view.url?.let { visited += it }
                finishUnlocked()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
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
                    "Unlock ${request.sourceName}",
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
                onClick = { webView?.reload() },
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
                onClick = { finishUnlocked() },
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
                    "Done — use this site",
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
                            isFocusable = true
                            isFocusableInTouchMode = true
                            val cookies = CookieManager.getInstance()
                            cookies.setAcceptCookie(true)
                            cookies.setAcceptThirdPartyCookies(this, true)
                            webChromeClient = WebChromeClient()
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
                                    visited += url
                                    return false
                                }

                                override fun onPageFinished(
                                    view: WebView?,
                                    url: String?
                                ) {
                                    super.onPageFinished(view, url)
                                    if (url != null) visited += url
                                    // Capture on every landing:
                                    // if the viewer closes right
                                    // after solving, the cookies
                                    // are already in the jar.
                                    capture()
                                    if (SourceWebUnlock.isChallengePage(
                                            url, view?.title
                                        )
                                    ) {
                                        status =
                                            "The site is checking " +
                                                "your browser — wait " +
                                                "for it to finish, or " +
                                                "tap the box it shows."
                                    }
                                }
                            }
                            // Already-unlocked cookies ride in,
                            // so a re-open starts solved.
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
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}
