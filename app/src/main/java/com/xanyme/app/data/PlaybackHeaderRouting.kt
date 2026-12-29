package com.xanyme.app.data

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * Borrowed-subtitle header routing (1.22.67, Anistream play
 * diagnosis 2026-12-21).
 *
 * A Dub server with no subtitle files of its own borrows the
 * Sub server's files ([VideoLink.borrowedSubtitlesFrom]).
 * Those files may need the DONOR server's
 * Referer/Origin/User-Agent — but the playing stream must
 * always keep its OWN stated headers byte-exact. Stream hosts
 * are referer-strict (proved: Yuki segment 206 with its stated
 * megaplay.buzz referer, 403 with the site referer; Nero wants
 * animex.one). The old prepare merged donor Referer/Origin/UA
 * over the whole stream, so a borrowed-subtitle link fetched
 * its video with another server's identity and died.
 *
 * This factory splits the road per request URI: exact borrowed
 * subtitle file URLs ride the subtitle factory (donor identity
 * headers), everything else — master, variants, segments,
 * separate audio, embedded subtitle renditions — rides the
 * stream factory (the link's own headers, untouched).
 */

/** Headers for the stream itself: the link's own, never donor. */
internal fun streamHeadersFor(link: VideoLink): Map<String, String> =
    link.headers

/**
 * Headers for borrowed subtitle files: the link's own headers
 * with ONLY Referer/Origin/User-Agent taken from the donor
 * (case-insensitive replace, so no duplicate-name pair can ride
 * and win by map order). Own-file links (no donor headers)
 * return their own headers unchanged.
 */
internal fun subtitleHeadersFor(link: VideoLink): Map<String, String> {
    if (link.borrowedSubtitleHeaders.isEmpty()) return link.headers
    // Step 2 allowlist: Referer/Origin/UA/Accept/
    // Accept-Language only; cookies/auth never cross.
    // Donor values win, own allowlisted values fill gaps.
    val merged = LinkedHashMap<String, String>()
    // Recipient identity never rides beside donor identity;
    // recipient cookies/auth never ride at all.
    for ((name, value) in link.headers) {
        val lower = name.lowercase()
        if (lower in setOf(
                "referer", "origin", "user-agent",
                "cookie", "authorization"
            )
        ) continue
        merged[name] = value
    }
    for ((name, value) in
        StreamEngine.borrowedHeaders(link.borrowedSubtitleHeaders)) {
        merged.keys.firstOrNull { it.equals(name, true) }
            ?.let { merged.remove(it) }
        merged[name] = value
    }
    return merged
}

/** True only for an exact borrowed subtitle file URL. */
internal fun isBorrowedSubtitleUrl(
    uri: Uri,
    subtitleUrls: Collection<String>
): Boolean = uri.toString() in subtitleUrls

/**
 * Per-request routing between the stream factory and the
 * borrowed-subtitle factory. A fresh delegate is created per
 * open(), so transfer listeners and response headers always
 * belong to the request actually being served.
 */
@UnstableApi
internal class SubtitleHeaderRoutingFactory(
    private val streamFactory: DataSource.Factory,
    private val subtitleFactory: DataSource.Factory,
    private val subtitleUrls: Set<String>
) : DataSource.Factory {

    override fun createDataSource(): DataSource =
        RoutingDataSource(streamFactory, subtitleFactory, subtitleUrls)

    private class RoutingDataSource(
        private val streamFactory: DataSource.Factory,
        private val subtitleFactory: DataSource.Factory,
        private val subtitleUrls: Set<String>
    ) : DataSource {

        private val listeners = mutableListOf<TransferListener>()
        private var delegate: DataSource? = null

        override fun addTransferListener(
            transferListener: TransferListener
        ) {
            listeners += transferListener
            delegate?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val factory = if (
                isBorrowedSubtitleUrl(dataSpec.uri, subtitleUrls)
            ) {
                subtitleFactory
            } else {
                streamFactory
            }
            val created = factory.createDataSource()
            listeners.forEach { created.addTransferListener(it) }
            delegate = created
            return created.open(dataSpec)
        }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int
        ): Int = delegate?.read(buffer, offset, length)
            ?: throw IllegalStateException(
                "RoutingDataSource read before open"
            )

        override fun getUri(): Uri? = delegate?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            delegate?.responseHeaders ?: emptyMap()

        override fun close() {
            delegate?.close()
            delegate = null
        }
    }
}
