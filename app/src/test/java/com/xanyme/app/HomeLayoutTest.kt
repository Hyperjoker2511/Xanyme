package com.xanyme.app

import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.screens.PosterSizeSetting
import com.xanyme.app.ui.screens.TvHomeSpec
import com.xanyme.app.ui.screens.heroListFor
import com.xanyme.app.ui.screens.heroMetaLine
import com.xanyme.app.ui.screens.rowFocusScrollOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.15.0 — the Zangetsu frame's numbers, pinned pure (the
 * 1.14.0 HomeLayout engine is DELETED with the pack; the
 * frame's constants now live in TvHomeSpec, applied through
 * du()/su() at the window's scale — at the owner's box the
 * scale is 1, so design units read as dp).
 *
 * Pins, at the same strength the engine table was pinned:
 * the header row (§3.1/C-B12), the hero box (§3.2/C-B4),
 * the poster row arithmetic (C-B1: 5 whole + a 6th peek at
 * Standard, 6 whole at Small, 4 + peek at Large), the
 * derived row heights (C-B2: sums, never constants), the
 * Continue Watching card (§3.3), the one rotation rule's
 * numbers (C-B9), the hero list rule (Top Airing first 6,
 * Trending fallback, never Continue Watching) and the hero
 * meta line's shape.
 *
 * 1.16.0 adds: the D2 window basis as a pure function
 * (heroHeightDp), the brief's hero→first-row gap split
 * (12 + 22 = 34), and the Part A2 focus-centring clamp
 * (rowFocusScrollOffset: ends request 0, middles centre).
 */
class HomeLayoutTest {

    private fun media(id: Int, title: String) = Media(
        id = id,
        title = MediaTitle(english = title),
        coverImage = CoverImage(large = "fake://cover$id")
    )

    @Test fun `header row numbers - C-B12`() {
        assertEquals(56f, TvHomeSpec.HEADER_H, 0.001f)
        assertEquals(42f, TvHomeSpec.LOGO_SIZE, 0.001f)
        assertEquals(17f, TvHomeSpec.TAB_TEXT, 0.001f)
        assertEquals(18f, TvHomeSpec.TAB_PAD_H, 0.001f)
        assertEquals(10f, TvHomeSpec.TAB_PAD_V, 0.001f)
        assertEquals(24f, TvHomeSpec.TAB_RADIUS, 0.001f)
    }

    @Test fun `hero box numbers - section 3-2 as corrected by C-B4`() {
        assertEquals(0.58f, TvHomeSpec.HERO_HEIGHT_FRACTION, 0.001f)
        // 58% of the owner's 540-high window.
        assertEquals(313.2f, 540f * TvHomeSpec.HERO_HEIGHT_FRACTION, 0.05f)
        assertEquals(28f, TvHomeSpec.HERO_RADIUS, 0.001f)
        assertEquals(4f, TvHomeSpec.HERO_PAD_L, 0.001f)
        assertEquals(8f, TvHomeSpec.HERO_PAD_T, 0.001f)
        assertEquals(28f, TvHomeSpec.HERO_PAD_R, 0.001f)
        // 1.16.0 (brief B item 2): the hero-to-first-row gap
        // split — HERO_PAD_B drops 16 -> 12 and the first row
        // rides FIRST_ROW_TOP_PAD 22; the two total exactly
        // the brief's 34u cap. Later rows keep ROW_TOP_PAD.
        assertEquals(12f, TvHomeSpec.HERO_PAD_B, 0.001f)
        assertEquals(22f, TvHomeSpec.FIRST_ROW_TOP_PAD, 0.001f)
        assertEquals(34f, TvHomeSpec.HERO_PAD_B + TvHomeSpec.FIRST_ROW_TOP_PAD, 0.001f)
        assertEquals(24f, TvHomeSpec.HERO_COPY_SIDE, 0.001f)
        assertEquals(32f, TvHomeSpec.HERO_COPY_BOTTOM, 0.001f)
        // Text title only (C-B4): 52u, gaps 14 / 22 numbered by N3.
        assertEquals(52f, TvHomeSpec.HERO_TITLE, 0.001f)
        assertEquals(13f, TvHomeSpec.HERO_META, 0.001f)
        assertEquals(14f, TvHomeSpec.HERO_TITLE_TO_META_GAP, 0.001f)
        assertEquals(22f, TvHomeSpec.HERO_META_TO_BUTTONS_GAP, 0.001f)
        // Buttons: 50 high, gap 14, Play pad-x 28, others 22.
        assertEquals(50f, TvHomeSpec.HERO_BTN_H, 0.001f)
        assertEquals(14f, TvHomeSpec.HERO_BTN_GAP, 0.001f)
        assertEquals(10f, TvHomeSpec.HERO_BTN_RADIUS, 0.001f)
        assertEquals(28f, TvHomeSpec.PLAY_PAD_H, 0.001f)
        assertEquals(22f, TvHomeSpec.OTHER_PAD_H, 0.001f)
        assertEquals(14f, TvHomeSpec.DOTS_BOTTOM, 0.001f)
    }

    @Test fun `poster numbers and the C-B1 across rule`() {
        assertEquals(150f, TvHomeSpec.POSTER_W, 0.001f)
        assertEquals(225f, TvHomeSpec.POSTER_H, 0.001f)
        assertEquals(2.0 / 3.0, (TvHomeSpec.POSTER_W / TvHomeSpec.POSTER_H).toDouble(), 0.001)
        assertEquals(12f, TvHomeSpec.POSTER_RADIUS, 0.001f)
        assertEquals(16f, TvHomeSpec.POSTER_GAP, 0.001f)
        // Content width at 960 logical = 960 - 78 - 24 = 858.
        // Standard: 5 whole (5x150 + 4x16 = 814), the 6th peeks
        // in the remaining 44 (it would need 166).
        assertEquals(5, TvHomeSpec.fullPostersAcross(858f, 1.0f))
        assertEquals(814f, 5 * 150f + 4 * 16f, 0.001f)
        assertTrue(858f - 814f < 150f + 16f)
        // Small (0.85x): 6 whole, no peek (845 of 858).
        assertEquals(6, TvHomeSpec.fullPostersAcross(858f, 0.85f))
        // Large (1.15x): 4 whole + peek.
        assertEquals(4, TvHomeSpec.fullPostersAcross(858f, 1.15f))
        // 4:3 (720 logical): content 720 - 78 - 24 = 618 -> 3 + peek.
        assertEquals(3, TvHomeSpec.fullPostersAcross(618f, 1.0f))
    }

    @Test fun `poster size factors come from the one setting store`() {
        // PosterSizeSetting (SettingsScreen.kt) is the single
        // store: SMALL / STANDARD / LARGE at 0.85 / 1.0 / 1.15.
        assertEquals(0.85f, PosterSizeSetting.scaleFactor(PosterSizeSetting.SMALL), 0.001f)
        assertEquals(1.0f, PosterSizeSetting.scaleFactor(PosterSizeSetting.STANDARD), 0.001f)
        assertEquals(1.15f, PosterSizeSetting.scaleFactor(PosterSizeSetting.LARGE), 0.001f)
        // Home's spec surface delegates to the same store.
        assertEquals(0.85f, TvHomeSpec.posterScaleFactor(PosterSizeSetting.SMALL), 0.001f)
        assertEquals(1.0f, TvHomeSpec.posterScaleFactor(PosterSizeSetting.STANDARD), 0.001f)
        assertEquals(1.15f, TvHomeSpec.posterScaleFactor(PosterSizeSetting.LARGE), 0.001f)
        assertEquals("poster_size", PosterSizeSetting.KEY)
    }

    @Test fun `row heights are the C-B2 derived sums`() {
        // Poster row: 26 + ~25 + 14 + 225 + 10 + ~18 = 318.
        assertEquals(318f, TvHomeSpec.posterRowHeight(1.0f), 0.001f)
        // The card term scales with the Poster size setting.
        assertEquals(318f - 225f + 225f * 0.85f, TvHomeSpec.posterRowHeight(0.85f), 0.001f)
        assertEquals(318f - 225f + 225f * 1.15f, TvHomeSpec.posterRowHeight(1.15f), 0.001f)
        // Continue Watching row: 26 + ~23 + 14 + 176 + 8 + ~19 + ~17 = 283.
        assertEquals(283f, TvHomeSpec.cwRowHeight(), 0.001f)
        // Section furniture.
        assertEquals(20f, TvHomeSpec.SECTION_TITLE, 0.001f)
        assertEquals(12f, TvHomeSpec.SECTION_TITLE_PAD_L, 0.001f)
        assertEquals(48f, TvHomeSpec.SECTION_TITLE_PAD_R, 0.001f)
        assertEquals(14f, TvHomeSpec.SECTION_TITLE_GAP, 0.001f)
        assertEquals(26f, TvHomeSpec.ROW_TOP_PAD, 0.001f)
        assertEquals(10f, TvHomeSpec.POSTER_TITLE_GAP, 0.001f)
        assertEquals(14f, TvHomeSpec.POSTER_TITLE, 0.001f)
        assertEquals(48f, TvHomeSpec.BOTTOM_SPACER, 0.001f)
        // Badges: text 9, gold star 10.
        assertEquals(9f, TvHomeSpec.BADGE_TEXT, 0.001f)
        assertEquals(10f, TvHomeSpec.BADGE_STAR, 0.001f)
    }

    @Test fun `continue watching card numbers`() {
        assertEquals(300f, TvHomeSpec.CW_W, 0.001f)
        assertEquals(176f, TvHomeSpec.CW_H, 0.001f)
        assertEquals(10f, TvHomeSpec.CW_RADIUS, 0.001f)
        assertEquals(5f, TvHomeSpec.CW_PROGRESS_H, 0.001f)
        assertEquals(8f, TvHomeSpec.CW_TITLE_GAP, 0.001f)
        assertEquals(15f, TvHomeSpec.CW_TITLE, 0.001f)
        assertEquals(13f, TvHomeSpec.CW_SUB, 0.001f)
    }

    @Test fun `hero height derives from the WINDOW height - D2`() {
        // The basis is the window, never a content box: the
        // reference frame (540) gives the shipped 313.2, and
        // a taller window gives proportionally more — the
        // composed proof at a non-reference window lives in
        // HeroProductionProbeTest.
        assertEquals(313.2f, TvHomeSpec.heroHeightDp(540f), 0.05f)
        assertEquals(417.6f, TvHomeSpec.heroHeightDp(720f), 0.05f)
        assertEquals(0f, TvHomeSpec.heroHeightDp(0f), 0.001f)
    }

    @Test fun `focus centring clamps at the row ends - Part A2`() {
        // Middle items centre exactly as 1.15.0: negative
        // half the slack (viewport 1920px, card 300px).
        assertEquals(-810, rowFocusScrollOffset(3, 8, 1920, 300))
        assertEquals(-810, rowFocusScrollOffset(1, 8, 1920, 300))
        assertEquals(-810, rowFocusScrollOffset(6, 8, 1920, 300))
        // Item 0 is never pulled left of the start content
        // padding, and the last item never past the end:
        // both request offset 0.
        assertEquals(0, rowFocusScrollOffset(0, 8, 1920, 300))
        assertEquals(0, rowFocusScrollOffset(7, 8, 1920, 300))
        // A one-item row is both ends at once.
        assertEquals(0, rowFocusScrollOffset(0, 1, 1920, 300))
        // The CW card's width centres by the same rule.
        assertEquals(-660, rowFocusScrollOffset(2, 5, 1920, 600))
        assertEquals(0, rowFocusScrollOffset(4, 5, 1920, 600))
    }

    @Test fun `the one rotation rule's numbers - C-B9`() {
        assertEquals(9_000L, TvHomeSpec.ROTATE_MS)
        assertEquals(6, TvHomeSpec.HERO_COUNT)
    }

    @Test fun `hero list is Top Airing first 6, Trending fallback`() {
        val airing = (1..8).map { media(it, "Airing $it") }
        val trending = (11..18).map { media(it, "Trending $it") }
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6),
            heroListFor(airing, trending).map { it.id }
        )
        assertEquals(
            listOf(11, 12, 13, 14, 15, 16),
            heroListFor(emptyList(), trending).map { it.id }
        )
        assertEquals(
            listOf(1, 2),
            heroListFor(airing.take(2), trending).map { it.id }
        )
    }

    @Test fun `hero meta line - up to 3 genres plus episodes or year, uppercased`() {
        val withEpisodes = Media(
            id = 1,
            title = MediaTitle(english = "Show"),
            genres = listOf("Action", "Adventure", "Fantasy", "Drama"),
            episodes = 24,
            seasonYear = 2026
        )
        assertEquals(
            "ACTION · ADVENTURE · FANTASY · 24 EPISODES",
            heroMetaLine(withEpisodes)
        )
        val yearOnly = Media(
            id = 2,
            title = MediaTitle(english = "Show"),
            genres = listOf("Drama"),
            episodes = null,
            seasonYear = 2026
        )
        assertEquals("DRAMA · 2026", heroMetaLine(yearOnly))
        val bare = Media(id = 3, title = MediaTitle(english = "Show"))
        assertEquals("", heroMetaLine(bare))
    }
}
