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
 * the poster row arithmetic (C-B1), the derived row
 * heights (C-B2: sums, never constants), the Continue
 * Watching card (§3.3), the one rotation rule's numbers
 * (C-B9), the hero list rule (Top Airing first 6, Trending
 * fallback, never Continue Watching) and the hero meta
 * line's shape.
 *
 * 1.16.0 adds: the D2 window basis as a pure function
 * (heroHeightDp), the brief's hero→first-row gap split,
 * and the Part A2 focus-centring clamp
 * (rowFocusScrollOffset: ends request 0, middles centre).
 *
 * 1.17.0 (Home design v2, LOCKED — the pinned design was
 * superseded by the owner's twice-approved v2): the header
 * row pin becomes the floating switch pill's numbers; the
 * hero is full-bleed at 0.70 of the window with the v2
 * copy/buttons/Prev-Next numbers; posters are 124x186
 * (6 whole across at Standard in the 834-wide row);
 * Continue Watching is 215x121; the meta line is
 * genres · year · ★ score.
 */
class HomeLayoutTest {

    private fun media(id: Int, title: String) = Media(
        id = id,
        title = MediaTitle(english = title),
        coverImage = CoverImage(large = "fake://cover$id")
    )

    @Test fun `switch pill numbers - 1-17-0 design v2`() {
        // 1.17.0: the fixed header row is GONE (superseded by
        // the locked Home v2 design) — the Anime / Source
        // Catalogue switch is a floating glass pill overlaid
        // top-right at end 28 / top 21.
        assertEquals(21f, TvHomeSpec.SWITCH_TOP, 0.001f)
        assertEquals(28f, TvHomeSpec.SWITCH_END, 0.001f)
        assertEquals(2.5f, TvHomeSpec.SWITCH_PAD, 0.001f)
        assertEquals(10.5f, TvHomeSpec.TAB_TEXT, 0.001f)
        assertEquals(13f, TvHomeSpec.TAB_PAD_H, 0.001f)
        assertEquals(5.5f, TvHomeSpec.TAB_PAD_V, 0.001f)
    }

    @Test fun `hero numbers - 1-17-0 design v2 full-bleed`() {
        assertEquals(0.70f, TvHomeSpec.HERO_HEIGHT_FRACTION, 0.001f)
        // 70% of the owner's 540-high window.
        assertEquals(378f, 540f * TvHomeSpec.HERO_HEIGHT_FRACTION, 0.05f)
        // Full-bleed: no card/radius/pads — the first row's
        // top pad is the whole hero-to-first-row gap now.
        assertEquals(22f, TvHomeSpec.FIRST_ROW_TOP_PAD, 0.001f)
        // Content block: start 98 (rail-aligned), bottom 32.
        assertEquals(98f, TvHomeSpec.HERO_CONTENT_START, 0.001f)
        assertEquals(32f, TvHomeSpec.HERO_COPY_BOTTOM, 0.001f)
        // Eyebrow + title 44u + meta, gaps 10 / 11 / 18.
        assertEquals(10f, TvHomeSpec.EYEBROW_TEXT, 0.001f)
        assertEquals(17f, TvHomeSpec.EYEBROW_BAR_W, 0.001f)
        assertEquals(2.5f, TvHomeSpec.EYEBROW_BAR_H, 0.001f)
        assertEquals(44f, TvHomeSpec.HERO_TITLE, 0.001f)
        assertEquals(13f, TvHomeSpec.HERO_META, 0.001f)
        assertEquals(10f, TvHomeSpec.EYEBROW_TO_TITLE_GAP, 0.001f)
        assertEquals(11f, TvHomeSpec.HERO_TITLE_TO_META_GAP, 0.001f)
        assertEquals(18f, TvHomeSpec.HERO_META_TO_BUTTONS_GAP, 0.001f)
        // Buttons: 33 high, gap 8, radius 7, pad-x 18.
        assertEquals(33f, TvHomeSpec.HERO_BTN_H, 0.001f)
        assertEquals(8f, TvHomeSpec.HERO_BTN_GAP, 0.001f)
        assertEquals(7f, TvHomeSpec.HERO_BTN_RADIUS, 0.001f)
        assertEquals(18f, TvHomeSpec.PLAY_PAD_H, 0.001f)
        assertEquals(18f, TvHomeSpec.OTHER_PAD_H, 0.001f)
        // Prev/Next + dots, bottom-right: buttons 31 round,
        // dots 4.5, the active dot a 15-wide pill.
        assertEquals(31f, TvHomeSpec.PN_SIZE, 0.001f)
        assertEquals(4.5f, TvHomeSpec.DOT_SIZE, 0.001f)
        assertEquals(15f, TvHomeSpec.DOT_ACTIVE_W, 0.001f)
    }

    @Test fun `poster numbers and the C-B1 across rule`() {
        assertEquals(124f, TvHomeSpec.POSTER_W, 0.001f)
        assertEquals(186f, TvHomeSpec.POSTER_H, 0.001f)
        assertEquals(2.0 / 3.0, (TvHomeSpec.POSTER_W / TvHomeSpec.POSTER_H).toDouble(), 0.001)
        assertEquals(12f, TvHomeSpec.POSTER_RADIUS, 0.001f)
        assertEquals(16f, TvHomeSpec.POSTER_GAP, 0.001f)
        // Content width at 960 logical = 960 - 98 - 28 = 834
        // (the design v2 row insets). Standard: 6 whole
        // (6x124 + 5x16 = 824) — the locked design's ~6
        // across; the 7th peeks in the remaining 10.
        assertEquals(6, TvHomeSpec.fullPostersAcross(834f, 1.0f))
        assertEquals(824f, 6 * 124f + 5 * 16f, 0.001f)
        assertTrue(834f - 824f < 124f + 16f)
        // Small (0.85x): 7 whole (7x105.4 + 6x16 = 833.8).
        assertEquals(7, TvHomeSpec.fullPostersAcross(834f, 0.85f))
        // Large (1.15x): 5 whole + peek.
        assertEquals(5, TvHomeSpec.fullPostersAcross(834f, 1.15f))
        // 4:3 (720 logical): content 720 - 98 - 28 = 594 -> 4 + peek.
        assertEquals(4, TvHomeSpec.fullPostersAcross(594f, 1.0f))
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
        // Poster row: 26 + ~25 + 14 + 186 + 10 + ~18 = 279
        // (1.17.0 poster height).
        assertEquals(279f, TvHomeSpec.posterRowHeight(1.0f), 0.001f)
        // The card term scales with the Poster size setting.
        assertEquals(279f - 186f + 186f * 0.85f, TvHomeSpec.posterRowHeight(0.85f), 0.001f)
        assertEquals(279f - 186f + 186f * 1.15f, TvHomeSpec.posterRowHeight(1.15f), 0.001f)
        // Continue Watching row: 26 + ~23 + 14 + 121 + 8 + ~19 + ~17 = 228.
        assertEquals(228f, TvHomeSpec.cwRowHeight(), 0.001f)
        // Section furniture (1.17.0: rows pad start 98 / end
        // 28 — the hero content's line).
        assertEquals(20f, TvHomeSpec.SECTION_TITLE, 0.001f)
        assertEquals(98f, TvHomeSpec.SECTION_TITLE_PAD_L, 0.001f)
        assertEquals(28f, TvHomeSpec.SECTION_TITLE_PAD_R, 0.001f)
        assertEquals(28f, TvHomeSpec.ROW_PAD_END, 0.001f)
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
        // 1.17.0: the locked design's CW proportions
        // (430x242 CSS px ÷ 2).
        assertEquals(215f, TvHomeSpec.CW_W, 0.001f)
        assertEquals(121f, TvHomeSpec.CW_H, 0.001f)
        assertEquals(10f, TvHomeSpec.CW_RADIUS, 0.001f)
        assertEquals(5f, TvHomeSpec.CW_PROGRESS_H, 0.001f)
        assertEquals(8f, TvHomeSpec.CW_TITLE_GAP, 0.001f)
        assertEquals(15f, TvHomeSpec.CW_TITLE, 0.001f)
        assertEquals(13f, TvHomeSpec.CW_SUB, 0.001f)
    }

    @Test fun `hero height derives from the WINDOW height - D2`() {
        // The basis is the window, never a content box: the
        // reference frame (540) gives 378 (0.70 since
        // 1.17.0), and a taller window gives proportionally
        // more — the composed proof at a non-reference
        // window lives in HeroProductionProbeTest.
        assertEquals(378f, TvHomeSpec.heroHeightDp(540f), 0.05f)
        assertEquals(504f, TvHomeSpec.heroHeightDp(720f), 0.05f)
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

    @Test fun `hero meta line - up to 3 genres plus year and score, uppercased`() {
        // 1.17.0 (design v2): genres · year · ★ score — the
        // year now wins over the episode count (the design's
        // meta carries the year), and the score rides last.
        val withEpisodes = Media(
            id = 1,
            title = MediaTitle(english = "Show"),
            genres = listOf("Action", "Adventure", "Fantasy", "Drama"),
            episodes = 24,
            seasonYear = 2026
        )
        assertEquals(
            "ACTION · ADVENTURE · FANTASY · 2026",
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
        // No year: the episode count is the fallback tail.
        val episodesOnly = Media(
            id = 4,
            title = MediaTitle(english = "Show"),
            genres = listOf("Drama"),
            episodes = 24,
            seasonYear = null
        )
        assertEquals("DRAMA · 24 EPISODES", heroMetaLine(episodesOnly))
        // The score: ★ + the one-decimal score text.
        val scored = Media(
            id = 5,
            title = MediaTitle(english = "Show"),
            genres = listOf("Action", "Fantasy"),
            seasonYear = 2026,
            averageScore = 87
        )
        assertEquals("ACTION · FANTASY · 2026 · ★ 8.7", heroMetaLine(scored))
        val bare = Media(id = 3, title = MediaTitle(english = "Show"))
        assertEquals("", heroMetaLine(bare))
    }
}
