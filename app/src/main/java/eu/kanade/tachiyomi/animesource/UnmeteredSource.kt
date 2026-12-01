package eu.kanade.tachiyomi.animesource

/**
 * A source that explicitly doesn't require traffic considerations.
 *
 * This typically applies for self-hosted sources.
 * (Marker interface as defined by the anime extensions-lib; it was
 * missing from the host, so sources declaring it — Jellyfin — could
 * not link.)
 */
interface UnmeteredSource
