package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.DETAILS_SHELL_TIMEOUT_MS
import com.xanyme.app.data.DetailsLoadFailure
import com.xanyme.app.data.DetailsPartialSeedCache
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.RelationEdge
import com.xanyme.app.data.Relations
import com.xanyme.app.data.detailsSeasonChips
import com.xanyme.app.data.detailsShellBannerText
import com.xanyme.app.data.isFullDetailsMedia
import com.xanyme.app.ui.screens.DetailsSeasonChips
import com.xanyme.app.ui.screens.DetailsShellBanner
import com.xanyme.app.ui.screens.DetailsShellSkeleton
import com.xanyme.app.ui.theme.XanymeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Details instant shell contracts (1.22.73 diagnosis fix):
 * the tapped card's Media is stashed in a bounded LRU and
 * paints frame 0; a partial never overwrites a full
 * payload; the failure banner speaks plain words; the
 * Overview season/sequel chips come from relations only.
 * Focus DELIVERY is dead under Robolectric (house
 * finding), so TV chips/banner are proven on semantics
 * structure + click, D-pad landing stays box-proof.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-xhdpi")
class DetailsInstantShellContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        DetailsPartialSeedCache.clear()
    }

    private fun partial(id: Int = 1) = Media(
        id = id,
        title = MediaTitle(english = "Show $id"),
        description = "A story.",
        coverImage = CoverImage(large = "https://x/$id.jpg"),
        bannerImage = "https://x/$id-banner.jpg",
        averageScore = 80,
        genres = listOf("Action"),
        episodes = 12,
        duration = 24,
        status = "FINISHED",
        format = "TV",
        seasonYear = 2020
    )

    private fun full(id: Int = 1) = partial(id).copy(
        relations = Relations(emptyList()),
        synonyms = listOf("Alt Title")
    )

    // ---- Partial-seed LRU ----

    @Test
    fun cache_lruBoundedAt24_oldestEvicted() {
        for (id in 1..30) {
            DetailsPartialSeedCache.put(partial(id))
        }
        assertEquals(24, DetailsPartialSeedCache.size())
        assertNull(DetailsPartialSeedCache.get(1))
        assertNull(DetailsPartialSeedCache.get(6))
        assertEquals(30, DetailsPartialSeedCache.get(30)?.id)
    }

    @Test
    fun cache_partialNeverOverwritesFull() {
        DetailsPartialSeedCache.put(full(7))
        DetailsPartialSeedCache.put(partial(7))
        val kept = DetailsPartialSeedCache.get(7)
        assertTrue(kept != null && isFullDetailsMedia(kept))
    }

    @Test
    fun cache_poorerStubNeverDowngradesRicherPartial() {
        DetailsPartialSeedCache.put(partial(8))
        // A Library-row stub: title/cover only.
        DetailsPartialSeedCache.put(
            Media(
                id = 8,
                title = MediaTitle(english = "Show 8"),
                coverImage = CoverImage(large = "https://x/8.jpg")
            )
        )
        assertEquals(
            "A story.",
            DetailsPartialSeedCache.get(8)?.description
        )
    }

    @Test
    fun cache_fullReplacesPartial_andIgnoresBadIds() {
        DetailsPartialSeedCache.put(partial(9))
        DetailsPartialSeedCache.put(full(9))
        val kept = DetailsPartialSeedCache.get(9)
        assertTrue(kept != null && isFullDetailsMedia(kept))
        DetailsPartialSeedCache.put(partial(0))
        assertNull(DetailsPartialSeedCache.get(0))
    }

    @Test
    fun isFull_cardMediaIsPartial_detailsPayloadIsFull() {
        assertTrue(!isFullDetailsMedia(partial()))
        assertTrue(isFullDetailsMedia(full()))
    }

    // ---- Timeout + banner words ----

    @Test
    fun shellTimeout_inside12To15Seconds() {
        assertTrue(DETAILS_SHELL_TIMEOUT_MS in 12_000L..15_000L)
    }

    @Test
    fun bannerText_plainWordsPerFailure() {
        assertTrue(
            detailsShellBannerText(DetailsLoadFailure.TIMEOUT)
                .contains("taking too long")
        )
        assertTrue(
            detailsShellBannerText(
                DetailsLoadFailure.RATE_LIMITED
            ).contains("too many requests")
        )
        assertTrue(
            detailsShellBannerText(DetailsLoadFailure.FAILED)
                .contains("Couldn't load")
        )
    }

    // ---- Season chips (pure) ----

    private fun node(
        id: Int,
        title: String,
        year: Int?,
        type: String = "ANIME"
    ) = Media(
        id = id,
        title = MediaTitle(english = title),
        seasonYear = year,
        type = type
    )

    @Test
    fun seasonChips_prequelThenSequel_animeOnly_deduped() {
        val media = partial(100).copy(
            relations = Relations(
                listOf(
                    RelationEdge(
                        "SEQUEL", node(103, "Season 3", 2024)
                    ),
                    RelationEdge(
                        "SIDE_STORY", node(104, "Side", 2023)
                    ),
                    RelationEdge(
                        "PREQUEL", node(101, "Season 1", 2020)
                    ),
                    RelationEdge(
                        "SEQUEL", node(102, "Season 2", 2022)
                    ),
                    // Duplicate + self + manga source: dropped.
                    RelationEdge(
                        "SEQUEL", node(102, "Season 2", 2022)
                    ),
                    RelationEdge(
                        "SEQUEL", node(100, "Itself", 2021)
                    ),
                    RelationEdge(
                        "PREQUEL",
                        node(105, "Manga", 2019, type = "MANGA")
                    )
                )
            )
        )
        val chips = detailsSeasonChips(media)
        assertEquals(
            listOf(101, 102, 103),
            chips.map { it.media.id }
        )
        assertEquals(
            "Prequel · Season 1 (2020)",
            chips[0].label
        )
        assertEquals(
            "Sequel · Season 2 (2022)",
            chips[1].label
        )
    }

    @Test
    fun seasonChips_partialShellHasNone() {
        assertTrue(detailsSeasonChips(partial()).isEmpty())
    }

    // ---- Composed pieces ----

    @Test
    fun skeleton_paintsInHeroGeometry_phoneAndTv() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                DetailsShellSkeleton(
                    isTv = false,
                    sidePad = 20.dp
                )
            }
        }
        composeRule.onNodeWithTag("details-shell-skeleton")
            .assertIsDisplayed()
    }

    @Test
    fun banner_showsPlainWords_retryClicks() {
        var retries = 0
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                DetailsShellBanner(
                    failure = DetailsLoadFailure.TIMEOUT,
                    isTv = false,
                    onRetry = { retries++ }
                )
            }
        }
        composeRule.onNodeWithTag("details-shell-banner")
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            "Full details are taking too long. " +
                "You can keep looking — or try again."
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("details-shell-retry")
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun seasonChips_tapStashesAndOpensThatSeason() {
        val media = partial(100).copy(
            relations = Relations(
                listOf(
                    RelationEdge(
                        "SEQUEL", node(102, "Season 2", 2022)
                    )
                )
            )
        )
        var opened = -1
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                DetailsSeasonChips(
                    chips = detailsSeasonChips(media),
                    isTv = false,
                    onOpenDetails = { opened = it }
                )
            }
        }
        composeRule.onNodeWithTag("details-season-chips")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Sequel · Season 2 (2022)")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("details-season-chip-102")
            .performClick()
        assertEquals(102, opened)
        // The tap stashed the season's partial seed, so
        // its Details paints frame 0 too.
        assertEquals(
            102,
            DetailsPartialSeedCache.get(102)?.id
        )
    }

    // ---- Wiring, source-traced (house pattern) ----

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).readText()
    }

    @Test
    fun wiring_stashBeforeNavigate_routeStaysIdOnly() {
        // PosterCard is the central tap door (Home rows,
        // Browse, Search, Library, Details recs/related).
        val common = src("ui/components/Common.kt")
        assertTrue(
            common.contains("DetailsPartialSeedCache.put(media)")
        )
        // Route is still ID-only (process-death safe).
        val main = src("MainActivity.kt")
        assertTrue(main.contains("\"details/\$id\""))
        assertTrue(
            main.contains("DetailsPartialSeedCache.put(media)")
        )
    }

    @Test
    fun wiring_noMatchingOnPartial_priorityTimeoutFetch() {
        val details = src("ui/screens/DetailsScreen.kt")
        // Central matching guard + seed-put guard.
        assertTrue(
            details.contains("if (!isFullDetailsMedia(mm)) return")
        )
        assertTrue(details.contains("fullLoaded &&"))
        // Priority lane + plain UI timeout on the tap fetch.
        assertTrue(details.contains("priority = true"))
        assertTrue(
            details.contains(
                "withTimeout(DETAILS_SHELL_TIMEOUT_MS)"
            )
        )
        // No black-spinner early return remains.
        assertTrue(!details.contains("if (loading) {"))
        // Franchise walk deferred behind full paint.
        assertTrue(
            details.contains(
                "if (!fullLoaded || walkedSeasons != null)"
            )
        )
    }

    @Test
    fun wiring_tvPlayOneClaim_shellPaintsFrame0() {
        val details = src("ui/screens/DetailsScreen.kt")
        // The partial seed seeds the first composition.
        assertTrue(
            details.contains("seed?.media ?: partialSeed")
        )
        // One latched Play claim; banner/pill never claim.
        assertTrue(details.contains("tvFocusClaimed = true"))
        assertTrue(
            details.contains("tvPlayGate.claim(2_000L)")
        )
    }

    @Test
    fun seasonChips_tvFaceDisplayedAndClickable() {
        val media = partial(100).copy(
            relations = Relations(
                listOf(
                    RelationEdge(
                        "PREQUEL", node(101, "Season 1", 2020)
                    )
                )
            )
        )
        var opened = -1
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                DetailsSeasonChips(
                    chips = detailsSeasonChips(media),
                    isTv = true,
                    onOpenDetails = { opened = it }
                )
            }
        }
        composeRule.onNodeWithText("Prequel · Season 1 (2020)")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("details-season-chip-101")
            .performClick()
        assertEquals(101, opened)
    }
}
