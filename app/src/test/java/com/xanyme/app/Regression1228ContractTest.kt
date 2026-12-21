package com.xanyme.app

import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.screens.audioTrackIsDub
import com.xanyme.app.ui.screens.dubAudioPickIndex
import com.xanyme.app.ui.screens.originalAudioPickIndex
import com.xanyme.app.ui.screens.searchHideClaimsFirstResult
import com.xanyme.app.ui.screens.serverAudioIntentFor
import com.xanyme.app.ui.screens.episodeRangeFor
import com.xanyme.app.ui.screens.heroMetaLine
import com.xanyme.app.ui.screens.historyClaimIndex
import com.xanyme.app.ui.screens.parseSubType
import com.xanyme.app.ui.screens.skipPillVisible
import com.xanyme.app.ui.screens.subTypeLabel
import com.xanyme.app.ui.screens.videoLinkLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.22.8 guards (rows 77-79): dub evidence from separate
 * audio tracks beats the soft-sub fallback (never an explicit
 * title marker), and the Skip pill rides the controls chrome.
 * Pull-to-refresh (row 79) is a Compose gesture with no pure
 * seam; it is device-proof only. NOT run in the slim
 * [skip-tests] gate.
 */
class Regression1228ContractTest {

    // Row 77: the owner's dub version, labelled Soft sub in
    // 1.22.7 — no dub word in the title, subtitle files
    // present, the dub carried as a separate audio track.
    @Test
    fun dubAudioTrackBeatsSoftFallback() {
        assertEquals(
            "dub",
            parseSubType("HD-1 1080p", true, listOf("English"))
        )
        assertEquals(
            "dub",
            parseSubType("Vidstreaming", true, listOf("en"))
        )
        assertEquals(
            "dub",
            parseSubType("HD-2", true, listOf("Hindi"))
        )
        assertEquals(
            "dub",
            parseSubType("HD-2", true, listOf("hi-IN"))
        )
        assertEquals(
            "dub",
            parseSubType("HD-1", false, listOf("English Dub"))
        )
        assertEquals(
            "dub",
            parseSubType("HD-1", true, listOf("Spanish (Latino)"))
        )
        // One dub track among others is still dub evidence.
        assertEquals(
            "dub",
            parseSubType("HD-1", true, listOf("Japanese", "English"))
        )
    }

    // Row 77 guard rail: a soft-sub stream's own Japanese /
    // original audio must never relabel it Dub.
    @Test
    fun japaneseOrOriginalAudioStaysSoft() {
        assertEquals(
            "soft",
            parseSubType("HD-1 1080p", true, listOf("Japanese"))
        )
        assertEquals(
            "soft",
            parseSubType("HD-1", true, listOf("ja"))
        )
        assertEquals(
            "soft",
            parseSubType("HD-1", true, listOf("ja-JP"))
        )
        assertEquals(
            "soft",
            parseSubType("HD-1", true, listOf("Original"))
        )
        assertEquals(
            "soft",
            parseSubType("HD-1", true, listOf("Default", "Audio"))
        )
        assertEquals(
            "soft",
            parseSubType("HD-1", true, emptyList())
        )
        // No marker, no subs, no dub audio: still unknown,
        // never guessed.
        assertEquals(
            "",
            parseSubType("HD-1", false, listOf("Japanese"))
        )
    }

    // Explicit title markers keep their 1.22.7 meaning:
    // hard stays hard even with a dub audio file beside it,
    // explicit DUB stays Dub. A GENERIC "SUB" beside dub
    // audio is Dub since the 1.22.9 fresh review (dub
    // evidence outranks the generic word; only an explicit
    // "soft sub" stays Soft — see Regression1229).
    @Test
    fun explicitTitleMarkersWin() {
        assertEquals(
            "hard",
            parseSubType("H-SUB 1080p", true, listOf("English"))
        )
        assertEquals(
            "hard",
            parseSubType("Hardsub HD-1", false, listOf("Hindi Dub"))
        )
        assertEquals(
            "dub",
            parseSubType("SUB HD-2", true, listOf("English"))
        )
        assertEquals(
            "dub",
            parseSubType("DUB HD-1", true, listOf("Japanese"))
        )
        assertEquals(
            "dub",
            parseSubType("Dubbed 720p", false, emptyList())
        )
    }

    @Test
    fun audioTrackDubWords() {
        assertTrue(audioTrackIsDub("English Dub"))
        assertTrue(audioTrackIsDub("Dubbed"))
        assertTrue(audioTrackIsDub("Dub"))
        assertTrue(audioTrackIsDub("en-US"))
        assertTrue(audioTrackIsDub("Tamil"))
        assertFalse(audioTrackIsDub("Japanese"))
        assertFalse(audioTrackIsDub("jpn"))
        assertFalse(audioTrackIsDub("Original audio"))
        assertFalse(audioTrackIsDub("Unknown"))
        assertFalse(audioTrackIsDub(""))
        // 2-letter codes are also English words: never matched
        // inside a phrase.
        assertFalse(audioTrackIsDub("Watch it as is"))
    }

    // Grouping/labels follow the parsed type (row 69 shape):
    // the dub-audio server groups and reads as Dub.
    @Test
    fun dubAudioServerLabelledDub() {
        val subType = parseSubType("HD-1 1080p", true, listOf("English"))
        val link = VideoLink(
            url = "https://example.invalid/v",
            quality = "HD-1 1080p",
            subType = subType,
            hardSubbed = subType == "hard",
            resolution = 1080
        )
        assertEquals("Dub", subTypeLabel(link.subType))
        assertEquals("Dub · HD-1 · 1080p", videoLinkLabel(link))
    }

    // Row 78: pill only while controls show. chromeWanted is
    // the controls truth (tap on/off, auto-hide, lock, PiP,
    // loading, error, resume all fold into it).
    @Test
    fun skipPillRidesControls() {
        // Controls on, inside the interval: pill shows.
        assertTrue(
            skipPillVisible(
                chromeWanted = true, hasActiveSkip = true,
                autoSkip = false, overlayOpen = false
            )
        )
        // Controls off / auto-hidden / locked: gone with them,
        // even inside the interval.
        assertFalse(
            skipPillVisible(
                chromeWanted = false, hasActiveSkip = true,
                autoSkip = false, overlayOpen = false
            )
        )
        // Outside the interval: never.
        assertFalse(
            skipPillVisible(
                chromeWanted = true, hasActiveSkip = false,
                autoSkip = false, overlayOpen = false
            )
        )
        // Auto-skip: no pill ever (segment is skipped instead).
        assertFalse(
            skipPillVisible(
                chromeWanted = true, hasActiveSkip = true,
                autoSkip = true, overlayOpen = false
            )
        )
        // Overlay open: pill yields, as before.
        assertFalse(
            skipPillVisible(
                chromeWanted = true, hasActiveSkip = true,
                autoSkip = false, overlayOpen = true
            )
        )
    }

    // TV audit (1.22.8): episodes panel opens on the
    // playing episode's 50-block; absent current lands on
    // the nearest block at-or-before it, never stranded.
    @Test
    fun episodeRangeSyncsToCurrent() {
        val eps = (1..120).toList()
        assertEquals(0, episodeRangeFor(eps, 1))
        assertEquals(0, episodeRangeFor(eps, 50))
        assertEquals(1, episodeRangeFor(eps, 51))
        assertEquals(2, episodeRangeFor(eps, 120))
        // Special numbering: current in no block.
        assertEquals(1, episodeRangeFor(eps, 75))
        assertEquals(0, episodeRangeFor(listOf(1, 2, 200), 150))
        assertEquals(0, episodeRangeFor(listOf(50, 51), 1))
        assertEquals(0, episodeRangeFor(emptyList(), 5))
        assertEquals(0, episodeRangeFor(listOf(7), 7))
    }

    // TV audit: hero genres ONCE — chips on drops genres
    // from the meta line; chips off keeps them there.
    @Test
    fun heroGenresOnce() {
        val media = Media(
            id = 1,
            title = MediaTitle(english = "Show"),
            genres = listOf("Action", "Fantasy"),
            seasonYear = 2026,
            averageScore = 87
        )
        assertEquals(
            "ACTION · FANTASY · 2026 · ★ 8.7",
            heroMetaLine(media, includeGenres = true)
        )
        assertEquals(
            "2026 · ★ 8.7",
            heroMetaLine(media, includeGenres = false)
        )
        // Default keeps the shipped line (existing gates).
        assertEquals(heroMetaLine(media, true), heroMetaLine(media))
    }

    // TV audit: screen edges step BOTH ways + reset,
    // clamped to the floor..MAX band.
    @Test
    fun screenEdgesStepBothWays() {
        assertEquals(56, SafeMargins.steppedDp(48, 8))
        assertEquals(48, SafeMargins.steppedDp(56, -8))
        assertEquals(
            SafeMargins.MIN_DP,
            SafeMargins.steppedDp(SafeMargins.MIN_DP, -8)
        )
        assertEquals(
            SafeMargins.MAX_DP,
            SafeMargins.steppedDp(SafeMargins.MAX_DP, 8)
        )
        assertEquals(
            SafeMargins.DESIGN_MIN_DP,
            SafeMargins.resetDp()
        )
        // Round trip: in then out returns to the start.
        assertEquals(
            64,
            SafeMargins.steppedDp(
                SafeMargins.steppedDp(64, 8), -8
            )
        )
    }

    // Patch 5 sweep: every History row opens now
    // (source-only rows open their source page,
    // unopenable ones say so plainly), so the TV
    // claimant is simply the first row.
    @Test
    fun historyClaimIsFirstRow() {
        assertEquals(0, historyClaimIndex(listOf(5, 6)))
        assertEquals(0, historyClaimIndex(listOf(0, 6)))
        assertEquals(0, historyClaimIndex(listOf(-1, 0, 9)))
        assertEquals(0, historyClaimIndex(listOf(0, -3)))
        assertEquals(-1, historyClaimIndex(emptyList()))
    }

    // Fresh review: Dub label = playback. A picked Dub
    // server auto-picks its dub track (preferred language
    // first); Soft/Hard intent returns to the original.
    @Test
    fun dubServerPicksDubAudio() {
        val tracks = listOf("Japanese", "English", "Hindi")
        assertEquals(1, dubAudioPickIndex(tracks, emptyList()))
        assertEquals(2, dubAudioPickIndex(tracks, listOf("Hindi")))
        assertEquals(2, dubAudioPickIndex(tracks, listOf("hi")))
        // "orig" preference never names a dub.
        assertEquals(1, dubAudioPickIndex(tracks, listOf("orig")))
        // Preferred language absent: first dub still plays.
        assertEquals(
            1, dubAudioPickIndex(tracks, listOf("Spanish"))
        )
        // Manual pick outranks memory/preference order.
        assertEquals(
            2,
            dubAudioPickIndex(tracks, listOf("Hindi", "English"))
        )
        // No dub track carried: nothing to switch.
        assertEquals(
            -1,
            dubAudioPickIndex(
                listOf("Japanese", "Original"), emptyList()
            )
        )
        assertEquals(
            1,
            dubAudioPickIndex(
                listOf("ja", "English Dub"), emptyList()
            )
        )
        // Switch-back target: the named original.
        assertEquals(
            1, originalAudioPickIndex(listOf("English", "Japanese"))
        )
        assertEquals(
            1, originalAudioPickIndex(listOf("en", "Original audio"))
        )
        assertEquals(-1, originalAudioPickIndex(listOf("English")))
        assertEquals("dub", serverAudioIntentFor("dub"))
        assertEquals("original", serverAudioIntentFor("soft"))
        assertEquals("original", serverAudioIntentFor("hard"))
        assertEquals(null, serverAudioIntentFor(""))
    }

    // Fresh review: Search keyboard-hide gate existence
    // mirrors the composed branch; else reopen pill.
    @Test
    fun searchHideGateMatchesComposedKind() {
        // Series with results: first-result gate exists.
        assertTrue(
            searchHideClaimsFirstResult(
                false, false, "frieren", 0, 5, emptyList()
            )
        )
        // Blank query composes no gate even with results.
        assertFalse(
            searchHideClaimsFirstResult(
                false, false, "", 0, 5, emptyList()
            )
        )
        // Searching / error compose no gate.
        assertFalse(
            searchHideClaimsFirstResult(
                true, false, "frieren", 0, 5, emptyList()
            )
        )
        assertFalse(
            searchHideClaimsFirstResult(
                false, true, "frieren", 0, 5, emptyList()
            )
        )
        // Series, no results (source hits only): pill.
        assertFalse(
            searchHideClaimsFirstResult(
                false, false, "frieren", 0, 0, emptyList()
            )
        )
        // Episodes: streamingEpisodes existing is NOT
        // enough — a title must match the needle.
        assertFalse(
            searchHideClaimsFirstResult(
                false, false, "frieren", 1, 3,
                listOf("Episode 1", "Episode 2")
            )
        )
        assertTrue(
            searchHideClaimsFirstResult(
                false, false, "frieren", 1, 3,
                listOf("Frieren Episode 1")
            )
        )
    }
}
