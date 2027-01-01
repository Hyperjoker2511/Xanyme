package com.xanyme.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shared-path fingerprint guard (1.23.10 audit).
 *
 * Why regressions kept shipping: shared paths
 * (StreamEngine / StreamWalkPolicy / ExtensionBridge /
 * NetworkHelper / PlayerScreen+Panels) are touched by
 * almost every feature, contract tests were updated to
 * PIN the regressed values instead of blocking them,
 * slim/skip test runs let shared-path changes through
 * unjudged, and regression rows stayed TRACED (never
 * executed). This guard fingerprints the previous-
 * working invariants in source text: changing one
 * fails CI until the change is deliberate, named in
 * REGRESSION-ROWS, and re-proved on device.
 */
class SharedPathFingerprintGuardTest {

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

    private fun assertHas(file: String, vararg needles: String) {
        val text = sourceOf(file)
        for (needle in needles) {
            assertTrue(
                "$file lost shared-path invariant: $needle",
                text.contains(needle)
            )
        }
    }

    @Test fun engineBudgetsAndUnionFingerprint() {
        assertHas(
            "src/main/java/com/xanyme/app/data/StreamEngine.kt",
            "MANUAL_DEADLINE_MS = 60_000L",
            "FIRST_HOSTER_CAP_MS = 18_000L",
            "LATER_HOSTER_CAP_MS = 15_000L",
            "SERIAL_FALLBACK_DEFAULT = true",
            "Union-only Quality rows",
            "row count can only grow"
        )
        assertHas(
            "src/main/java/com/xanyme/app/data/StreamWalkPolicy.kt",
            "HOSTER_LIST_MS = 12_000L",
            "WALK_MANUAL_MS = 48_000L",
            "DRAIN_TOTAL_MS = 60_000L",
            "REMAINING_HOSTER_MS = 18_000L",
            "MANUAL_PENDING_MS = 18_000L",
            "fun addAll(items: List<T>)"
        )
    }

    @Test fun pendingUnionAndFailedRetainedFingerprint() {
        assertHas(
            "src/main/java/com/xanyme/app/data/ExtensionBridge.kt",
            "fun markFailed(",
            "fun pickableSnapshot(): List<Hoster>",
            "Union only (vanish fix)",
            "pending.markFailed(",
            // Rows 653/670/689: parallel walk, same
            // invariant — any 429 stops launching.
            "429 hard stop (1.23.18): no new",
            "stopLaunching = true"
        )
        assertHas(
            "src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt",
            "unionPendingServerRows(",
            // Owner 1.23.20: no server names/buttons on
            // loading/error; Servers door into the tab,
            // ONE hand-pick road for every state.
            "onOpenServers",
            "fun pickPendingServer(",
            "MANUAL_PENDING_TOTAL_MS"
        )
        assertHas(
            "src/main/java/com/xanyme/app/ui/screens/PlayerPanels.kt",
            "effectiveCurrentQuality",
            // Typed type sections: failed rows carry
            // a Retry chip and resolve their exact
            // slot on tap.
            "row.failed -> \"Retry\"",
            "resolveDroppedRetryRow("
        )
    }

    @Test fun unlockExactPageFingerprint() {
        assertHas(
            "src/main/java/com/xanyme/app/data/SourceDomain.kt",
            "Any method (Unlock fix)"
        )
        assertHas(
            "src/main/java/com/xanyme/app/data/UnlockHostMarker.kt",
            "Cross-family https exact page (Unlock fix)"
        )
        assertHas(
            "src/main/java/eu/kanade/tachiyomi/network/NetworkHelper.kt",
            "API-host sources (Unlock fix)",
            "applyUserAgent"
        )
        assertHas(
            "src/main/java/com/xanyme/app/ui/screens/SourceBrowseScreen.kt",
            "Retry the SAME browse"
        )
    }
}
