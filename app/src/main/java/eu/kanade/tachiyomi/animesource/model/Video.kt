package eu.kanade.tachiyomi.animesource.model

import android.net.Uri
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Headers

/** A sub/dub track. */
@Serializable
data class Track(val url: String, val lang: String)

@Serializable
enum class ChapterType {
    Opening,
    Ending,
    Recap,
    MixedOp,
    Other,
}

/** A timestamp. Displayed as video chapters in the app. */
@Serializable
data class TimeStamp(
    val start: Double,
    val end: Double,
    val name: String,
    val type: ChapterType = ChapterType.Other,
)

/**
 * The instance that contains the data needed to watch a video.
 * Host-side copy of the extension API's Video model.
 *
 * Binary-compat shape (do not reorder): the primary
 * constructor is the extensions-lib v17 shape — the old
 * fourteen fields in their old order, then [memo] — so an
 * extension compiled against v17 (direct constructor or
 * the synthetic defaults constructor) links, and the
 * explicit fourteen-field secondary constructor + copy
 * below keep ext-lib-16 extensions linking too. Newer
 * body fields ([status], [type], [mimeType]) are vars
 * with safe defaults, never constructor parameters:
 * adding them to the constructor would change both
 * constructor descriptors and break every extension.
 * Because they are body vars, a generated data-class
 * copy would NOT carry them — and worse, it shadowed
 * the explicit ext-lib-16 copy below for source-level
 * calls, silently resetting a stated type/status back
 * to VIDEO/QUEUE (CI: AbiCompat legacy copy). So, like
 * [Hoster], this is an open class with explicit copy
 * overloads that always carry the body state; the
 * data-class surface extensions may link against
 * (component1..15, equals/hashCode/toString over the
 * primary-constructor fields) is provided by hand.
 */
open class Video(
    var videoUrl: String = "",
    val videoTitle: String = "",
    val resolution: Int? = null,
    val bitrate: Int? = null,
    val headers: Headers? = null,
    val preferred: Boolean = false,
    val subtitleTracks: List<Track> = emptyList(),
    val audioTracks: List<Track> = emptyList(),
    val timestamps: List<TimeStamp> = emptyList(),
    val mpvArgs: List<Pair<String, String>> = emptyList(),
    val ffmpegStreamArgs: List<Pair<String, String>> = emptyList(),
    val ffmpegVideoArgs: List<Pair<String, String>> = emptyList(),
    val internalData: String = "",
    val initialized: Boolean = false,
    val memo: JsonObject = JsonObject(emptyMap()),
) {
    /** Load state (newer ABI); host/extensions may set it. */
    @Transient
    @Volatile
    var status: State = State.QUEUE

    /** Stated container kind (newer ABI); VIDEO = unstated. */
    var type: VideoType = VideoType.VIDEO

    /** Stated MIME type (newer ABI); null = unstated. */
    var mimeType: String? = null

    /** Legacy page address the old constructor carried. */
    var videoPageUrl: String = ""

    @Deprecated(
        message = "Use videoTitle instead",
        replaceWith = ReplaceWith("videoTitle"),
    )
    val quality: String
        get() = videoTitle

    @Deprecated(
        message = "Use videoPageUrl instead",
        replaceWith = ReplaceWith("videoPageUrl"),
    )
    val url: String
        get() = videoPageUrl

    enum class State {
        QUEUE,
        LOAD_VIDEO,
        READY,
        ERROR,
    }

    @Deprecated(
        message = "Use the new Video constructor",
        level = DeprecationLevel.WARNING,
        replaceWith = ReplaceWith(
            expression = "Video(videoTitle = quality, videoUrl = videoUrl ?: \"null\", headers = headers, subtitleTracks = subtitleTracks, audioTracks = audioTracks)",
        ),
    )
    constructor(
        url: String,
        quality: String,
        videoUrl: String?,
        headers: Headers? = null,
        subtitleTracks: List<Track> = emptyList(),
        audioTracks: List<Track> = emptyList(),
    ) : this(
        videoTitle = quality,
        videoUrl = videoUrl ?: "null",
        headers = headers,
        subtitleTracks = subtitleTracks,
        audioTracks = audioTracks,
    ) {
        this.videoPageUrl = url
    }

    @Suppress("UNUSED_PARAMETER")
    @Deprecated(
        message = "Use the new Video constructor",
        level = DeprecationLevel.WARNING,
    )
    constructor(
        url: String,
        quality: String,
        videoUrl: String?,
        uri: Uri? = null,
        headers: Headers? = null,
    ) : this(url, quality, videoUrl, headers)

    /** Ext-lib-16 constructor: fourteen fields, no memo. */
    @Deprecated(
        message = "Used only for compatibility with ext lib 16, do not use",
        level = DeprecationLevel.HIDDEN,
    )
    constructor(
        videoUrl: String = "",
        videoTitle: String = "",
        resolution: Int? = null,
        bitrate: Int? = null,
        headers: Headers? = null,
        preferred: Boolean = false,
        subtitleTracks: List<Track> = emptyList(),
        audioTracks: List<Track> = emptyList(),
        timestamps: List<TimeStamp> = emptyList(),
        mpvArgs: List<Pair<String, String>> = emptyList(),
        ffmpegStreamArgs: List<Pair<String, String>> = emptyList(),
        ffmpegVideoArgs: List<Pair<String, String>> = emptyList(),
        internalData: String = "",
        initialized: Boolean = false,
    ) : this(
        videoUrl, videoTitle, resolution, bitrate, headers,
        preferred, subtitleTracks, audioTracks, timestamps,
        mpvArgs, ffmpegStreamArgs, ffmpegVideoArgs,
        internalData, initialized, JsonObject(emptyMap()),
    )

    /**
     * Primary copy: fifteen fields (v17 shape). Carries
     * [status], [type], [mimeType] and [videoPageUrl]
     * from this video — a copy must never silently reset
     * state the source stated.
     */
    fun copy(
        videoUrl: String = this.videoUrl,
        videoTitle: String = this.videoTitle,
        resolution: Int? = this.resolution,
        bitrate: Int? = this.bitrate,
        headers: Headers? = this.headers,
        preferred: Boolean = this.preferred,
        subtitleTracks: List<Track> = this.subtitleTracks,
        audioTracks: List<Track> = this.audioTracks,
        timestamps: List<TimeStamp> = this.timestamps,
        mpvArgs: List<Pair<String, String>> = this.mpvArgs,
        ffmpegStreamArgs: List<Pair<String, String>> =
            this.ffmpegStreamArgs,
        ffmpegVideoArgs: List<Pair<String, String>> =
            this.ffmpegVideoArgs,
        internalData: String = this.internalData,
        initialized: Boolean = this.initialized,
        memo: JsonObject = this.memo,
    ): Video = Video(
        videoUrl, videoTitle, resolution, bitrate, headers,
        preferred, subtitleTracks, audioTracks, timestamps,
        mpvArgs, ffmpegStreamArgs, ffmpegVideoArgs,
        internalData, initialized, memo,
    ).also { carryBodyStateTo(it) }

    /**
     * Ext-lib-16 copy: fourteen fields. Carries [memo],
     * [status], [type], [mimeType] and [videoPageUrl]
     * from this video — a copy must never silently reset
     * state the source stated.
     */
    @Deprecated(
        message = "Used only for compatibility with ext lib 16, do not use",
        level = DeprecationLevel.HIDDEN,
    )
    fun copy(
        videoUrl: String = this.videoUrl,
        videoTitle: String = this.videoTitle,
        resolution: Int? = this.resolution,
        bitrate: Int? = this.bitrate,
        headers: Headers? = this.headers,
        preferred: Boolean = this.preferred,
        subtitleTracks: List<Track> = this.subtitleTracks,
        audioTracks: List<Track> = this.audioTracks,
        timestamps: List<TimeStamp> = this.timestamps,
        mpvArgs: List<Pair<String, String>> = this.mpvArgs,
        ffmpegStreamArgs: List<Pair<String, String>> = this.ffmpegStreamArgs,
        ffmpegVideoArgs: List<Pair<String, String>> = this.ffmpegVideoArgs,
        internalData: String = this.internalData,
        initialized: Boolean = this.initialized,
    ): Video = Video(
        videoUrl, videoTitle, resolution, bitrate, headers,
        preferred, subtitleTracks, audioTracks, timestamps,
        mpvArgs, ffmpegStreamArgs, ffmpegVideoArgs,
        internalData, initialized, this.memo,
    ).also { carryBodyStateTo(it) }

    /** Copy the body-var ABI state onto [target]. */
    internal fun carryBodyStateTo(target: Video) {
        target.status = status
        target.type = type
        target.mimeType = mimeType
        target.videoPageUrl = videoPageUrl
    }

    // Data-class surface, by hand (see class doc):
    // destructuring + equality over exactly the
    // primary-constructor fields, as before.
    operator fun component1(): String = videoUrl
    operator fun component2(): String = videoTitle
    operator fun component3(): Int? = resolution
    operator fun component4(): Int? = bitrate
    operator fun component5(): Headers? = headers
    operator fun component6(): Boolean = preferred
    operator fun component7(): List<Track> = subtitleTracks
    operator fun component8(): List<Track> = audioTracks
    operator fun component9(): List<TimeStamp> = timestamps
    operator fun component10(): List<Pair<String, String>> =
        mpvArgs
    operator fun component11(): List<Pair<String, String>> =
        ffmpegStreamArgs
    operator fun component12(): List<Pair<String, String>> =
        ffmpegVideoArgs
    operator fun component13(): String = internalData
    operator fun component14(): Boolean = initialized
    operator fun component15(): JsonObject = memo

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Video) return false
        return videoUrl == other.videoUrl &&
            videoTitle == other.videoTitle &&
            resolution == other.resolution &&
            bitrate == other.bitrate &&
            headers == other.headers &&
            preferred == other.preferred &&
            subtitleTracks == other.subtitleTracks &&
            audioTracks == other.audioTracks &&
            timestamps == other.timestamps &&
            mpvArgs == other.mpvArgs &&
            ffmpegStreamArgs == other.ffmpegStreamArgs &&
            ffmpegVideoArgs == other.ffmpegVideoArgs &&
            internalData == other.internalData &&
            initialized == other.initialized &&
            memo == other.memo
    }

    override fun hashCode(): Int {
        var result = videoUrl.hashCode()
        result = 31 * result + videoTitle.hashCode()
        result = 31 * result + (resolution?.hashCode() ?: 0)
        result = 31 * result + (bitrate?.hashCode() ?: 0)
        result = 31 * result + (headers?.hashCode() ?: 0)
        result = 31 * result + preferred.hashCode()
        result = 31 * result + subtitleTracks.hashCode()
        result = 31 * result + audioTracks.hashCode()
        result = 31 * result + timestamps.hashCode()
        result = 31 * result + mpvArgs.hashCode()
        result = 31 * result + ffmpegStreamArgs.hashCode()
        result = 31 * result + ffmpegVideoArgs.hashCode()
        result = 31 * result + internalData.hashCode()
        result = 31 * result + initialized.hashCode()
        result = 31 * result + memo.hashCode()
        return result
    }

    override fun toString(): String =
        "Video(videoUrl=$videoUrl, " +
            "videoTitle=$videoTitle, " +
            "resolution=$resolution, bitrate=$bitrate, " +
            "headers=$headers, preferred=$preferred, " +
            "subtitleTracks=$subtitleTracks, " +
            "audioTracks=$audioTracks, " +
            "timestamps=$timestamps, mpvArgs=$mpvArgs, " +
            "ffmpegStreamArgs=$ffmpegStreamArgs, " +
            "ffmpegVideoArgs=$ffmpegVideoArgs, " +
            "internalData=$internalData, " +
            "initialized=$initialized, memo=$memo)"

    fun usesHttpServer(): Boolean {
        if (localUrl.containsMatchIn(videoUrl)) return true
        if (audioTracks.any { localUrl.containsMatchIn(it.url) }) {
            return true
        }
        return subtitleTracks.any {
            localUrl.containsMatchIn(it.url)
        }
    }

    fun copyHttpServer(port: Int): Video {
        val newHost = "http://localhost:$port"
        return copy(
            videoUrl = localUrl.replace(videoUrl, newHost),
            subtitleTracks = subtitleTracks.map {
                it.copy(url = localUrl.replace(it.url, newHost))
            },
            audioTracks = audioTracks.map {
                it.copy(url = localUrl.replace(it.url, newHost))
            },
        )
    }

    companion object {
        const val MPV_ARGS_TAG = "ANIYOMI_MPV_ARGS"
        private val localUrl = Regex("""http://localhost:1(?!\d)""")
    }
}

/** Serializable form of [Video] (newer ABI shape). */
@Serializable
data class SerializableVideo(
    val videoUrl: String = "",
    val videoTitle: String = "",
    val resolution: Int? = null,
    val bitrate: Int? = null,
    val headers: List<Pair<String, String>>? = null,
    val preferred: Boolean = false,
    val subtitleTracks: List<Track> = emptyList(),
    val audioTracks: List<Track> = emptyList(),
    val timestamps: List<TimeStamp> = emptyList(),
    val mpvArgs: List<Pair<String, String>> = emptyList(),
    val ffmpegStreamArgs: List<Pair<String, String>> = emptyList(),
    val ffmpegVideoArgs: List<Pair<String, String>> = emptyList(),
    val internalData: String = "",
    val initialized: Boolean = false,
    val memo: JsonObject = JsonObject(emptyMap()),
    val type: VideoType = VideoType.VIDEO,
    val mimeType: String? = null,
    val videoPageUrl: String = "",
) {
    companion object {
        fun List<Video>.serialize(): String =
            Json.encodeToString(
                map { vid ->
                    SerializableVideo(
                        vid.videoUrl,
                        vid.videoTitle,
                        vid.resolution,
                        vid.bitrate,
                        vid.headers?.toList(),
                        vid.preferred,
                        vid.subtitleTracks,
                        vid.audioTracks,
                        vid.timestamps,
                        vid.mpvArgs,
                        vid.ffmpegStreamArgs,
                        vid.ffmpegVideoArgs,
                        vid.internalData,
                        vid.initialized,
                        vid.memo,
                        vid.type,
                        vid.mimeType,
                        vid.videoPageUrl,
                    )
                },
            )

        fun String.toVideoList(): List<Video> =
            Json.decodeFromString<List<SerializableVideo>>(this)
                .map { sVid ->
                    Video(
                        sVid.videoUrl,
                        sVid.videoTitle,
                        sVid.resolution,
                        sVid.bitrate,
                        sVid.headers
                            ?.flatMap { it.toList() }
                            ?.let {
                                Headers.headersOf(
                                    *it.toTypedArray()
                                )
                            },
                        sVid.preferred,
                        sVid.subtitleTracks,
                        sVid.audioTracks,
                        sVid.timestamps,
                        sVid.mpvArgs,
                        sVid.ffmpegStreamArgs,
                        sVid.ffmpegVideoArgs,
                        sVid.internalData,
                        sVid.initialized,
                        sVid.memo,
                    ).also {
                        it.type = sVid.type
                        it.mimeType = sVid.mimeType
                        it.videoPageUrl = sVid.videoPageUrl
                    }
                }
    }
}
