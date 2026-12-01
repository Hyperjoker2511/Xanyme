package eu.kanade.tachiyomi.torrentutils

import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.get
import eu.kanade.tachiyomi.torrentutils.internal.ParsedTorrent
import eu.kanade.tachiyomi.torrentutils.internal.TorrentParse
import eu.kanade.tachiyomi.torrentutils.model.DeadTorrentException
import eu.kanade.tachiyomi.torrentutils.model.TorrentFile
import eu.kanade.tachiyomi.torrentutils.model.TorrentInfo
import kotlinx.coroutines.runBlocking
import uy.kohesive.injekt.injectLazy

/**
 * Host copy of the Aniyomi source-api TorrentUtils (1.1.5).
 *
 * The .torrent-file path is upstream's: download the file and parse
 * its details locally (bencode), no server involved.
 *
 * The magnet path differs by necessity: upstream hands the magnet
 * to its bundled TorrServer, and Xanyme runs no torrent server, so
 * a magnet lookup fails with [DeadTorrentException] — the same
 * outcome Aniyomi produces for a torrent that cannot be served.
 * Torrent streaming itself is not part of Xanyme.
 */
object TorrentUtils {
    private val network: NetworkHelper by injectLazy()

    suspend fun getTorrentInfo(
        url: String,
        title: String,
    ): TorrentInfo {
        val torrent: ParsedTorrent = if (url.startsWith("magnet")) {
            // Magnet links need a torrent server to retrieve their
            // information; Xanyme runs none (see class doc).
            throw DeadTorrentException()
        } else {
            // For torrent files we can parse the information out of
            // the file itself without starting a torrent server.
            network.client.get(url).use { response ->
                TorrentParse.parseTorrentDetailsFromTorrentFileContent(response.body.byteStream())
            }
        }
        return torrentToTorrentInfo(torrent, title)
    }

    // A suspend function has a different signature in the JVM than a
    // regular function (an additional Continuation parameter is
    // added by the Kotlin compiler). We add another overload of
    // getTorrentInfo that is not a suspend function so that
    // extensions targeting other forks where getTorrentInfo was not
    // a suspend function can still work. (Upstream's shim, verbatim.)
    @Deprecated(
        message = "This overload of getTorrentInfo exists only for binary compatibility with extensions targeting" +
            " other forks where getTorrentInfo was not a suspend function",
        level = DeprecationLevel.HIDDEN,
    )
    @JvmName("getTorrentInfo")
    fun blockingShimForGetTorrentInfo(
        url: String,
        title: String,
    ): TorrentInfo {
        return runBlocking {
            getTorrentInfo(url, title)
        }
    }

    private fun torrentToTorrentInfo(torrent: ParsedTorrent, overrideTitle: String?): TorrentInfo {
        return TorrentInfo(
            overrideTitle ?: torrent.title,
            torrent.fileStats?.map { file ->
                TorrentFile(file.path, file.id ?: 0, file.length, torrent.hash!!, torrent.trackers ?: emptyList())
            } ?: emptyList(),
            torrent.hash!!,
            torrent.torrentSize ?: -1,
            torrent.trackers ?: emptyList(),
        )
    }
}
