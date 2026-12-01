package eu.kanade.tachiyomi.animesource.model

/** Local HTTP server a source can spin up to serve proxied streams (Animiru-only). Xanyme does not use it. */
interface HttpServer {
    fun start()
    fun stop()
    val port: Int
}
