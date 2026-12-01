package com.xanyme.app

import androidx.test.core.app.ApplicationProvider
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.Hoster.Companion.toHosterList
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.network.NetworkHelper
import com.xanyme.app.data.ExtensionBridge
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Replay proof for the 123Anime scheme failure (owner's photos of
 * 1.1.6 AND 1.1.7: "Loading videos from 123Anime —
 * IllegalArgumentException: Expected URL scheme 'http' or 'https'
 * but no scheme was found for ", thrown while the EPISODE LIST
 * from the same source loaded fine).
 *
 * Traced 2026-12-01 from the CURRENT published 123Anime extension
 * (yuzono repo, aniyomi-en.onetwothreeanime-v14.5.apk, byte-identical
 * to the audited sample): its getHosterList shim runs its
 * episode-style video fetch and wraps the result with
 * [Hoster.toHosterList] — ONE hoster whose hosterUrl is "" BY
 * DESIGN and whose videoList carries the videos. The host bridge
 * ignored the carried list and called getVideoList(hoster); the
 * 123Anime source does not implement that overload, so the host's
 * own AnimeHttpSource.getVideoList(hoster) built
 * Request.Builder().url("") — OkHttp throws the owner's exact
 * exception (reproduced character-for-character against the real
 * okhttp-jvm 5.4.0 jar: the message ends after "for " because the
 * offending string is EMPTY, which is also why the error looked
 * "clipped" in the photos).
 *
 * These tests pin the fixed contract:
 *  1. a hoster carrying videos is answered from the carried list,
 *     never fetched by its (empty) URL;
 *  2. when a hoster IS fetched, scheme-less hoster URLs are
 *     absolutized against the source's baseUrl before OkHttp sees
 *     them (the choke point every host-built request goes through);
 *  3. end to end through the bridge: an old-style source whose
 *     getHosterList returns the NO_HOSTER_LIST hoster yields its
 *     videos — the exact path that died on the box.
 *
 * On the pre-1.1.8 host, tests 1 and 3 throw the scheme exception
 * and test 2 throws it for the scheme-less shapes — that failure
 * is the BEFORE evidence; this file ships ahead of the fix.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class VideoFetchContractTest {

    /**
     * A minimal old-style source in the 123Anime shape: its
     * getHosterList returns the single NO_HOSTER_LIST hoster
     * carrying the episode's videos. Every request/parse member
     * is a trap — none of them may be reached by the video path
     * under test.
     */
    private class FakeOldStyleSource : AnimeHttpSource() {
        override val name: String = "FakeOldStyle"
        override val lang: String = "en"
        override val supportsLatest: Boolean = true
        override val baseUrl: String = "https://123animehub.cc"

        override suspend fun getHosterList(episode: SEpisode): List<Hoster> =
            listOf(Video(videoUrl = "https://cdn.example.com/v.mp4", videoTitle = "720p"))
                .toHosterList()

        /** Exposes the host's protected request builder. */
        fun videoRequestFor(hoster: Hoster): Request = videoListRequest(hoster)

        override fun popularAnimeRequest(page: Int): Request = error("not used")
        override fun popularAnimeParse(response: Response): AnimesPage = error("not used")
        override fun searchAnimeRequest(page: Int, query: String, filters: AnimeFilterList): Request =
            error("not used")
        override fun searchAnimeParse(response: Response): AnimesPage = error("not used")
        override fun latestUpdatesRequest(page: Int): Request = error("not used")
        override fun latestUpdatesParse(response: Response): AnimesPage = error("not used")
        override fun animeDetailsParse(response: Response): SAnime = error("not used")
        override fun episodeListParse(response: Response): List<SEpisode> = error("not used")
        override fun seasonListParse(response: Response): List<SAnime> = error("not used")
        override fun hosterListParse(response: Response): List<Hoster> = error("not used")
    }

    @Before
    fun setUp() {
        NetworkHelper.init(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun carriedVideos_areReturnedNotFetched() = runBlocking {
        val source = FakeOldStyleSource()
        val hoster = Hoster(
            hosterUrl = "",
            hosterName = Hoster.NO_HOSTER_LIST,
            videoList = listOf(Video(videoUrl = "https://cdn.example.com/v.mp4"))
        )
        val out = source.getVideoList(hoster)
        assertEquals(listOf("https://cdn.example.com/v.mp4"), out.map { it.videoUrl })
    }

    @Test
    fun schemeLessHosterUrls_buildAbsoluteRequests() {
        val source = FakeOldStyleSource()
        val protocolRelative = source.videoRequestFor(Hoster(hosterUrl = "//cdn.example.com/e/abc"))
        assertEquals("https://cdn.example.com/e/abc", protocolRelative.url.toString())
        val rootRelative = source.videoRequestFor(Hoster(hosterUrl = "/embed/abc"))
        assertEquals("https://123animehub.cc/embed/abc", rootRelative.url.toString())
        val absolute = source.videoRequestFor(Hoster(hosterUrl = "https://123animehub.cc/embed/abc"))
        assertEquals("https://123animehub.cc/embed/abc", absolute.url.toString())
    }

    @Test
    fun bridge_returnsCarriedVideosFromOldStyleSource() = runBlocking {
        val source = FakeOldStyleSource()
        val episode = SEpisode.create().apply {
            url = "/watch/fake-episode"
            episode_number = 1f
        }
        val out = ExtensionBridge.videos(source, episode)
        assertEquals(listOf("https://cdn.example.com/v.mp4"), out.map { it.videoUrl })
    }
}
