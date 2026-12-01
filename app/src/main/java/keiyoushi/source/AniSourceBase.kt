package keiyoushi.source

import eu.kanade.tachiyomi.animesource.model.HttpServer
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import keiyoushi.annotation.AnimiruOnly

/**
 * Keeps [HttpServer] out of [AniSource]. Xanyme has no local HTTP server,
 * so [createHttpServer] always returns null.
 */
abstract class AniSourceBase internal constructor() : AnimeHttpSource() {

    internal abstract fun servesStreams(): Boolean

    @AnimiruOnly
    final override fun createHttpServer(): HttpServer? = null
}
