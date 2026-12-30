package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.screens.HomeScreen
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * GATE for the removal of the some-sources-down line from Home
 * (owner ruling, 2026-12-02: "We don't need sources check out
 * in home"). The health data behind it is NOT removed:
 * SourceTestStore / SourceHealth and their surfaces in
 * Sources and Diagnostics are untouched; only Home stops
 * composing the line. The all-sources-down BANNER (a
 * different state — every source down) stays on Home.
 *
 * 1.15.0 re-point: the composed half now runs against the
 * Zangetsu frame — the banner stands in the free-scroll
 * list below the hero box on the solid background (no root
 * backdrop, no HomeBackdropState channel; the wait is on
 * the hero's Play + the banner text themselves). The pins
 * are unchanged in strength:
 *  - SOURCE: HomeScreen.kt contains no call to the line's
 *    composable, no someSourcesDown state, and none of the
 *    line's wording — while the banner's wording stays.
 *  - COMPOSED: the production HomeScreen (TV, fixture
 *    loads) with every loaded source marked failed contains
 *    neither the line's count text nor its Diagnostics link
 *    text, DOES show the all-sources-down banner, and the
 *    banner's "Report a problem" door fires onOpenDiagnostics.
 *
 * CI WIRING: hero-proof.yml enumerates its test classes
 * explicitly — this class is on its --tests line.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HomeNoSourceLineContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private inner class NullInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val bmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.rgb(40, 90, 160))
            return coil.request.SuccessResult(
                drawable = android.graphics.drawable.BitmapDrawable(chain.request.context.resources, bmp),
                request = chain.request,
                dataSource = DataSource.MEMORY
            )
        }
    }

    // A loaded source that answers nothing: registered and
    // marked failed, so Home's all-sources-down state holds.
    private class FakeCatalogueSource : AnimeCatalogueSource {
        override val id: Long = 9001L
        override val name: String = "FakeSource"
        override val lang: String = "en"
        override val supportsLatest: Boolean = false
        override suspend fun getPopularAnime(page: Int): AnimesPage = AnimesPage(emptyList(), false)
        override suspend fun getSearchAnime(page: Int, query: String, filters: AnimeFilterList): AnimesPage =
            AnimesPage(emptyList(), false)
        override suspend fun getLatestUpdates(page: Int): AnimesPage = AnimesPage(emptyList(), false)
        override fun getFilterList(): AnimeFilterList = AnimeFilterList(emptyList())
        override suspend fun getAnimeDetails(anime: SAnime): SAnime = anime
        override suspend fun getEpisodeList(anime: SAnime): List<SEpisode> = emptyList()
        override suspend fun getSeasonList(anime: SAnime): List<SAnime> = emptyList()
        override suspend fun getHosterList(episode: SEpisode): List<Hoster> = emptyList()
        override suspend fun getVideoList(hoster: Hoster): List<Video> = emptyList()
    }

    private lateinit var db: AppDatabase
    private val fakeSource = FakeCatalogueSource()

    @Before
    fun setUp() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(NullInterceptor()) }
                .build()
        )
        TvFocusMemory.lastDetailsId = null
        TvFocusMemory.homeReturnId = null
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        runBlocking {
            db.progress().upsert(
                WatchProgress(key = "2:3", mediaId = 2, episode = 3, positionMs = 300_000, durationMs = 1_440_000, updatedAt = 2_000)
            )
            db.progress().upsert(
                WatchProgress(key = "3:5", mediaId = 3, episode = 5, positionMs = 600_000, durationMs = 1_440_000, updatedAt = 1_000)
            )
            db.library().upsert(
                LibraryEntry(mediaId = 2, title = "Reincarnated as a Sword Another Wish to Live a Carefree Life", coverUrl = "fake://cover2", status = "PLANNING", totalEpisodes = 12, lastWatched = 2_000)
            )
            db.library().upsert(
                LibraryEntry(mediaId = 3, title = "The Strongest Sage With the Weakest Crest Seeks a New Journey", coverUrl = "fake://cover3", status = "PLANNING", totalEpisodes = 12, lastWatched = 1_000)
            )
        }
    }

    @After
    fun tearDown() {
        LoadedExtensions.clear()
        SourceHealth.remove(fakeSource.id)
        TvFocusMemory.lastDetailsId = null
        TvFocusMemory.homeReturnId = null
        if (::db.isInitialized) db.close()
    }

    private fun sourceOf(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(File(dir, relative), File(dir, "app/$relative"))) {
                if (candidate.isFile) return candidate.readText()
            }
            dir = dir.parentFile
        }
        throw AssertionError("could not locate $relative from ${System.getProperty("user.dir")}")
    }

    @Test
    fun homeScreenSource_hasNoSomeSourcesDownLine() {
        val home = sourceOf("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        assertFalse(
            "Home must not compose the some-sources-down line (owner ruling 2026-12-02)",
            home.contains("SomeSourcesDownLine(")
        )
        assertFalse(
            "Home must not carry the line's partial-failure state",
            home.contains("val someSourcesDown")
        )
        assertFalse(
            "Home must not carry the line's wording",
            home.contains("couldn't check")
        )
        assertFalse(
            "Home must not carry the line's Diagnostics link text",
            home.contains("See what they said")
        )
        // The all-sources-down banner is a different state and STAYS.
        assertTrue(
            "the all-sources-down banner must remain on Home",
            home.contains("Your sources aren't answering right now")
        )
    }

    private fun media(id: Int, title: String) = Media(
        id = id,
        title = MediaTitle(english = title),
        description = "A description.",
        coverImage = CoverImage(large = "fake://cover$id", extraLarge = "fake://cover$id"),
        bannerImage = "fake://banner",
        averageScore = 74,
        genres = listOf("Adventure"),
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    private fun settle() {
        composeRule.waitForIdle()
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun homeColumn_composesNoSourceLine_bannerStandsAndItsDoorFires() {
        val hero = media(7, "Airing Alpha Show")
        val rowItems = listOf(
            media(2, "Reincarnated as a Sword Another Wish to Live a Carefree Life"),
            media(3, "The Strongest Sage With the Weakest Crest Seeks a New Journey"),
            media(8, "Airing Bravo Show")
        )
        val diagnosticsOpened = AtomicBoolean(false)
        LoadedExtensions.register(listOf(fakeSource), "com.test.fakesource")
        SourceHealth.set(fakeSource.id, SourceStatus.Failed("connection refused (test)"))
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
                    HomeScreen(
                        isTv = true,
                        db = db,
                        onOpenDetails = {},
                        onPlay = { _, _ -> },
                        onOpenDiagnostics = { diagnosticsOpened.set(true) },
                        loadTrending = { rowItems },
                        loadTopAiring = { listOf(hero) + rowItems },
                        loadPopularSeason = { rowItems },
                        // 1.17.0: the new row seams stay
                        // hermetic — empty lists.
                        loadUpcoming = { emptyList() },
                        loadRecommendations = { emptyList() },
                        loadGenre = { emptyList() },
                        loadMediaById = { id -> (listOf(hero) + rowItems).firstOrNull { it.id == id } }
                    )
                }
            }
        }
        // Wait until the hero is up and the banner is composed.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithText("Your sources aren't answering right now")
                    .fetchSemanticsNodes().isNotEmpty()
        }
        settle()
        // The removed line: neither its count text nor its
        // Diagnostics link text exists anywhere on Home.
        composeRule.onNodeWithText("2 sources couldn't check").assertDoesNotExist()
        composeRule.onNodeWithText("See what they said ›").assertDoesNotExist()
        // The all-sources-down banner IS the source-health
        // surface on Home now: present, and its Diagnostics
        // door opens Diagnostics.
        composeRule.onNodeWithText("Your sources aren't answering right now").assertIsDisplayed()
        composeRule.onNodeWithText("Report a problem").performClick()
        settle()
        assertTrue(
            "clicking the banner's Report a problem must fire onOpenDiagnostics",
            diagnosticsOpened.get()
        )
    }
}
