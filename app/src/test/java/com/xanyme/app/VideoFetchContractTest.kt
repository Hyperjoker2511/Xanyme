package com.xanyme.app

import androidx.test.core.app.ApplicationProvider
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.Hoster.Companion.toHosterList
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.network.NetworkHelper
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.ManualPickState
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    /**
     * Universal server contract (deep REA 2026-12-31):
     * ready videos are not resolved again, resolve
     * answering nothing keeps a usable link, opaque
     * server addresses reach the extension verbatim,
     * an empty carried list is an answer (never a
     * fetch), lazy servers wait pending until picked,
     * source headers fill only a headerless video,
     * and every stated sound/subtitle survives in
     * source order (first track = source default).
     */
    private class FakeUniversalSource(
        override val name: String,
        private val hosters: List<Hoster>,
        private val onGetVideoList: (Hoster) -> List<Video> =
            { error("getVideoList must not be called") },
        private val onResolve: (Video) -> Video? =
            { it }
    ) : AnimeHttpSource() {
        override val lang: String = "en"
        override val supportsLatest: Boolean = true
        override val baseUrl: String = "https://site.example.com"
        val fetchedHosterUrls = mutableListOf<String>()
        var resolveCalls = 0

        override fun headersBuilder(): Headers.Builder =
            Headers.Builder()
                .add("Referer", "https://site.example.com/")
                .add("User-Agent", "FakeSource/1.0")

        override suspend fun getHosterList(
            episode: SEpisode
        ): List<Hoster> = hosters

        override suspend fun getVideoList(
            hoster: Hoster
        ): List<Video> {
            fetchedHosterUrls += hoster.hosterUrl
            return onGetVideoList(hoster)
        }

        override suspend fun resolveVideo(
            video: Video
        ): Video? {
            resolveCalls++
            return onResolve(video)
        }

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

    private fun episode(url: String): SEpisode =
        SEpisode.create().apply {
            this.url = url
            episode_number = 1f
        }

    @Test
    fun initializedVideo_isNotResolvedAgain_andKeepsSourceOrderAndHeadersFallback() =
        runBlocking {
            val source = FakeUniversalSource(
                name = "FakeInitialized",
                hosters = listOf(
                    Hoster(
                        hosterUrl = "https://site.example.com/embed/1",
                        hosterName = "Ready",
                        videoList = listOf(
                            Video(
                                videoUrl = "https://cdn.example.com/v.mp4",
                                videoTitle = "720p",
                                initialized = true,
                                subtitleTracks = listOf(
                                    Track("https://cdn.example.com/ja.vtt", "Japanese"),
                                    Track("https://cdn.example.com/en.vtt", "English")
                                ),
                                audioTracks = listOf(
                                    Track("", "Placeholder"),
                                    Track("https://cdn.example.com/ja.m4a", "Japanese"),
                                    Track("blob:opaque-audio", "Hindi")
                                )
                            )
                        )
                    )
                ),
                onResolve = { error("initialized video resolved again") }
            )
            val out = ExtensionBridge.videos(
                source, episode("/watch/initialized")
            )
            assertEquals(1, out.size)
            assertEquals(0, source.resolveCalls)
            // Source default first, never re-sorted.
            assertEquals(
                listOf("Japanese", "English"),
                out[0].subtitleTracks.map { it.lang }
            )
            // Every real sound kept, in source order,
            // even one no door can rewrite.
            assertEquals(
                listOf("Japanese", "Hindi"),
                out[0].audioTracks.map { it.lang }
            )
            assertEquals(
                "blob:opaque-audio", out[0].audioTracks[1].url
            )
            // Headerless video gains the source headers.
            assertEquals(
                "https://site.example.com/",
                out[0].headers?.get("Referer")
            )
        }

    @Test
    fun statedVideoHeaders_areNeverReplacedBySourceHeaders() =
        runBlocking {
            val source = FakeUniversalSource(
                name = "FakeStatedHeaders",
                hosters = listOf(
                    Hoster(
                        hosterUrl = "https://site.example.com/embed/2",
                        hosterName = "Ready",
                        videoList = listOf(
                            Video(
                                videoUrl = "https://cdn.example.com/v.mp4",
                                videoTitle = "720p",
                                initialized = true,
                                headers = Headers.headersOf(
                                    "Referer",
                                    "https://megaplay.example.com/"
                                )
                            )
                        )
                    )
                )
            )
            val out = ExtensionBridge.videos(
                source, episode("/watch/stated-headers")
            )
            assertEquals(
                "https://megaplay.example.com/",
                out[0].headers?.get("Referer")
            )
        }

    @Test
    fun resolveAnsweringNothing_keepsUsableOriginalLink() =
        runBlocking {
            val source = FakeUniversalSource(
                name = "FakeResolveNull",
                hosters = listOf(
                    Hoster(
                        hosterUrl = "https://site.example.com/embed/3",
                        hosterName = "Server",
                        videoList = listOf(
                            Video(
                                videoUrl = "https://cdn.example.com/original.mp4",
                                videoTitle = "720p"
                            )
                        )
                    )
                ),
                onResolve = { null }
            )
            val out = ExtensionBridge.videos(
                source, episode("/watch/resolve-null")
            )
            assertEquals(
                listOf("https://cdn.example.com/original.mp4"),
                out.map { it.videoUrl }
            )
        }

    @Test
    fun resolveMerge_keepsExtractionDefaultFirst_andAppendsNewTracks() =
        runBlocking {
            val source = FakeUniversalSource(
                name = "FakeResolveMerge",
                hosters = listOf(
                    Hoster(
                        hosterUrl = "https://site.example.com/embed/4",
                        hosterName = "Server",
                        videoList = listOf(
                            Video(
                                videoUrl = "https://cdn.example.com/v.mp4",
                                videoTitle = "720p",
                                subtitleTracks = listOf(
                                    Track("https://cdn.example.com/ja.vtt", "Japanese"),
                                    Track("https://cdn.example.com/en.vtt", "English")
                                ),
                                audioTracks = listOf(
                                    Track("https://cdn.example.com/ja.m4a", "Japanese")
                                )
                            )
                        )
                    )
                ),
                onResolve = { video ->
                    video.copy(
                        subtitleTracks = listOf(
                            Track("https://cdn.example.com/en.vtt", "English"),
                            Track("https://cdn.example.com/hi.vtt", "Hindi")
                        ),
                        audioTracks = listOf(
                            Track("https://cdn.example.com/hi.m4a", "Hindi")
                        )
                    )
                }
            )
            val out = ExtensionBridge.videos(
                source, episode("/watch/resolve-merge")
            )
            assertEquals(
                listOf("Japanese", "English", "Hindi"),
                out[0].subtitleTracks.map { it.lang }
            )
            assertEquals(
                listOf("Japanese", "Hindi"),
                out[0].audioTracks.map { it.lang }
            )
        }

    @Test
    fun opaqueHosterAddress_reachesExtensionVerbatim() =
        runBlocking {
            val source = FakeUniversalSource(
                name = "FakeOpaque",
                hosters = listOf(
                    Hoster(
                        hosterUrl = "blob:opaque-server-id-123",
                        hosterName = "Opaque"
                    )
                ),
                onGetVideoList = {
                    listOf(
                        Video(
                            videoUrl = "https://cdn.example.com/opaque.mp4",
                            videoTitle = "720p",
                            initialized = true
                        )
                    )
                }
            )
            val out = ExtensionBridge.videos(
                source, episode("/watch/opaque")
            )
            assertEquals(
                listOf("blob:opaque-server-id-123"),
                source.fetchedHosterUrls
            )
            assertEquals(
                listOf("https://cdn.example.com/opaque.mp4"),
                out.map { it.videoUrl }
            )
        }

    @Test
    fun emptyCarriedList_isAnAnswer_neverFetched() =
        runBlocking {
            val source = FakeUniversalSource(
                name = "FakeEmptyCarried",
                hosters = listOf(
                    Hoster(
                        hosterUrl = "https://site.example.com/embed/empty",
                        hosterName = "Empty",
                        videoList = emptyList()
                    ),
                    Hoster(
                        hosterUrl = "https://site.example.com/embed/full",
                        hosterName = "Full",
                        videoList = listOf(
                            Video(
                                videoUrl = "https://cdn.example.com/full.mp4",
                                videoTitle = "720p",
                                initialized = true
                            )
                        )
                    )
                )
            )
            val out = ExtensionBridge.videos(
                source, episode("/watch/empty-carried")
            )
            assertTrue(source.fetchedHosterUrls.isEmpty())
            assertEquals(
                listOf("https://cdn.example.com/full.mp4"),
                out.map { it.videoUrl }
            )
        }

    @Test
    fun lazyServer_waitsPendingUntilPicked() = runBlocking {
        val source = FakeUniversalSource(
            name = "FakeLazy",
            hosters = listOf(
                Hoster(
                    hosterUrl = "https://site.example.com/embed/lazy",
                    hosterName = "LazyServer",
                    lazy = true
                ),
                Hoster(
                    hosterUrl = "https://site.example.com/embed/ready",
                    hosterName = "ReadyServer",
                    videoList = listOf(
                        Video(
                            videoUrl = "https://cdn.example.com/ready.mp4",
                            videoTitle = "720p",
                            initialized = true
                        )
                    )
                )
            ),
            onGetVideoList = {
                listOf(
                    Video(
                        videoUrl = "https://cdn.example.com/lazy.mp4",
                        videoTitle = "720p",
                        initialized = true
                    )
                )
            }
        )
        val ep = episode("/watch/lazy")
        val out = ExtensionBridge.videos(source, ep)
        assertEquals(
            listOf("https://cdn.example.com/ready.mp4"),
            out.map { it.videoUrl }
        )
        assertTrue(source.fetchedHosterUrls.isEmpty())
        // The hand pick force-loads the lazy server.
        val picked = ExtensionBridge.fetchPendingManual(
            source.id, ep.url, "LazyServer"
        )
        assertEquals(ManualPickState.PLAYABLE, picked.state)
        assertEquals(
            listOf("https://cdn.example.com/lazy.mp4"),
            picked.videos.map { it.videoUrl }
        )
        assertEquals(
            listOf("https://site.example.com/embed/lazy"),
            source.fetchedHosterUrls
        )
    }

    @Test
    fun failedWalk_publishesIdentity_andHandPickPlays() =
        runBlocking {
            // 1.23.20 owner shape: every server fails
            // the walk (AniAra never answers, OkCDN
            // fails once), nothing plays — then a hand
            // tap on OkCDN in the Server tab must play
            // it. Identity/rows must exist after the
            // FAILED walk, not only after a success.
            var okCdnCalls = 0
            val source = FakeUniversalSource(
                name = "FakeFailedWalk",
                hosters = listOf(
                    Hoster(
                        hosterUrl =
                            "https://site.example.com/embed/okcdn",
                        hosterName = "OkCDN"
                    ),
                    Hoster(
                        hosterUrl =
                            "https://site.example.com/embed/aniara",
                        hosterName = "AniAra"
                    )
                ),
                onGetVideoList = { hoster ->
                    if (hoster.hosterName == "OkCDN") {
                        okCdnCalls++
                        if (okCdnCalls <= 2) {
                            error("first try fails")
                        }
                        listOf(
                            Video(
                                videoUrl =
                                    "https://cdn.example.com/okcdn.mp4",
                                videoTitle = "720p",
                                initialized = true
                            )
                        )
                    } else {
                        error("never answers")
                    }
                }
            )
            val ep = episode("/watch/failed-walk")
            val failure = runCatching {
                ExtensionBridge.videos(source, ep)
            }.exceptionOrNull()
            assertTrue(failure != null)
            // Whose pending set this is, published by
            // the failed walk itself.
            assertEquals(
                "${source.id}|${ep.url}",
                ExtensionBridge.manualPendingIdentity
                    .value?.key
            )
            val rows = ExtensionBridge.pendingServerRows(
                source.id, ep.url
            )
            assertEquals(
                setOf("OkCDN", "AniAra"),
                rows.map { it.name }.toSet()
            )
            assertTrue(rows.all { it.failed })
            // The hand tap plays exactly that server.
            val picked = ExtensionBridge.fetchPendingManual(
                source.id, ep.url, "OkCDN"
            )
            assertEquals(
                ManualPickState.PLAYABLE, picked.state
            )
            assertEquals(
                listOf("https://cdn.example.com/okcdn.mp4"),
                picked.videos.map { it.videoUrl }
            )
            assertEquals(3, okCdnCalls)
        }

    @Test
    fun sameNameTwins_distinctRows_exactTapAndUnusable() =
        runBlocking {
            fun twin(type: String) = Hoster(
                hosterUrl = "https://site.example.com/embed/vid",
                hosterName = "Vid",
                internalData = "type=$type",
                lazy = true
            )
            val source = FakeUniversalSource(
                name = "FakeTwins",
                hosters = listOf(
                    Hoster(
                        hosterUrl =
                            "https://site.example.com/embed/ready",
                        hosterName = "Ready",
                        videoList = listOf(
                            Video(
                                videoUrl =
                                    "https://cdn.example.com/ready.mp4",
                                videoTitle = "720p",
                                initialized = true
                            )
                        )
                    ),
                    twin("sub"), twin("soft-sub"), twin("dub")
                ),
                onGetVideoList = { hoster ->
                    listOf(
                        Video(
                            videoUrl = "https://cdn.example.com/" +
                                hoster.internalData + ".mp4",
                            videoTitle = "720p",
                            initialized = true
                        )
                    )
                }
            )
            val ep = episode("/watch/twins")
            ExtensionBridge.videos(source, ep)
            val rows = ExtensionBridge.pendingServerRows(
                source.id, ep.url
            ).filter { it.rawHosterName == "Vid" }
            // Three twins differing only in opaque
            // internalData: three rows, three slots,
            // three original indices. Type is NOT
            // mined out of internalData (1.23.27), so
            // every row honestly states no type.
            assertEquals(3, rows.size)
            assertTrue(rows.all { it.type.isBlank() })
            assertEquals(
                3, rows.map { it.slotId }.toSet().size
            )
            assertEquals(
                setOf(1, 2, 3),
                rows.map { it.hosterIndex }.toSet()
            )
            // Unknown slot: typed STALE, nothing fetched.
            val stale = ExtensionBridge.fetchPendingManual(
                source.id, ep.url, "no-such-slot"
            )
            assertEquals(ManualPickState.STALE, stale.state)
            assertTrue(source.fetchedHosterUrls.isEmpty())
            // Exact tap extracts exactly the third
            // twin (the one whose opaque data the
            // extension reads as its dub road).
            val dubRow = rows.first { it.hosterIndex == 3 }
            val picked = ExtensionBridge.fetchPendingManual(
                source.id, ep.url, dubRow.slotId
            )
            assertEquals(ManualPickState.PLAYABLE, picked.state)
            assertEquals(dubRow.slotId, picked.slotId)
            assertEquals(
                listOf("https://cdn.example.com/type=dub.mp4"),
                picked.videos.map { it.videoUrl }
            )
            assertEquals(1, source.fetchedHosterUrls.size)
            // Conversion-empty: that exact slot marks
            // failed with the reason as its verdict.
            assertTrue(
                ExtensionBridge.noteManualPickUnusable(
                    source.id, ep.url, dubRow.slotId,
                    "Link couldn't be used"
                )
            )
            val after = ExtensionBridge.pendingServerRows(
                source.id, ep.url
            ).first { it.slotId == dubRow.slotId }
            assertTrue(after.failed)
            assertEquals(
                "Link couldn't be used",
                after.verdict.shortReason
            )
        }

    @Test
    fun statusError_skipsAuto_showsFailed_manualTapPlays_selectedLeads() =
        runBlocking {
            val alpha = Hoster(
                hosterUrl = "https://site.example.com/embed/alpha",
                hosterName = "Alpha",
                videoList = listOf(
                    Video(
                        videoUrl =
                            "https://cdn.example.com/alpha.mp4",
                        videoTitle = "720p",
                        initialized = true
                    )
                )
            )
            val beta = Hoster(
                hosterUrl = "https://site.example.com/embed/beta",
                hosterName = "Beta",
                videoList = listOf(
                    Video(
                        videoUrl =
                            "https://cdn.example.com/beta.mp4",
                        videoTitle = "720p",
                        initialized = true
                    )
                )
            ).apply { selected = true }
            val gamma = Hoster(
                hosterUrl = "https://site.example.com/embed/gamma",
                hosterName = "Gamma"
            ).apply { status = Hoster.State.ERROR }
            val source = FakeUniversalSource(
                name = "FakeStatusError",
                hosters = listOf(alpha, beta, gamma),
                onGetVideoList = {
                    listOf(
                        Video(
                            videoUrl =
                                "https://cdn.example.com/gamma.mp4",
                            videoTitle = "720p",
                            initialized = true
                        )
                    )
                }
            )
            val ep = episode("/watch/status-error")
            val out = ExtensionBridge.videos(source, ep)
            // Selected leads; ERROR never auto-extracted.
            assertEquals(
                "https://cdn.example.com/beta.mp4",
                out.first().videoUrl
            )
            assertTrue(source.fetchedHosterUrls.isEmpty())
            val gammaRow = ExtensionBridge
                .pendingServerRows(source.id, ep.url)
                .first { it.rawHosterName == "Gamma" }
            assertTrue(!gammaRow.failed) // 1.23.33 listing not FAILED
            assertEquals("Error", gammaRow.statusText)
            assertEquals(
                "Server reported an error",
                gammaRow.verdict.shortReason
            )
            // Hand tap may still retry it — and plays.
            val picked = ExtensionBridge.fetchPendingManual(
                source.id, ep.url, gammaRow.slotId
            )
            assertEquals(ManualPickState.PLAYABLE, picked.state)
            assertEquals(
                listOf("https://cdn.example.com/gamma.mp4"),
                picked.videos.map { it.videoUrl }
            )
        }

    @Test
    fun videoStatusError_neverRides_siblingPlays() =
        runBlocking {
            val bad = Video(
                videoUrl = "https://cdn.example.com/bad.mp4",
                videoTitle = "1080p",
                initialized = true
            ).apply { status = Video.State.ERROR }
            val source = FakeUniversalSource(
                name = "FakeVideoError",
                hosters = listOf(
                    Hoster(
                        hosterUrl =
                            "https://site.example.com/embed/1",
                        hosterName = "Ready",
                        videoList = listOf(
                            bad,
                            Video(
                                videoUrl =
                                    "https://cdn.example.com/good.mp4",
                                videoTitle = "720p",
                                initialized = true
                            )
                        )
                    )
                )
            )
            val out = ExtensionBridge.videos(
                source, episode("/watch/video-error")
            )
            assertEquals(
                listOf("https://cdn.example.com/good.mp4"),
                out.map { it.videoUrl }
            )
        }
}
