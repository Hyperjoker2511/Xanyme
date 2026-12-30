package com.xanyme.app

import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.screens.PosterSizeSetting
import com.xanyme.app.ui.screens.TvHomeSpec
import com.xanyme.app.ui.screens.HOME_FOCUS_SCROLL_MS
import com.xanyme.app.ui.screens.heroListFor
import com.xanyme.app.ui.screens.heroMetaLine
import com.xanyme.app.ui.screens.rowCentreDeltaPx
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
 *
 * 1.17.2 (the owner's approved hero-fix mockup, measured
 * at 1920x1080, design units = px / 2): the hero is 780 of
 * 1080 of the WINDOW (390dp at the reference window); the
 * pill sits inside the frame at top 12 / end 12 with 13u
 * tab text; the hero copy is 52u title / 14.5u meta /
 * buttons 38 high; posters are the design's 137x206
 * (5 whole + a peek across the design's 836-wide content
 * area — size wins over count); Continue Watching is
 * 215x100; the first row starts 18 below the hero.
 */
class HomeLayoutTest {

    private fun media(id: Int, title: String) = Media(
        id = id,
        title = MediaTitle(english = title),
        coverImage = CoverImage(large = "fake://cover$id")
    )

    @Test fun `hero cluster end inset - pill removed 1-22-11`() {
        // The Anime/Source pill is gone (Sources is a rail
        // door); the hero Prev/Next cluster keeps the
        // mockup's 12-unit end inset inside the safe frame.
        assertEquals(12f, TvHomeSpec.HERO_CLUSTER_END, 0.001f)
    }

    @Test fun `hero numbers - 1-17-2 hero-fix mockup full-bleed`() {
        assertEquals(780f / 1080f, TvHomeSpec.HERO_HEIGHT_FRACTION, 0.001f)
        // 780 of 1080 of the window: 390 at the 540-high
        // reference window (72.2% — the mockup's proportion).
        assertEquals(390f, 540f * TvHomeSpec.HERO_HEIGHT_FRACTION, 0.05f)
        // Full-bleed: no card/radius/pads — the first row's
        // top pad is the whole hero-to-first-row gap now.
        assertEquals(18f, TvHomeSpec.FIRST_ROW_TOP_PAD, 0.001f)
        // Content block: start 96 (the content-start line),
        // bottom 35 (the mockup's actions line).
        assertEquals(96f, TvHomeSpec.HERO_CONTENT_START, 0.001f)
        assertEquals(35f, TvHomeSpec.HERO_COPY_BOTTOM, 0.001f)
        // Eyebrow + title 52u + meta 14.5u, gaps 7 / 10 / 17.
        assertEquals(12.5f, TvHomeSpec.EYEBROW_TEXT, 0.001f)
        assertEquals(17f, TvHomeSpec.EYEBROW_BAR_W, 0.001f)
        assertEquals(2.5f, TvHomeSpec.EYEBROW_BAR_H, 0.001f)
        assertEquals(52f, TvHomeSpec.HERO_TITLE, 0.001f)
        assertEquals(14.5f, TvHomeSpec.HERO_META, 0.001f)
        assertEquals(7f, TvHomeSpec.EYEBROW_TO_TITLE_GAP, 0.001f)
        assertEquals(10f, TvHomeSpec.HERO_TITLE_TO_META_GAP, 0.001f)
        assertEquals(17f, TvHomeSpec.HERO_META_TO_BUTTONS_GAP, 0.001f)
        // Buttons: 34 high, gap 10, radius 17 (true pill,
        // 1.23.9 TV Aperture small pieces), pad-x 16.
        // Height/gap/padding unchanged from shipped.
        assertEquals(34f, TvHomeSpec.HERO_BTN_H, 0.001f)
        assertEquals(10f, TvHomeSpec.HERO_BTN_GAP, 0.001f)
        assertEquals(17f, TvHomeSpec.HERO_BTN_RADIUS, 0.001f)
        assertEquals(16f, TvHomeSpec.PLAY_PAD_H, 0.001f)
        assertEquals(16f, TvHomeSpec.OTHER_PAD_H, 0.001f)
        // Prev/Next + dots, bottom-right: buttons 31 round,
        // dots 5.5, the active dot a 17-wide pill.
        assertEquals(31f, TvHomeSpec.PN_SIZE, 0.001f)
        assertEquals(5.5f, TvHomeSpec.DOT_SIZE, 0.001f)
        assertEquals(17f, TvHomeSpec.DOT_ACTIVE_W, 0.001f)
    }

    @Test fun `poster numbers and the C-B1 across rule`() {
        assertEquals(137f, TvHomeSpec.POSTER_W, 0.001f)
        assertEquals(206f, TvHomeSpec.POSTER_H, 0.001f)
        assertEquals(2.0 / 3.0, (TvHomeSpec.POSTER_W / TvHomeSpec.POSTER_H).toDouble(), 0.002)
        assertEquals(12f, TvHomeSpec.POSTER_RADIUS, 0.001f)
        assertEquals(16f, TvHomeSpec.POSTER_GAP, 0.001f)
        // The design's content area (mockup: 1672px of
        // 1920 = 836 design units). Standard: 5 whole
        // (5x137 + 4x16 = 749) — the design's ~5½ across;
        // the 6th peeks. Size wins over count (owner).
        assertEquals(5, TvHomeSpec.fullPostersAcross(836f, 1.0f))
        assertEquals(749f, 5 * 137f + 4 * 16f, 0.001f)
        assertTrue(836f - 749f < 137f + 16f)
        // Small (0.85x): 6 whole (6x116.45 + 5x16 = 778.7).
        assertEquals(6, TvHomeSpec.fullPostersAcross(836f, 0.85f))
        // Large (1.15x): 4 whole + peek.
        assertEquals(4, TvHomeSpec.fullPostersAcross(836f, 1.15f))
        // 4:3 (720 logical): content 594 -> 3 + peek
        // (4x137 + 3x16 = 596 > 594).
        assertEquals(3, TvHomeSpec.fullPostersAcross(594f, 1.0f))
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
        // Poster row: 26 + ~23 + 14 + 206 + 10 + ~18 = 297
        // (1.17.2 poster height; the title estimate is the
        // mockup's 19u section title at ~1.21 line height).
        assertEquals(297f, TvHomeSpec.posterRowHeight(1.0f), 0.001f)
        // The card term scales with the Poster size setting.
        assertEquals(297f - 206f + 206f * 0.85f, TvHomeSpec.posterRowHeight(0.85f), 0.001f)
        assertEquals(297f - 206f + 206f * 1.15f, TvHomeSpec.posterRowHeight(1.15f), 0.001f)
        // Continue Watching row: 26 + ~23 + 14 + 100 + 6 + ~16.5 + ~11.5 = 197.
        assertEquals(197f, TvHomeSpec.cwRowHeight(), 0.001f)
        // Section furniture (1.17.2: rows pad start 96 / end
        // 28 — the content-start line).
        assertEquals(19f, TvHomeSpec.SECTION_TITLE, 0.001f)
        assertEquals(96f, TvHomeSpec.SECTION_TITLE_PAD_L, 0.001f)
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
        // 1.17.2: the hero-fix mockup's CW proportions
        // (430x200 px ÷ 2).
        assertEquals(215f, TvHomeSpec.CW_W, 0.001f)
        assertEquals(100f, TvHomeSpec.CW_H, 0.001f)
        assertEquals(9f, TvHomeSpec.CW_RADIUS, 0.001f)
        assertEquals(3f, TvHomeSpec.CW_PROGRESS_H, 0.001f)
        assertEquals(6f, TvHomeSpec.CW_TITLE_GAP, 0.001f)
        assertEquals(12.5f, TvHomeSpec.CW_TITLE, 0.001f)
        assertEquals(11f, TvHomeSpec.CW_SUB, 0.001f)
    }

    @Test fun `hero height derives from the WINDOW height - D2`() {
        // The basis is the window, never a content box: the
        // reference window (540) gives 390 (780/1080 since
        // 1.17.2 — the frame-basis year in between was the
        // small-hero defect), and a taller window gives
        // proportionally more — the composed proof at a
        // non-reference window lives in HeroProductionProbeTest.
        assertEquals(390f, TvHomeSpec.heroHeightDp(540f), 0.05f)
        assertEquals(520f, TvHomeSpec.heroHeightDp(720f), 0.05f)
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

    @Test fun `row centre delta rests where centring always rested`() {
        // 1.23.14 scroll fix: the delta form of the same
        // resting places (viewport 1920, card 300, glow
        // start pad 28). Middle card already centred at
        // 28 + 810 = 838: no scroll.
        assertEquals(
            0, rowCentreDeltaPx(3, 8, 1920, 300, 28, 838)
        )
        // One step Right from centre: the next card sits
        // one card+gap (332) past centre, so the row
        // scrolls exactly that far to re-centre it.
        assertEquals(
            332, rowCentreDeltaPx(4, 8, 1920, 300, 28, 838 + 332)
        )
        // Interrupted mid-step (row only moved 100 of the
        // 332): the next delta is recomputed from the
        // live offset, so nothing is lost.
        assertEquals(
            232, rowCentreDeltaPx(4, 8, 1920, 300, 28, 838 + 232)
        )
        // First card rests at its start padding; a row
        // scrolled 500 right scrolls back the 500.
        assertEquals(
            0, rowCentreDeltaPx(0, 8, 1920, 300, 28, 28)
        )
        assertEquals(
            -500, rowCentreDeltaPx(0, 8, 1920, 300, 28, 28 - 500)
        )
        // Last card rests against the end padding
        // (1920 - 28 - 300 = 1592), never centred past
        // the row's end.
        assertEquals(
            0, rowCentreDeltaPx(7, 8, 1920, 300, 28, 1592)
        )
        assertEquals(
            332, rowCentreDeltaPx(7, 8, 1920, 300, 28, 1592 + 332)
        )
        // No glow pad: centre is the plain half-slack.
        assertEquals(
            0, rowCentreDeltaPx(3, 8, 1920, 300, 0, 810)
        )
        // Unmeasured row: never scroll on a guess.
        assertEquals(
            0, rowCentreDeltaPx(3, 8, 0, 300, 28, 838)
        )
        // The focus-scroll tween lands inside one D-pad
        // repeat interval, never a long spring tail.
        assertTrue(HOME_FOCUS_SCROLL_MS in 100..180)
    }

    @Test fun `the one rotation rule's numbers - C-B9`() {
        assertEquals(6_500L, TvHomeSpec.ROTATE_MS)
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
