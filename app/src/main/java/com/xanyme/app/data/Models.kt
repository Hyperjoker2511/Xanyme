package com.xanyme.app.data

// ---- AniList models (subset of the Media type) ----
data class MediaTitle(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null
) {
    fun display(): String = english ?: romaji ?: native ?: "Unknown"
}

data class CoverImage(val large: String? = null, val extraLarge: String? = null)

/** AniList nextAiringEpisode: when the next episode airs (epoch seconds). */
data class NextAiringEpisode(val airingAt: Long? = null, val episode: Int? = null)

/**
 * AniList streamingEpisodes entry (Details only, 1.1.7): the real
 * per-episode title + thumbnail AniList carries for many shows.
 * AniList has NO per-episode synopsis field — titles and thumbnails
 * are all that exist there, and coverage is partial (long-running
 * and less-documented shows may have none). Absence is graceful:
 * the episode rows fall back to the source's own title, then to a
 * plain "Episode N".
 */
data class StreamingEpisode(val title: String? = null, val thumbnail: String? = null)

/** AniList relations connection (Details only): prequels, sequels, side stories… */
data class RelationEdge(val relationType: String? = null, val node: Media? = null)
data class Relations(val edges: List<RelationEdge>? = null)

data class Media(
    val id: Int = 0,
    // MyAnimeList id (1.3.0): AniSkip keys its skip times by MAL
    // id, NOT by AniList id — verified live against the API
    // (Frieren ep 1: AniList 154587 → 404, MAL 52991 → real op/ed
    // timestamps). Null for shows AniList doesn't cross-list.
    val idMal: Int? = null,
    val title: MediaTitle? = null,
    val description: String? = null,
    val coverImage: CoverImage? = null,
    val bannerImage: String? = null,
    val averageScore: Int? = null,
    val genres: List<String>? = null,
    val episodes: Int? = null,
    val duration: Int? = null,
    val status: String? = null,
    val format: String? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    val isAdult: Boolean = false,
    // Details completeness (1.1.5, Anilumos adoption): the next
    // airing episode drives the releasing countdown; relations feed
    // the Related tab. `type` distinguishes ANIME relation nodes
    // from manga sources.
    val type: String? = null,
    val nextAiringEpisode: NextAiringEpisode? = null,
    val relations: Relations? = null,
    // Details only (1.1.7): AniList's per-episode titles/thumbnails.
    val streamingEpisodes: List<StreamingEpisode>? = null,
    // Details only (1.1.9): AniList's alternative titles for this
    // show. Sources often list a show under a different name than
    // the one AniList displays (a synonym, the native title, the
    // romaji where the display name is English); title matching
    // tries the whole set before concluding anything.
    val synonyms: List<String>? = null
) {
    fun scoreText(): String? = averageScore?.let { "%.1f".format(it / 10.0) }
    fun titleText(): String = title?.display() ?: "Unknown"
    fun coverUrl(): String? = coverImage?.extraLarge ?: coverImage?.large
}

// ---- Source (extension) model ----
data class SourceInfo(
    val id: String,          // e.g. "example"
    val name: String,        // e.g. "Example"
    val language: String,    // "en", "hi", "multi"
    val version: String,     // e.g. "16.65"
    val repoUrl: String,
    val implemented: Boolean = false, // true only for sources provided by an installed extension
    val pkg: String = "",    // extension package, e.g. "eu.kanade.tachiyomi.animeextension.en.example"
    val apkUrl: String = "",  // direct download URL for the extension APK (from the repo index)
    val versionCode: Int = 0 // the repo index's numeric `code` for the extension (== the extension APK's own versionCode)
)

// Episode offered by a source
data class EpisodeInfo(
    val number: Int,
    val title: String? = null,
    val thumbnailUrl: String? = null,
    val durationMin: Int? = null
)

// A playable video link from a source
data class VideoLink(
    val url: String,
    val quality: String,     // e.g. "1080p", "720p", "Auto"
    val headers: Map<String, String> = emptyMap(),
    val subtitleUrls: Map<String, String> = emptyMap(), // lang -> url (soft subs)
    // Separate audio files the source offers for this video (the
    // extension Video model's audioTracks — usually dub audio).
    // lang -> url, in the source's own order. Dropped on the floor
    // up to 1.1.5; the player now merges the chosen one into
    // playback and offers the rest in its track sheet (1.1.6).
    val audioUrls: Map<String, String> = emptyMap(),
    val hardSubbed: Boolean = false
)

enum class LibraryStatus { WATCHING, PLANNING, COMPLETED, ON_HOLD, DROPPED }
