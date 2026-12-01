package eu.kanade.tachiyomi.torrentutils.model

/**
 * Host copy of the Aniyomi source-api torrent models (1.1.5): three
 * torrent extensions in the Yuzono catalogue link against these
 * classes, which no extension bundles. Behaviour copy of the
 * published source-api, verbatim.
 */
data class TorrentInfo(
    val title: String,
    val files: List<TorrentFile>,
    val hash: String,
    val size: Long,
    val trackers: List<String> = emptyList(),
) {
    fun setTrackers(trackers: List<String>): TorrentInfo {
        return TorrentInfo(title, files, hash, size, trackers)
    }
}

class DeadTorrentException : Exception()
