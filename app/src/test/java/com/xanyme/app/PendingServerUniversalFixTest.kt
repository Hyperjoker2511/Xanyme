package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.23.20 owner proof: AniSnatch couldn't play,
 * AniAra didn't answer, tapping OkCDN showed Loading
 * then returned to Try with no play, and the server
 * buttons overlapped the "Servers you can still try:"
 * text. Owner direction: no server names/buttons on
 * the loading/error screen at all — clean spinner,
 * plain couldn't-play + Retry, servers only inside
 * the Quality/Server tab, and pending taps there
 * must work during loading.
 *
 * Roots pinned here:
 *  1. Stacked clocks: join shared extraction 18s +
 *     cancel + restart same server 18s + drain-stop
 *     5s, behind a 25s player kill — a working slow
 *     server was cut off by our own outer clock.
 *  2. Serving identity only arrives on success, so
 *     pending rows/taps keyed on it were dead during
 *     loading and after failure.
 *  3. Two pick roads, neither tracked: superseding
 *     taps raced extraction; the Quality road never
 *     cleared loading/error, so a successful pick
 *     with nothing playing stayed hidden.
 */
class PendingServerUniversalFixTest {

    private val p = StreamWalkPolicy

    private fun sourceOf(relative: String): String {
        var dir: File? =
            File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(
                File(dir, relative),
                File(dir, "app/$relative")
            )) {
                if (candidate.isFile) {
                    return candidate.readText()
                }
            }
            dir = dir.parentFile
        }
        throw AssertionError("$relative not found")
    }

    private val player by lazy {
        sourceOf(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerScreen.kt"
        )
    }
    private val panels by lazy {
        sourceOf(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerPanels.kt"
        )
    }
    private val bridge by lazy {
        sourceOf(
            "src/main/java/com/xanyme/app/data/" +
                "ExtensionBridge.kt"
        )
    }

    @Test
    fun handPickBudgetsNestInsideOneTotal() {
        // The player's outer wait strictly contains
        // drain-stop + one extraction + overhead.
        assertTrue(
            p.MANUAL_PENDING_TOTAL_MS >
                p.MANUAL_PENDING_MS +
                p.PENDING_DRAIN_JOIN_MS
        )
        // Own extraction after a spent join never gets
        // a fresh full budget stacked behind it.
        assertEquals(
            p.MANUAL_PENDING_MS,
            p.manualPendingOwnBudgetMs(0L)
        )
        val afterJoin = p.manualPendingOwnBudgetMs(
            p.MANUAL_PENDING_MS
        )
        assertTrue(afterJoin in 1 until p.MANUAL_PENDING_MS)
        assertTrue(
            p.MANUAL_PENDING_MS + afterJoin + 2_000L <=
                p.MANUAL_PENDING_TOTAL_MS
        )
        // No honest room left: answer, don't re-ask.
        assertEquals(
            0L,
            p.manualPendingOwnBudgetMs(
                p.MANUAL_PENDING_TOTAL_MS
            )
        )
    }

    @Test
    fun pendingIdentityKnownDuringLoadingAndFailure() {
        val keys = setOf("7|/ep1", "9|/ep2")
        // Nothing serving yet (loading/failed): the
        // latest manual resolve owns the Server tab.
        assertEquals(
            "7|/ep1",
            p.pendingIdentityKey(
                keys, "0|", "", "7|/ep1",
                preferLatestManual = true
            )
        )
        // Playing: serving set owns it, even beside a
        // newer manual set.
        assertEquals(
            "9|/ep2",
            p.pendingIdentityKey(
                keys, "9|/ep2", "", "7|/ep1",
                preferLatestManual = false
            )
        )
        // Switching/failed beside an older serving
        // set: the in-flight resolve owns it.
        assertEquals(
            "7|/ep1",
            p.pendingIdentityKey(
                keys, "9|/ep2", "", "7|/ep1",
                preferLatestManual = true
            )
        )
        // Episode URL identity only. A lone live set
        // is never adopted (stale-set identity guard).
        assertEquals(
            "9|/ep2",
            p.pendingIdentityKey(keys, "0|", "/ep2", null)
        )
        assertNull(
            p.pendingIdentityKey(
                setOf("7|/ep1"), "0|", "", null
            )
        )
        // Several stale sets, no identity: never guess.
        assertNull(
            p.pendingIdentityKey(keys, "0|", "", null)
        )
        // Serving set drained empty: still ours.
        assertEquals(
            "9|/ep2",
            p.pendingIdentityKey(
                setOf("7|/ep1"), "9|/ep2", "", null
            )
        )
    }

    @Test
    fun noServerNamesOrButtonsOnLoadingOrError() {
        assertFalse("Servers you can still try:" in player)
        assertFalse("LoadingPendingServers" in player)
        assertFalse("LoadingPendingServers" in panels)
        assertFalse("Tap a server to try it now" in panels)
        assertFalse("pickPendingFromLoading" in player)
        assertFalse("pickPendingFromError" in player)
        // Error view: plain couldn't-play + Retry +
        // Servers door, no per-server rows, and the
        // raw reason (which names servers) not shown.
        val errorView = player
            .substringAfter("internal fun PlayerErrorView(")
            .substringBefore("/** Unwraps a [Context]")
        assertTrue("Couldn't play this episode." in errorView)
        assertTrue("onOpenServers" in errorView)
        assertFalse("pendingServers" in errorView)
        assertFalse("Text(reason" in errorView)
        assertFalse("Text(stage" in errorView)
        // Loading layer: spinner/title only.
        val loading = player
            .substringAfter("if (loading) {")
            .substringBefore("} else if (streamError")
        assertFalse("pending" in loading.lowercase())
        assertFalse("Try $" in loading)
    }

    @Test
    fun serversReachableViaTabDuringLoadingAndError() {
        // Loading door bar carries a Servers door into
        // the Server tab, visible during loading even
        // with controls hidden, TV focus claimed.
        assertTrue(
            player.countOccurrences(
                "settingsSection = \"server\""
            ) >= 3
        )
        assertTrue(
            "(isTv || controlsVisible || loading)" in player
        )
        assertTrue(
            "(controlsVisible || buffering || loading)"
                in player
        )
        // Error surface opens the tab instead of
        // early-returning past the panel.
        assertTrue(
            "if (loadError != null && !settingsOpen)"
                in player
        )
        // Opening the tab during loading must not
        // auto-drain in parallel with the walk.
        assertTrue("!loading && videos.isNotEmpty()" in player)
    }

    @Test
    fun oneTrackedPickRoadForEveryState() {
        val pick = player
            .substringAfter("fun pickPendingServer(")
            .substringBefore("// 1.22.6: settings")
        // Pending identity, not serving identity.
        assertTrue("val sid = pendingSourceId" in pick)
        assertTrue("val epUrl = pendingEpisodeUrl" in pick)
        // Supersede cancels the older pick + resolve.
        assertTrue("pendingPickJob?.cancel()" in pick)
        assertTrue("resolveJob?.cancel()" in pick)
        assertTrue("++sourceGeneration" in pick)
        // One total budget, no invented outer clock.
        assertTrue("MANUAL_PENDING_TOTAL_MS" in pick)
        assertFalse("25_000L" in pick)
        // Success settles every state; failure lands
        // plainly with nothing playing, keeps playing
        // otherwise; nothing-playing pick plays.
        assertTrue("loadError = null" in pick)
        assertTrue("streamError = null" in pick)
        assertTrue("loading = false" in pick)
        assertTrue("wasEmpty -> true" in pick)
        assertTrue("pickFailed()" in pick)
        // Plain words outside the tab.
        assertFalse("Trying \$name" in pick)
        assertFalse("\$name didn't answer" in pick)
        // Automatic failover never supersedes a pick.
        assertTrue(
            "if (pendingPickBusy != null) return" in player
        )
    }

    @Test
    fun bridgePublishesIdentityAndNeverRestartsJoin() {
        assertTrue("manualPendingIdentity" in bridge)
        assertTrue("noteManualPendingIdentity" in bridge)
        val manual = bridge
            .substringAfter("suspend fun fetchPendingManual(")
            .substringBefore("suspend fun fetchNextPending(")
        // Shared-join timeout is an outcome, and the
        // own extraction budget is the remaining time
        // inside the one total — never a fresh stack.
        assertTrue("manualPendingOwnBudgetMs" in manual)
        assertTrue("ownBudgetMs" in manual)
        assertTrue("PENDING_DRAIN_JOIN_MS" in manual)
        assertFalse(
            "runs its own\n                // extraction below with a fresh budget"
                in manual
        )
    }

    private fun String.countOccurrences(needle: String): Int =
        split(needle).size - 1
}
