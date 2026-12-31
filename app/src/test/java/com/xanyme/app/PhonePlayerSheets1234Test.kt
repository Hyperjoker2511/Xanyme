package com.xanyme.app

import com.xanyme.app.data.detailsSourcesStillChecking
import com.xanyme.app.data.phoneDetailsEpisodesHeader
import com.xanyme.app.data.phoneEpisodeUnavailableLabel
import com.xanyme.app.ui.screens.PLAYER_SHEET_PHONE_LABELS
import com.xanyme.app.ui.screens.cleanPhoneServerName
import com.xanyme.app.ui.screens.plainPhoneAudioLabel
import com.xanyme.app.ui.screens.plainPhoneQualityDetail
import com.xanyme.app.ui.screens.plainPhoneQualityGroup
import com.xanyme.app.ui.screens.plainPhoneVariantDetail
import com.xanyme.app.ui.screens.plainPhoneVariantLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.23.4 phone player sheets + Details instant episodes.
 *  Fixtures are the owner's proof-video strings. */
class PhonePlayerSheets1234Test {

    @Test
    fun phoneTabsFullLabelsNeverClipped() {
        assertEquals(
            listOf(
                // 1.23.18 row 692: five EQUAL tabs fit
                // 360dp, icon + label, nothing cut.
                "Audio", "Subs", "Quality",
                "Speed", "Server"
            ),
            PLAYER_SHEET_PHONE_LABELS.map { it.second }
        )
    }

    @Test
    fun audioLabelLanguageOnlyNoCodec() {
        assertEquals(
            "Japanese",
            plainPhoneAudioLabel(
                "Japanese \u2022 Stereo \u2022 MP4A-LATM"
            )
        )
        assertEquals(
            "English",
            plainPhoneAudioLabel(
                "English \u2022 Stereo \u2022 MP4A-LATM"
            )
        )
        assertEquals(
            "Original audio (in the video)",
            plainPhoneAudioLabel(
                "Original audio (in the video)"
            )
        )
    }

    @Test
    fun serverNameOnceAndClean() {
        assertEquals(
            "CatStream",
            cleanPhoneServerName(
                "CatStream \u2022 \u2022 audio \u2022 Subtitles " +
                    "English \u0e20\u0e32\u0e29\u0e32\u0e44\u0e17\u0e22 " +
                    "Bahasa Indonesia"
            )
        )
        assertEquals(
            "VidStreaming",
            cleanPhoneServerName(
                "VidStreaming \u2022 Espa\u00f1a \u2022 " +
                    "Espa\u00f1a audio"
            )
        )
        assertEquals(
            "VidStreaming",
            cleanPhoneServerName("VidStreaming \u2022 \u2022 audio")
        )
        assertEquals("HD-2", cleanPhoneServerName("HD-2"))
        assertEquals("Server", cleanPhoneServerName(""))
    }

    @Test
    fun qualityPlainSubDubAndResolution() {
        assertEquals(
            "Japanese \u2022 Sub",
            plainPhoneQualityGroup("Japanese \u2022 Soft sub")
        )
        assertEquals(
            "English \u2022 Dub",
            plainPhoneQualityGroup("English \u2022 Dub")
        )
        assertEquals(
            "1080p",
            plainPhoneVariantLabel("1080p (1920\u00d71080)")
        )
        assertEquals(
            "22 Mbps",
            plainPhoneVariantDetail(
                "22.22 Mbps \u00b7 Playing now"
            )
        )
        // Languages are the choice: subtitle list
        // stays (two-line detail wraps it), the single
        // audio language the label already names drops.
        assertEquals(
            "Subtitles: English, Thai, Indonesian",
            plainPhoneQualityDetail(
                "Audio: Japanese \u00b7 Subtitles: English, " +
                    "Thai, Indonesian"
            )
        )
        // Multi-audio is a real choice: it stays too.
        assertEquals(
            "Audio: Japanese, English \u00b7 " +
                "Subtitles: English",
            plainPhoneQualityDetail(
                "Audio: Japanese, English \u00b7 " +
                    "Subtitles: English"
            )
        )
        assertEquals(
            "Subtitles: built into video (English)",
            plainPhoneQualityDetail(
                "1080p AVC \u00b7 Audio: Japanese \u00b7 " +
                    "Subtitles: built into video (English)"
            )
        )
        assertEquals(
            "Subtitles: none from source",
            plainPhoneQualityDetail(
                "English dub \u00b7 no subtitles from source"
            )
        )
        assertEquals(
            "Your choice for this show",
            plainPhoneQualityDetail(
                "Audio: Japanese \u00b7 Your choice for this show"
            )
        )
        assertNull(
            plainPhoneQualityDetail("1080p AVC 10bit")
        )
    }

    @Test
    fun detailsHeaderNeverClaimsNoneWhileChecking() {
        // Full payload landed, sources still checking:
        // the exact f013 frame must read checking.
        assertEquals(
            "Episodes  \u2022  12 \u2014 checking sources\u2026",
            phoneDetailsEpisodesHeader(
                selectedCoverage = null,
                anchoredCount = 12,
                noSourcesInstalled = false,
                fullLoaded = true,
                anyChecking = true
            )
        )
        // Partial shell, matching not started yet.
        assertTrue(
            phoneDetailsEpisodesHeader(
                null, 12, false,
                fullLoaded = false, anyChecking = false
            ).contains("checking sources")
        )
        // Every source answered, none has it: only now
        // may the header say so.
        assertTrue(
            phoneDetailsEpisodesHeader(
                null, 12, false,
                fullLoaded = true, anyChecking = false
            ).contains("no installed source")
        )
        assertEquals(
            "Episodes  \u2022  12 of 12 episodes",
            phoneDetailsEpisodesHeader(
                "12 of 12 episodes", 12, false,
                fullLoaded = true, anyChecking = true
            )
        )
        assertTrue(detailsSourcesStillChecking(true, true))
        assertTrue(detailsSourcesStillChecking(false, false))
        assertFalse(detailsSourcesStillChecking(true, false))
        assertEquals(
            "Checking sources\u2026",
            phoneEpisodeUnavailableLabel(null, true)
        )
        assertEquals(
            "Not on any installed source",
            phoneEpisodeUnavailableLabel(null, false)
        )
    }

    /** Phone sheet clean-up (owner: all features, no
     *  clutter; TV protected): big rows, two-line
     *  Quality detail, technical pills/rows out of the
     *  phone quick sheets, 48dp touch pills — every
     *  change phone-gated, TV geometry/text exact. */
    @Test
    fun phoneSheetsBigRowsTvUntouched() {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        val panels = File(
            root,
            "com/xanyme/app/ui/screens/PlayerPanels.kt"
        ).readText()
        // Phone geometry (1.23.18 row 692): compact
        // Quality rows phone 64dp / TV 56, detail one
        // line only where it differs, no blank
        // reserved slots; ordinary rows stay big.
        assertTrue(
            panels.contains(
                "if (isTv) du(56f) else 64.dp"
            )
        )
        assertTrue(
            panels.contains(
                "maxLines = if (reserveDetailHeight) 1 else 2"
            )
        )
        assertTrue(
            panels.contains(
                "min = if (isTv) du(54f) else 60.dp"
            )
        )
        assertTrue(panels.contains(".fillMaxHeight(0.85f)"))
        assertTrue(
            panels.contains(
                "vertical = if (isTv) 0.dp else 10.dp"
            )
        )
        // 48dp phone boost + subtitle-sync pills.
        assertEquals(
            2,
            panels.split(
                "if (isTv) 42.dp else 48.dp"
            ).size - 1
        )
        // Five EQUAL tabs (row 692): no scrolling
        // switcher row, nothing cut at 360dp.
        assertTrue(
            panels.contains("Five EQUAL tabs (1.23.18)")
        )
        assertFalse(panels.contains("animateScrollTo("))
        assertFalse(panels.contains("selectedPillX"))
        // Technical clutter out of phone quick sheets;
        // stats feature kept in gear More, plain words.
        assertTrue(
            panels.contains("val showStreamInfoSlot = isTv &&")
        )
        assertTrue(
            panels.contains(
                "if (isTv) item(key = \"q:stats-hud\")"
            )
        )
        assertTrue(
            panels.contains("label = \"Playback numbers\"")
        )
        // TV exact: heights, one-line detail/header,
        // stats row text, drawer width.
        assertTrue(panels.contains("du(420f)"))
        // TV drawer rows 56, headers 32 (row 692).
        assertTrue(
            panels.contains(
                "min = if (truncate) {" 
            )
        )
        assertTrue(
            panels.contains("if (isTv) du(32f) else 40.dp")
        )
        assertTrue(
            panels.contains("maxLines = if (truncate) 1")
        )
        assertTrue(
            panels.contains(
                "label = \"Stats for nerds overlay\""
            )
        )
        assertTrue(
            panels.contains("Modifier.height(du(56f))")
        )
    }
}
