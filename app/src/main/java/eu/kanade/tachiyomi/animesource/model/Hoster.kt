package eu.kanade.tachiyomi.animesource.model

import eu.kanade.tachiyomi.animesource.model.SerializableVideo.Companion.serialize
import eu.kanade.tachiyomi.animesource.model.SerializableVideo.Companion.toVideoList
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * Host-side copy of the extension API's Hoster model.
 *
 * Binary-compat shape (do not reorder): the primary
 * constructor is the extensions-lib v17 shape — the old
 * five fields in their old order, then [memo] — with
 * explicit five-field (ext lib 16) and four-field
 * (pre-lazy) secondary constructors so older extensions
 * keep linking. [status] and [selected] are body vars
 * with safe defaults, never constructor parameters, and
 * every copy overload carries them plus [memo].
 */
open class Hoster(
    val hosterUrl: String = "",
    val hosterName: String = "",
    val videoList: List<Video>? = null,
    val internalData: String = "",
    val lazy: Boolean = false,
    val memo: JsonObject = JsonObject(emptyMap()),
) {
    /** Load state (newer ABI); host/extensions may set it. */
    @Transient
    @Volatile
    var status: State = State.IDLE

    /** Viewer/extension selection flag (newer ABI). */
    var selected: Boolean = false

    enum class State {
        IDLE,
        LOADING,
        READY,
        ERROR,
    }

    /** Ext-lib-16 constructor: five fields, no memo. */
    @Deprecated(
        message = "Used only for compatibility with ext lib 16, do not use",
        level = DeprecationLevel.HIDDEN,
    )
    constructor(
        hosterUrl: String = "",
        hosterName: String = "",
        videoList: List<Video>? = null,
        internalData: String = "",
        lazy: Boolean = false,
    ) : this(
        hosterUrl, hosterName, videoList, internalData,
        lazy, JsonObject(emptyMap()),
    )

    /** Pre-lazy constructor: four fields. */
    @Deprecated(
        message = "Used only for compatibility with ext lib, do not use",
        level = DeprecationLevel.HIDDEN,
    )
    constructor(
        hosterUrl: String = "",
        hosterName: String = "",
        videoList: List<Video>? = null,
        internalData: String = "",
    ) : this(
        hosterUrl, hosterName, videoList, internalData,
        false, JsonObject(emptyMap()),
    )

    fun copy(
        hosterUrl: String = this.hosterUrl,
        hosterName: String = this.hosterName,
        videoList: List<Video>? = this.videoList,
        internalData: String = this.internalData,
        lazy: Boolean = this.lazy,
        memo: JsonObject = this.memo,
    ): Hoster = Hoster(
        hosterUrl, hosterName, videoList, internalData,
        lazy, memo,
    ).also { carryBodyStateTo(it) }

    /** Ext-lib-16 copy: five fields, memo carried. */
    @Deprecated(
        message = "Used only for compatibility with ext lib 16, do not use",
        level = DeprecationLevel.HIDDEN,
    )
    fun copy(
        hosterUrl: String = this.hosterUrl,
        hosterName: String = this.hosterName,
        videoList: List<Video>? = this.videoList,
        internalData: String = this.internalData,
        lazy: Boolean = this.lazy,
    ): Hoster = Hoster(
        hosterUrl, hosterName, videoList, internalData,
        lazy, this.memo,
    ).also { carryBodyStateTo(it) }

    fun copy(
        hosterUrl: String = this.hosterUrl,
        hosterName: String = this.hosterName,
        videoList: List<Video>? = this.videoList,
        internalData: String = this.internalData,
        lazy: Boolean = this.lazy,
        selected: Boolean = this.selected,
        memo: JsonObject = this.memo,
    ): Hoster = Hoster(
        hosterUrl, hosterName, videoList, internalData,
        lazy, memo,
    ).also {
        carryBodyStateTo(it)
        it.selected = selected
    }

    /** Ext-lib-16 copy with selected: memo carried. */
    @Deprecated(
        message = "Used only for compatibility with ext lib 16, do not use",
        level = DeprecationLevel.HIDDEN,
    )
    fun copy(
        hosterUrl: String = this.hosterUrl,
        hosterName: String = this.hosterName,
        videoList: List<Video>? = this.videoList,
        internalData: String = this.internalData,
        lazy: Boolean = this.lazy,
        selected: Boolean = this.selected,
    ): Hoster = Hoster(
        hosterUrl, hosterName, videoList, internalData,
        lazy, this.memo,
    ).also {
        carryBodyStateTo(it)
        it.selected = selected
    }

    /** Copy the body-var ABI state onto [target]. */
    internal fun carryBodyStateTo(target: Hoster) {
        target.status = status
        target.selected = selected
    }

    companion object {
        const val NO_HOSTER_LIST = "no_hoster_list"

        fun List<Video>.toHosterList(): List<Hoster> = listOf(
            Hoster(
                hosterUrl = "",
                hosterName = NO_HOSTER_LIST,
                videoList = this,
            ),
        )
    }
}

/** Serializable form of [Hoster] (newer ABI shape). */
@Serializable
data class SerializableHoster(
    val hosterUrl: String = "",
    val hosterName: String = "",
    val videoList: String? = null,
    val internalData: String = "",
    val lazy: Boolean = false,
    val selected: Boolean = false,
    val memo: JsonObject = JsonObject(emptyMap()),
) {
    companion object {
        fun List<Hoster>.serialize(): String =
            Json.encodeToString(
                map { host ->
                    SerializableHoster(
                        host.hosterUrl,
                        host.hosterName,
                        host.videoList?.serialize(),
                        host.internalData,
                        host.lazy,
                        host.selected,
                        host.memo,
                    )
                },
            )

        fun String.toHosterList(): List<Hoster> =
            Json.decodeFromString<List<SerializableHoster>>(this)
                .map { sHost ->
                    Hoster(
                        sHost.hosterUrl,
                        sHost.hosterName,
                        sHost.videoList?.toVideoList(),
                        sHost.internalData,
                        sHost.lazy,
                        sHost.memo,
                    ).also { it.selected = sHost.selected }
                }
    }
}
