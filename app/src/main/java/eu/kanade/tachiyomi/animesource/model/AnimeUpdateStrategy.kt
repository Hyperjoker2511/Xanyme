package eu.kanade.tachiyomi.animesource.model

/** Define the update strategy for a single SAnime. */
enum class AnimeUpdateStrategy {
    /** Series marked as always update will be included in the library update. */
    ALWAYS_UPDATE,

    /** Series marked as only fetch once will be automatically skipped during library updates. */
    ONLY_FETCH_ONCE,
}
