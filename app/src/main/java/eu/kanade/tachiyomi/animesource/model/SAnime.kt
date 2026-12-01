@file:Suppress("ktlint:standard:property-naming")

package eu.kanade.tachiyomi.animesource.model

import eu.kanade.tachiyomi.animesource.AnimeSource
import keiyoushi.annotation.AnimiruOnly

/**
 * Host-side implementation of the extension API's anime model.
 * Extensions call [SAnime.create] and fill the mutable fields; Xanyme
 * reads them back through the same interface. This is Xanyme's own
 * implementation of the public Aniyomi extension API (same binary
 * shape, so compiled extensions link against it).
 */
interface SAnime {

    var url: String

    var title: String

    var artist: String?

    var author: String?

    var description: String?

    /** A string containing list of all genres separated with ", " */
    var genre: String?

    /** An "enum" value. Refer to the values in [SAnime.Companion]. */
    var status: Int

    var thumbnail_url: String?

    var background_url: String?

    /** Useful to exclude animes/movies that will always only have the same episode list from the global updates. */
    var update_strategy: AnimeUpdateStrategy

    var fetch_type: FetchType

    var season_number: Double

    /** Tells the app if it should call [AnimeSource.getAnimeDetails]. */
    var initialized: Boolean

    companion object {
        const val UNKNOWN = 0
        const val ONGOING = 1
        const val COMPLETED = 2
        const val LICENSED = 3
        const val PUBLISHING_FINISHED = 4
        const val CANCELLED = 5
        const val ON_HIATUS = 6

        @AnimiruOnly
        const val UPCOMING = 7

        fun create(): SAnime = SAnimeImpl()
    }
}

internal class SAnimeImpl : SAnime {
    override var url: String = ""
    override var title: String = ""
    override var artist: String? = null
    override var author: String? = null
    override var description: String? = null
    override var genre: String? = null
    override var status: Int = SAnime.UNKNOWN
    override var thumbnail_url: String? = null
    override var background_url: String? = null
    override var update_strategy: AnimeUpdateStrategy = AnimeUpdateStrategy.ALWAYS_UPDATE
    override var fetch_type: FetchType = FetchType.Episodes
    override var season_number: Double = 0.0
    override var initialized: Boolean = false
}
