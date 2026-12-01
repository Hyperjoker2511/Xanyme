package eu.kanade.tachiyomi.animesource.model

/** Define what type of content the anime should fetch. */
enum class FetchType {
    /** [SAnime] will only call `getSeasonList`. */
    Seasons,

    /** [SAnime] will only call `getEpisodeList`. */
    Episodes,
}
