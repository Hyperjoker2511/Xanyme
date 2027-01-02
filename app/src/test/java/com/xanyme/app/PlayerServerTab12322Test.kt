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
import com.xanyme.app.ui.screens.planServerQualities
import com.xanyme.app.ui.screens.plainServerFailureReason
import com.xanyme.app.ui.screens.playerSheetSectionsForDoor
import com.xanyme.app.ui.screens.subDubPill
import com.xanyme.app.ui.screens.volumeLevelForPercent
import com.xanyme.app.ui.screens.volumePercent
import com.xanyme.app.ui.screens.QualityPanelSnapshot
import com.xanyme.app.ui.screens.QualityPage
import com.xanyme.app.ui.screens.QualityStage
import com.xanyme.app.ui.screens.ServerTabBlock
import com.xanyme.app.ui.screens.buildQualityTypeChoices
import com.xanyme.app.ui.screens.dedupeDetailParts
import com.xanyme.app.ui.screens.frozenQualitySnapshot
import com.xanyme.app.ui.screens.nextLoadAllPending
import com.xanyme.app.ui.screens.nowPlayingLabel
import com.xanyme.app.ui.screens.playingToastLabel
import com.xanyme.app.ui.screens.qualityBackAction
import com.xanyme.app.ui.screens.qualityChoiceMatches
import com.xanyme.app.ui.screens.serverAccountingLabel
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
        // Flat seven gear rows (1.23.29): Source
        // under Quality & Servers, YouTube-style.
        assertEquals(
            listOf(
                "quality", "source", "subtitles", "audio",
                "speed", "display", "more"
            ),
            PLAYER_SETTINGS_GROUPS.map { it.first }
        )
        assertEquals(
            listOf(
                "Quality & Servers", "Source", "Subtitles",
                "Audio", "Playback speed", "Display & Fit",
                "More"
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
        assertEquals(
            "display", playerSettingsGroupForDoor("display")
        )
        assertEquals(
            "display", playerSettingsGroupForDoor("layout")
        )
        assertEquals(
            "display", playerSettingsGroupForDoor("fit")
        )
        // Legacy doors land in More, never a dead group.
        assertEquals(
            "more", playerSettingsGroupForDoor("more")
        )
        assertEquals(
            "more", playerSettingsGroupForDoor("playback")
        )
        assertEquals(
            "more", playerSettingsGroupForDoor("gestures")
        )
        assertEquals(
            "more", playerSettingsGroupForDoor("advanced")
        )
        // Quality reports "server" (screen checking);
        // list and other groups report "player".
        assertEquals("server", playerSheetDoorForGroup("quality"))
        assertEquals("player", playerSheetDoorForGroup(null))
        assertEquals("player", playerSheetDoorForGroup("display"))
        assertEquals("player", playerSheetDoorForGroup("more"))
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
        assertEquals(
            listOf("fit", "bright"),
            playerSheetSectionsForDoor("layout")
        )
        assertEquals(
            listOf(
                "skipnext", "sleep", "lock", "decoder",
                "external", "stats", "download"
            ),
            playerSheetSectionsForDoor("advanced")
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
        // Generic Sub is first-class: its own header,
        // never folded into Soft sub.
        assertEquals(
            "SUB", qualitySectionHeaderLabel("Sub")
        )
        assertEquals(
            "HARD SUB",
            qualitySectionHeaderLabel("Hard sub")
        )
        assertEquals(
            "SOFT SUB",
            qualitySectionHeaderLabel("Soft sub")
        )
        // No "Not stated" bucket/header (1.23.28):
        // an unstated type renders no header at all.
        assertEquals(
            "", qualitySectionHeaderLabel("Type not stated")
        )
        assertEquals("", qualitySectionHeaderLabel("  "))
    }

    @Test
    fun pendingDroppedKeysUniquePerIndex() {
        assertTrue(
            serverPendingRowKey("slot-a", "AniDB") !=
                serverPendingRowKey("slot-b", "AniDB")
        )
        assertTrue(
            serverDroppedRowKey("slot-a", "AniDB") !=
                serverDroppedRowKey("slot-b", "AniDB")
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
        assertEquals("Hard sub", subDubPill("Japanese · Hard sub"))
        assertEquals("Soft sub", subDubPill("Soft sub"))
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

        // Separate fixed links: NO fake Auto row
        // (1.23.28) — heights only, best first, the
        // playing link selected/playing exactly once.
        val multi = planServerQualities(
            links = listOf(
                ServerLinkQuality(360, 1, false),
                ServerLinkQuality(1080, 2, true),
                ServerLinkQuality(720, 3, false)
            ),
            variants = emptyList()
        )
        assertEquals(
            listOf("1080p", "720p", "360p"),
            multi.map { it.label }
        )
        assertTrue(multi.none { it.label == "Auto" })
        assertEquals(
            ServerQualityAction.LINK, multi[0].action
        )
        assertEquals(2, multi[0].linkIndex)
        assertTrue(multi[0].selected)
        assertTrue(multi[0].playing)
        assertEquals(1, multi.count { it.playing })

        // Playing master variants pin inside the
        // server; duplicate heights merge into ONE
        // row (1.23.27 deduped full qualities), one
        // Playing marker only.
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
            1, master.count { it.playing }
        )
        assertEquals(
            ServerQualityAction.VARIANT,
            master[2].action
        )
        // One tick owner (1.23.29): the playing row
        // keeps the only tick; the pinned-but-not-
        // playing row's selected is cleared.
        assertTrue(!master[2].selected)
        assertEquals(
            1, master.count { it.selected || it.playing }
        )
        assertEquals(
            ServerQualityAction.LINK,
            master[3].action
        )
    }

    private fun block(
        server: String, group: String, language: String
    ) = ServerTabBlock(
        key = server + language,
        sectionHeader = group,
        group = group,
        server = server,
        language = language,
        rows = emptyList()
    )

    private fun pending(
        name: String, type: String, failed: Boolean = false
    ) = com.xanyme.app.data.ExtensionBridge
        .PendingServerRow(
            name = name, failed = failed,
            slotId = "slot:$name", type = type
        )

    @Test
    fun firstChoiceTypeSplitByLanguageOnlyWhereSplit() {
        val choices = buildQualityTypeChoices(
            blocks = listOf(
                block("A", "Dub", "English"),
                block("B", "Dub", "Hindi"),
                block("C", "Soft sub", "Japanese"),
                block("D", "Hard sub", "Japanese")
            ),
            pending = listOf(
                pending("E English Dub", "dub"),
                pending("F", "sub", failed = true)
            ),
            droppedNames = emptyList(),
            currentType = "soft",
            currentLanguage = "Japanese"
        )
        // Playing type first; Dub splits by language,
        // Soft/Hard stay single choices.
        assertEquals(
            listOf(
                "Soft sub \u00b7 Japanese",
                "Dub \u00b7 English",
                "Dub \u00b7 Hindi",
                "Sub",
                "Hard sub \u00b7 Japanese"
            ),
            choices.map { it.label }
        )
        assertTrue(choices[0].isCurrent)
        val dubEnglish = choices[1]
        assertEquals(1, dubEnglish.readyCount)
        assertEquals(1, dubEnglish.pendingCount)
        // Filtering: chosen type+language only.
        assertTrue(
            qualityChoiceMatches(
                dubEnglish, "dub", "English"
            )
        )
        assertEquals(
            false,
            qualityChoiceMatches(
                dubEnglish, "dub", "Hindi"
            )
        )
        assertEquals(
            false,
            qualityChoiceMatches(
                dubEnglish, "soft", "English"
            )
        )
        // Non-split choice takes its whole type.
        assertTrue(
            qualityChoiceMatches(
                choices[0], "soft", "Korean"
            )
        )
    }

    @Test
    fun dedupedQualitiesAutoOnceHeightOnce() {
        val planned = planServerQualities(
            links = listOf(
                ServerLinkQuality(
                    1080, 1, true,
                    detail = "2.5 Mbps \u00b7 English audio"
                ),
                ServerLinkQuality(
                    1080, 2, false,
                    detail = "2.5 Mbps \u00b7 English subs"
                ),
                ServerLinkQuality(720, 3, false),
                ServerLinkQuality(720, 4, false)
            ),
            variants = emptyList()
        )
        // No adaptive master: no Auto at all, each
        // height exactly once.
        assertEquals(
            listOf("1080p", "1080p", "720p") // 1.23.33 distinct detail kept,
            planned.map { it.label }
        )
        assertEquals(
            0, planned.count { it.label == "Auto" }
        )
        assertEquals(
            1, planned.count { it.playing }
        )
        assertTrue(planned[0].playing)
        // Details stated once, short.
        assertEquals(
            "2.5 Mbps \u00b7 English audio \u00b7 " +
                "English subs",
            planned[0].detail
        )
        assertEquals(
            "1080p \u00b7 720p",
            dedupeDetailParts(
                "1080p \u00b7 720p", "1080p"
            )
        )
    }

    @Test
    fun nowPlayingToastAndAccounting() {
        assertEquals(
            "Megaplay \u00b7 Hard sub \u00b7 Japanese " +
                "\u00b7 1080p",
            nowPlayingLabel(
                "Megaplay", "hard", "Japanese", "1080p"
            )
        )
        assertEquals(
            "Playing Megaplay \u00b7 Dub \u00b7 720p",
            playingToastLabel("Megaplay", "dub", "720p")
        )
        assertEquals(
            "3 ready \u00b7 2 tap to load \u00b7 1 failed",
            serverAccountingLabel(3, 2, 1)
        )
        assertEquals("", serverAccountingLabel(0, 0, 0))
    }

    @Test
    fun frozenSnapshotAndBackAndLoadAll() {
        val first = QualityPanelSnapshot(
            rows = listOf(
                row("A", "Dub", "English", 1080, 0)
            ),
            pending = emptyList(),
            droppedNames = emptyList(),
            droppedSlotIds = emptyList(),
            droppedReasons = emptyMap()
        )
        val arrived = first.copy(
            rows = first.rows +
                row("B", "Dub", "English", 720, 1)
        )
        // Background arrival: frozen, counts unchanged.
        assertEquals(
            first,
            frozenQualitySnapshot(first, arrived, false)
        )
        // Explicit Load all refresh replaces it.
        assertEquals(
            arrived,
            frozenQualitySnapshot(first, arrived, true)
        )
        // Empty snapshot fills once.
        val empty = QualityPanelSnapshot(
            emptyList(), emptyList(), emptyList(),
            emptyList(), emptyMap()
        )
        assertEquals(
            first,
            frozenQualitySnapshot(empty, first, false)
        )
        // One list at a time (1.23.28): the server
        // list is the landing page — Back leaves
        // Quality; qualities/type-filter return to
        // the server list. No collapse/choices stage.
        assertEquals(
            "serverList",
            qualityBackAction(QualityStage.SERVERS, true)
        )
        assertEquals(
            "leave",
            qualityBackAction(QualityStage.SERVERS, false)
        )
        assertEquals(
            "serverList",
            qualityBackAction(QualityStage.CHOICES, false)
        )
        assertEquals(
            "leave",
            qualityBackAction(QualityPage.SERVER_LIST)
        )
        assertEquals(
            "serverList",
            qualityBackAction(QualityPage.SERVER_QUALITIES)
        )
        assertEquals(
            "serverList",
            qualityBackAction(QualityPage.TYPE_FILTER)
        )
        // Load all: serial untried only, never failed
        // or already attempted.
        val rows = listOf(
            pending("A", "dub", failed = true),
            pending("B", "dub"),
            pending("C", "dub")
        )
        assertEquals(
            "B", nextLoadAllPending(rows, emptySet())?.name
        )
        assertEquals(
            "C",
            nextLoadAllPending(
                rows, setOf("slot:B")
            )?.name
        )
        assertEquals(
            null,
            nextLoadAllPending(
                rows, setOf("slot:B", "slot:C")
            )
        )
    }
}
