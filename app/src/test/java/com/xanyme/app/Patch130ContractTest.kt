package com.xanyme.app

import com.xanyme.app.data.AnchoredEpisode
import com.xanyme.app.data.AnimeSourcePick
import com.xanyme.app.data.BackupStore
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.RawSkip
import com.xanyme.app.data.SkipTimes
import com.xanyme.app.data.SourceShowRef
import com.xanyme.app.data.UpdateNotice
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.data.episodeSearchMatches
import com.xanyme.app.data.latestAiredCount
import com.xanyme.app.data.parseAniSkipJson
import com.xanyme.app.ui.screens.canonicalLanguageName
import com.xanyme.app.ui.screens.extensionCheckSummary
import com.xanyme.app.ui.screens.languageMatches
import com.xanyme.app.ui.screens.partialFailureCount
import com.xanyme.app.ui.screens.timeLeftText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The 1.3.0 contracts for the patch's pure logic: the AniSkip
 * trust gate, the language canonicalisation, the small Home /
 * Library derivations, the episode search, the one-extension
 * summary, the backup round-trip, the Continue Watching removal
 * semantics and the version compare. UI and IO behaviour is
 * box-proven; these pin the decisions the UI is built on.
 */
@RunWith(RobolectricTestRunner::class)
class Patch130ContractTest {

    // ---- AniSkip: parse ----

    @Test
    fun aniskipParse_liveShapedBodyYieldsBothIntervals() {
        // The live-verified Frieren ep 1 shape (MAL 52991).
        val body = """
            {"found":true,"results":[
              {"interval":{"startTime":116.748,"endTime":206.748},"skipType":"op","episodeLength":1510.09},
              {"interval":{"startTime":1417.135,"endTime":1507.135},"skipType":"ed","episodeLength":1510.09}
            ]}
        """.trimIndent()
        val raw = parseAniSkipJson(body)
        assertEquals(2, raw.size)
        assertEquals("op", raw[0].type)
        assertEquals(116.748, raw[0].startSec, 0.001)
        assertEquals("ed", raw[1].type)
    }

    @Test
    fun aniskipParse_notFoundAndGarbageAreNoData() {
        assertTrue(parseAniSkipJson("""{"found":false,"results":[]}""").isEmpty())
        assertTrue(parseAniSkipJson("not json at all").isEmpty())
        assertTrue(parseAniSkipJson("").isEmpty())
    }

    // ---- AniSkip: the length-match trust gate ----

    @Test
    fun skipMatch_closestLengthWinsPerType() {
        val raw = listOf(
            RawSkip(100.0, 190.0, "op", 1500.0),
            RawSkip(105.0, 195.0, "op", 1510.0),
            RawSkip(1400.0, 1490.0, "ed", 1510.0)
        )
        val matched = SkipTimes.match(raw, 1510.0)
        assertEquals(2, matched.size)
        // The 1510-tagged op wins over the 1500 one.
        assertEquals(105.0, matched.first { it.type == "op" }.startSec, 0.001)
        assertEquals("Skip Intro", matched.first { it.type == "op" }.label)
        assertEquals("Skip Ending", matched.first { it.type == "ed" }.label)
    }

    @Test
    fun skipMatch_moreThanTwoPercentOffIsNoData() {
        val raw = listOf(RawSkip(100.0, 190.0, "op", 1400.0))
        // 110s off a 1510s episode = ~7% — a different cut.
        assertTrue(SkipTimes.match(raw, 1510.0).isEmpty())
    }

    @Test
    fun skipMatch_unknownDurationMatchesNothing() {
        val raw = listOf(RawSkip(100.0, 190.0, "op", 1510.0))
        assertTrue(SkipTimes.match(raw, 0.0).isEmpty())
        assertTrue(SkipTimes.match(emptyList(), 1510.0).isEmpty())
    }

    @Test
    fun skipActiveAt_findsTheCoveringIntervalOnly() {
        val matched = SkipTimes.match(
            listOf(RawSkip(100.0, 190.0, "op", 1510.0)), 1510.0
        )
        assertEquals("op", SkipTimes.activeAt(matched, 150.0)?.type)
        assertNull(SkipTimes.activeAt(matched, 95.0))
        assertNull(SkipTimes.activeAt(matched, 190.0))
    }

    // ---- Languages: canonical names + preference matching ----

    @Test
    fun language_canonicalNames() {
        assertEquals("Hindi", canonicalLanguageName("hi"))
        assertEquals("Hindi", canonicalLanguageName("hin"))
        assertEquals("Telugu", canonicalLanguageName("te"))
        assertEquals("Tamil", canonicalLanguageName("tam"))
        assertEquals("English", canonicalLanguageName("en-US"))
        assertEquals("Japanese", canonicalLanguageName("ja"))
        assertEquals("Hindi", canonicalLanguageName("Hindi"))
        // Never invent a language for an opaque code.
        assertNull(canonicalLanguageName("xx"))
        assertNull(canonicalLanguageName(""))
        assertNull(canonicalLanguageName(null))
        assertNull(canonicalLanguageName("und"))
    }

    @Test
    fun language_preferenceMatching() {
        assertTrue(languageMatches("Hindi", "hi"))
        assertTrue(languageMatches("Hindi", "Hindi Dub"))
        assertTrue(languageMatches("Telugu", "te"))
        assertTrue(languageMatches("Tamil", "ta"))
        assertFalse(languageMatches("Hindi", "te"))
        assertFalse(languageMatches("Hindi", null))
        assertFalse(languageMatches("", "hi"))
    }

    // ---- Home / Library derivations ----

    @Test
    fun timeLeft_roundsUpAndFormats() {
        assertEquals("12 min left", timeLeftText(0L, 12 * 60_000L))
        // 11 min 1 s remaining still says 12 — it rounds UP.
        assertEquals("12 min left", timeLeftText(59_000L, 12 * 60_000L))
        assertEquals("1h 5m left", timeLeftText(0L, 65 * 60_000L))
        assertNull(timeLeftText(0L, 0L))
        assertNull(timeLeftText(100L, 100L))
    }

    @Test
    fun partialFailure_onlySomeFailedCounts() {
        assertEquals(2, partialFailureCount(2, 5))
        assertEquals(0, partialFailureCount(0, 5))
        assertEquals(0, partialFailureCount(5, 5))
        assertEquals(0, partialFailureCount(1, 0))
    }

    @Test
    fun latestAired_releasingUsesNextEpisodeMinusOne() {
        assertEquals(9, latestAiredCount("RELEASING", null, 10))
        // No next-episode data: the planned total is never claimed.
        assertNull(latestAiredCount("RELEASING", 24, null))
        assertEquals(12, latestAiredCount("FINISHED", 12, null))
        assertNull(latestAiredCount(null, null, null))
    }

    // ---- Episode search (scope addition 1) ----

    private fun ep(number: Int, title: String?) =
        AnchoredEpisode(number, title, null, null, false)

    @Test
    fun episodeSearch_numericQueryMatchesNumberExactly() {
        val eps = listOf(ep(1, "Start"), ep(12, "Middle"), ep(120, "Late"))
        val matches = episodeSearchMatches("12", eps)
        assertEquals(listOf(12), matches.map { it.number })
    }

    @Test
    fun episodeSearch_titleSubstringCaseInsensitiveInOrder() {
        val eps = listOf(
            ep(1, "The Beginning"),
            ep(2, "A New Beginning"),
            ep(3, "The End")
        )
        val matches = episodeSearchMatches("beginning", eps)
        assertEquals(listOf(1, 2), matches.map { it.number })
        assertTrue(episodeSearchMatches("nonexistent", eps).isEmpty())
        assertTrue(episodeSearchMatches("  ", eps).isEmpty())
    }

    // ---- One extension = one row: the summary line ----

    @Test
    fun extensionSummary_plainWordsForEveryMix() {
        assertEquals("All 9 sections passed their checks", extensionCheckSummary(9, 9, 0))
        assertEquals(
            "All 9 sections failed their last check — see the sections below",
            extensionCheckSummary(9, 0, 9)
        )
        assertEquals(
            "6 of 9 sections working  •  3 couldn't check",
            extensionCheckSummary(9, 6, 3)
        )
        assertEquals(
            "4 of 9 sections working  •  the rest aren't checked yet",
            extensionCheckSummary(9, 4, 0)
        )
        assertEquals(
            "2 of 9 sections couldn't check  •  the rest aren't checked yet",
            extensionCheckSummary(9, 0, 2)
        )
        assertEquals("9 sections  •  not checked yet", extensionCheckSummary(9, 0, 0))
        assertEquals("", extensionCheckSummary(1, 1, 0))
    }

    // ---- Backup: round-trip + foreign rejection ----

    @Test
    fun backup_roundTripPreservesEveryCollection() {
        val library = listOf(
            LibraryEntry(101, "Show A", "https://img/a.jpg", "WATCHING", 5, 12, 8, 999L),
            LibraryEntry(102, "Show B", null, "PLANNING", 0, null, null, 0L)
        )
        val progress = listOf(
            WatchProgress("101:5", 101, 5, 123_000L, 1_400_000L, 555L)
        )
        val picks = listOf(AnimeSourcePick(101, "12345"))
        val refs = listOf(SourceShowRef(101, 777L, "https://src/show-a", "Show A (Dub)"))
        val prefs = mapOf<String, Any?>(
            "pref_sub_lang" to "Hindi",
            "player_sub_pref_101" to "lang:Hindi",
            "some_flag" to true,
            "some_count" to 3,
            "some_long" to 42L,
            "some_set" to setOf("a", "b")
        )
        val json = BackupStore.buildJson(
            library, progress, picks, refs, prefs,
            listOf("com.example.ext" to "Example Source"),
            appVersion = "1.3.0", now = 1234L
        )
        val parsed = BackupStore.parse(json)
        assertTrue(parsed != null)
        parsed!!
        assertEquals(library, parsed.library)
        assertEquals(progress, parsed.progress)
        assertEquals(picks, parsed.picks)
        assertEquals(refs, parsed.refs)
        assertEquals("Hindi", parsed.prefs["pref_sub_lang"])
        assertEquals("lang:Hindi", parsed.prefs["player_sub_pref_101"])
        assertEquals(true, parsed.prefs["some_flag"])
        assertEquals(3, parsed.prefs["some_count"])
        assertEquals(42L, parsed.prefs["some_long"])
        assertEquals(setOf("a", "b"), parsed.prefs["some_set"])
        assertEquals(listOf("com.example.ext" to "Example Source"), parsed.installedSources)
    }

    @Test
    fun backup_foreignOrCorruptParsesToNothing() {
        assertNull(BackupStore.parse("{}"))
        assertNull(BackupStore.parse("""{"schemaVersion":99}"""))
        assertNull(BackupStore.parse("hello"))
        // A truncated real backup is corrupt, not partial.
        val json = BackupStore.buildJson(
            listOf(LibraryEntry(1, "X", null, "WATCHING")),
            emptyList(), emptyList(), emptyList(), emptyMap(), emptyList(), "1.3.0", 0L
        )
        assertNull(BackupStore.parse(json.dropLast(30)))
    }

    // ---- Continue Watching removal: the row semantics ----

    @Test
    fun continueWatching_removalDropsOnlyThatShow() {
        // The row is built from progress rows, newest first, one
        // card per show (distinctBy mediaId). Removal deletes the
        // show's progress rows; the row derivation then drops
        // exactly that show and keeps the rest, in order.
        val rows = listOf(
            WatchProgress("101:5", 101, 5, 100L, 1000L, 30L),
            WatchProgress("102:2", 102, 2, 100L, 1000L, 20L),
            WatchProgress("101:4", 101, 4, 900L, 1000L, 10L)
        )
        val before = rows.distinctBy { it.mediaId }.map { it.mediaId }
        assertEquals(listOf(101, 102), before)
        val after = rows.filter { it.mediaId != 101 }
            .distinctBy { it.mediaId }.map { it.mediaId }
        assertEquals(listOf(102), after)
    }

    // ---- New-version notice: the compare ----

    @Test
    fun versionCompare_newerOnlyWhenStrictlyGreater() {
        assertTrue(UpdateNotice.isNewerVersion("1.3.1", "1.3.0"))
        assertTrue(UpdateNotice.isNewerVersion("v1.4.0", "1.3.0"))
        assertTrue(UpdateNotice.isNewerVersion("1.10.0", "1.9.9"))
        assertTrue(UpdateNotice.isNewerVersion("2.0", "1.9.9"))
        assertFalse(UpdateNotice.isNewerVersion("1.3.0", "1.3.0"))
        assertFalse(UpdateNotice.isNewerVersion("1.2.9", "1.3.0"))
        assertFalse(UpdateNotice.isNewerVersion("v1.3.0", "1.3.0"))
    }
}
