package com.xanyme.app

import com.xanyme.app.data.InstalledSource
import com.xanyme.app.data.SourceInfo
import com.xanyme.app.data.catalogueAvailable
import com.xanyme.app.data.mergeCatalogueRows
import com.xanyme.app.data.sourceIdentityKey
import com.xanyme.app.ui.screens.playerPanelSections
import com.xanyme.app.ui.screens.subtitleTimingLabel
import com.xanyme.app.ui.screens.volumeBoostLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.22.6 Option A guards: quick doors open ONLY their section
 * (no two doors land on the same screen), the gear opens the
 * full grouped list in mockup order, and the new row labels
 * name their real values. NOT run in the slim [skip-tests] gate.
 */
class Regression1226ContractTest {

    @Test
    fun quickDoorsOpenOnlyTheirSection() {
        assertEquals(listOf("audio"), playerPanelSections("audio"))
        assertEquals(listOf("quality"), playerPanelSections("quality"))
        assertEquals(
            listOf("subs", "sublook"),
            playerPanelSections("subs")
        )
        // No quick door shows the full list's groups.
        for (door in listOf("audio", "subs", "quality")) {
            assertFalse("episode" in playerPanelSections(door))
            assertFalse("more" in playerPanelSections(door))
        }
    }

    @Test
    fun gearOpensFullListInMockupOrder() {
        assertEquals(
            listOf(
                "episode", "sublook", "audiolook",
                "playback", "skipnext", "more"
            ),
            playerPanelSections(null)
        )
    }

    @Test
    fun newRowLabelsNameRealValues() {
        assertEquals("On time", subtitleTimingLabel(0))
        assertEquals("0.5s later", subtitleTimingLabel(500))
        assertEquals("1s later", subtitleTimingLabel(1000))
        assertEquals("2s later", subtitleTimingLabel(2000))
        assertEquals("Off", volumeBoostLabel(0))
        assertEquals("+3 dB", volumeBoostLabel(300))
        assertEquals("+10 dB", volumeBoostLabel(1000))
    }

    // Row 65: Sources crash after uninstall — duplicate raw ids
    // across installed/available sections (same id, two pkgs;
    // multi-source blank-id fallback pkg|name) must yield
    // distinct namespaced LazyColumn keys.
    @Test
    fun duplicateSourceIdsGetDistinctKeys() {
        fun row(id: String, name: String, pkg: String) = SourceInfo(
            id = id, name = name, language = "en", version = "1",
            repoUrl = "https://example.invalid/index.min.json",
            implemented = true, pkg = pkg,
            apkUrl = "https://example.invalid/$pkg.apk", versionCode = 1
        )
        val twinA = row("42", "SameName", "pkg.a")
        val twinB = row("42", "SameName", "pkg.b")
        val multi1 = row("pkg.multi|One", "One", "pkg.multi")
        val multi2 = row("pkg.multi|Two", "Two", "pkg.multi")
        val merged = mergeCatalogueRows(listOf(twinA, twinB, multi1, multi2))
        assertEquals(4, merged.size)
        val availKeys = merged.map {
            "avail-" + sourceIdentityKey(it.pkg, it.name) +
                "|" + it.repoUrl + "|" + it.id
        }
        assertEquals(availKeys.size, availKeys.toSet().size)
        // Installed twin + its catalogue twin after uninstall:
        // section namespaces keep keys apart.
        val installed = InstalledSource(
            id = "42", name = "SameName", language = "en",
            version = "1", repoUrl = twinA.repoUrl, pkg = "pkg.a"
        )
        val instKey = "inst-" +
            sourceIdentityKey(installed.pkg, installed.name) +
            "|" + installed.id
        assertTrue(instKey !in availKeys)
        // While installed, only the other twin is available;
        // after uninstall both return without key collision.
        assertEquals(
            listOf("pkg.multi", "pkg.b", "pkg.multi"),
            catalogueAvailable(merged, listOf(installed)).map { it.pkg }
        )
        assertEquals(4, catalogueAvailable(merged, emptyList()).size)
    }
}
