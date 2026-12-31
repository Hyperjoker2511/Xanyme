package eu.kanade.tachiyomi.animesource.model

import kotlinx.serialization.Serializable

/**
 * Stream container kind a source may state on [Video.type]
 * (newer extension ABI). VIDEO = progressive/unknown,
 * the safe default every older extension gets.
 */
@Serializable
enum class VideoType {
    VIDEO,
    HLS,
    DASH,
}
