package com.xanyme.app

import com.xanyme.app.data.InstalledSource
import com.xanyme.app.data.REPO_SALMAN
import com.xanyme.app.data.REPO_SEANIME
import com.xanyme.app.data.REPO_YUZONO
import com.xanyme.app.data.SourceInfo
import com.xanyme.app.data.SourceOrigin
import com.xanyme.app.data.catalogueAvailable
import com.xanyme.app.data.catalogueIdentityKey
import com.xanyme.app.data.dedupeCatalogueCards
import com.xanyme.app.data.identityKeysMatch
import com.xanyme.app.data.installedBelongsToRepoTab
import com.xanyme.app.data.installedIdentityKey
import com.xanyme.app.data.installedRecordIn
import com.xanyme.app.data.installedRowId
import com.xanyme.app.data.installedTwinsOf
import com.xanyme.app.data.searchCatalogueCards
import com.xanyme.app.data.searchInstalledCards
import com.xanyme.app.data.seanimePkg
import com.xanyme.app.data.sourceIdentityKey
import com.xanyme.app.data.sourceProvenanceLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.22.54 Patch 3 — universal twin sources.
 *
 * Owner cases (2026-12-21): Yuzono KickAssAnime was
 * hidden beside our installed pack twin (search
 * "kick" = 0), and Salman Miruro.tv was blocked with
 * "our version already installed" until our Miruro
 * was uninstalled. One identity everywhere:
 * origin + package + name + language. Same package
 * from two repos = one card; different package,
 * same name = two labelled cards, both installable.
 */
class TwinIdentityContractTest {

    private fun card(
        id: String,
        name: String,
        pkg: String,
        repo: String,
        language: String = "en",
        versionCode: Int = 1
    ) = SourceInfo(
        id = id, name = name, language = language,
        version = "16.$versionCode", repoUrl = repo,
        implemented = true, pkg = pkg,
        apkUrl = "https://example.invalid/$pkg.apk",
        versionCode = versionCode
    )

    private fun installed(
        id: String,
        name: String,
        pkg: String,
        repo: String,
        language: String = "en",
        origin: String = SourceOrigin.REPO
    ) = InstalledSource(
        id = id, name = name, language = language,
        version = "16.1", repoUrl = repo,
        enabled = true, pkg = pkg, origin = origin
    )

    private val kickYuzono = card(
        "111", "KickAssAnime",
        "eu.kanade.tachiyomi.animeextension.en.kickassanime",
        REPO_YUZONO
    )
    private val kickPack = installed(
        "111", "KickAssAnime",
        "eu.kanade.tachiyomi.animeextension.all.kickassanime",
        "pack://xanyme/sources",
        origin = SourceOrigin.PACK
    )
    private val miruroSalman = card(
        "222", "Miruro.tv",
        "eu.kanade.tachiyomi.animeextension.en.mirurotv",
        REPO_SALMAN
    )
    private val miruroPack = installed(
        "222", "Miruro.tv",
        "eu.kanade.tachiyomi.animeextension.all.miruro",
        "pack://xanyme/sources",
        origin = SourceOrigin.PACK
    )

    @Test
    fun kickAssAnimeYuzonoVisibleBesidePackTwin() {
        // The owner's search-0 case: pack twin
        // installed, Yuzono card still lists.
        assertEquals(
            listOf(kickYuzono),
            catalogueAvailable(
                listOf(kickYuzono), listOf(kickPack)
            )
        )
        assertNull(
            kickYuzono.installedRecordIn(listOf(kickPack))
        )
        // Search across tabs finds BOTH copies.
        assertEquals(
            listOf(kickYuzono),
            searchCatalogueCards(
                catalogueAvailable(
                    listOf(kickYuzono), listOf(kickPack)
                ),
                "kick"
            )
        )
        assertEquals(
            listOf(kickPack),
            searchInstalledCards(
                listOf(kickPack), "kick"
            ) { true }
        )
    }

    @Test
    fun miruroSalmanInstallableBesidePackTwin() {
        assertEquals(
            listOf(miruroSalman),
            catalogueAvailable(
                listOf(miruroSalman), listOf(miruroPack)
            )
        )
        // Provenance labels tell the twins apart.
        assertEquals(
            "Salman",
            sourceProvenanceLabel(
                miruroSalman.repoUrl, null,
                miruroSalman.pkg
            )
        )
        assertEquals(
            "Sources pack",
            sourceProvenanceLabel(
                miruroPack.repoUrl, miruroPack.origin,
                miruroPack.pkg
            )
        )
    }

    @Test
    fun samePackageTwoReposOneCard() {
        val yuz = card(
            "1", "MKissa",
            "eu.kanade.tachiyomi.animeextension.en.mkissa",
            REPO_YUZONO, versionCode = 77
        )
        val sal = card(
            "2", "MKissa",
            "eu.kanade.tachiyomi.animeextension.en.mkissa",
            REPO_SALMAN, versionCode = 67
        )
        assertEquals(
            1, dedupeCatalogueCards(listOf(yuz, sal)).size
        )
        // Installed from Salman, belongs on the
        // Yuzono tab too (same identity listed
        // there) — one card, real provenance.
        val salInstalled = installed(
            "2", "MKissa", sal.pkg, REPO_SALMAN
        )
        assertTrue(
            installedBelongsToRepoTab(
                salInstalled, REPO_YUZONO, listOf(yuz, sal)
            )
        )
        // A different-package twin never belongs by
        // name.
        assertFalse(
            installedBelongsToRepoTab(
                kickPack, REPO_YUZONO, listOf(kickYuzono)
            )
        )
    }

    @Test
    fun differentPackageSameNameTwoCards() {
        val a = card(
            "1", "Anikoto",
            "eu.kanade.tachiyomi.animeextension.en.anikoto",
            REPO_YUZONO
        )
        val b = card(
            "1", "Anikoto",
            "eu.kanade.tachiyomi.animeextension.all.anikoto",
            REPO_SALMAN
        )
        assertEquals(
            2, dedupeCatalogueCards(listOf(a, b)).size
        )
        assertEquals(
            2,
            searchCatalogueCards(listOf(a, b), "anikoto")
                .size
        )
    }

    @Test
    fun seanimeTwinBesideApkTwin() {
        val apk = card(
            "9", "Anikoto",
            "eu.kanade.tachiyomi.animeextension.en.anikoto",
            REPO_YUZONO
        )
        val seanime = card(
            "9", "Anikoto", seanimePkg("anikoto"),
            REPO_SEANIME
        )
        assertEquals(
            2,
            dedupeCatalogueCards(listOf(apk, seanime)).size
        )
        val apkInstalled = installed(
            "9", "Anikoto", apk.pkg, REPO_YUZONO
        )
        assertEquals(
            listOf(seanime),
            catalogueAvailable(
                listOf(apk, seanime), listOf(apkInstalled)
            )
        )
        assertEquals(
            "Seanime",
            sourceProvenanceLabel(
                seanime.repoUrl, null, seanime.pkg
            )
        )
    }

    @Test
    fun identityLanguageRules() {
        // all == multi; stated languages differ;
        // blank language is legacy-compatible.
        assertTrue(
            identityKeysMatch(
                "apk|pkg.a|name|all",
                "apk|pkg.a|name|multi"
            )
        )
        assertFalse(
            identityKeysMatch(
                "apk|pkg.a|name|en",
                "apk|pkg.a|name|hi"
            )
        )
        assertTrue(
            identityKeysMatch(
                "apk|pkg.a|name",
                "apk|pkg.a|name|en"
            )
        )
        assertFalse(
            identityKeysMatch(
                "apk|pkg.a|name|en",
                "apk|pkg.b|name|en"
            )
        )
        assertFalse(
            identityKeysMatch(
                "seanime|seanime.a|name|en",
                "apk|seanime.a|name|en"
            )
        )
        assertEquals(
            sourceIdentityKey("PKG.A", "Name", "all"),
            sourceIdentityKey("pkg.a", "name", "multi")
        )
    }

    @Test
    fun twinRowIdNeverOverwritesOtherTwin() {
        // installed_sources is keyed by the shared
        // source id: the second twin's row id is
        // qualified, the first twin's row survives.
        val identity = catalogueIdentityKey(kickYuzono)
        val qualified = installedRowId(
            "111", kickYuzono.pkg, identity,
            listOf(kickPack)
        )
        assertEquals("111@" + kickYuzono.pkg, qualified)
        // Same identity re-installing keeps its row.
        assertEquals(
            "111",
            installedRowId(
                "111", kickPack.pkg,
                installedIdentityKey(kickPack),
                listOf(kickPack)
            )
        )
        // Free id stays bare.
        assertEquals(
            "333",
            installedRowId(
                "333", kickYuzono.pkg, identity,
                listOf(kickPack)
            )
        )
    }

    @Test
    fun installedTwinsOfFindsOnlyTheTwin() {
        val other = installed(
            "5", "Gotaku",
            "eu.kanade.tachiyomi.animeextension.en.gotaku",
            REPO_YUZONO
        )
        val kickYuzInstalled = installed(
            "111@" + kickYuzono.pkg, "KickAssAnime",
            kickYuzono.pkg, REPO_YUZONO
        )
        assertEquals(
            listOf(kickYuzInstalled),
            installedTwinsOf(
                kickPack,
                listOf(kickPack, other, kickYuzInstalled)
            )
        )
    }

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        return File(root, path).let { it.readText() + splitGroupText(it) }
    }

    @Test
    fun noTwinBlockingRoadsRemain() {
        val loader = src("data/ExtensionLoader.kt")
        val pack = src("data/SourcePackImport.kt")
        val screen = src("ui/screens/SourcesScreen.kt")
        val main = src("MainActivity.kt")
        for (text in listOf(loader, pack, screen, main)) {
            assertFalse(text.contains("builtinTwinOf"))
            assertFalse(text.contains("ourCopyWillLoad"))
            assertFalse(text.contains("twinOrigin"))
        }
        assertFalse(pack.contains("fun retireRepoTwins"))
        assertFalse(
            screen.contains(
                "repo copy is not installed"
            )
        )
        // Registry: one ACTIVE copy per id, inactive
        // twin registered and labelled, switch road.
        assertTrue(loader.contains("allRegistered()"))
        assertTrue(loader.contains("object TwinSwitch"))
        assertTrue(loader.contains("fun switchTo"))
        assertTrue(loader.contains("noteTwinInstalled"))
        assertTrue(screen.contains("Use this copy"))
        assertTrue(screen.contains("Two copies installed"))
        assertTrue(screen.contains("Not the copy in use"))
        // Identity-keyed stores, no cross-inherit.
        assertTrue(
            src("data/SourceHealth.kt")
                .contains("statusOfIdentity")
        )
        assertTrue(
            src("data/SourceSelfTest.kt")
                .contains("ofIdentity")
        )
        assertTrue(
            src("data/SourceDomain.kt")
                .contains("removeIdentityProfile")
        )
    }

    @Test
    fun zeroBuiltInsProtected() {
        val sources = src("data/Sources.kt")
        assertTrue(
            sources.contains("builtinRows") ||
                sources.contains("BUILTIN_PACKAGES")
        )
        // No built-in catalogue suppression by id.
        assertFalse(sources.contains("builtinIds"))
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
