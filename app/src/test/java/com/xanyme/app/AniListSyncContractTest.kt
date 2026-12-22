package com.xanyme.app

import com.xanyme.app.data.SAVE_PROGRESS_ONLY
import com.xanyme.app.data.SAVE_WITH_STATUS
import com.xanyme.app.data.syncPlainReason
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Package C contracts: the §5.6 sync plain-words mapping, and
 * the source pins — AniListApi acquires the shared gate at
 * every service-call site, and AniListSync.kt carries both
 * §7.3 save documents with the progress-only variant free of
 * any status token.
 */
class AniListSyncContractTest {

    @Test
    fun syncPlainReason_mapsEveryRow() {
        assertEquals(
            "Your AniList sign-in has expired — sign in again to keep syncing",
            syncPlainReason(401, null)
        )
        assertEquals(
            "AniList is busy right now — sync paused and will try again later",
            syncPlainReason(429, null)
        )
        for (code in listOf(500, 502, 503)) {
            assertEquals(
                "AniList itself had a problem — sync will try again later",
                syncPlainReason(code, null)
            )
        }
        assertEquals(
            "AniList doesn't have that show on your list any more",
            syncPlainReason(404, listOf(mapOf("message" to "Not Found.")))
        )
        assertEquals(
            "AniList refused that change",
            syncPlainReason(400, listOf(mapOf("message" to "Validation failed")))
        )
        assertEquals(
            "Couldn't reach AniList — your changes are saved on this TV and will sync later",
            syncPlainReason(null, null)
        )
    }

    @Test
    fun saveDocuments_progressOnlyHasNoStatusToken() {
        assertTrue(SAVE_WITH_STATUS.contains("\$status: MediaListStatus"))
        assertTrue(SAVE_WITH_STATUS.contains("status: \$status"))
        assertFalse(
            "SAVE_PROGRESS_ONLY must not mention status anywhere",
            SAVE_PROGRESS_ONLY.contains("status")
        )
        assertTrue(SAVE_PROGRESS_ONLY.contains("SaveMediaListEntry"))
        assertTrue(SAVE_PROGRESS_ONLY.contains("progress: \$progress"))
    }

    private fun productionFile(name: String): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(
                File(dir, "src/main/java/com/xanyme/app/data/$name"),
                File(dir, "app/src/main/java/com/xanyme/app/data/$name")
            )) {
                if (candidate.isFile) return candidate
            }
            dir = dir.parentFile
        }
        throw AssertionError("could not locate $name")
    }

    @Test
    fun aniListApi_acquiresTheSharedGateAtEveryServiceCallSite() {
        val text = productionFile("AniListApi.kt").readText()
        val serviceCalls = Regex("""service\.(query|media|airing|recommendations|raw)\(""").findAll(text).count()
        val acquires = Regex(
            """AniListRateGate\.shared\.acquire\("""
        ).findAll(text).count()
        assertTrue("expected service call sites, saw $serviceCalls", serviceCalls >= 9)
        assertEquals(
            "every AniListApi service call must be preceded by a shared-gate acquire",
            serviceCalls, acquires
        )
    }

    @Test
    fun aniListSyncFile_containsBothSaveDocuments() {
        val text = productionFile("AniListSync.kt").readText()
        assertTrue(text.contains("SAVE_WITH_STATUS"))
        assertTrue(text.contains("SAVE_PROGRESS_ONLY"))
        // The progress-only document's mutation signature (the
        // text up to its first closing paren) carries no status.
        val start = text.indexOf("SAVE_PROGRESS_ONLY")
        val signature = text.substring(start, text.indexOf(") {", start))
        assertFalse(signature.contains("status"))
    }
}
