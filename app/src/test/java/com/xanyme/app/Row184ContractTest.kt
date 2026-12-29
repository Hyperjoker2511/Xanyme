package com.xanyme.app

import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.plainReason
import com.xanyme.app.ui.tv.TvEnterIntent
import com.xanyme.app.ui.tv.TvRailAction
import com.xanyme.app.ui.tv.TvRailKey
import com.xanyme.app.ui.tv.tvRailAction
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.SocketException

/** Row 184: CW local-first/batched, VLC local subtitles,
 *  source timeouts/plain errors, Parsed dispatch. Pure
 *  seams only; device paths are owner phone+box proof. */
class Row184ContractTest {

    @Test fun downloadedSubtitleExtensionFromContent() {
        // Extension-less URL serving SRT: content wins, or
        // VLC picks the wrong parser and shows no cues.
        assertEquals(
            "srt",
            ExternalPlayer.subtitleFileExtension(
                "https://x.example/subs/en",
                "1\n00:00:01,000 --> 00:00:02,000\nHello"
            )
        )
        assertEquals(
            "vtt",
            ExternalPlayer.subtitleFileExtension(
                "https://x.example/subs/en.srt",
                "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHello"
            )
        )
        assertEquals(
            "ass",
            ExternalPlayer.subtitleFileExtension(
                "https://x.example/subs/en",
                "[Script Info]\n[Events]\nDialogue: 0,0:00:01.00"
            )
        )
        assertEquals(
            "srt",
            ExternalPlayer.subtitleFileExtension(
                "https://x.example/subs/en.srt?token=1", "unknown"
            )
        )
    }

    @Test fun plainErrorsForEmptyHosterClass() {
        assertEquals(
            "This source doesn't support playing this episode",
            plainReason(UnsupportedOperationException())
        )
        assertEquals(
            "The connection to the site broke",
            plainReason(SocketException("Connection reset"))
        )
        assertEquals(
            "The site took too long to answer",
            plainReason(
                java.util.concurrent.TimeoutException(
                    "source stage timed out"
                )
            )
        )
        // Our own named plain sentence passes through.
        assertEquals(
            "This source gave no servers for this episode",
            plainReason(
                IllegalStateException(
                    "This source gave no servers for this episode"
                )
            )
        )
    }

    @Test fun linkageErrorsSaySourceDoesntFitAppVersion() {
        // 1.23.11 (AniHub browse): a linkage failure's raw
        // signature message fell through to the bare generic
        // line. Every linkage-family name — bare and wrapped
        // in a cause chain — must give the update hint, never
        // the raw class.
        val expected =
            "This source doesn't fit this app version — " +
                "update the source, or the app"
        assertEquals(
            expected,
            plainReason(NoSuchMethodError("eu.kanade.Foo.bar()V"))
        )
        assertEquals(
            expected,
            plainReason(AbstractMethodError("eu.kanade.Foo.bar()V"))
        )
        assertEquals(
            expected,
            plainReason(NoClassDefFoundError("eu/kanade/Foo"))
        )
        assertEquals(
            expected,
            plainReason(IncompatibleClassChangeError("eu.kanade.Foo"))
        )
        assertEquals(
            expected,
            plainReason(LinkageError("loader constraint violation"))
        )
        assertEquals(
            expected,
            plainReason(
                RuntimeException(
                    "browse failed",
                    NoSuchMethodError("eu.kanade.Foo.bar()V")
                )
            )
        )
    }

    @Test fun navHomeCentreFreshRightRestore() {
        val routes = listOf("home", "search", "installed", "library")
        // Patch B supersedes 1.22.36: Centre on showing
        // Home enters Home RESTORE, never a dead Stay.
        assertEquals(
            TvRailAction.EnterPage("home", TvEnterIntent.RESTORE),
            tvRailAction(routes, "home", 0, TvRailKey.CENTRE)
        )
        assertEquals(
            TvRailAction.EnterPage("home", TvEnterIntent.RESTORE),
            tvRailAction(routes, "home", 2, TvRailKey.RIGHT)
        )
        assertEquals(
            TvRailAction.Navigate("home", armFreshTop = false),
            tvRailAction(routes, "library", 0, TvRailKey.CENTRE)
        )
    }
}
