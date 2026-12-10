package com.xanyme.app.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/**
 * The trailer player (1.17.7). AniList carries a YouTube
 * trailer id for most shows; this is the ONLY place the app
 * plays one, and only ever on a deliberate press — no
 * autoplay previews anywhere, the hero stays a poster.
 *
 * PRIMARY route: an in-app full-screen dialog hosting the
 * standard YouTube embed (the IFrame player) in a WebView
 * created when the dialog opens and destroyed when it
 * closes — never resident, never part of normal playback.
 * The embed page reports through a JS bridge: "playing"
 * when playback actually starts, "error" on a player error.
 *
 * FALLBACK route: if the embed errors, the WebView itself
 * cannot be created (a box with no working WebView), or
 * nothing has started playing within ~6 s, the dialog
 * closes and an ACTION_VIEW intent hands the watch URL to
 * the device's YouTube app / browser; Back from there
 * returns to the app. A trailer failure can never touch
 * episode playback — the two share no code.
 *
 * Remote note: inside the embed the D-pad has nothing to
 * drive (the IFrame player exposes no focusable controls
 * to the host) — Back exits, which is the whole contract
 * this screen offers.
 */
@Composable
fun TrailerPlayerDialog(youtubeId: String, onExit: () -> Unit) {
    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        TrailerPlayerContent(youtubeId = youtubeId, onExit = onExit)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun TrailerPlayerContent(youtubeId: String, onExit: () -> Unit) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var playbackStarted by remember { mutableStateOf(false) }
    var embedFailed by remember { mutableStateOf(false) }

    // The watchdog: an embed that never reports "playing"
    // (blocked API, dead network, a WebView that loads a
    // blank page) falls back instead of sitting black.
    LaunchedEffect(Unit) {
        delay(6_000)
        if (!playbackStarted) embedFailed = true
    }
    // The fallback: hand the watch URL to the system and
    // close. Fires once — embedFailed only ever flips once.
    LaunchedEffect(embedFailed) {
        if (embedFailed) {
            runCatching {
                context.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.youtube.com/watch?v=$youtubeId")
                    )
                )
            }
            onExit()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (!embedFailed) {
            AndroidView(
                factory = { ctx ->
                    val bridge = object {
                        @JavascriptInterface
                        fun onEvent(event: String) {
                            // The bridge calls on a background
                            // thread; state writes go to main.
                            mainHandler.post {
                                when (event) {
                                    "playing" -> playbackStarted = true
                                    "error" -> embedFailed = true
                                }
                            }
                        }
                    }
                    runCatching {
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            settings.javaScriptEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.domStorageEnabled = true
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        mainHandler.post { embedFailed = true }
                                    }
                                }
                            }
                            addJavascriptInterface(bridge, "XanymeTrailer")
                            loadDataWithBaseURL(
                                "https://www.youtube.com",
                                trailerEmbedHtml(youtubeId),
                                "text/html",
                                "utf-8",
                                null
                            )
                        }
                    }.getOrElse {
                        mainHandler.post { embedFailed = true }
                        View(ctx)
                    }
                },
                onRelease = { view ->
                    (view as? WebView)?.let { webView ->
                        webView.stopLoading()
                        webView.destroy()
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** The standard YouTube IFrame embed page for one video. */
private fun trailerEmbedHtml(youtubeId: String): String = """
    <!DOCTYPE html>
    <html>
    <head>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <style>html,body{margin:0;padding:0;background:#000;height:100%}#player{position:absolute;top:0;left:0;width:100%;height:100%}</style>
    </head>
    <body>
        <div id="player"></div>
        <script src="https://www.youtube.com/iframe_api"></script>
        <script>
            var player;
            function onYouTubeIframeAPIReady() {
                player = new YT.Player('player', {
                    width: '100%',
                    height: '100%',
                    videoId: '$youtubeId',
                    playerVars: { autoplay: 1, playsinline: 1, rel: 0 },
                    events: {
                        onReady: function(e) { e.target.playVideo(); },
                        onStateChange: function(e) {
                            if (e.data === YT.PlayerState.PLAYING) {
                                XanymeTrailer.onEvent('playing');
                            }
                        },
                        onError: function(e) { XanymeTrailer.onEvent('error'); }
                    }
                });
            }
        </script>
    </body>
    </html>
""".trimIndent()
