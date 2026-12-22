package com.xanyme.app

import com.xanyme.app.data.ExternalStreamProxy
import com.xanyme.app.ui.tv.TvEnterIntent
import com.xanyme.app.ui.tv.TvRailAction
import com.xanyme.app.ui.tv.TvRailKey
import com.xanyme.app.ui.tv.tvRailAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Proof12236ContractTest {
    @Test fun homeTapEntersHome() {
        // Patch B supersedes the 1.22.36 Stay: OK on the
        // showing Home door enters Home at the same place
        // (Stay was a dead press, nav stuck on Home).
        val action = tvRailAction(
            listOf("home", "search"), "home", 0, TvRailKey.CENTRE
        )
        assertEquals(
            TvRailAction.EnterPage("home", TvEnterIntent.RESTORE),
            action
        )
    }

    @Test fun externalMasterCarriesAllTracks() {
        val master = "#EXTM3U\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=5000000\n" +
            "variant.m3u8\n"
        val out = ExternalStreamProxy.rewritePlaylist(
            master, "https://example.com/master.m3u8",
            extraAudio = listOf(
                "Japanese" to "https://example.com/ja.m3u8",
                "Hindi" to "https://example.com/hi.m3u8"
            ),
            extraSubs = listOf(
                "English" to "https://example.com/en.vtt"
            )
        ) { it }
        assertTrue(out.contains("TYPE=AUDIO"))
        assertTrue(out.contains("Hindi"))
        assertTrue(out.contains("TYPE=SUBTITLES"))
        assertTrue(out.contains("AUDIO=\"xanyme-audio\""))
    }
}
