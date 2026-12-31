package com.xanyme.app

import com.xanyme.app.data.StreamEngine
import com.xanyme.app.ui.screens.PLAYER_SHEET_TABS
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerQualityAction
import com.xanyme.app.ui.screens.ServerVariantQuality
import com.xanyme.app.ui.screens.autoSubtitleLabel
import com.xanyme.app.ui.screens.boostMbForPercent
import com.xanyme.app.ui.screens.buildServerTabBlocks
import com.xanyme.app.ui.screens.normalizePlayerSheetDoor
import com.xanyme.app.ui.screens.oneRowPerLanguage
import com.xanyme.app.ui.screens.planServerQualities
import com.xanyme.app.ui.screens.plainServerFailureReason
import com.xanyme.app.ui.screens.playerSheetSectionsForDoor
import com.xanyme.app.ui.screens.subDubPill
import com.xanyme.app.ui.screens.volumeLevelForPercent
import com.xanyme.app.ui.screens.volumePercent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.23.22 merged player sheet: five tabs, one Server
 * tab (section -> server -> qualities), one 0-200%
 * volume, source-default subtitles first, failure
 * reasons short and honest about whose side failed.
 */
class PlayerServerTab12322Test {

    @Test
    fun fiveTabsGearPlayerQualityDoorLandsOnServer() {
        assertEquals(
            listOf("Audio", "Subs", "Server", "Speed", "Player"),
            PLAYER_SHEET_TABS.map { it.second }
        )
        assertEquals("player", normalizePlayerSheetDoor(null))
        assertEquals("player", normalizePlayerSheetDoor("gear"))
        // Old Quality doors keep working: they open Server.
        assertEquals("server", normalizePlayerSheetDoor("quality"))
        assertEquals(
            listOf("server"),
            playerSheetSectionsForDoor("quality")
        )
        assertEquals(
            playerSheetSectionsForDoor("player"),
            playerSheetSectionsForDoor(null)
        )
    }

    @Test
    fun failureReasonsShortAndSayWhoseSide() {
        val cases = mapOf(
            null to "Server didn't answer",
            "HTTP 403" to "Server blocked us",
            "HTTP 429" to "Server asked us to wait",
            "Timed out" to "Server took too long",
            "HTTP 404" to "Server has no episode",
            "No stream." to "Server has no episode",
            "HTTP 503" to "Server error, try again",
            "Link format not recognised" to
                "Our link handling failed",
            "Link the player can't use" to
                "Our link handling failed",
            "pending, not tried yet" to "We didn't try yet",
            "something odd" to "Couldn't play this server"
        )
        for ((raw, expected) in cases) {
            val plain = plainServerFailureReason(raw)
            assertEquals(expected, plain)
            assertTrue(
                plain,
                plain.split(" ").size <= 5
            )
        }
    }

    @Test
    fun subDubPillVerbatim() {
        assertEquals("Sub", subDubPill("Japanese · Hard sub"))
        assertEquals("Sub", subDubPill("Soft sub"))
        assertEquals("Dub", subDubPill("English · Dub"))
        assertEquals(null, subDubPill("Type not stated"))
    }

    @Test
    fun oneVolumeZeroToTwoHundred() {
        assertEquals(100, volumePercent(1f, 0))
        assertEquals(50, volumePercent(0.5f, 0))
        assertEquals(150, volumePercent(1f, 300))
        assertEquals(200, volumePercent(1f, 600))
        // Legacy +10 dB reads as the 200% ceiling.
        assertEquals(200, volumePercent(1f, 1000))
        assertEquals(0.5f, volumeLevelForPercent(50))
        assertEquals(1f, volumeLevelForPercent(200))
        assertEquals(0, boostMbForPercent(100))
        assertEquals(300, boostMbForPercent(150))
        assertEquals(600, boostMbForPercent(200))
    }

    @Test
    fun sourceDefaultSubtitleLabel() {
        assertEquals(
            "Auto \u00b7 English (source default)",
            autoSubtitleLabel("English")
        )
        assertEquals(
            "Auto (source default)",
            autoSubtitleLabel(null)
        )
    }

    @Test
    fun oneSubtitleRowPerLanguageBestKept() {
        data class Track(
            val label: String,
            val lang: String?,
            val selected: Boolean,
            val rank: Int
        )
        val rows = oneRowPerLanguage(
            listOf(
                Track("English SDH", "English", false, 2),
                Track("English", "English", false, 0),
                Track("Hindi", "Hindi", true, 2),
                Track("Hindi plain", "Hindi", false, 0),
                Track("Mystery", null, false, 0)
            ),
            languageOf = { it.lang },
            selectedOf = { it.selected },
            rankOf = { it.rank }
        )
        assertEquals(
            listOf("English", "Hindi"),
            rows.map { it.first }
        )
        // Plain English beats SDH; selected Hindi wins.
        assertEquals("English", rows[0].second.label)
        assertEquals("Hindi", rows[1].second.label)
    }

    private fun row(
        server: String,
        group: String,
        language: String,
        resolution: Int,
        linkIndex: Int
    ) = StreamEngine.QualityPanelRow(
        label = "$server ${resolution}p",
        group = group,
        server = server,
        language = language,
        resolution = resolution,
        linkIndex = linkIndex
    )

    @Test
    fun serverBlocksNameOnceInSectionOrder() {
        val rows = listOf(
            row("Megaplay", "Hard sub", "Japanese", 1080, 0),
            row("Swift", "Dub", "English", 720, 1),
            row("Megaplay", "Hard sub", "Japanese", 720, 2),
            row("Megaplay", "Hard sub", "English", 1080, 3)
        )
        val entries = listOf(
            StreamEngine.QualityEntry(
                "qg:hard", "q-group", headerText = "Hard sub"
            ),
            StreamEngine.QualityEntry("q:0", "q-row", 0),
            StreamEngine.QualityEntry("q:2", "q-row", 2),
            StreamEngine.QualityEntry("q:3", "q-row", 3),
            StreamEngine.QualityEntry(
                "qg:dub", "q-group", headerText = "Dub"
            ),
            StreamEngine.QualityEntry("q:1", "q-row", 1)
        )
        val blocks = buildServerTabBlocks(entries, rows)
        assertEquals(3, blocks.size)
        assertEquals("Megaplay", blocks[0].server)
        assertEquals("Hard sub", blocks[0].sectionHeader)
        assertEquals(
            listOf(0, 2),
            blocks[0].rows.map { it.index }
        )
        // Same server, other language: its own choice.
        assertEquals("English", blocks[1].language)
        assertEquals("Swift", blocks[2].server)
        assertEquals("Dub", blocks[2].sectionHeader)
    }

    @Test
    fun qualitiesAutoPlusHeightsSinglePlaysDirect() {
        val single = planServerQualities(
            links = listOf(ServerLinkQuality(1080, 7, true)),
            variants = emptyList()
        )
        assertEquals(1, single.size)
        assertEquals("1080p", single[0].label)
        assertEquals(7, single[0].linkIndex)

        val multi = planServerQualities(
            links = listOf(
                ServerLinkQuality(360, 1, false),
                ServerLinkQuality(1080, 2, true),
                ServerLinkQuality(720, 3, false)
            ),
            variants = emptyList()
        )
        assertEquals(
            listOf("Auto", "1080p", "720p", "360p"),
            multi.map { it.label }
        )
        assertEquals(
            ServerQualityAction.AUTO_LINK,
            multi[0].action
        )
        assertEquals(2, multi[0].linkIndex)
        assertTrue(multi[1].selected)

        // Playing master variants pin inside the server;
        // a separate link height the master lacks stays.
        val master = planServerQualities(
            links = listOf(
                ServerLinkQuality(1080, 2, true),
                ServerLinkQuality(480, 4, false)
            ),
            variants = listOf(
                ServerVariantQuality(1080, false, true),
                ServerVariantQuality(720, true, true)
            )
        )
        assertEquals(
            listOf("Auto", "1080p", "720p", "480p"),
            master.map { it.label }
        )
        assertEquals(
            ServerQualityAction.AUTO_VARIANT,
            master[0].action
        )
        assertEquals(
            ServerQualityAction.VARIANT,
            master[2].action
        )
        assertTrue(master[2].selected)
        assertEquals(
            ServerQualityAction.LINK,
            master[3].action
        )
    }
}
