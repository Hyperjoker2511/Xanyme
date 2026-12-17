package keiyoushi.source

import eu.kanade.tachiyomi.animesource.model.HttpServer
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import keiyoushi.annotation.AnimiruOnly

/**
 * Keeps [HttpServer] out of [AniSource]'s own surface while
 * leaving [createHttpServer] overridable: a source that
 * proxies its streams overrides it with its server subclass
 * and emits HttpServer.PLACEHOLDER_URL URLs; the host starts
 * the server and rewrites the placeholder at video
 * resolution (LocalProxyServers). Sources that do not proxy
 * inherit the null default and emit direct URLs.
 */
abstract class AniSourceBase internal constructor() : AnimeHttpSource() {

    internal abstract fun servesStreams(): Boolean

    @AnimiruOnly
    override fun createHttpServer(): HttpServer? = null
}
