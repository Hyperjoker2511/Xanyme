package com.xanyme.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GATE for the LibraryStore choke point (1.10.0, AniList sync
 * spec §5.3 gap 3): EVERY library-table write in production
 * code goes through data/LibraryStore.kt (or, once it exists,
 * the sync engine data/AniListSync.kt) — the spec's grep-
 * verified inventory cannot silently rot as screens change.
 *
 * The scan reads the production tree (src/main) and fails if
 * any file outside the allowlist calls the library DAO's
 * write verbs directly. The DAO interface definition itself
 * (AppDatabase.kt) declares `upsert`/`delete` on LibraryDao
 * but never calls them through a `library()` accessor, so it
 * does not match the call patterns and needs no exclusion;
 * test sources are not scanned.
 *
 * Sanity pin: the scan first proves it can SEE the positive —
 * LibraryStore.kt itself must contain the DAO calls — so a
 * mislocated tree fails loudly instead of passing vacuously.
 */
class LibraryWriteChokePointContractTest {

    private val writePatterns = listOf(
        "library().upsert(",
        "library().delete(",
        "library().insert("
    )

    private val allowlistedFileNames = setOf("LibraryStore.kt", "AniListSync.kt")

    private fun productionRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(
                File(dir, "src/main/java/com/xanyme/app"),
                File(dir, "app/src/main/java/com/xanyme/app")
            )) {
                if (candidate.isDirectory) return candidate
            }
            dir = dir.parentFile
        }
        throw AssertionError("could not locate production sources from ${System.getProperty("user.dir")}")
    }

    @Test
    fun noLibraryWritesOutsideLibraryStore() {
        val root = productionRoot()
        val ktFiles = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("the scan must see production sources", ktFiles.isNotEmpty())

        // Sanity: the choke point itself is present and does
        // call the DAO — otherwise the scan is blind.
        val storeFile = ktFiles.firstOrNull { it.name == "LibraryStore.kt" }
            ?: throw AssertionError("LibraryStore.kt not found under $root")
        val storeText = storeFile.readText()
        assertTrue(
            "LibraryStore.kt must be where the DAO writes live",
            writePatterns.any { storeText.contains(it) }
        )

        val offenders = mutableListOf<String>()
        for (file in ktFiles) {
            if (file.name in allowlistedFileNames) continue
            val text = file.readText()
            for (pattern in writePatterns) {
                if (text.contains(pattern)) {
                    offenders += "${file.relativeTo(root)} calls $pattern"
                }
            }
        }
        assertTrue(
            "library writes must go through LibraryStore (spec §5.3 gap 3); stray call sites:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty()
        )
    }
}
