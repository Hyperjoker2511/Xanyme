package com.xanyme.app

import com.xanyme.app.data.CustomRepos
import com.xanyme.app.ui.screens.repoDisplayName
import com.xanyme.app.ui.tv.TV_RAIL_ITEMS
import com.xanyme.app.ui.tv.TV_TAB_ROUTES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.22.24 Sources redesign pure seams. Device D-pad/touch
 *  paths are owner phone+box proof. */
class SourcesRedesignContractTest {
    @Test fun sourcesDoorIsInstalledOnlyBothFaces() {
        assertEquals("installed", TV_RAIL_ITEMS[2].route)
        assertEquals("Sources", TV_RAIL_ITEMS[2].label)
        assertTrue("installed" in TV_TAB_ROUTES)
        assertFalse("sources" in TV_TAB_ROUTES)
        assertEquals("installed", BOTTOM_NAV.first { it.label == "Sources" }.route)
    }
    @Test fun addRepoNormalize() {
        assertEquals(
            "https://example.com/repo/index.min.json",
            CustomRepos.normalize(" https://example.com/repo ")
        )
        assertEquals(
            "https://example.com/repo/index.min.json",
            CustomRepos.normalize("https://example.com/repo/")
        )
        assertEquals(
            "https://example.com/index.min.json?k=1",
            CustomRepos.normalize("HTTPS://example.com?k=1")
        )
        assertNull(CustomRepos.normalize("http://example.com/repo"))
        assertNull(CustomRepos.normalize("example.com/repo"))
        assertNull(CustomRepos.normalize("https://exa mple.com/repo"))
    }
    @Test fun customRepoLabelsDistinguishSameHost() {
        assertEquals("Yuzono", repoDisplayName(
            "https://raw.githubusercontent.com/yuzono/anime-repo/repo/index.min.json"))
        assertEquals("owner/regional", repoDisplayName(
            "https://raw.githubusercontent.com/owner/regional/main/index.min.json"))
        assertEquals("other/regional", repoDisplayName(
            "https://raw.githubusercontent.com/other/regional/main/index.min.json"))
    }
}
