package com.xanyme.app

import com.xanyme.app.ui.screens.PlayerPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * 1.17.1 fix-round pins — Defects 4, 5 and 6 wiring, plus
 * the SkipAmount setting's pure behaviour.
 *
 * What this harness can and cannot prove, stated plainly
 * (the project's standing record): focus DELIVERY is not
 * observable under Robolectric here — dispatched keys have
 * repeatedly left zero nodes focused in CI while the same
 * builds take focus correctly on the box
 * (PlayerFocusDeliveryTest's header carries the record).
 * So the error-screen focus fix (Defect 5b) is pinned
 * STRUCTURALLY below — the retrying claim
 * (tvClaimFocusUntilDelivered) is what the error views'
 * primary buttons use — and the landing itself is
 * box-proof, the owner's check.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class FixRound1171ContractTest {

    // ---- Defect 5 (skip controls): the SkipAmount setting ----

    @Test
    fun skipAmount_defaultsTo10_andHonoursChoices_andRejectsBakedValues() {
        val prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences("fixround1171", 0)
        prefs.edit().clear().commit()
        // Nothing stored: the manual default, 10 s.
        assertEquals(10, PlayerPrefs.skipAmountSec(prefs))
        assertEquals(10, PlayerPrefs.SKIP_AMOUNT_DEFAULT_SEC)
        // A chosen value sticks.
        prefs.edit().putInt(PlayerPrefs.KEY_SKIP_AMOUNT_SEC, 30).commit()
        assertEquals(30, PlayerPrefs.skipAmountSec(prefs))
        // 85 is a chosen value now (choices are 5..90
        // step 5) and sticks; a value outside the
        // choices falls back to the default.
        prefs.edit().putInt(PlayerPrefs.KEY_SKIP_AMOUNT_SEC, 85).commit()
        assertEquals(85, PlayerPrefs.skipAmountSec(prefs))
        prefs.edit().putInt(PlayerPrefs.KEY_SKIP_AMOUNT_SEC, 87).commit()
        assertEquals(10, PlayerPrefs.skipAmountSec(prefs))
        assertTrue(PlayerPrefs.SKIP_AMOUNT_CHOICES.contains(10))
        assertTrue(PlayerPrefs.SKIP_AMOUNT_CHOICES.contains(30))
        assertTrue(PlayerPrefs.SKIP_AMOUNT_CHOICES.contains(85))
        assertFalse(PlayerPrefs.SKIP_AMOUNT_CHOICES.contains(87))
        // The MegaSkip key is gone from the prefs surface.
        assertFalse(
            PlayerPrefs::class.java.fields.any { it.name.contains("MEGASKIP") } ||
                PlayerPrefs::class.java.declaredFields.any { it.name.contains("MEGASKIP") }
        )
    }

    // ---- Defect 5a: failover is automatic, both stages ----

    @Test
    fun failover_terminalBranchIsNotGatedOnAutoPick() {
        val player = sourceOf("ui/screens/PlayerScreen.kt")
        assertFalse(
            "the terminal failover must not be gated on the Auto pick",
            player.contains("autoFailover && nextSourceLoader")
        )
        assertTrue(
            "the terminal branch must advance to the next source when one exists",
            player.contains("if (nextSourceLoader != null) {")
        )
        assertTrue(
            "resolve-stage failures must fail over too (the resolveFailoverUsed path)",
            player.contains("resolveFailoverUsed = true") &&
                player.contains("resolveFailoverUsed = false")
        )
    }

    // ---- Defect 5b: the error views claim focus with the retrying claim ----

    @Test
    fun errorViewsAndPanelsUseTheRetryingFocusClaim() {
        val player = sourceOf("ui/screens/PlayerScreen.kt")
        // PlayerErrorView's two claims are keyed on its
        // uiMode-derived TV flag.
        assertTrue(
            "PlayerErrorView must claim with tvClaimFocusUntilDelivered",
            Regex("tvClaimFocusUntilDelivered\\(isTvLocal\\)").findAll(player).count() >= 2
        )
        // The claim family is the player's standard landing
        // mechanism now (error views, panels, settings rows,
        // seek bar, resume prompt, song pill).
        assertTrue(
            "the retrying claim must be the player's landing mechanism",
            Regex("tvClaimFocusUntilDelivered").findAll(player).count() >= 10
        )
        // The old MegaSkip wiring is gone from the player.
        assertFalse(player.contains("megaSkipSec"))
        assertFalse(player.contains("KEY_MEGASKIP_SEC"))
    }

    // ---- Defect 4: Home hero Play goes straight to the player ----

    @Test
    fun homePlaySitesNavigateDirectly_detailsKeepsGuardedPlay() {
        val main = sourceOf("MainActivity.kt")
        // Exactly ONE guardedPlay call remains: the Details
        // page's, whose rule is separate and standing.
        assertEquals(
            1,
            Regex("guardedPlay\\(\"player/").findAll(main).count()
        )
        // The two Home onPlay sites navigate directly.
        assertTrue(
            Regex("navigate\\(\"player/\\\$id/\\\$ep\"\\)").findAll(main).count() >= 2
        )
    }

    // ---- Defect 6: the Episodes tab is not gated behind a pick ----

    @Test
    fun detailsEpisodes_areNotGatedBehindASourcePick() {
        val details = sourceOf("ui/screens/DetailsScreen.kt")
        assertFalse(
            "the old TV gate wording must survive nowhere",
            details.contains("Pick a source to see its episodes")
        )
        // Patch A: Auto / no pick prefers the source that
        // actually played last, and falls back to the Auto
        // resolution — still never gated behind a pick.
        assertTrue(
            "no pick must resolve through Auto",
            details.contains(
                "pickChoice == \"auto\" || pickChoice == null ->"
            ) && details.contains("} ?: autoResolvedMatch")
        )
        assertTrue(
            "unavailable episodes must be handled, not dropped",
            details.contains("onUnavailableEpisode")
        )
    }

    private fun sourceOf(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(
                File(dir, "src/main/java/com/xanyme/app/$relative"),
                File(dir, "app/src/main/java/com/xanyme/app/$relative")
            )) {
                if (candidate.exists()) return candidate.readText() + splitGroupText(candidate)
            }
            dir = dir.parentFile
        }
        throw AssertionError("source not found: $relative")
    }
    // 1.22.55 code-cleaning splits: a contract that read the
    // old big file now reads its split group together.
    private fun splitGroupText(file: File): String {
        val siblings = when (file.name) {
            "PlayerScreen.kt" -> listOf(
                "PlayerLogic.kt", "PlayerPanels.kt"
            )
            "SourcesScreen.kt" -> listOf(
                "SourcesHelpers.kt", "SourcesRows.kt"
            )
            "SettingsScreen.kt" -> listOf(
                "SettingsComponents.kt", "SettingsTv.kt"
            )
            "ExtensionLoader.kt" -> listOf(
                "LoadedExtensions.kt", "TwinSwitch.kt",
                "SourceRateGate.kt", "ExtensionBridge.kt"
            )
            else -> emptyList()
        }
        return siblings.joinToString("\n") { name ->
            File(file.parentFile, name)
                .takeIf { it.isFile }?.readText().orEmpty()
        }
    }

}
