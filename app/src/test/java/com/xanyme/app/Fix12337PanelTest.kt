package com.xanyme.app

import com.xanyme.app.data.StreamEngine
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerQualityAction
import com.xanyme.app.ui.screens.ServerVariantQuality
import com.xanyme.app.ui.screens.buildServerTabBlocks
import com.xanyme.app.ui.screens.planServerQualities
import com.xanyme.app.ui.screens.stableServerIdentity
import org.junit.Assert.assertEquals
import org.junit.Test

// 1.23.37 panel blockers, exact-set fixtures:
// every assertion is the whole planned set as
// (action, slot, title, detail, label, link,
// type, audio, subtitle) tuples — never partial.
class Fix12337PanelTest {

    private fun tuples(
        rows: List<
            com.xanyme.app.ui.screens.PlannedServerQuality
            >
    ) = rows.map {
        listOf(
            it.action.name, it.slotId, it.title,
            it.detail ?: "", it.label,
            it.linkIndex.toString(), it.type,
            it.audioLanguage, it.subtitleLanguage
        )
    }

    @Test fun dedupeMergesOnlyExactIdentity() {
        val rows = planServerQualities(
            links = listOf(
                ServerLinkQuality(
                    1080, 0, true, "5 Mbps",
                    slotId = "s1", type = "dub",
                    audioLanguage = "Hindi"
                ),
                // Same height/detail, other audio:
                // a distinct quality, stays.
                ServerLinkQuality(
                    1080, 1, false, "5 Mbps",
                    slotId = "s1", type = "dub",
                    audioLanguage = "English"
                ),
                // Exact identity duplicate of link 0:
                // merges, winner keeps link 0.
                ServerLinkQuality(
                    1080, 2, false, "5 Mbps",
                    slotId = "s1", type = "dub",
                    audioLanguage = "Hindi"
                ),
                // Same everything, other slot: stays.
                ServerLinkQuality(
                    1080, 3, false, "5 Mbps",
                    slotId = "s2", type = "dub",
                    audioLanguage = "Hindi"
                )
            ),
            variants = listOf(
                // Stated action beside the playable
                // 1080p: distinct, title in detail.
                ServerVariantQuality(
                    1080, false, false,
                    detail = "5 Mbps", slotId = "s1",
                    title = "Server 1080p",
                    type = "dub",
                    audioLanguage = "Hindi"
                ),
                ServerVariantQuality(
                    720, false, false, slotId = "s1",
                    type = "dub",
                    audioLanguage = "Hindi"
                ),
                // Exact duplicate variant: merges.
                ServerVariantQuality(
                    720, true, false, slotId = "s1",
                    type = "dub",
                    audioLanguage = "Hindi"
                )
            )
        )
        assertEquals(
            listOf(
                listOf(
                    "LINK", "s1", "", "5 Mbps",
                    "1080p", "0", "dub", "Hindi", ""
                ),
                listOf(
                    "LINK", "s1", "", "5 Mbps",
                    "1080p", "1", "dub", "English", ""
                ),
                listOf(
                    "LINK", "s2", "", "5 Mbps",
                    "1080p", "3", "dub", "Hindi", ""
                ),
                listOf(
                    "STATED_VARIANT", "s1",
                    "Server 1080p",
                    "Server 1080p \u00b7 5 Mbps",
                    "1080p", "-1", "dub", "Hindi", ""
                ),
                listOf(
                    "STATED_VARIANT", "s1", "", "",
                    "720p", "-1", "dub", "Hindi", ""
                )
            ),
            tuples(rows)
        )
        // One tick owner: the playing link only.
        assertEquals(
            listOf(true, false, false, false, false),
            rows.map { it.selected && it.playing }
        )
        assertEquals(
            rows.size,
            rows.map { it.key }.distinct().size
        )
    }

    @Test fun autoSingleMasterBesideOneHeightFactless() {
        val rows = planServerQualities(
            links = listOf(
                ServerLinkQuality(
                    null, 5, true, null,
                    isMasterAuto = true,
                    slotId = "s1", type = "sub",
                    subtitleLanguage = "English"
                ),
                // Factless link: Default, detail kept.
                ServerLinkQuality(
                    null, 6, false, "Mirror",
                    slotId = "s1", type = "sub",
                    subtitleLanguage = "English"
                )
            ),
            variants = listOf(
                ServerVariantQuality(
                    720, false, false, slotId = "s1",
                    type = "sub",
                    subtitleLanguage = "English"
                ),
                // Factless stated: its title is label.
                ServerVariantQuality(
                    0, false, false, slotId = "s1",
                    title = "CAM", type = "sub",
                    subtitleLanguage = "English"
                )
            )
        )
        assertEquals(
            listOf(
                listOf(
                    "AUTO_LINK", "s1", "", "",
                    "Auto", "5", "sub", "", "English"
                ),
                listOf(
                    "STATED_VARIANT", "s1", "", "",
                    "720p", "-1", "sub", "", "English"
                ),
                listOf(
                    "LINK", "s1", "", "Mirror",
                    "Default", "6", "sub", "", "English"
                ),
                listOf(
                    "STATED_VARIANT", "s1", "CAM", "",
                    "CAM", "-1", "sub", "", "English"
                )
            ),
            tuples(rows)
        )
        // Master alone: exactly the one Auto row.
        val alone = planServerQualities(
            links = listOf(
                ServerLinkQuality(
                    null, 5, true, null,
                    isMasterAuto = true, slotId = "s1"
                )
            ),
            variants = emptyList()
        )
        assertEquals(
            listOf(
                listOf(
                    "AUTO_LINK", "s1", "", "",
                    "Auto", "5", "", "", ""
                )
            ),
            tuples(alone)
        )
        // One height, no master: no invented Auto.
        val single = planServerQualities(
            links = listOf(
                ServerLinkQuality(720, 0, true)
            ),
            variants = emptyList()
        )
        assertEquals(
            listOf(
                listOf(
                    "LINK", "", "", "",
                    "720p", "0", "", "", ""
                )
            ),
            tuples(single)
        )
    }

    @Test fun factlessTitleOrDefaultBandwidthTitle() {
        val rows = planServerQualities(
            links = emptyList(),
            variants = listOf(
                ServerVariantQuality(0, false, false),
                ServerVariantQuality(
                    0, false, false, title = "720"
                ),
                ServerVariantQuality(
                    0, false, false, slotId = "s1",
                    title = "Server HQ",
                    bitrate = 2_000_000
                )
            )
        )
        assertEquals(
            listOf(
                listOf(
                    "STATED_VARIANT", "s1",
                    "Server HQ", "Server HQ",
                    "2 Mbps", "-1", "", "", ""
                ),
                listOf(
                    "VARIANT", "", "", "",
                    "Default", "-1", "", "", ""
                ),
                listOf(
                    "VARIANT", "", "720", "",
                    "720", "-1", "", "", ""
                )
            ),
            tuples(rows)
        )
    }

    @Test fun stableIdentityShapeAndSlotBlocks() {
        // type|hoster|resolution|language|host|
        // bw:N|pin:N — quality facts dropped.
        assertEquals(
            "dub|vid|hindi|cdn.example",
            stableServerIdentity(
                "dub|vid|1080|hindi|cdn.example" +
                    "|bw:5000|pin:0"
            )
        )
        assertEquals(
            "dub|vid|hindi|cdn.example",
            stableServerIdentity(
                "dub|vid|720|hindi|cdn.example" +
                    "|bw:2000|pin:720|bw:2000"
            )
        )
        assertEquals("", stableServerIdentity(""))
        assertEquals(
            "dub|vid",
            stableServerIdentity("dub|vid")
        )

        fun row(
            server: String,
            group: String,
            language: String,
            resolution: Int,
            linkIndex: Int,
            slotId: String,
            stableKey: String
        ) = StreamEngine.QualityPanelRow(
            label = "$server ${resolution}p",
            group = group,
            server = server,
            language = language,
            resolution = resolution,
            linkIndex = linkIndex,
            slotId = slotId,
            stableKey = stableKey
        )
        val rows = listOf(
            row(
                "Vid", "Dub", "Hindi", 1080, 0, "s1",
                "dub|vid|1080|hindi|a.example|bw:1|pin:0"
            ),
            // Same slot, other height/pin: no split.
            row(
                "Vid", "Dub", "Hindi", 720, 1, "s1",
                "dub|vid|720|hindi|a.example|bw:2|pin:720"
            ),
            // Distinct slot, same name/type/stable:
            // never collapsed into s1.
            row(
                "Vid", "Dub", "Hindi", 1080, 2, "s2",
                "dub|vid|1080|hindi|a.example|bw:1|pin:0"
            ),
            // Same slot, other stated language:
            // still the one s1 block.
            row(
                "Vid", "Dub", "English", 480, 3, "s1",
                "dub|vid|480|english|a.example|bw:3|pin:0"
            ),
            // Slotless: stable identity groups its
            // heights, host twin stays separate.
            row(
                "Swift", "Soft sub", "Japanese",
                720, 4, "",
                "soft|swift|720|japanese|b.example|bw:0|pin:0"
            ),
            row(
                "Swift", "Soft sub", "Japanese",
                480, 5, "",
                "soft|swift|480|japanese|b.example|bw:0|pin:480"
            ),
            row(
                "Swift", "Soft sub", "Japanese",
                360, 6, "",
                "soft|swift|360|japanese|c.example|bw:0|pin:0"
            )
        )
        val entries = rows.indices.map {
            StreamEngine.QualityEntry(
                "q:$it", "q-row", it
            )
        }
        val blocks = buildServerTabBlocks(entries, rows)
        assertEquals(
            listOf(
                listOf(
                    "slot:s1", "Vid", "Hindi",
                    "0,1,3"
                ),
                listOf(
                    "slot:s2", "Vid", "Hindi", "2"
                ),
                listOf(
                    "stable:soft|swift|japanese|b.example",
                    "Swift", "Japanese", "4,5"
                ),
                listOf(
                    "stable:soft|swift|japanese|c.example",
                    "Swift", "Japanese", "6"
                )
            ),
            blocks.map {
                listOf(
                    it.slotId, it.server, it.language,
                    it.rows.joinToString(",") { r ->
                        r.index.toString()
                    }
                )
            }
        )
        assertEquals(
            blocks.size,
            blocks.map { it.key }.distinct().size
        )
        // Action enum referenced whole, no drift.
        assertEquals(
            listOf(
                "AUTO_VARIANT", "VARIANT",
                "AUTO_LINK", "LINK", "STATED_VARIANT"
            ),
            ServerQualityAction.values()
                .map { it.name }
        )
    }

    @Test fun manifestVariantSlotIdentityMergesLink() {
        // 1.23.38: stated link, manifest variant
        // and stated variant at one height are
        // distinct choices — all show.
        val rows = planServerQualities(
            links = listOf(
                ServerLinkQuality(
                    1080, 0, true, null,
                    slotId = "s1", type = "dub",
                    audioLanguage = "Hindi"
                )
            ),
            variants = listOf(
                ServerVariantQuality(
                    1080, false, true, slotId = "s1",
                    stated = false, type = "dub",
                    audioLanguage = "Hindi"
                ),
                ServerVariantQuality(
                    720, false, false, slotId = "s1",
                    stated = false, type = "dub",
                    audioLanguage = "Hindi"
                ),
                ServerVariantQuality(
                    1080, false, false, slotId = "s1",
                    title = "1080p", type = "dub",
                    audioLanguage = "Hindi"
                )
            )
        )
        assertEquals(
            listOf(
                listOf(
                    "AUTO_VARIANT", "", "", "",
                    "Auto", "-1", "", "", ""
                ),
                listOf(
                    "LINK", "s1", "", "",
                    "1080p", "0", "dub", "Hindi", ""
                ),
                listOf(
                    "VARIANT", "s1", "", "",
                    "1080p", "-1", "dub", "Hindi", ""
                ),
                listOf(
                    "STATED_VARIANT", "s1", "1080p",
                    "", "1080p", "-1", "dub",
                    "Hindi", ""
                ),
                listOf(
                    "VARIANT", "s1", "", "",
                    "720p", "-1", "dub", "Hindi", ""
                )
            ),
            tuples(rows)
        )
    }
}
