package com.xanyme.app

import com.xanyme.app.data.LastPlayedIdentity
import com.xanyme.app.data.PendingPlayDecision
import com.xanyme.app.data.detailsSeedFresh
import com.xanyme.app.data.encodeLastPlayed
import com.xanyme.app.data.lastPlayedFastPathAllowed
import com.xanyme.app.data.orderLastPlayedFirst
import com.xanyme.app.data.parseLastPlayed
import com.xanyme.app.data.pendingPlayDecision
import com.xanyme.app.ui.screens.encodePlaybackIntent
import com.xanyme.app.ui.screens.lastPlayedAsIntent
import com.xanyme.app.ui.screens.parsePlaybackIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Patch A (1.22.68 diagnosis §1): Resume remembers what
 * played. Last-played identity persisted on first frame,
 * separate from the manual intent; direct one-source
 * manual-lane fast path; matching background fallback;
 * seed retention; matcher TTL refresh + paired cache +
 * last-played first; pending tap timeout/all-fail picker;
 * drain yields. Pure policy driven directly; source
 * contracts pin the wiring. Device proof still owed.
 */
class ResumeLastPlayedContractTest {

    private fun identity(
        mediaId: Int = 42,
        sourceId: Long = 7L,
        sourcePkg: String = "eu.example.anistream",
        sourceName: String = "Anistream",
        serverName: String = "Abyss Hindi",
        type: String = "dub"
    ) = LastPlayedIdentity(
        mediaId = mediaId,
        sourceId = sourceId,
        sourcePkg = sourcePkg,
        sourceName = sourceName,
        animeUrl = "/anime/show-42",
        animeTitle = "Show 42",
        episodeUrl = "/anime/show-42/ep-5",
        episodeNumber = 5,
        serverName = serverName,
        serverLanguage = "Hindi",
        type = type,
        quality = "Abyss Hindi 1080p",
        resolution = 1080,
        audioLang = "Hindi",
        subtitleMode = "auto",
        subtitleLang = "English",
        playedAtMs = 1_700_000_000_000L
    )

    // ---- identity record ----

    @Test
    fun identityRoundTripsEveryField() {
        val id = identity()
        assertEquals(id, parseLastPlayed(encodeLastPlayed(id)))
    }

    @Test
    fun identityKeepsServerLanguage() {
        // Abyss Hindi must lead again, never Abyss Japanese.
        val parsed = parseLastPlayed(
            encodeLastPlayed(identity())
        )!!
        assertEquals("Abyss Hindi", parsed.serverName)
        assertEquals("Hindi", parsed.serverLanguage)
        assertEquals("dub", parsed.type)
        assertEquals(1080, parsed.resolution)
    }

    @Test
    fun halfIdentityIsRejected() {
        assertNull(parseLastPlayed(null))
        assertNull(parseLastPlayed(""))
        assertNull(parseLastPlayed("1\t42"))
        // No show URL: Resume cannot use it.
        assertNull(
            parseLastPlayed(
                encodeLastPlayed(
                    identity().copy(animeUrl = "")
                )
            )
        )
        // No source: same.
        assertNull(
            parseLastPlayed(
                encodeLastPlayed(
                    identity().copy(sourceId = 0L)
                )
            )
        )
    }

    @Test
    fun identityIsSeparateFromManualIntent() {
        // Ranking shape only: building it writes no intent
        // record, and the intent codec never reads an
        // identity record as an intent.
        val asIntent = lastPlayedAsIntent(identity())!!
        assertEquals("Abyss Hindi", asIntent.server)
        assertEquals("dub", asIntent.type)
        assertNull(lastPlayedAsIntent(null))
        assertNull(
            parsePlaybackIntent(encodeLastPlayed(identity()))
                ?.takeIf { it.server == "Abyss Hindi" }
        )
        // The intent record shape is unchanged.
        val intent = parsePlaybackIntent(
            encodePlaybackIntent(asIntent)
        )!!
        assertEquals("Abyss Hindi", intent.server)
    }

    // ---- fast-path gate ----

    private fun allowed(
        id: LastPlayedIdentity? = identity(),
        preferred: String? = null,
        exclusive: Boolean = false,
        exclude: Set<Long> = emptySet(),
        enabled: Set<Long> = setOf(7L, 9L),
        pkg: String? = "eu.example.anistream"
    ) = lastPlayedFastPathAllowed(
        identity = id,
        mediaId = 42,
        preferredSourceId = preferred,
        exclusive = exclusive,
        exclude = exclude,
        enabledSourceIds = enabled,
        pkgBySourceId = mapOf(7L to pkg)
    )

    @Test
    fun fastPathRunsForAutoAndNoPick() {
        assertTrue(allowed())
        assertTrue(allowed(preferred = "auto"))
        assertTrue(allowed(preferred = ""))
        assertTrue(allowed(preferred = "7"))
        assertTrue(allowed(preferred = "Anistream"))
    }

    @Test
    fun manualPickOfAnotherSourceWins() {
        assertFalse(allowed(preferred = "9"))
        assertFalse(
            allowed(preferred = "9", exclusive = true)
        )
        assertFalse(allowed(preferred = "Gotaku"))
        assertTrue(
            allowed(preferred = "7", exclusive = true)
        )
    }

    @Test
    fun fastPathRefusesDeadOrForeignIdentity() {
        assertFalse(allowed(id = null))
        assertFalse(allowed(id = identity(mediaId = 43)))
        assertFalse(allowed(exclude = setOf(7L)))
        assertFalse(allowed(enabled = setOf(9L)))
        // Twin guard: another package owns the id now.
        assertFalse(allowed(pkg = "eu.example.other"))
        // Unknown package decides nothing.
        assertTrue(allowed(pkg = null))
        assertTrue(
            allowed(id = identity(sourcePkg = ""))
        )
    }

    // ---- ordering ----

    @Test
    fun manualPickThenLastPlayedThenRest() {
        assertEquals(
            listOf(9L, 7L, 3L, 5L),
            orderLastPlayedFirst(
                listOf(3L, 5L, 7L, 9L),
                manualPickId = 9L,
                lastPlayedSourceId = 7L
            )
        )
        assertEquals(
            listOf(7L, 3L, 5L),
            orderLastPlayedFirst(
                listOf(3L, 5L, 7L), null, 7L
            )
        )
        assertEquals(
            listOf(3L, 5L),
            orderLastPlayedFirst(listOf(3L, 5L), 9L, 7L)
        )
    }

    // ---- pending tap ----

    @Test
    fun pendingTapFiresWaitsOrPickers() {
        assertEquals(
            PendingPlayDecision.FIRE,
            pendingPlayDecision(
                hasSelected = true,
                anyChecking = true, waitedMs = 0L
            )
        )
        assertEquals(
            PendingPlayDecision.WAIT,
            pendingPlayDecision(
                hasSelected = false,
                anyChecking = true, waitedMs = 1_000L
            )
        )
        // All-fail: never stuck on "Finding your source…".
        assertEquals(
            PendingPlayDecision.PICKER,
            pendingPlayDecision(
                hasSelected = false,
                anyChecking = false, waitedMs = 1_000L
            )
        )
        // Timeout while still checking: picker.
        assertEquals(
            PendingPlayDecision.PICKER,
            pendingPlayDecision(
                hasSelected = false,
                anyChecking = true, waitedMs = 30_000L
            )
        )
    }

    // ---- seed retention ----

    @Test
    fun seedFreshOnlyForSameShowInsideWindow() {
        assertTrue(
            detailsSeedFresh(42, 42, 1_000L, 2_000L)
        )
        assertFalse(
            detailsSeedFresh(42, 43, 1_000L, 2_000L)
        )
        assertFalse(
            detailsSeedFresh(
                42, 42, 1_000L, 1_000L + 13 * 60 * 60_000L
            )
        )
        assertFalse(detailsSeedFresh(42, 42, 0L, 2_000L))
    }

    // ---- wiring contracts ----

    @Test
    fun firstFrameRecordsIdentityNotIntent() {
        val player = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerScreen.kt"
        )
        assertTrue(player.contains("onRenderedFirstFrame"))
        assertTrue(
            player.contains("recordLastPlayedOnFirstFrame()")
        )
        assertTrue(player.contains("LastPlayedStore.save("))
        // The recorder must not write the manual intent.
        val recorder = player.substringAfter(
            "fun recordLastPlayedOnFirstFrame()"
        ).substringBefore("/** Manual audio pick")
        assertFalse(recorder.contains("persistPlaybackIntent"))
        assertTrue(recorder.contains("servingAnimeUrl"))
        assertTrue(recorder.contains("intentServerName(link, type)"))
    }

    @Test
    fun resolverDirectRoadBeforeMatching() {
        val logic = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerLogic.kt"
        )
        // The direct CALL (inside resolveDetailed,
        // wrapped in its own budget) runs before the
        // AniList media fetch / matching fallback.
        val resolveAt = logic.indexOf(
            "suspend fun resolveDetailed("
        )
        val directAt = logic.indexOf(
            "tryLastPlayedDirect(", resolveAt
        )
        val mediaAt = logic.indexOf(
            "val media = AniListApi.mediaById(mediaId)"
        )
        assertTrue(resolveAt >= 0)
        assertTrue(directAt in (resolveAt + 1) until mediaAt)
        assertTrue(
            logic.contains("directRoadBudgetMs(manual)")
        )
        assertTrue(logic.contains("lastPlayedFastPathAllowed("))
        assertTrue(logic.contains("yieldDrainsToManualTap()"))
        assertTrue(logic.contains("orderLastPlayedFirst("))
        // Spinner-only loading (1.23.28): the resolver
        // sets NO stage text at all, so no server or
        // source name can reach the loading screen.
        assertFalse(logic.contains("setResolveStage("))
    }

    @Test
    fun matcherRefreshPairedCacheLastPlayed() {
        val matcher = sourceText(
            "src/main/java/com/xanyme/app/data/TitleMatcher.kt"
        )
        // TTL refresh on Found hits.
        assertTrue(matcher.contains("TTL refresh (Patch A)"))
        // Paired/known answers ride the cache.
        assertTrue(matcher.contains("Paired/known cache (Patch A)"))
        // Last-played known entry, not a pairing.
        assertTrue(matcher.contains("lastPlayed: LastPlayedIdentity?"))
    }

    @Test
    fun detailsSeedFastResumePendingPicker() {
        val details = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "DetailsScreen.kt"
        )
        assertTrue(details.contains("DetailsSeedCache.get(mediaId)"))
        assertTrue(details.contains("DetailsSeedCache.put("))
        assertTrue(details.contains("preserveHas"))
        assertTrue(
            details.contains("ExtensionBridge.yieldDrainsToManualTap()")
        )
        assertTrue(details.contains("pendingPlayDecision("))
        assertTrue(details.contains("PendingPlayDecision.PICKER"))
        // Fast Resume goes direct, not parked.
        assertTrue(details.contains("Patch A fast path"))
    }

    private fun sourceText(path: String): String {
        val candidates = listOf(
            File(path),
            File("app/$path"),
            File("../$path")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("missing $path")
        return file.readText()
    }
}
