package com.xanyme.app

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Package B contracts (1.10.0): the AniList token's backup
 * quarantine (spec 190 §3.4 / §5.3 gap 5). Source-scan, house
 * style — a JVM test can assert the rule files exist and
 * exclude the store, the manifest wires them, and no code path
 * can leak the store into a backup file; Android auto-backup
 * exclusion itself is a device backup/restore proof, not
 * claimed here.
 *
 *  - res/xml/backup_rules.xml (API < 31 channel) and
 *    res/xml/data_extraction_rules.xml (API 31+, cloud-backup
 *    AND device-transfer) both exclude the anilist_auth
 *    sharedpref; the manifest references both and keeps
 *    allowBackup on.
 *  - AniListAuth never touches the default SharedPreferences
 *    (the store BackupStore exports wholesale).
 *  - Backup.kt never references anilist_auth, so a backup
 *    file can never carry token material.
 *  - No production auth file carries the credential
 *    except the sign-in panel, the one legitimate
 *    authorization-code exchange carrier (built by
 *    concatenation so this test file itself stays
 *    clean of it).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AniListBackupQuarantineTest {

    private fun sourceOf(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(File(dir, relative), File(dir, "app/$relative"))) {
                if (candidate.isFile) return candidate.readText()
            }
            dir = dir.parentFile
        }
        throw AssertionError("$relative not found above ${System.getProperty("user.dir")}")
    }

    @Test
    fun backupRules_excludeAniListAuth_andManifestWiresBothFiles() {
        val backupRules = sourceOf("src/main/res/xml/backup_rules.xml")
        assertTrue(
            "backup_rules.xml must exclude the anilist_auth sharedpref",
            backupRules.contains("<exclude domain=\"sharedpref\" path=\"anilist_auth.xml\" />")
        )
        val extractionRules = sourceOf("src/main/res/xml/data_extraction_rules.xml")
        assertTrue(
            "data_extraction_rules.xml must carry a cloud-backup block",
            extractionRules.contains("<cloud-backup>")
        )
        assertTrue(
            "data_extraction_rules.xml must carry a device-transfer block",
            extractionRules.contains("<device-transfer>")
        )
        assertTrue(
            "both extraction channels must exclude anilist_auth " +
                "(the exclude appears once per channel)",
            extractionRules.split("anilist_auth.xml").size - 1 >= 2
        )
        val manifest = sourceOf("src/main/AndroidManifest.xml")
        assertTrue(
            "the manifest must keep allowBackup on",
            manifest.contains("android:allowBackup=\"true\"")
        )
        assertTrue(
            "the manifest must wire backup_rules via fullBackupContent",
            manifest.contains("android:fullBackupContent=\"@xml/backup_rules\"")
        )
        assertTrue(
            "the manifest must wire data_extraction_rules",
            manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\"")
        )
    }

    @Test
    fun aniListAuth_neverTouchesDefaultSharedPreferences() {
        val auth = sourceOf("src/main/java/com/xanyme/app/data/AniListAuth.kt")
        assertFalse(
            "AniListAuth must use only its dedicated anilist_auth store",
            auth.contains("getDefaultSharedPreferences")
        )
        assertTrue(
            "AniListAuth must open the dedicated store by name",
            auth.contains("getSharedPreferences(STORE_NAME")
        )
        assertTrue(
            "the store name must be anilist_auth",
            auth.contains("const val STORE_NAME = \"anilist_auth\"")
        )
    }

    @Test
    fun backup_neverReferencesAniListAuth() {
        val backup = sourceOf("src/main/java/com/xanyme/app/data/Backup.kt")
        assertFalse(
            "Backup.kt must never reference the anilist_auth store",
            backup.contains("anilist_auth")
        )
        assertFalse(
            "Backup.kt must never reference AniListAuth",
            backup.contains("AniListAuth")
        )
    }

    @Test
    fun noProductionAuthFile_carriesTheUnusedCredential() {
        val forbidden = "client_" + "secret"
        for (relative in listOf(
            "src/main/java/com/xanyme/app/data/AniListAuth.kt",
            "src/main/java/com/xanyme/app/data/AniListSync.kt",
            "src/main/java/com/xanyme/app/ui/screens/SettingsScreen.kt"
        )) {
            assertFalse(
                "$relative must not carry the credential",
                sourceOf(relative).contains(forbidden)
            )
        }
        // The sign-in panel is the ONE legitimate carrier:
        // the authorization-code exchange form field.
        assertTrue(
            "AniListSignInPanel must carry the code-grant field",
            sourceOf(
                "src/main/java/com/xanyme/app/ui/screens/AniListSignInPanel.kt"
            ).contains(forbidden)
        )
    }
}
