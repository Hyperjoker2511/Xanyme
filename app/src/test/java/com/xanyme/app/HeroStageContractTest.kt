package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.screens.HomeScreen
import com.xanyme.app.ui.screens.HomeStateCache
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 1.15.0 — the TV Home's stage contract for the Zangetsu
 * frame (this class replaces its 1.14.0 pack form on
 * hero-proof.yml's --tests line). The pack's three bands,
 * the HomeLayout engine and the root-backdrop hero channel
 * (HomeBackdropState) are GONE; the hero's identity is now
 * observed where the viewer sees it — the hero title text
 * on screen (the 44u node, told apart from the 14u poster
 * captions by its height).
 *
 * Pins:
 *  - the hero starts on TOP AIRING's first show (C-B9's
 *    list), never on Trending's and never on a Continue
 *    Watching show;
 *  - Next / Prev walk the hero list and wrap; manual steps
 *    change the hero immediately;
 *  - Play fires the tree's play claim (onPlay with episode
 *    1); More Info opens Details;
 *  - auto-rotation advances the hero after ~9 s while
 *    focus rests in the hero (the landing state);
 *  - the switch pill's Source Catalogue segment swaps hero+rows for
 *    the Sources surface IN PLACE (Play leaves the screen,
 *    the Sources header arrives) and Anime brings it back;
 *  - Continue Watching paints from the local Room join on
 *    frame one, while the network lists are still pending;
 *  - SOURCE: the frame's shape in HomeScreen.kt — floating
 *    switch pill (TvHomeHeader), no pack bands, no engine,
 *    no backdrop publish, no 8 s advance; rows in the
 *    1.17.0 order (Home v2 spec §1).
 *  - 1.16.0 SOURCE pins: the D2 window basis (no
 *    content-box hero fraction), the TvHeroStage swap, and
 *    the Part A2 centring clamp + Part B modifiers present.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroStageContractTest {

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

    private lateinit var db: AppDatabase

    private fun media(id: Int, title: String) = Media(
        id = id,
        title = MediaTitle(english = title),
        description = "A description.",
        coverImage = CoverImage(large = "fake://cover$id", extraLarge = "fake://cover$id"),
        bannerImage = "fake://banner$id",
        averageScore = 74,
        genres = listOf("Adventure", "Comedy", "Fantasy"),
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    private val airingFixture = listOf(
        media(7, "Airing Alpha Show"),
        media(8, "Airing Bravo Show"),
        media(9, "Airing Charlie Show"),
        media(10, "Airing Delta Show"),
        media(11, "Airing Echo Show"),
        media(12, "Airing Foxtrot Show")
    )
    private val trendingFixture = listOf(
        media(1, "Trending Alpha Show"),
        media(2, "Trending Bravo Show"),
        media(3, "Trending Charlie Show")
    )
    private val seasonFixture = listOf(media(20, "Season Alpha Show"), media(21, "Season Bravo Show"))

    @Before
    fun setUp() {
        HomeStateCache.clear()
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
            db.library().upsert(
                LibraryEntry(mediaId = 2, title = "Trending Bravo Show", coverUrl = "fake://cover2", status = "WATCHING", totalEpisodes = 12, lastWatched = 2_000)
            )
        }
    }

    @After
    fun tearDown() {
        HomeStateCache.clear()
        TvFocusMemory.lastDetailsId = null
        TvFocusMemory.homeReturnId = null
        // In-memory db left to the sandbox: closing
        // it races Home's flow collectors still active
        // at teardown (connection-pool-closed flake).
    }

    private fun settle() {
        composeRule.waitForIdle()
        repeat(3) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
    }

    @androidx.compose.runtime.Composable
    private fun ProductionHome(
        onPlay: (Int, Int) -> Unit = { _, _ -> },
        onOpenDetails: (Int) -> Unit = {},
        hangLoads: Boolean = false
    ) {
        val gate = CompletableDeferred<List<Media>>()
        Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
            HomeScreen(
                isTv = true,
                db = db,
                onOpenDetails = onOpenDetails,
                onPlay = onPlay,
                onOpenDiagnostics = {},
                loadTrending = { if (hangLoads) gate.await() else trendingFixture },
                loadTopAiring = { if (hangLoads) gate.await() else airingFixture },
                loadPopularSeason = { if (hangLoads) gate.await() else seasonFixture },
                // 1.17.0: the new row seams stay hermetic —
                // empty lists (the rows simply don't render).
                loadUpcoming = { emptyList() },
                loadRecommendations = { emptyList() },
                loadGenre = { emptyList() },
                loadMediaById = { id ->
                    (airingFixture + trendingFixture + seasonFixture).firstOrNull { it.id == id }
                }
            )
        }
    }

    /** The hero title node for [title]: the text node whose
     *  height is the 44u title's (a poster caption at 14u is
     *  ~36px at xhdpi; one hero line is ~88px at 1.0 line
     *  height, ~103px in the themed line box). */
    private fun heroTitleExists(title: String): Boolean =
        composeRule.onAllNodesWithText(title).fetchSemanticsNodes()
            .any { it.size.height > 80 }

    private fun awaitHero(title: String) {
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty() &&
                heroTitleExists(title)
        }
        settle()
    }

    @Test
    fun heroStartsOnTopAiring_neverTrending_neverContinueWatching() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome() }
        }
        awaitHero(airingFixture[0].title!!.english!!)
        // Trending's first show is a poster caption only —
        // never the hero title.
        assertFalse(
            "Trending's first show must not be the hero",
            heroTitleExists(trendingFixture[0].title!!.english!!)
        )
        assertFalse(
            "the Continue Watching show must not be the hero",
            heroTitleExists(trendingFixture[1].title!!.english!!) &&
                !airingFixture.any { it.id == 2 }
        )
    }

    @Test
    fun nextAndPrevWalkTheHeroListAndWrap() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome() }
        }
        awaitHero(airingFixture[0].title!!.english!!)
        // 1.17.0: Prev/Next are round icon-only glass buttons
        // (design v2) — addressed by their content
        // descriptions, which carry the old labels' names.
        composeRule.onNodeWithContentDescription("Next").performClick()
        awaitHero(airingFixture[1].title!!.english!!)
        composeRule.onNodeWithContentDescription("Next").performClick()
        awaitHero(airingFixture[2].title!!.english!!)
        composeRule.onNodeWithContentDescription("Prev").performClick()
        awaitHero(airingFixture[1].title!!.english!!)
        composeRule.onNodeWithContentDescription("Prev").performClick()
        awaitHero(airingFixture[0].title!!.english!!)
        // Wrap: Prev on the first show lands on the last.
        composeRule.onNodeWithContentDescription("Prev").performClick()
        awaitHero(airingFixture[5].title!!.english!!)
    }

    @Test
    fun playFiresThePlayClaimAndMoreInfoOpensDetails() {
        val played = AtomicReference<Pair<Int, Int>?>(null)
        val detailed = AtomicInteger(-1)
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                ProductionHome(
                    onPlay = { id, ep -> played.set(id to ep) },
                    onOpenDetails = { detailed.set(it) }
                )
            }
        }
        awaitHero(airingFixture[0].title!!.english!!)
        composeRule.onNodeWithText("Play").performClick()
        settle()
        assertEquals(airingFixture[0].id to 1, played.get())
        composeRule.onNodeWithText("More Info").performClick()
        settle()
        assertEquals(airingFixture[0].id, detailed.get())
    }

    @Test
    fun autoRotationAdvancesAfterNineSecondsAtRest() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome() }
        }
        awaitHero(airingFixture[0].title!!.english!!)
        // Focus rests in the hero on landing (Play's claim),
        // so the 9 s clock runs. Driven by waitUntil polling:
        // its repeated idling advances the shadow scheduler
        // to the next due task — the driver every other
        // time-based gate in this suite uses. (An explicit
        // idleFor(1s) loop never fired the effect's delay in
        // this environment — two CI rounds, 2026-12-09.)
        val advanced = runCatching {
            composeRule.waitUntil(35_000) {
                heroTitleExists(airingFixture[1].title!!.english!!)
            }
            true
        }.getOrDefault(false)
        assertTrue("the hero must auto-advance after ~9 s at rest", advanced)
    }

    @Test
    fun homeHasNoAnimeSourcePill() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome() }
        }
        awaitHero(airingFixture[0].title!!.english!!)
        // 1.22.11 (row 100): the Anime/Source pill is gone —
        // Sources is a TV rail door to its own route, Home
        // always opens as Home.
        assertTrue(
            composeRule.onAllNodesWithText("Source Catalogue")
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithText("Play").assertExists()
    }

    @Test
    fun continueWatchingPaintsFromTheLocalJoinWhileListsHang() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome(hangLoads = true) }
        }
        // Frame one paints local data immediately: the CW
        // section and the local show's card title are on
        // screen while every network list is still pending.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Continue Watching")
                .fetchSemanticsNodes().isNotEmpty()
        }
        settle()
        composeRule.onNodeWithText("Continue Watching").assertIsDisplayed()
        assertTrue(
            "the local CW show's title must be composed from the Room join",
            composeRule.onAllNodesWithText("Trending Bravo Show")
                .fetchSemanticsNodes().isNotEmpty()
        )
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
    fun homeScreenSource_carriesTheNewFrameShape() {
        val home = sourceOf("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        // 1.22.11: no switch pill, no in-place Sources tab.
        assertFalse(home.contains("private fun TvHomeHeader("))
        assertFalse(home.contains("SourcesScreen("))
        assertFalse(home.contains("\"Source Catalogue\""))
        // The pack machinery is gone from Home.
        assertFalse("no pack nav in Home", home.contains("TvNavBar("))
        assertFalse("no layout engine in Home", home.contains("HomeLayout.compute"))
        assertFalse("no 8 s pack advance", home.contains("delay(8_000)"))
        // Home no longer publishes a hero to a root backdrop.
        assertFalse(
            "Home must not publish to HomeBackdropState",
            home.contains("HomeBackdropState.media =")
        )
        // The one rotation rule: 9 s through the spec constant.
        assertTrue(home.contains("heroAutoAdvanceMs"))
        // 1.16.0 (brief D2 + Part B): the hero's height comes
        // from the WINDOW (LocalTvWindow through the spec's
        // pure function) — the content-box fraction is gone
        // from BOTH hero-height sites (screen + loading face).
        // 1.17.1 (Defect 1): the basis was the SAFE FRAME —
        // 1.17.2 reverts that: the frame basis shrank the
        // hero to 57.6% of the screen (the owner's "small,
        // cluttered" verdict), so the height is 780/1080 of
        // the WINDOW again at both sites; the frame bounds
        // the hero's CONTENT only.
        // 1.17.3: the hero's height is a fraction of the
        // window measured at Home's OWN root — the bounded
        // fillMaxSize BoxWithConstraints in TvHomeScreen
        // (and TvHomeLoading), captured before the scrolling
        // column exists. Not a provided window value (the
        // 1.16.0–1.17.2 read), never the safe frame. The
        // research verdict (2026-12-09): a fraction of the
        // measured window is the only density-immune basis,
        // and a fraction handed through a scrolling parent
        // (infinite maxHeight) silently no-ops — the height
        // is captured at the root and applied explicitly.
        assertTrue(home.contains("maxHeight * TvHomeSpec.HERO_HEIGHT_FRACTION"))
        assertFalse(
            "the hero must not read a provided window value (1.17.3)",
            home.contains("TvHomeSpec.heroHeightDp(LocalTvWindow.current.heightDp)")
        )
        assertFalse(
            "the frame must not size the hero (1.17.1's small-hero defect)",
            home.contains("TvHomeSpec.heroHeightDp(safeFrame.heightDp)") ||
                home.contains("TvHomeSpec.heroHeightDp(LocalTvSafeFrame.current.heightDp)")
        )
        // The hero swaps through TvHeroStage, and rows
        // keep the stable roads: platform spec
        // re-provided, onFocused centring through
        // motionScrollToItem with the end clamp.
        assertTrue(home.contains("TvHeroStage("))
        assertTrue(home.contains("platformBringIntoViewSpec"))
        assertTrue(
            "both rows centre through motionScrollToItem",
            Regex("rowState\\.motionScrollToItem\\(")
                .findAll(home).count() >= 2
        )
        assertFalse(home.contains("centreFocusedRowItem"))
        assertTrue(home.contains(".tvHeroDot(active = i == index)"))
        assertTrue(home.contains("Modifier.tvImageReveal(loaded)"))
        // Per-item replay key: a recycled slot for a new
        // title replays, the same title does not.
        assertTrue(
            home.contains(
                ".tvEnterStagger(index, \"\$replayKey:\${media.id}\")"
            )
        )
        // Rows in the 1.17.0 order (Home v2 spec §1): the CW
        // item is emitted first, then the orderedRows loop
        // renders its list in definition order — Upcoming →
        // Action → Popular → Recommend → Top Airing →
        // Trending → the remaining genre rows. 1.17.1: the
        // row keys are the staged loader's pending keys
        // (HomeLoads), so the pin follows the new constructs
        // — the ORDER property is unchanged. The pin measures
        // the two constructs separately: CW's item before the
        // loop, and the key order inside the orderedRows
        // definition (a single textual sweep across both
        // would compare the definition against the CW call
        // site, which says nothing about render order).
        val tvStart = home.indexOf("private fun TvHomeScreen(")
        val region = home.substring(tvStart)
        val cwItem = region.indexOf("item(key = \"row-cw\")")
        val rowLoop = region.indexOf("for ((key, title, items) in shownRows)")
        // Row order is measured inside the orderedRows
        // definition only (genre keys appear earlier in
        // the loader's wanted-rows set).
        val defStart = region.indexOf("val orderedRows")
        val def = region.substring(
            defStart, region.indexOf("val shownRows", defStart)
        )
        val upcoming = def.indexOf("HomeLoads.KEY_UPCOMING, \"Upcoming\"")
        val action = def.indexOf("HomeLoads.genreRowKey(HOME_GENRES[0])")
        val popular = def.indexOf("\"Popular\"")
        val recommend = def.indexOf("HomeLoads.KEY_RECOMMEND, \"Recommend\"")
        val airing = def.indexOf("\"Top Airing\"")
        val trending = def.indexOf("\"Trending\"")
        val restGenres = def.indexOf("HOME_GENRES.drop(1)")
        assertTrue(
            "all rows present",
            cwItem >= 0 && rowLoop >= 0 && upcoming >= 0 && action >= 0 && popular >= 0 &&
                recommend >= 0 && airing >= 0 && trending >= 0 && restGenres >= 0
        )
        assertTrue(
            "row order is CW, Upcoming, Action, Popular, Recommend, Top Airing, Trending, rest genres",
            cwItem >= 0 && rowLoop > cwItem &&
                upcoming < action && action < popular &&
                popular < recommend && recommend < airing && airing < trending &&
                trending < restGenres
        )
        // The new AniList seams feed the rows (1.17.0).
        assertTrue(home.contains("AniListApi.upcomingDetailed(1, 12)"))
        assertTrue(home.contains("AniListApi.recommendationsDetailed(12)"))
        assertTrue(home.contains("AniListApi.byGenreDetailed(g, 1, 12)"))
    }
}
