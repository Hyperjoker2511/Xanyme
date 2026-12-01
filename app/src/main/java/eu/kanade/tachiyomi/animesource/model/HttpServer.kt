package eu.kanade.tachiyomi.animesource.model

import fi.iki.elonen.NanoHTTPD

/**
 * Local HTTP server for serving proxied streams — the anime
 * extensions-lib's class (since extensions-lib 17), reproduced with
 * its exact shape: an open class extending NanoHTTPD on an ephemeral
 * port (0). The app starts and stops the server; an extension may not
 * call .start() and .stop() on a server the app gave it. The [url]
 * getter returns the scheme, domain, and port of the local server.
 *
 * An extension may also subclass this itself to run its own proxy —
 * its constructor calls this class's no-arg constructor and reads
 * [NanoHTTPD.getListeningPort], so the shape must match the lib
 * exactly: a class, not an interface. (The host previously shipped
 * an interface with start/stop/port here; that shape could never
 * load an extension subclass.)
 *
 * Since multiple servers may be running at the same time, even for
 * the same source, the server should not share any state with the
 * main extension class, nor be used for any functionality in the
 * source other than fetching the video.
 */
open class HttpServer : NanoHTTPD(0) {
    val url: String
        get() = "http://localhost:$listeningPort"

    companion object {
        const val PLACEHOLDER_URL = "http://localhost:1"
    }
}
