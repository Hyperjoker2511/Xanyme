package com.xanyme.app

import com.xanyme.app.data.StreamEngine
import com.xanyme.app.ui.screens.PLAYER_SETTINGS_GROUPS
import com.xanyme.app.ui.screens.VOLUME_BOOST_CHOICES
import com.xanyme.app.ui.screens.playerSettingsBackReturnsToList
import com.xanyme.app.ui.screens.playerSettingsGroupForDoor
import com.xanyme.app.ui.screens.playerSettingsSectionsForGroup
import com.xanyme.app.ui.screens.playerSheetDoorForGroup
import com.xanyme.app.ui.screens.qualitySectionHeaderLabel
import com.xanyme.app.ui.screens.serverDroppedRowKey
import com.xanyme.app.ui.screens.serverPendingRowKey
import com.xanyme.app.ui.screens.volumeBoostPillSelected
import com.xanyme.app.ui.screens.volumeBoostValueLabel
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
 * Player sheet pure logic: list-first eight groups
 * (no Server tab; Quality = section -> server ->
 * qualities), old door strings preserved, one
 * 0-200% volume with visible boost, source-default
 * subtitles first, failure reasons short and honest
 * about whose side failed.
 */
class PlayerServerTab12322Test {

    @Test
    fun eightGroupsGearListQualityDoorPreserved() {
        assertEquals(
            listOf(
                "Playback", "Quality", "Audio",
                "Subtitles", "Gestures & seek",
                "Player layout", "Speed", "Advanced"
            ),
            PLAYER_SETTINGS_GROUPS.map { it.second }
        )
        assertEquals("player", normalizePlayerSheetDoor(null))
        assertEquals("player", normalizePlayerSheetDoor("gear"))
        // Gear opens the list; quick doors jump in.
        assertEquals(null, playerSettingsGroupForDoor(null))
        assertEquals(null, playerSettingsGroupForDoor("player"))
        assertEquals(
            "audio", playerSettingsGroupForDoor("audio")
        )
        assertEquals(
            "subtitles", playerSettingsGroupForDoor("subs")
        )
        assertEquals(
            "quality", playerSettingsGroupForDoor("quality")
        )
        assertEquals(
            "quality", playerSettingsGroupForDoor("server")
        )
        assertEquals(
            "speed", playerSettingsGroupForDoor("speed")
        )
        // Quality reports "server" (screen checking);
        // list and other groups report "player".
        assertEquals("server", playerSheetDoorForGroup("quality"))
        assertEquals("player", playerSheetDoorForGroup(null))
        assertEquals("player", playerSheetDoorForGroup("playback"))
        assertEquals("player", playerSheetDoorForGroup("layout"))
        assertEquals("audio", playerSheetDoorForGroup("audio"))
        assertEquals("subs", playerSheetDoorForGroup("subtitles"))
        assertEquals("speed", playerSheetDoorForGroup("speed"))
        assertEquals(
            "server", normalizePlayerSheetDoor("quality")
        )
        assertEquals(
            listOf("quality"),
            playerSheetSectionsForDoor("quality")
        )
        assertEquals(
            emptyList<String>(),
            playerSheetSectionsForDoor(null)
        )
        // Each section in exactly one group.
        val all = PLAYER_SETTINGS_GROUPS.flatMap {
            playerSettingsSectionsForGroup(it.first)
        }
        assertEquals(all.size, all.distinct().size)
    }

    @Test
    fun backReturnsToListOnlyWhenOpenedViaList() {
        assertTrue(
            playerSettingsBackReturnsToList("quality", true)
        )
        assertTrue(
            playerSettingsBackReturnsToList("audio", true)
        )
        // Quick-door group: Back closes.
        assertEquals(
            false,
            playerSettingsBackReturnsToList("quality", false)
        )
        // The list itself: Back closes.
        assertEquals(
            false,
            playerSettingsBackReturnsToList(null, true)
        )
        assertEquals(
            false,
            playerSettingsBackReturnsToList(null, false)
        )
    }

    @Test
    fun boostRowChoicesAndLabels() {
        assertEquals(
            listOf(
                "Off" to 100, "+2 dB" to 133,
                "+4 dB" to 167, "+6 dB" to 200
            ),
            VOLUME_BOOST_CHOICES
        )
        assertEquals("Off", volumeBoostValueLabel(0))
        assertEquals("+2 dB", volumeBoostValueLabel(198))
        assertEquals("+4 dB", volumeBoostValueLabel(402))
        assertEquals("+6 dB", volumeBoostValueLabel(600))
        // Off selected at any unboosted volume.
        assertTrue(volumeBoostPillSelected(100, 60, 0))
        assertTrue(volumeBoostPillSelected(133, 133, 198))
        assertEquals(
            false, volumeBoostPillSelected(100, 133, 198)
        )
        assertEquals(
            false, volumeBoostPillSelected(167, 133, 198)
        )
    }

    @Test
    fun qualityHeadersKeepDubSubHardSoftDistinct() {
        assertEquals(
            "DUB", qualitySectionHeaderLabel("Dub")
        )
        assertEquals(
            "HARD SUB",
            qualitySectionHeaderLabel("Hard sub")
        )
        assertEquals(
            "SOFT SUB",
            qualitySectionHeaderLabel("Soft sub")
        )
        assertEquals(
            "NOT STATED",
            qualitySectionHeaderLabel("Type not stated")
        )
        assertEquals(
            "NOT STATED", qualitySectionHeaderLabel("  ")
        )
    }

    @Test
    fun pendingDroppedKeysUniquePerIndex() {
        assertEquals(
            "server:pending:0:AniDB",
            serverPendingRowKey(0, "AniDB")
        )
        assertTrue(
            serverPendingRowKey(0, "AniDB") !=
                serverPendingRowKey(1, "AniDB")
        )
        assertTrue(
            serverDroppedRowKey(0, "AniDB") !=
                serverDroppedRowKey(1, "AniDB")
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
            "pending, not tried yet" to "Tap to load",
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
