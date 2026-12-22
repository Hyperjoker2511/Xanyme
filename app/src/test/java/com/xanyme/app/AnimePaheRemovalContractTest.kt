package com.xanyme.app

import com.xanyme.app.data.ExtensionLoader
import com.xanyme.app.data.SourceOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * AnimePahe removal patch (owner-ordered): our copy
 * (16.11/code 11 and below) is removed/quarantined and
 * deleted on upgrade, the pack road refuses the package
 * at any version, and a repo copy above code 11 stays
 * installable (AniZone capped model). The other eight
 * private sources are untouched (Anistream joined the
 * own-package lists in Patch A, 7 -> 8).
 */
class AnimePaheRemovalContractTest {
    private val pahe =
        "eu.kanade.tachiyomi.animeextension.all.animepahe"

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).let { it.readText() + splitGroupText(it) }
    }

    @Test
    fun builtinListsAreEightWithoutAnimePahe() {
        assertEquals(8, ExtensionLoader.BUILTIN_EXTENSION_PACKAGES.size)
        assertFalse(pahe in ExtensionLoader.BUILTIN_EXTENSION_PACKAGES)
        assertFalse(ExtensionLoader.isOurExtensionPackage(pahe))
        // The other eight private sources stay.
        for (tail in listOf(
            "animetadka", "anihub", "watchanimeworld",
            "toonplay", "animex", "miruro", "kickassanime",
            "anistream"
        )) {
            assertTrue(
                tail,
                ExtensionLoader.BUILTIN_EXTENSION_PACKAGES.any {
                    it.endsWith(".$tail")
                }
            )
        }
        // SourcesScreen list kept in step (source-read:
        // importing the Compose file class is needless).
        val sources = src("ui/screens/SourcesScreen.kt")
        val block = sources.substringAfter("BUILTIN_PACKAGES = setOf(")
            .substringBefore(")")
        assertFalse(block.contains("animepahe"))
        assertEquals(
            8,
            block.split("animeextension.all.").size - 1
        )
        assertTrue(block.contains("all.anistream"))
    }

    @Test
    fun cappedRemovalKeepsRepoCopyAboveEleven() {
        assertEquals(
            11, ExtensionLoader.REMOVED_BUILTIN_COPIES[pahe]
        )
        assertTrue(ExtensionLoader.isRemovedBuiltinCode(pahe, 1))
        assertTrue(ExtensionLoader.isRemovedBuiltinCode(pahe, 5))
        assertTrue(ExtensionLoader.isRemovedBuiltinCode(pahe, 11))
        // Repo copy above our last version installs.
        assertFalse(ExtensionLoader.isRemovedBuiltinCode(pahe, 12))
        assertFalse(ExtensionLoader.isRemovedBuiltinCode(pahe, 0))
        // AniZone cap and the eight are untouched.
        val anizone =
            "eu.kanade.tachiyomi.animeextension.all.anizone"
        assertTrue(ExtensionLoader.isRemovedBuiltinCode(anizone, 2))
        assertFalse(ExtensionLoader.isRemovedBuiltinCode(anizone, 3))
        assertFalse(
            ExtensionLoader.isRemovedBuiltinCode(
                "eu.kanade.tachiyomi.animeextension.all.miruro", 1
            )
        )
        // Install choke point refuses the capped copy
        // whichever road staged it.
        val loader = src("data/ExtensionLoader.kt")
        assertTrue(
            loader.contains("isRemovedBuiltinCopy(context, tmp, pkg)")
        )
    }

    @Test
    fun upgradeMigrationRowMatrix() {
        fun row(rowCode: Int, origin: String?, apkCode: Int) =
            ExtensionLoader.isRemovedBuiltinRow(
                pahe, rowCode, origin, apkCode
            )
        // APK on disk is the truth.
        assertTrue(row(11, SourceOrigin.PRESERVED, 11))
        assertTrue(row(5, SourceOrigin.PACK, 5))
        assertFalse(row(5, SourceOrigin.PACK, 12))
        assertFalse(row(0, SourceOrigin.REPO, 12))
        // APK gone: row code decides.
        assertTrue(row(11, SourceOrigin.PRESERVED, 0))
        assertTrue(row(4, SourceOrigin.PACK, 0))
        assertFalse(row(12, SourceOrigin.REPO, 0))
        // Code-less row only our roads could write.
        assertTrue(row(0, SourceOrigin.BUILTIN, 0))
        assertTrue(row(0, SourceOrigin.PRESERVED, 0))
        assertTrue(row(0, SourceOrigin.PACK, 0))
        assertFalse(row(0, SourceOrigin.REPO, 0))
        assertFalse(row(0, SourceOrigin.FILE, 0))
        // MainActivity deletes row/pick/health/APK and
        // reconciles the pack record.
        val main = src("MainActivity.kt")
        assertTrue(main.contains("REMOVED_BUILTIN_COPIES"))
        assertTrue(main.contains("isRemovedBuiltinRow"))
        assertTrue(main.contains("deletePick"))
        assertTrue(main.contains("SourceHealth"))
        assertTrue(main.contains("reconcilePackRecord"))
    }

    @Test
    fun packForbiddenAndGenericDoorsKept() {
        val pack = src("data/SourcePackImport.kt")
        val forbidden = pack
            .substringAfter("PACK_FORBIDDEN_PACKAGES = setOf(")
            .substringBefore(")")
        assertTrue(forbidden.contains("all.animepahe"))
        assertTrue(forbidden.contains("all.desidubanime"))
        assertTrue(forbidden.contains("all.anizone"))
        assertTrue(forbidden.contains("all.animenest"))
        // Generic kwikShape subtitle honesty and the
        // shipped 6->7 migration SQL stay as they are.
        assertTrue(
            src("ui/screens/PlayerScreen.kt")
                .contains("\"animepahe\" in s")
        )
        assertTrue(
            src("data/AppDatabase.kt").contains("all.animepahe")
        )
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
