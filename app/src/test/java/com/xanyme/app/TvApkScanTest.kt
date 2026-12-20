package com.xanyme.app

import com.xanyme.app.data.ApkScanRoot
import com.xanyme.app.data.SourcePackImport
import com.xanyme.app.data.dedupeAndSortApkCandidates
import com.xanyme.app.data.isApkFileName
import com.xanyme.app.data.scanApkFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Row 306: TV Add source from files said "no APK found"
 * with the pack in storage. The scan rules that fix it —
 * recursive into transfer/sub folders, any .apk case,
 * bounded walk, Android/data skipped, MediaStore/file
 * duplicates merged with the file row winning, newest
 * first — proven on real temp folders.
 */
class TvApkScanTest {

    private fun tempRoot(): File =
        Files.createTempDirectory("tv-apk-scan").toFile()

    private fun apk(
        dir: File,
        name: String,
        size: Int = 16,
        modifiedMs: Long = 1_700_000_000_000L
    ): File {
        dir.mkdirs()
        return File(dir, name).apply {
            writeBytes(ByteArray(size) { 1 })
            setLastModified(modifiedMs)
        }
    }

    @Test
    fun apkNameAnyCaseOnly() {
        assertTrue(isApkFileName("pack.apk"))
        assertTrue(isApkFileName("pack.APK"))
        assertTrue(isApkFileName("Pack.ApK"))
        assertFalse(isApkFileName("pack.apk.zip"))
        assertFalse(isApkFileName(".apk"))
        assertFalse(isApkFileName("pack"))
    }

    @Test
    fun recursiveIntoTransferAndSubFolders() {
        val root = tempRoot()
        try {
            val downloads = File(root, "Download")
            apk(downloads, "top.apk")
            apk(File(downloads, "Telegram"), "nested.APK")
            apk(
                File(root, "Send files to TV"),
                "Xanyme-Sources.apk"
            )
            apk(
                File(root, "WhatsApp/Media/WhatsApp Documents"),
                "sent.Apk"
            )
            apk(downloads, "notes.txt")
            apk(downloads, "empty.apk", size = 0)
            val found = scanApkFiles(
                listOf(
                    ApkScanRoot(downloads, "Downloads", 4),
                    ApkScanRoot(
                        File(root, "Send files to TV"),
                        "Send files to TV", 4
                    ),
                    ApkScanRoot(File(root, "WhatsApp"), "WhatsApp", 4)
                )
            )
            assertEquals(
                setOf(
                    "top.apk", "nested.APK",
                    "Xanyme-Sources.apk", "sent.Apk"
                ),
                found.map { it.name }.toSet()
            )
            val nested = found.first { it.name == "nested.APK" }
            assertEquals("Downloads › Telegram", nested.place)
            val sent = found.first { it.name == "sent.Apk" }
            assertEquals(
                "WhatsApp › WhatsApp Documents", sent.place
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun depthAndDirBudgetsBoundTheWalk() {
        val root = tempRoot()
        try {
            var deep = root
            repeat(6) { deep = File(deep, "level$it") }
            apk(deep, "too-deep.apk")
            apk(File(root, "one"), "shallow.apk")
            val shallow = scanApkFiles(
                listOf(ApkScanRoot(root, "Storage", 2))
            )
            assertEquals(
                listOf("shallow.apk"),
                shallow.map { it.name }
            )
            // A one-folder budget lists the root only.
            val budgeted = scanApkFiles(
                listOf(ApkScanRoot(root, "Storage", 6)),
                maxDirs = 1
            )
            assertTrue(budgeted.isEmpty())
            // A passed deadline stops before any listing.
            val expired = scanApkFiles(
                listOf(ApkScanRoot(root, "Storage", 6)),
                deadlineMs = System.currentTimeMillis() - 1
            )
            assertTrue(expired.isEmpty())
            // Patch6: a cancelled scan stops the walk
            // (sheet closed / fresher rescan) instead of
            // finishing every folder.
            val cancelled = scanApkFiles(
                listOf(ApkScanRoot(root, "Storage", 6)),
                shouldContinue = { false }
            )
            assertTrue(cancelled.isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun androidDataObbAndHiddenSkipped() {
        val root = tempRoot()
        try {
            apk(File(root, "Android/data/com.other/files"), "hidden.apk")
            apk(File(root, "Android/obb/com.other"), "obb.apk")
            apk(File(root, ".trash"), "trashed.apk")
            apk(
                File(root, "Android/media/com.whatsapp/WhatsApp"),
                "media.apk"
            )
            val found = scanApkFiles(
                listOf(ApkScanRoot(root, "Storage", 6))
            )
            assertEquals(listOf("media.apk"), found.map { it.name })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun overlappingRootsAndSymlinkLoopVisitOnce() {
        val root = tempRoot()
        try {
            val downloads = File(root, "Downloads")
            apk(downloads, "pack.apk")
            runCatching {
                Files.createSymbolicLink(
                    File(downloads, "loop").toPath(),
                    root.toPath()
                )
            }
            val found = scanApkFiles(
                listOf(
                    ApkScanRoot(downloads, "Downloads", 4),
                    ApkScanRoot(root, "Storage", 4)
                )
            )
            assertEquals(1, found.size)
            assertEquals("Downloads", found.first().place)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun dedupeMergesMediaStoreAndFileRowsNewestFirst() {
        val root = tempRoot()
        try {
            val file = apk(
                root, "pack.apk", size = 100,
                modifiedMs = 1_700_000_000_500L
            )
            // Same file via MediaStore: whole-second time,
            // no plain file. The file row must win.
            val viaStore = SourcePackImport.ImportFileCandidate(
                name = "pack.apk", size = 100,
                modifiedMs = 1_700_000_000_000L,
                place = "Download"
            )
            val viaFile = SourcePackImport.ImportFileCandidate(
                name = "pack.apk", size = 100,
                modifiedMs = 1_700_000_000_500L,
                place = "Downloads", file = file
            )
            // Same name, different size: a different file.
            val other = SourcePackImport.ImportFileCandidate(
                name = "pack.apk", size = 200,
                modifiedMs = 1_700_000_100_000L,
                place = "USB"
            )
            val older = SourcePackImport.ImportFileCandidate(
                name = "old.apk", size = 50,
                modifiedMs = 1_600_000_000_000L,
                place = "USB"
            )
            val out = dedupeAndSortApkCandidates(
                listOf(viaStore, older, viaFile, other)
            )
            assertEquals(3, out.size)
            assertEquals(200L, out[0].size)
            assertEquals(file, out[1].file)
            assertEquals("old.apk", out[2].name)
            // Limit keeps the newest.
            assertEquals(
                2,
                dedupeAndSortApkCandidates(
                    listOf(viaStore, older, viaFile, other),
                    limit = 2
                ).size
            )
        } finally {
            root.deleteRecursively()
        }
    }
}
