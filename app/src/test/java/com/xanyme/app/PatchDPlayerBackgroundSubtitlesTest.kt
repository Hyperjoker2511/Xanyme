package com.xanyme.app

import com.xanyme.app.ui.screens.PlayerPrefs
import com.xanyme.app.ui.screens.SecondaryCue
import com.xanyme.app.ui.screens.formatSubDelayLabel
import com.xanyme.app.ui.screens.secondaryCueAtOffset
import com.xanyme.app.ui.screens.subtitleCueLines
import com.xanyme.app.ui.screens.subtitleCueLookupPositionMs
import com.xanyme.app.ui.screens.subtitlePresentationDelayMs
import com.xanyme.app.ui.screens.subtitleTimingLabel
import com.xanyme.app.ui.theme.AppearanceStore
import com.xanyme.app.ui.theme.migrateSubtitlePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Patch D (final-week proof) player background +
 * subtitles: Black default / Ambient static poster
 * wash darkened / Poster, both faces, playing sides
 * and loading together, no poster = black; subtitle
 * presets Hard (default, bold outline, no box) /
 * Boxed / Shadow with the chosen colour staying,
 * preview matching the real cue; distance Low 4 /
 * Normal 5.5 phone, 7 TV / Raised 8, controls lift
 * capped 11.5% phone / 10% TV (Patch C's 112dp floor
 * retired); 10% side insets, max 2 lines; size ladder
 * 0.045 / 0.0533 / 0.065 migrated by index; embedded
 * styles + font sizes off; deliberate old picks
 * migrate to the nearest preset, fresh gets Hard.
 * Pure policy driven directly; Compose/Media3 wiring
 * is source-traced. Device proof still owed — nothing
 * here claims phone/TV behaviour.
 */
class PatchDPlayerBackgroundSubtitlesTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    private fun player(): String =
        src("ui/screens/PlayerScreen.kt")

    private fun panels(): String =
        src("ui/screens/PlayerPanels.kt")

    // Size ladder migrated by stored index, not duplicated.
    @Test
    fun sizeLadder() {
        assertEquals(
            0.045f, PlayerPrefs.subtitleTextSizeFraction(0), 0.0001f
        )
        assertEquals(
            0.0533f, PlayerPrefs.subtitleTextSizeFraction(1), 0.0001f
        )
        assertEquals(
            0.065f, PlayerPrefs.subtitleTextSizeFraction(2), 0.0001f
        )
        // Unknown index falls back to Medium, as before.
        assertEquals(
            0.0533f, PlayerPrefs.subtitleTextSizeFraction(9), 0.0001f
        )
    }

    // Distance + capped lift, both faces, every position.
    @Test
    fun distanceAndLiftCaps() {
        assertEquals(
            0.04f,
            PlayerPrefs.subtitleBottomPaddingFraction(0, false),
            0.0001f
        )
        assertEquals(
            0.055f,
            PlayerPrefs.subtitleBottomPaddingFraction(1, false),
            0.0001f
        )
        assertEquals(
            0.07f,
            PlayerPrefs.subtitleBottomPaddingFraction(1, true),
            0.0001f
        )
        assertEquals(
            0.08f,
            PlayerPrefs.subtitleBottomPaddingFraction(2, false),
            0.0001f
        )
        assertEquals(
            0.08f,
            PlayerPrefs.subtitleBottomPaddingFraction(2, true),
            0.0001f
        )
        for (position in 0..2) {
            val phoneUp = PlayerPrefs
                .subtitleBottomBudgetFraction(position, true, false)
            val tvUp = PlayerPrefs
                .subtitleBottomBudgetFraction(position, true, true)
            assertTrue(phoneUp <= 0.12f)
            assertTrue(tvUp <= 0.10f)
            // Lift is real but small: above base, never
            // anywhere near the old 22-26% climb.
            assertTrue(
                phoneUp > PlayerPrefs
                    .subtitleBottomPaddingFraction(position, false)
            )
            assertTrue(phoneUp < 0.15f)
            assertTrue(tvUp < 0.15f)
        }
        assertEquals(0.10f, PlayerPrefs.SUBTITLE_SIDE_INSET_FRACTION, 0.0001f)
        assertEquals(2, PlayerPrefs.SUBTITLE_MAX_LINES)
    }

    // Fresh = Hard; deliberate old picks = nearest preset.
    @Test
    fun presetMigration() {
        val hard = AppearanceStore.SUBTITLE_PRESET_HARD
        val boxed = AppearanceStore.SUBTITLE_PRESET_BOXED
        val shadow = AppearanceStore.SUBTITLE_PRESET_SHADOW
        // Neither legacy key: fresh / never touched.
        assertEquals(
            hard,
            migrateSubtitlePreset(false, 1, false, 0)
        )
        // No box chosen: Hard (outline / none both land here).
        assertEquals(hard, migrateSubtitlePreset(true, 0, true, 0))
        assertEquals(hard, migrateSubtitlePreset(true, 0, true, 1))
        assertEquals(hard, migrateSubtitlePreset(true, 0, false, 0))
        // A real box chosen: Boxed.
        assertEquals(boxed, migrateSubtitlePreset(true, 1, true, 0))
        assertEquals(boxed, migrateSubtitlePreset(true, 2, true, 1))
        assertEquals(boxed, migrateSubtitlePreset(true, 2, false, 0))
        // Strong box + shadow: the box is the visible half.
        assertEquals(boxed, migrateSubtitlePreset(true, 2, true, 2))
        // Shadow chosen without a strong box: Shadow.
        assertEquals(shadow, migrateSubtitlePreset(true, 0, true, 2))
        assertEquals(shadow, migrateSubtitlePreset(true, 1, true, 2))
        assertEquals(shadow, migrateSubtitlePreset(false, 1, true, 2))
        // Labels + box alpha the cue and preview share.
        assertEquals(
            listOf("Hard", "Boxed", "Shadow"),
            AppearanceStore.SUBTITLE_PRESET_LABELS
        )
        assertEquals(0, AppearanceStore.subtitlePresetBgAlpha(hard))
        assertEquals(179, AppearanceStore.subtitlePresetBgAlpha(boxed))
        assertEquals(0, AppearanceStore.subtitlePresetBgAlpha(shadow))
        assertEquals(
            listOf("Black", "Ambient", "Poster"),
            AppearanceStore.PLAYER_BG_LABELS
        )
    }

    // Two-line cap with a fake measure (1 unit per char).
    @Test
    fun cueLineCap() {
        val measure: (String) -> Float = { it.length.toFloat() }
        assertEquals(
            emptyList<String>(),
            subtitleCueLines("  ", 10f, measure)
        )
        assertEquals(
            listOf("hello world"),
            subtitleCueLines("hello world", 20f, measure)
        )
        // Authored two lines stay two lines.
        assertEquals(
            listOf("first line", "second"),
            subtitleCueLines("first line\nsecond", 20f, measure)
        )
        // Wrapping into exactly two lines is kept whole.
        assertEquals(
            listOf("one two", "three four"),
            subtitleCueLines("one two three four", 10f, measure)
        )
        // A third line ellipsizes into the second.
        val capped = subtitleCueLines(
            "one two three four five six seven", 10f, measure
        )
        assertEquals(2, capped.size)
        assertTrue(capped[1].endsWith("…"))
        assertTrue(capped.all { measure(it) <= 10f })
        // One over-wide word breaks by characters, still capped.
        val broken = subtitleCueLines(
            "abcdefghijklmnopqrstuvwxy", 10f, measure
        )
        assertEquals(2, broken.size)
        assertTrue(broken.all { measure(it) <= 10f })
    }

    // Background: one layer under loading + playing,
    // Black composes nothing, Ambient is the tiny
    // static wash darkened, Poster is the shipped art,
    // no poster falls back to the black root.
    @Test
    fun playerBackgroundWiring() {
        val text = player()
        val backdrop = text
            .substringAfter("Player background (Patch D)")
            .substringBefore("if (loading) {")
        assertTrue(backdrop.contains("PLAYER_BG_BLACK"))
        assertTrue(backdrop.contains("PLAYER_BG_AMBIENT"))
        assertTrue(backdrop.contains("48"))
        assertTrue(backdrop.contains("@ambient48x27"))
        assertTrue(backdrop.contains("1280"))
        assertTrue(backdrop.contains("@1280x720"))
        assertTrue(backdrop.contains("alpha = 0.55f"))
        assertTrue(backdrop.contains("alpha = 0.80f"))
        assertTrue(backdrop.contains("coverUrl.isNullOrBlank()"))
        assertTrue(backdrop.contains("crossfade(false)"))
        // No live frame sampling anywhere in the player.
        assertFalse(text.contains("getBitmap("))
        // Rows on both faces: Settings phone + TV and
        // the player panel beside Screen fit.
        assertTrue(
            src("ui/screens/SettingsScreen.kt")
                .contains("\"Player background\"")
        )
        assertTrue(
            src("ui/screens/SettingsTv.kt")
                .contains("\"Player background\"")
        )
        assertTrue(panels().contains("\"Player background\""))
        assertTrue(player().contains("onPlayerBackground = {"))
    }

    // Real cue style = preview style: bold typeface,
    // preset edge/box, chosen colour, embedded styles
    // and font sizes off, side insets in the padding.
    @Test
    fun subtitleStyleWiring() {
        val text = player()
        assertTrue(text.contains("setApplyEmbeddedStyles(false)"))
        assertTrue(text.contains("setApplyEmbeddedFontSizes(false)"))
        assertTrue(text.contains("Typeface.DEFAULT_BOLD"))
        assertTrue(text.contains("EDGE_TYPE_OUTLINE"))
        assertTrue(text.contains("EDGE_TYPE_NONE"))
        assertTrue(text.contains("EDGE_TYPE_DROP_SHADOW"))
        assertTrue(text.contains("subtitlePresetBgAlpha("))
        assertTrue(text.contains("subtitleColor()"))
        assertTrue(
            text.contains("SUBTITLE_SIDE_INSET_FRACTION")
        )
        // The 112dp floor is gone from the budget call.
        assertFalse(text.contains("PHONE_CHROME_CLEAR_DP"))
        assertFalse(
            src("ui/screens/PlayerLogic.kt")
                .contains("PHONE_CHROME_CLEAR_DP")
        )
        // Cue cap composed with the delay consumer, so
        // delayed cues are capped too.
        val consumer = text
            .substringAfter("Subtitle presentation consumer")
            .substringBefore("One speed-choice write path")
        assertTrue(consumer.contains("cappedSubtitleCues("))
        assertFalse(consumer.contains("postDelayed")) // parser shifts cues; no double delay
        assertTrue(consumer.contains("present(cues)"))
        // Preview: one shared component, every surface.
        assertTrue(panels().contains("SubtitlePreviewText("))
        assertTrue(
            src("ui/screens/SettingsScreen.kt")
                .contains("SubtitlePreviewText(")
        )
        assertTrue(
            src("ui/screens/SettingsTv.kt")
                .contains("SubtitlePreviewText(")
        )
        val preview = src("ui/components/SubtitlePreview.kt")
        assertTrue(preview.contains("FontWeight.Bold"))
        assertTrue(preview.contains("subtitlePresetBgAlpha(preset)"))
        assertTrue(preview.contains("SUBTITLE_PRESET_BOXED"))
        assertTrue(preview.contains("SUBTITLE_PRESET_SHADOW"))
        // Old background/outline rows are replaced, not
        // duplicated beside the preset row.
        assertFalse(panels().contains("\"Subtitle background\""))
        assertFalse(
            src("ui/screens/SettingsScreen.kt")
                .contains("\"Subtitle background\"")
        )
        assertFalse(
            src("ui/screens/SettingsTv.kt")
                .contains("\"Subtitle background\"")
        )
        assertTrue(panels().contains("\"Subtitle style\""))
        assertTrue(panels().contains("\"Subtitle distance\""))
        assertTrue(panels().contains("\"Normal\""))
        // Colour row stays beside the preset.
        assertTrue(panels().contains("\"Subtitle colour\""))
    }

    // Store: defaults, migration-once, colour untouched.
    @Test
    fun storeDefaultsAndMigration() {
        val store = src("ui/theme/AppearanceStore.kt")
        assertTrue(
            store.contains(
                "var subtitlePreset by mutableStateOf(SUBTITLE_PRESET_HARD)"
            )
        )
        assertTrue(
            store.contains(
                "var playerBackground by mutableStateOf(PLAYER_BG_BLACK)"
            )
        )
        assertTrue(store.contains("p.contains(KEY_SUB_PRESET)"))
        assertTrue(store.contains("migrateSubtitlePreset("))
        assertTrue(store.contains("fun setSubtitlePreset("))
        assertTrue(store.contains("fun setPlayerBackground("))
    }

    // Signed offset (1.23.27): -30..+30 s clamp, plain
    // earlier/later labels, choices reach both ends.
    @Test
    fun signedSubtitleOffsetClampAndLabels() {
        assertEquals(
            -30_000, PlayerPrefs.clampSubtitleOffsetMs(-99_000)
        )
        assertEquals(
            30_000, PlayerPrefs.clampSubtitleOffsetMs(99_000)
        )
        assertEquals("On time", subtitleTimingLabel(0))
        assertEquals("0.5s later", subtitleTimingLabel(500))
        assertEquals("2s earlier", subtitleTimingLabel(-2_000))
        assertEquals("7.5s earlier", subtitleTimingLabel(-7_500))
        assertEquals("30s later", subtitleTimingLabel(99_000))
        assertEquals("+0.5s later", formatSubDelayLabel(500))
        assertEquals("-2.0s earlier", formatSubDelayLabel(-2_000))
        assertEquals("On time", formatSubDelayLabel(0))
        assertTrue(PlayerPrefs.SUB_DELAY_CHOICES.contains(-30_000))
        assertTrue(PlayerPrefs.SUB_DELAY_CHOICES.contains(30_000))
        assertTrue(
            PlayerPrefs.SUB_DELAY_CHOICES.all {
                it in -30_000..30_000
            }
        )
    }

    // Persisted per series+donor, legacy series key as
    // fallback, always clamped on read.
    @Test
    fun subtitleOffsetPersistsPerSeriesAndDonor() {
        val donorKey = PlayerPrefs.subOffsetDonorKey(
            42, "Soft sub · Yuki · 1080p"
        )
        assertEquals(
            "player_sub_offset_ms_42_soft_sub_yuki_1080p",
            donorKey
        )
        val stored = mapOf(
            donorKey!! to -12_000,
            PlayerPrefs.subDelaySeriesKey(42)!! to 3_000
        )
        assertEquals(
            -12_000,
            PlayerPrefs.subtitleOffsetMs(
                { stored[it] }, 42, "Soft sub · Yuki · 1080p"
            )
        )
        // Another donor falls back to the series value,
        // never to Yuki's offset.
        assertEquals(
            3_000,
            PlayerPrefs.subtitleOffsetMs(
                { stored[it] }, 42, "Soft sub · Other"
            )
        )
        // Out-of-range stored values clamp on read.
        assertEquals(
            30_000,
            PlayerPrefs.subtitleOffsetMs(
                { 99_000 }, 42, ""
            )
        )
        assertEquals(
            0,
            PlayerPrefs.subtitleOffsetMs({ null }, null, "Yuki")
        )
    }

    // Cue timing: positive = later (look up earlier
    // cue time), negative = earlier (look ahead). The
    // primary presentation road can only hold cues, so
    // its delay is the positive leg alone.
    @Test
    fun subtitleOffsetCueDirection() {
        val cues = listOf(
            SecondaryCue(1_000L, 3_000L, "Hello"),
            SecondaryCue(5_000L, 7_000L, "World")
        )
        assertEquals(
            "Hello", secondaryCueAtOffset(cues, 2_000L, 0)
        )
        // 4 s later: at 6 s the 2 s cue is showing.
        assertEquals(
            "Hello", secondaryCueAtOffset(cues, 6_000L, 4_000)
        )
        // 4 s earlier: at 2 s the 6 s cue is showing.
        assertEquals(
            "World", secondaryCueAtOffset(cues, 2_000L, -4_000)
        )
        assertEquals(
            6_000L, subtitleCueLookupPositionMs(2_000L, -4_000)
        )
        assertEquals(4_000L, subtitlePresentationDelayMs(4_000))
        assertEquals(0L, subtitlePresentationDelayMs(-4_000))
        assertEquals(
            30_000L, subtitlePresentationDelayMs(99_000)
        )
    }
}
