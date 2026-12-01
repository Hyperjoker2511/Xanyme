package eu.kanade.tachiyomi.animesource

/**
 * A factory for creating multiple sources at runtime. Use this in
 * case of a source that supports multiple languages or mirrors of
 * the same website.
 *
 * **Note:** the factory classname is used in the `extClass` param of
 * the extension's `build.gradle` file instead of the true source
 * class. The host's loader honours it: a factory instance's
 * [createSources] results are registered as the extension's sources.
 * (Interface as defined by the anime extensions-lib; it was missing
 * from the host, so factory extensions such as Jellyfin could not
 * link their entry class.)
 */
interface AnimeSourceFactory {
    /**
     * Create a new copy of the sources
     * @return The created sources
     */
    fun createSources(): List<AnimeSource>
}
