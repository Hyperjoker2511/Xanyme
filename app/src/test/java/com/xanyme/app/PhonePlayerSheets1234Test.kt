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

/** 1.23.4 phone player sheets + Details instant episodes.
 *  Fixtures are the owner's proof-video strings. */
class PhonePlayerSheets1234Test {

    @Test
    fun phoneTabsFullLabelsNeverClipped() {
        assertEquals(
            listOf(
                "Audio", "Subtitles", "Quality",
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
        assertNull(
            plainPhoneQualityDetail(
                "Audio: Japanese \u00b7 Subtitles: English, " +
                    "Thai, Indonesian"
            )
        )
        assertEquals(
            "Your choice for this show",
            plainPhoneQualityDetail(
                "Audio: Japanese \u00b7 Your choice for this show"
            )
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
}
