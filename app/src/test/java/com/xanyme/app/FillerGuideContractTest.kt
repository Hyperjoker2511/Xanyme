package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.xanyme.app.data.AnchoredEpisode
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.fillerCacheFresh
import com.xanyme.app.data.fillerSlug
import com.xanyme.app.data.fillerSlugCandidates
import com.xanyme.app.data.gateFillers
import com.xanyme.app.data.parseFillerPage
import com.xanyme.app.data.parseFillerRanges
import com.xanyme.app.ui.screens.DetailsEpisodeRow
import com.xanyme.app.ui.screens.SourceEpisodeRow
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.model.SEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Filler label contracts (1.7.0) — a wrong label is worse than
 * none, so these pins hold the whole exact-or-nothing chain:
 *
 *  - the Quick List ranges expand exactly;
 *  - a page is believed ONLY when its Quick List and its
 *    episode table agree (and its stated total, when present,
 *    agrees too) — disagreement is an empty, invalid result;
 *  - only rows typed exactly "Filler" are ever labelled:
 *    Mixed Canon/Filler and Anime Canon rows are not, proven
 *    on Naruto's real set (141–142 and 220 are Mixed);
 *  - numbers above the AniList entry's episode count are
 *    dropped by the gate (the Black Clover Season 2 leak);
 *  - slugs come from the ENGLISH title (+ synonyms), never
 *    the romaji, and there is no candidate at all without an
 *    English title;
 *  - the row label is a plain pill: it renders, and it adds
 *    NO click/focus stop to either episode row (both rows'
 *    censuses stay at exactly two sibling stops).
 *
 * The three proven sets (researched live against
 * animefillerlist.com, 2026-12-02) are replayed as fixture
 * pages in the site's real shape: a Quick List block of plain
 * lines above a | # | Title | Type | Airdate | table.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class FillerGuideContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // ---- Fixture builder: a page in the site's real shape ----

    /**
     * [types] maps episode number → its table Type; episodes
     * absent from the map are "Manga Canon". [quickFiller] is
     * the Quick List's Filler line verbatim; [statedTotal],
     * when non-null, is written in the page's usual wording.
     */
    private fun aflPage(
        lastEpisode: Int,
        types: Map<Int, String>,
        quickFiller: String,
        quickMixed: String? = null,
        statedTotal: Int? = null
    ): String {
        val rows = (1..lastEpisode).joinToString("\n") { n ->
            val type = types[n] ?: "Manga Canon"
            "<tr><td>$n</td><td>Episode $n title</td><td>$type</td><td>Jan 1, 2000</td></tr>"
        }
        val mixedLine = quickMixed?.let { "<p>Mixed Canon/Filler Episodes: $it</p>" } ?: ""
        val totalLine = statedTotal?.let {
            "<p>With a total of $it reported filler episodes, " +
                "this show has a moderate amount of filler.</p>"
        } ?: ""
        return """
            <html><body>
            <h2>Quick List</h2>
            <p>Manga Canon Episodes: 1-25</p>
            $mixedLine
            <p>Filler Episodes: $quickFiller</p>
            <p>Anime Canon Episodes: None</p>
            $totalLine
            <table>
            <tr><th>#</th><th>Title</th><th>Type</th><th>Airdate</th></tr>
            $rows
            </table>
            </body></html>
        """.trimIndent()
    }

    private fun fillerTypes(fillers: Set<Int>, mixed: Set<Int> = emptySet()): Map<Int, String> =
        fillers.associateWith { "Filler" } + mixed.associateWith { "Mixed Canon/Filler" }

    // ---- Range parsing ----

    @Test
    fun ranges_expandExactly() {
        assertEquals(
            setOf(54, 55, 56, 57, 58, 59, 60, 98, 99, 102),
            parseFillerRanges("54-60, 98-99, 102")
        )
        assertEquals(setOf(7), parseFillerRanges("7"))
        assertEquals(emptySet<Int>(), parseFillerRanges("None"))
    }

    @Test
    fun ranges_anyBadToken_refusesTheWholeList() {
        assertNull(parseFillerRanges("54-60, soon"))
        assertNull(parseFillerRanges("60-54"))
        assertNull(parseFillerRanges(""))
        assertNull(parseFillerRanges("54-60,"))
    }

    // ---- The proven sets, replayed as pages ----

    @Test
    fun naruto_provenSet_parsesAndCrossValidates() {
        val fillers = setOf(26, 97) + (101..106) + (136..140) + (143..219)
        assertEquals(90, fillers.size)
        val page = aflPage(
            lastEpisode = 220,
            types = fillerTypes(fillers, mixed = setOf(141, 142, 220)),
            quickFiller = "26, 97, 101-106, 136-140, 143-219",
            quickMixed = "141-142, 220",
            statedTotal = 90
        )
        val parsed = parseFillerPage(page)
        assertTrue(parsed.valid)
        assertEquals(fillers, parsed.fillers)
        // The Mixed episodes are NOT filler, ever.
        assertFalse(141 in parsed.fillers)
        assertFalse(142 in parsed.fillers)
        assertFalse(220 in parsed.fillers)
    }

    @Test
    fun onePiece_provenSet_parsesAndCrossValidates() {
        val quick = "54-60, 98-99, 102, 131-143, 196-206, 220-225, 279-283, " +
            "291-292, 303, 317-319, 326-336, 382-384, 406-407, 426-429, " +
            "457-458, 492, 542, 575-578, 590, 626-627, 747-750, 780-782, " +
            "895-896, 907, 1029-1030"
        val fillers = parseFillerRanges(quick)!!
        assertEquals(94, fillers.size)
        val page = aflPage(
            lastEpisode = 1168,
            types = fillerTypes(fillers),
            quickFiller = quick,
            statedTotal = 94
        )
        val parsed = parseFillerPage(page)
        assertTrue(parsed.valid)
        assertEquals(fillers, parsed.fillers)
        assertTrue(102 in parsed.fillers)
        assertTrue(1030 in parsed.fillers)
        assertFalse(101 in parsed.fillers)
        assertFalse(61 in parsed.fillers)
        assertFalse(1168 in parsed.fillers)
    }

    @Test
    fun blackClover_provenSet_parses_andTheGateDropsSeason2Numbers() {
        val fillers = setOf(29, 66, 68, 82, 131) + (123..125) + (134..135) + (142..149)
        assertEquals(18, fillers.size)
        val page = aflPage(
            lastEpisode = 176,
            types = fillerTypes(fillers),
            quickFiller = "29, 66, 68, 82, 123-125, 131, 134-135, 142-149",
            statedTotal = 18
        )
        val parsed = parseFillerPage(page)
        assertTrue(parsed.valid)
        assertEquals(fillers, parsed.fillers)
        // AniList's entry ends at 170: the gate keeps the whole
        // proven set (all ≤ 149) and would drop anything the
        // page listed from Season 2's range.
        assertEquals(fillers, gateFillers(parsed.fillers, episodeCount = 170))
        assertEquals(setOf(29), gateFillers(setOf(29, 171, 176), episodeCount = 170))
    }

    // ---- Cross-validation: disagreement is no labels ----

    @Test
    fun disagreement_quickListVsTable_noLabels() {
        // The Quick List claims episode 8; the table says it is
        // Manga Canon and only 9 is Filler.
        val page = aflPage(
            lastEpisode = 12,
            types = fillerTypes(setOf(9)),
            quickFiller = "8-9"
        )
        val parsed = parseFillerPage(page)
        assertFalse(parsed.valid)
        assertTrue(parsed.fillers.isEmpty())
    }

    @Test
    fun disagreement_statedTotal_noLabels() {
        val page = aflPage(
            lastEpisode = 12,
            types = fillerTypes(setOf(9)),
            quickFiller = "9",
            statedTotal = 7
        )
        assertFalse(parseFillerPage(page).valid)
    }

    @Test
    fun mixedAndAnimeCanonRows_neverLabelled() {
        // Quick List and table agree that ONLY episode 5 is
        // Filler; 1-3 are Mixed, 4 is Anime Canon. A parser
        // that matched the "Mixed Canon/Filler Episodes:" line
        // (which contains the words "Filler Episodes:") or any
        // non-exact Type would label the wrong episodes.
        val types = fillerTypes(setOf(5), mixed = setOf(1, 2, 3)) + (4 to "Anime Canon")
        val page = aflPage(
            lastEpisode = 8,
            types = types,
            quickFiller = "5",
            quickMixed = "1-3"
        )
        val parsed = parseFillerPage(page)
        assertTrue(parsed.valid)
        assertEquals(setOf(5), parsed.fillers)
    }

    @Test
    fun unparseablePages_noLabels() {
        assertFalse(parseFillerPage("").valid)
        assertFalse(parseFillerPage("<html><body>not a show page</body></html>").valid)
        // Quick List present, table missing entirely.
        assertFalse(
            parseFillerPage("<html><body><p>Filler Episodes: 5</p></body></html>").valid
        )
    }

    // ---- The gate ----

    @Test
    fun gate_unknownCount_passesTheCrossValidatedSetThrough() {
        // AniList reports no count (releasing shows): the
        // cross-validated set is the evidence, and it passes.
        assertEquals(setOf(3, 40, 900), gateFillers(setOf(3, 40, 900), episodeCount = null))
        assertEquals(setOf(3, 40), gateFillers(setOf(3, 40), episodeCount = 40))
        // A zero count is "unknown" in AniList's terms, not
        // "this show has no episodes" — the set passes whole.
        assertEquals(setOf(3, 40), gateFillers(setOf(3, 40), episodeCount = 0))
    }

    // ---- Slugs ----

    @Test
    fun slugs_fromEnglishTitles_punctuationDropped() {
        assertEquals("naruto", fillerSlug("Naruto"))
        assertEquals("one-piece", fillerSlug("One Piece"))
        assertEquals("jojos-bizarre-adventure", fillerSlug("JoJo's Bizarre Adventure"))
        assertEquals("kaguya-sama-love-is-war", fillerSlug("Kaguya-sama: Love Is War"))
        assertEquals("black-clover", fillerSlug("Black Clover"))
        assertNull(fillerSlug("!!!"))
    }

    @Test
    fun slugCandidates_englishFirst_synonymsFollow_romajiNeverUsed() {
        val media = Media(
            id = 20,
            title = MediaTitle(romaji = "Naruto: Shippuuden", english = "Naruto"),
            synonyms = listOf("Naruto Shippuden")
        )
        val candidates = fillerSlugCandidates(media)
        assertEquals("naruto", candidates.first())
        assertTrue("naruto-shippuden" in candidates)
        // Exactly two candidates — the English title and the
        // one synonym. The romaji FIELD contributes nothing:
        // it is never read, only title.english and synonyms are.
        assertEquals(2, candidates.size)
    }

    @Test
    fun slugCandidates_noEnglishTitle_noCandidatesNoFetch() {
        val romajiOnly = Media(
            id = 20,
            title = MediaTitle(romaji = "Naruto", english = null),
            synonyms = listOf("Naruto Shippuden")
        )
        assertTrue(fillerSlugCandidates(romajiOnly).isEmpty())
        val blankEnglish = Media(
            id = 20,
            title = MediaTitle(romaji = "Naruto", english = "  ")
        )
        assertTrue(fillerSlugCandidates(blankEnglish).isEmpty())
    }

    // ---- Cache windows ----

    @Test
    fun cacheWindows_finishedLong_ongoingWeek_failureDay() {
        val day = 24L * 60 * 60 * 1000
        val t0 = 1_000_000_000L
        assertTrue(fillerCacheFresh(t0, t0 + 29 * day, success = true, finished = true))
        assertFalse(fillerCacheFresh(t0, t0 + 31 * day, success = true, finished = true))
        assertTrue(fillerCacheFresh(t0, t0 + 6 * day, success = true, finished = false))
        assertFalse(fillerCacheFresh(t0, t0 + 8 * day, success = true, finished = false))
        assertTrue(fillerCacheFresh(t0, t0 + 12 * 60 * 60 * 1000, success = false, finished = true))
        assertFalse(fillerCacheFresh(t0, t0 + 2 * day, success = false, finished = false))
        assertFalse(fillerCacheFresh(0L, t0, success = true, finished = true))
    }

    // ---- The row label: renders, adds no focus/click stop ----

    private fun anchored(n: Int): AnchoredEpisode = AnchoredEpisode(
        number = n,
        anilistTitle = "Title $n",
        thumbnail = null,
        sourceEpisode = SEpisode.create().apply {
            episode_number = n.toFloat()
            name = "Episode $n"
            url = "/episode/$n"
        },
        isExtra = false
    )

    @Test
    fun detailsRow_fillerLabelRenders_andStopCensusStaysTwo() {
        composeRule.setContent {
            XanymeTheme {
                Column {
                    DetailsEpisodeRow(
                        aep = anchored(26),
                        isTv = true,
                        watchedEp = 0,
                        prog = null,
                        showDurationMins = null,
                        sourceName = "ProofSource",
                        isFiller = true,
                        isJumpTarget = false,
                        onJumpTargetReady = {},
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("Filler").assertIsDisplayed()
        // The label is a plain pill: the row keeps exactly its
        // two sibling stops (content + watched toggle).
        assertEquals(
            2,
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size
        )
    }

    @Test
    fun detailsRow_noLabel_whenNotFiller() {
        composeRule.setContent {
            XanymeTheme {
                Column {
                    DetailsEpisodeRow(
                        aep = anchored(27),
                        isTv = true,
                        watchedEp = 0,
                        prog = null,
                        showDurationMins = null,
                        sourceName = "ProofSource",
                        isFiller = false,
                        isJumpTarget = false,
                        onJumpTargetReady = {},
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("Filler").assertDoesNotExist()
    }

    @Test
    fun sourceRow_fillerLabelRenders_andStopCensusStaysTwo() {
        composeRule.setContent {
            XanymeTheme {
                Column {
                    SourceEpisodeRow(
                        ep = SEpisode.create().apply {
                            episode_number = 26f
                            name = "Episode 26"
                            url = "/episode/26"
                        },
                        isTv = true,
                        sidePad = 64.dp,
                        watchedEp = 0,
                        isNext = false,
                        isFiller = true,
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("Filler").assertIsDisplayed()
        assertEquals(
            2,
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size
        )
    }
}
