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

data class Media(
    val id: Int = 0,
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
    val isAdult: Boolean = false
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
    val hardSubbed: Boolean = false
)

enum class LibraryStatus { WATCHING, PLANNING, COMPLETED, ON_HOLD, DROPPED }
