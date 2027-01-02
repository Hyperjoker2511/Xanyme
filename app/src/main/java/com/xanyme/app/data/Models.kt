package com.xanyme.app.data

// ---- AniList models (subset of the Media type) ----
data class MediaTitle(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null
) {
    fun display(): String = english ?: romaji ?: native ?: "Unknown"
}

data class CoverImage(
    val large: String? = null,
    val extraLarge: String? = null,
    // AniList's average poster colour ("#RRGGBB"), for the
    // dynamic poster colour option (1.22.11). Null when the
    // query did not ask or AniList has none — never guessed.
    val color: String? = null
)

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

/**
 * AniList trailer (1.17.7): a video id + the site hosting it.
 * Only YouTube trailers are playable from the app; any other
 * site reads as "no trailer" (no button anywhere).
 */
data class MediaTrailer(val id: String? = null, val site: String? = null)

/**
 * AniList tag (Details only, 1.17.7): a community tag with its
 * relevance rank (0–100). Spoiler tags (general or media) are
 * fetched but never shown.
 */
data class MediaTag(
    val name: String? = null,
    val rank: Int? = null,
    val isGeneralSpoiler: Boolean = false,
    val isMediaSpoiler: Boolean = false
)

/** AniList fuzzy date (Details only, 1.17.7): any part may be null. */
data class FuzzyDate(val year: Int? = null, val month: Int? = null, val day: Int? = null)

/**
 * One AniList ranking (Details only, 1.17.7): [type] is RATED
 * or POPULAR; [season]/[year] name the season the rank belongs
 * to (null season = an all-time rank, with [allTime] true).
 */
data class MediaRanking(
    val rank: Int? = null,
    val type: String? = null,
    val season: String? = null,
    val year: Int? = null,
    val allTime: Boolean? = null
)

/**
 * AniList per-anime recommendations (Details only, 1.17.7).
 * The connection's shape is `nodes` — live-probed against the
 * real API: `edges { node { … } }` is REJECTED by AniList for
 * this connection (HTTP 200 with a 400 error body), while
 * `nodes { rating mediaRecommendation }` is the shape every
 * working client uses.
 */
data class RecommendationNode(
    val rating: Int? = null,
    val mediaRecommendation: Media? = null
)
data class MediaRecommendations(val nodes: List<RecommendationNode>? = null)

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
    val synonyms: List<String>? = null,
    // 1.17.7: the trailer rides the SHARED fields (every list
    // carries it) because the Home hero's Trailer button must
    // know whether the hero's show has one before any Details
    // fetch exists. Only a YouTube id is playable.
    val trailer: MediaTrailer? = null,
    // Details only (1.17.7): AniList's tags for this show.
    val tags: List<MediaTag>? = null,
    // Details only (1.17.7): the aired dates, the source
    // material (MANGA / LIGHT_NOVEL / ORIGINAL / …) and the
    // AniList rankings — the Details info line.
    val startDate: FuzzyDate? = null,
    val endDate: FuzzyDate? = null,
    val source: String? = null,
    val rankings: List<MediaRanking>? = null,
    // Details only (1.17.7): AniList's recommendations FOR
    // this anime (the Recommendations row).
    val recommendations: MediaRecommendations? = null
) {
    fun scoreText(): String? = averageScore?.let { "%.1f".format(it / 10.0) }

    /** Single corner badge (Aperture adopt): one pill only —
     *  Airing first, then Movie, then episode count. Rating
     *  and year live under the title, never stacked badges. */
    fun cornerBadgeLabel(): String? = cornerBadgeLabel(status, format, episodes)
    fun titleText(): String = title?.display() ?: "Unknown"
    fun coverUrl(): String? =
        upgradeAniListCoverUrl(coverImage?.extraLarge ?: coverImage?.large)

    /** The playable trailer's YouTube id, or null (1.17.7). */
    fun trailerYoutubeId(): String? =
        trailer?.takeIf { it.site.equals("youtube", ignoreCase = true) }
            ?.id?.takeIf { it.isNotBlank() }
}

/**
 * AniList cover variants (1.22.13 image fix): the API field
 * names are one step ABOVE the CDN folder names — the
 * extraLarge field's URL lives under /cover/large/ (~460x650),
 * large under /cover/medium/, medium under /cover/small/
 * (verified against live API responses; there is no
 * /cover/extraLarge/ folder). A stored medium/small URL
 * (older library/history rows) shown in a 116dp poster
 * (~305px on the owner's phone) or the mobile hero is an
 * upscale blur, so rewrite those segments up to large.
 * Non-AniList URLs (source thumbnails) pass through.
 */
/** Pure single-badge rule (Aperture adopt), for tests. */
fun cornerBadgeLabel(status: String?, format: String?, episodes: Int?): String? = when {
    status.equals("RELEASING", ignoreCase = true) -> "Airing"
    format.equals("MOVIE", ignoreCase = true) -> "Movie"
    episodes != null && episodes > 1 -> "$episodes eps"
    else -> null
}

fun upgradeAniListCoverUrl(url: String?): String? {
    if (url == null || "anilistcdn" !in url) return url
    return url
        .replace("/cover/medium/", "/cover/large/")
        .replace("/cover/small/", "/cover/large/")
}

/**
 * Right-size an AniList cover for its slot (poster-speed fix):
 * every card used to download the ~460x650 large file even for
 * a 150px TV poster or a small phone row — the decode was
 * capped, the NETWORK bytes were not, so rows of posters
 * queued full-size downloads two decodes at a time. A decode
 * bucket of 240px or less is served by the medium variant
 * (~230x325, a quarter of the bytes, still at/above the
 * slot's real pixels); bigger slots (hero, Details poster,
 * large phone cards) keep large untouched. Non-AniList URLs
 * (source thumbnails, banners) pass through.
 */
fun rightSizeAniListCoverUrl(url: String?, decodeWidthPx: Int): String? {
    if (url == null || "anilistcdn" !in url) return url
    return if (decodeWidthPx <= 240) {
        url.replace("/cover/large/", "/cover/medium/")
    } else {
        url
    }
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
    val versionCode: Int = 0, // the repo index's numeric `code` for the extension (== the extension APK's own versionCode)
    // Plain catalogue note (Patch 3 Seanime: payload
    // kind + marketplace broken/deprecated tags).
    // Shown on the install row, never hidden.
    val note: String = ""
)

/**
 * Typed hoster (server) identity (1.23.18): the facts the
 * SOURCE stated about the server a video came from — its
 * own name, the plain display label (language in plain
 * words), the stated language and the stated Sub/Dub
 * type. Threaded Hoster -> outcome -> late arrival ->
 * VideoLink so Quality never re-parses a bare video title
 * ("1080p") and loses the language the hoster stated
 * (AniDB Japanese/English collapsed to Server/NOT STATED).
 * Empty fields = the source stated nothing; never invented.
 */
data class HosterIdentity(
    val name: String = "",
    val displayLabel: String = "",
    val statedLanguage: String = "",
    val statedType: String = "",
    // Exact pending slot (1.23.29): ready/pending/
    // dropped dedupe by this id, twins distinct.
    // Blank = slot never stated (legacy rows).
    val slotId: String = ""
) {
    /** Identity key segment: name + language + type,
     *  plus the display label and the exact pending
     *  slot when either is known (1.23.37 review):
     *  same-named twins in different slots, and a
     *  display-only identity ("AniDB · Japanese"
     *  with no raw name threaded), are different
     *  identities and must never collapse. Blank
     *  display/slot append nothing, so a legacy
     *  name/language/type identity keys exactly as
     *  before (default compat). */
    val key: String
        get() = name.trim().lowercase() + "|" +
            statedLanguage.trim().lowercase() + "|" +
            statedType.trim().lowercase() +
            if (displayLabel.isBlank()) {
                ""
            } else {
                "|display:" +
                    displayLabel.trim().lowercase()
            } +
            if (slotId.isBlank()) {
                ""
            } else {
                "|slot:" + slotId.trim()
            }

    /** Any identity fact at all — raw name, display
     *  label, stated language/type, or the exact
     *  slot alone. A slot-only or display-only
     *  identity still registers and dedupes as
     *  itself; only the fully blank identity is
     *  unstated. */
    val isStated: Boolean
        get() = name.isNotBlank() ||
            displayLabel.isNotBlank() ||
            statedLanguage.isNotBlank() ||
            statedType.isNotBlank() ||
            slotId.isNotBlank()
}

// A playable video link from a source
data class VideoLink(
    val url: String,
    val quality: String,     // raw source title, e.g. "SUB HD-2"
    val headers: Map<String, String> = emptyMap(),
    // (lang, url) soft-sub files, source order. A LIST, not a
    // map (1.22.7): the old lang->url map silently collapsed
    // same-language tracks (last won) while duplicates showed.
    val subtitleUrls: List<Pair<String, String>> = emptyList(),
    // Separate audio files (usually dub), same list shape.
    val audioUrls: List<Pair<String, String>> = emptyList(),
    val hardSubbed: Boolean = false,
    // Sub-type parsed from the source's server title and its
    // audio tracks' lang words (1.22.7, dub audio 1.22.8):
    // "hard" / "dub" / "soft" / "" (source didn't say).
    val subType: String = "",
    val resolution: Int? = null,
    // Same-server quality variants (label to url), for the
    // external player's synthetic master: VLC gets every
    // quality, not only the one row that was playing.
    val siblingVariants: List<Pair<String, String>> = emptyList(),
    // Plain server label for external playlist entries
    // ("Soft sub · VidStreaming · Audio Japanese · Subs English").
    val serverLabel: String = "",
    // Subtitle files borrowed from a sibling server of
    // the same episode (1.22.41): a dub server whose own
    // subtitleTracks are empty (AniDB eng) carries the
    // sub/Japanese server's files so the dub offers the
    // same subtitle languages as the sub. Blank = the
    // files are this server's own. Borrowed files never
    // prove this server is Soft sub, and the Quality /
    // Subtitles panels label them honestly.
    val borrowedSubtitlesFrom: String = "",
    // Donor server's headers for the borrowed subtitle
    // files (1.22.41 reviewer fix): the files may need
    // the donor's Referer/Origin/UA, not the recipient
    // server's. Empty when the files are this server's
    // own. Used ONLY on subtitle roads (internal
    // routing factory, sniff, external download/proxy)
    // — never on the stream, which keeps this link's
    // own stated headers byte-exact (1.22.67).
    val borrowedSubtitleHeaders: Map<String, String> = emptyMap(),
    // Step 2: extension metadata carried through, no longer
    // dropped in toLink (source fact, StreamEngine evidence).
    val preferred: Boolean = false,
    val bitrate: Int? = null,
    val timestamps: List<ChapterMark> = emptyList(),
    val evidence: StreamEngine.StreamEvidence =
        StreamEngine.StreamEvidence(),
    // Typed hoster identity (1.23.18, see HosterIdentity):
    // default empty keeps every older constructor compiling;
    // links built from a hoster carry its stated facts.
    val hoster: HosterIdentity = HosterIdentity(),
    // Newer extension-ABI facts carried through toLink
    // (reflective safe access, VideoAbiCompat): stated
    // MIME/container kind, memo JSON and load status.
    // Defaults are the unstated values, so links built
    // anywhere else behave exactly as before. A stated
    // mimeType outranks URL-shape typing in the player.
    val statedMimeType: String? = null,
    val statedVideoType: String = "VIDEO",
    val memoJson: String = "",
    val statusName: String = "",
    // Tracks the source stated that could not ride this
    // link (blank address): named here verbatim, never
    // silently dropped in conversion.
    val droppedTracks: List<DroppedTrack> = emptyList(),
    // Master+pin choice (1.23.22): this row plays a
    // master playlist with its video track pinned to
    // [masterPinHeight]; null height with
    // [hasMasterPin] is the Auto row (pin cleared,
    // adaptive). Stamped in Video.toLink from
    // ExtensionBridge.masterPinFor so every road that
    // converts an expanded Video (resolve, drain,
    // Server-tab expansion) carries the pin into the
    // player; plain stated rows keep both defaults.
    val hasMasterPin: Boolean = false,
    val masterPinHeight: Int? = null,
    // This link arrived behind playback through the
    // pending-server drain (late arrival), not the
    // opening resolve — Diagnostics names it honestly
    // at first frame. Hand picks are not drain.
    val fromDrain: Boolean = false,
    // Exact subtitle-file addresses that were BORROWED
    // (1.23.37): borrowedSubtitleHeaders keys are header
    // NAMES, never file addresses, so they cannot tell
    // borrowed files from this server's own. Both borrow
    // roads stamp this set; prepare strips exactly these
    // files off a remembered-hard server and routes
    // exactly these through the donor headers, while own
    // files always stay. Empty = nothing borrowed (or a
    // legacy link built before the stamp existed).
    val borrowedSubtitleUrls: List<String> = emptyList(),
    // Mirror of the stated Video.initialized (1.23.37):
    // false = the extension never finished this variant
    // (a kept placeholder whose tap must resolve it
    // first when the bridge still holds it pending);
    // a stated address alone does not prove it final.
    // Links built without a stated Video (local files,
    // hand-built rows) are final, hence default true.
    val initialized: Boolean = true
)

/**
 * A source-stated track that could not ride its link.
 * [lang] and [url] are verbatim as stated; [kind] is
 * "subtitle" or "audio"; [reason] is a plain shape
 * class, never a guess about the server.
 */
data class DroppedTrack(
    val kind: String,
    val lang: String,
    val url: String,
    val reason: String
)

/**
 * A source-stated video that could not become a link.
 * [title] and [url] are verbatim as stated; [reason]
 * names why (unusable shape class / conversion error
 * class). Conversion returns these beside the links —
 * a stated video is never silently dropped.
 */
data class DroppedVideo(
    val title: String,
    val url: String,
    val reason: String
)

/** Result of converting stated videos to links. */
data class LinkConversion(
    val links: List<VideoLink>,
    val dropped: List<DroppedVideo> = emptyList()
)

/** Source-stated chapter timestamp (extension TimeStamp). */
data class ChapterMark(
    val startSec: Double,
    val endSec: Double,
    val name: String,
    val kind: String = "Other"
)

