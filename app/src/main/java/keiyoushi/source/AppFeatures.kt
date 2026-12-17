package keiyoushi.source

/**
 * Feature flags for the host app. The local HTTP server is
 * ON: ExtensionBridge starts a source's createHttpServer()
 * proxy and rewrites HttpServer.PLACEHOLDER_URL in its
 * video/subtitle/audio URLs (LocalProxyServers), so a source
 * may emit placeholder URLs whenever it also provides the
 * server.
 */
object AppFeatures {
    const val animiruHttpServer: Boolean = true
}
