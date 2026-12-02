package com.xanyme.app

import com.xanyme.app.data.InstalledSource
import com.xanyme.app.data.REPO_SALMAN
import com.xanyme.app.data.REPO_YUZONO
import com.xanyme.app.data.SourceInfo
import com.xanyme.app.data.catalogueAvailable
import com.xanyme.app.data.installedRecordIn
import com.xanyme.app.data.mergeCatalogueRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Investigation #7 — the catalogue's installed-state (owner's 1.2.0
 * box report: AniDB, installed and working all afternoon, was
 * offered in the catalogue as NOT installed; he installed it again
 * and got "nothing more").
 *
 * Conviction: installed-state was keyed on the repo index's
 * per-source `id`, which is generated per extension build and
 * DRIFTS across versions/repos. Fixtures below are the real rows of
 * the two live indexes fetched 2026-12-02:
 *  - AniDB exists ONLY in yuzono: id 3556703948634317295, v16.13/13.
 *  - MKissa exists in BOTH repos under DIFFERENT ids
 *    (4709139914729853090 v16.77/77 vs 4441692323870260139 v16.67/67).
 *  - Ani.pm likewise, even spelled differently ("AniPM"/"Ani.pm").
 * The fix keys identity on package + name; these tests pin that.
 */
class CatalogueIdentityTest {

    private fun row(
        id: String, name: String, pkg: String, version: String, code: Int, repo: String
    ) = SourceInfo(
        id = id, name = name, language = "en", version = version, repoUrl = repo,
        implemented = true, pkg = pkg, apkUrl = "https://example.invalid/$pkg.apk",
        versionCode = code
    )

    private val anidb = row(
        "3556703948634317295", "AniDB",
        "eu.kanade.tachiyomi.animeextension.en.anidb", "16.13", 13, REPO_YUZONO
    )
    private val mkissaYuz = row(
        "4709139914729853090", "MKissa",
        "eu.kanade.tachiyomi.animeextension.en.mkissa", "16.77", 77, REPO_YUZONO
    )
    private val mkissaSal = row(
        "4441692323870260139", "MKissa",
        "eu.kanade.tachiyomi.animeextension.en.mkissa", "16.67", 67, REPO_SALMAN
    )
    private val anipmYuz = row(
        "3404118931365067168", "AniPM",
        "eu.kanade.tachiyomi.animeextension.en.anipm", "16.9", 9, REPO_YUZONO
    )
    private val anipmSal = row(
        "1863192237096735749", "Ani.pm",
        "eu.kanade.tachiyomi.animeextension.en.anipm", "16.7", 7, REPO_SALMAN
    )

    private fun record(id: String, name: String, pkg: String) = InstalledSource(
        id = id, name = name, language = "en", version = "16.13",
        repoUrl = REPO_YUZONO, enabled = true, pkg = pkg
    )

    @Test
    fun mergedIndexHasOneRowPerSource_newestCopyWins() {
        val merged = mergeCatalogueRows(listOf(mkissaSal, anidb, anipmSal, mkissaYuz, anipmYuz))
        assertEquals(3, merged.size)
        val mkissa = merged.single { it.name == "MKissa" }
        assertEquals("4709139914729853090", mkissa.id) // yuzono v16.77 beats salman v16.67
        assertEquals(REPO_YUZONO, mkissa.repoUrl)
        val anipm = merged.single { it.pkg.endsWith("en.anipm") }
        assertEquals("AniPM", anipm.name) // spelling variants merged into the newest copy
        assertEquals(9, anipm.versionCode)
    }

    @Test
    fun installedStateSurvivesIndexIdDrift() {
        // The owner's case: the record on the box carries an OLD
        // index id (from install day); the catalogue id has moved.
        // Same package + name must still read as installed.
        val staleRecord = record("9999999999999999999", "AniDB", anidb.pkg)
        assertTrue(catalogueAvailable(listOf(anidb), listOf(staleRecord)).isEmpty())
        assertEquals(staleRecord, anidb.installedRecordIn(listOf(staleRecord)))
    }

    @Test
    fun installedFromOneRepoCoversTheMergedRow() {
        // Installed from salmanbappi's copy (its id); the merged
        // catalogue row is yuzono's (different id). Still installed.
        val salRecord = record(mkissaSal.id, "MKissa", mkissaSal.pkg)
        val merged = mergeCatalogueRows(listOf(mkissaYuz, mkissaSal))
        assertTrue(catalogueAvailable(merged, listOf(salRecord)).isEmpty())
    }

    @Test
    fun distinctSourcesOfOneExtensionStayDistinct() {
        val pkg = "eu.kanade.tachiyomi.animeextension.en.factory"
        val a = row("101", "Alpha", pkg, "1.0", 1, REPO_YUZONO)
        val b = row("102", "Beta", pkg, "1.0", 1, REPO_YUZONO)
        assertEquals(2, mergeCatalogueRows(listOf(a, b)).size)
        val recA = record("101", "Alpha", pkg)
        assertEquals(listOf(b), catalogueAvailable(listOf(a, b), listOf(recA)))
        assertNull(b.installedRecordIn(listOf(recA)))
    }

    @Test
    fun blankPackageRowsKeepIdKeying() {
        val a = row("201", "NoPkg", "", "1.0", 1, REPO_YUZONO)
        val b = row("202", "NoPkg", "", "1.0", 1, REPO_SALMAN)
        assertEquals(2, mergeCatalogueRows(listOf(a, b)).size)
    }
}
