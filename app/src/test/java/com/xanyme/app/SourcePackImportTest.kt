package com.xanyme.app

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ImportState
import com.xanyme.app.data.REPO_BUILTIN
import com.xanyme.app.data.SourceOrigin
import com.xanyme.app.data.SourcePackImport
import com.xanyme.app.data.classifyImport
import com.xanyme.app.data.importDefaultChecked
import com.xanyme.app.data.isSafeZipEntryName
import com.xanyme.app.data.languageFromPackage
import com.xanyme.app.data.mergePackPkgs
import com.xanyme.app.data.packRecordVersion
import com.xanyme.app.data.reconcilePackPkgs
import com.xanyme.app.data.parsePackJson
import com.xanyme.app.data.signerShort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * 1.22.43 Add source from files: pack index fixtures in
 * the REAL pack shape (7 sources after the AnimePahe
 * removal patch), preview classification, origin derivation,
 * zip safety, and the shipped 6 -> 7 migration run
 * against a manufactured v6 database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class SourcePackImportTest {

    private val realPackJson = """
        {
         "pack": 1,
         "version": "2026.12.19.1",
         "versionCode": 2026121901,
         "builtDate": "2026-12-19",
         "sources": [
          {"name":"AnimeTadka","pkg":"eu.kanade.tachiyomi.animeextension.all.animetadka","version":"16.5","versionCode":5,"file":"eu.kanade.tachiyomi.animeextension.all.animetadka.apk","sha256":"2d6a584b1dfd3ea3f11e4e9c0f30e16c35f25fa9020528f2dbcee7f966c390dd","size":754091,"languages":["hi"]},
          {"name":"WatchAnimeWorld","pkg":"eu.kanade.tachiyomi.animeextension.all.watchanimeworld","version":"16.4","versionCode":4,"file":"eu.kanade.tachiyomi.animeextension.all.watchanimeworld.apk","sha256":"90b1e24d047b150c482e8ae6fc9e5aa8bd536d5fea444b53736a3e873f120752","size":762283,"languages":["hi"]},
          {"name":"ToonPlay","pkg":"eu.kanade.tachiyomi.animeextension.all.toonplay","version":"16.4","versionCode":4,"file":"eu.kanade.tachiyomi.animeextension.all.toonplay.apk","sha256":"b5ffce1fbe54a01ba2cbaf5aeeba930aac66a43e3466fa508339fbd3d347defa","size":749995,"languages":["hi"]},
          {"name":"AnimeX","pkg":"eu.kanade.tachiyomi.animeextension.all.animex","version":"16.1","versionCode":1,"file":"eu.kanade.tachiyomi.animeextension.all.animex.apk","sha256":"61e3e389d080a3b115445a34f0223aee3842e2a84ef4a8e14e3d1e029bfaef4e","size":741803,"languages":["en"]},
          {"name":"Miruro","pkg":"eu.kanade.tachiyomi.animeextension.all.miruro","version":"16.3","versionCode":3,"file":"eu.kanade.tachiyomi.animeextension.all.miruro.apk","sha256":"dfb51a1206fbbb6b55d09edd15da4c0dc942245337d588085efc31920e61c446","size":745899,"languages":["en"]},
          {"name":"AniHub","pkg":"eu.kanade.tachiyomi.animeextension.all.anihub","version":"16.2","versionCode":2,"file":"eu.kanade.tachiyomi.animeextension.all.anihub.apk","sha256":"84074040bb477df2375dcf901fec8462e097d193f076c4f10d24fcaf4195936c","size":741803,"languages":["hi"]},
          {"name":"KickAssAnime","pkg":"eu.kanade.tachiyomi.animeextension.all.kickassanime","version":"16.2","versionCode":2,"file":"eu.kanade.tachiyomi.animeextension.all.kickassanime.apk","sha256":"aecb66258f45cf4d88e282b2829f727defd9e07925e222dc0c35980f02acdeb2","size":754091,"languages":["en"]}
         ]
        }
    """.trimIndent()

    @Test
    fun realPackIndexParsesAllSevenSources() {
        val index = parsePackJson(realPackJson)
        assertEquals("2026.12.19.1", index.version)
        assertEquals(2026121901L, index.versionCode)
        assertEquals(7, index.sources.size)
        val last = index.sources.last()
        assertEquals("KickAssAnime", last.name)
        assertEquals("16.2", last.version)
        assertEquals(2, last.versionCode)
        assertEquals(listOf("en"), last.languages)
        // Removed sources are absent from the real pack.
        assertTrue(index.sources.none {
            it.pkg.endsWith("desidubanime") ||
                it.pkg.endsWith("anizone") ||
                it.pkg.endsWith("animenest") ||
                it.pkg.endsWith("animepahe")
        })
    }

    @Test
    fun tamperedPackIndexesAreRefusedPlainly() {
        fun refused(json: String, why: String) {
            try {
                parsePackJson(json)
                fail("expected refusal: $why")
            } catch (e: IOException) {
                assertTrue(
                    "$why: ${e.message}",
                    !e.message.isNullOrBlank()
                )
            }
        }
        // Not a pack at all.
        refused("""{"pack":2,"version":"1","versionCode":1,"sources":[]}""", "pack mark")
        // Checksum shape broken (tampered entry).
        refused(
            realPackJson.replace(
                "2d6a584b1dfd3ea3f11e4e9c0f30e16c35f25fa9020528f2dbcee7f966c390dd",
                "not-a-checksum"
            ),
            "sha shape"
        )
        // File does not match its package.
        refused(
            realPackJson.replace(
                "eu.kanade.tachiyomi.animeextension.all.kickassanime.apk",
                "something-else.apk"
            ),
            "file mismatch"
        )
        // A removed source smuggled back in.
        refused(
            realPackJson.replace(
                "eu.kanade.tachiyomi.animeextension.all.animex",
                "eu.kanade.tachiyomi.animeextension.all.desidubanime"
            ),
            "removed package"
        )
        // AnimePahe smuggled back into a pack at any
        // version (removal patch): refused whole, so an
        // old 8-source pack can never reinstall it.
        refused(
            realPackJson.replace(
                "eu.kanade.tachiyomi.animeextension.all.animex",
                "eu.kanade.tachiyomi.animeextension.all.animepahe"
            ),
            "removed AnimePahe in pack"
        )
        // Duplicate package.
        refused(
            realPackJson.replace(
                "eu.kanade.tachiyomi.animeextension.all.miruro",
                "eu.kanade.tachiyomi.animeextension.all.animex"
            ),
            "duplicate"
        )
        // Absurd inner size (zip-bomb class).
        refused(
            realPackJson.replace("\"size\":754091", "\"size\":999999999"),
            "size cap"
        )
    }

    @Test
    fun previewStatesAndCheckboxDefaults() {
        assertEquals(ImportState.New, classifyImport(false, 0, 4))
        assertEquals(ImportState.Update, classifyImport(true, 3, 4))
        assertEquals(ImportState.Same, classifyImport(true, 4, 4))
        assertEquals(ImportState.Older, classifyImport(true, 5, 4))
        // Installed but code unknown: update road, the
        // stage-load rollback protects the working copy.
        assertEquals(ImportState.Update, classifyImport(true, 0, 4))
        assertTrue(importDefaultChecked(ImportState.New))
        assertTrue(importDefaultChecked(ImportState.Update))
        // Same-version reinstall and downgrade are
        // explicit, never silent (reviewer P2).
        assertFalse(importDefaultChecked(ImportState.Same))
        assertFalse(importDefaultChecked(ImportState.Older))
        // A damaged pack entry never ticks.
        assertFalse(
            importDefaultChecked(ImportState.New, damaged = true)
        )
    }

    @Test
    fun originDerivationAndOursTest() {
        assertEquals(
            SourceOrigin.PRESERVED,
            SourceOrigin.derive(
                REPO_BUILTIN,
                "eu.kanade.tachiyomi.animeextension.all.kickassanime"
            )
        )
        // Healed built-in row that lost its repoUrl:
        // zero built-ins era derives PRESERVED.
        assertEquals(
            SourceOrigin.PRESERVED,
            SourceOrigin.derive(
                "",
                "eu.kanade.tachiyomi.animeextension.all.miruro"
            )
        )
        assertEquals(
            SourceOrigin.PACK,
            SourceOrigin.derive(SourcePackImport.REPO_PACK, "x.y.z")
        )
        assertEquals(
            SourceOrigin.FILE,
            SourceOrigin.derive(SourcePackImport.REPO_FILE, "x.y.z")
        )
        assertEquals(
            SourceOrigin.REPO,
            SourceOrigin.derive("https://example.com/index.min.json", "x.y.z")
        )
        assertTrue(SourceOrigin.isOurs(SourceOrigin.PACK))
        assertTrue(SourceOrigin.isOurs(SourceOrigin.BUILTIN))
        assertTrue(SourceOrigin.isOurs(SourceOrigin.PRESERVED))
        assertFalse(SourceOrigin.isOurs(SourceOrigin.FILE))
        assertFalse(SourceOrigin.isOurs(SourceOrigin.REPO))
    }

    @Test
    fun zipSafetyLanguageAndSignerWords() {
        assertTrue(isSafeZipEntryName("assets/sources/a.b.apk"))
        assertTrue(isSafeZipEntryName("assets/pack.json"))
        assertFalse(isSafeZipEntryName("../evil.apk"))
        assertFalse(isSafeZipEntryName("assets/../../evil"))
        assertFalse(isSafeZipEntryName("/absolute.apk"))
        assertFalse(isSafeZipEntryName("assets\\evil.apk"))
        assertFalse(isSafeZipEntryName(""))
        assertEquals(
            "hi",
            languageFromPackage(
                "eu.kanade.tachiyomi.animeextension.hi.example"
            )
        )
        assertEquals("", languageFromPackage("com.example.plugin"))
        assertEquals(
            "f6a61adb…fafc6408",
            signerShort(SourcePackImport.PACK_SIGNER_SHA256)
        )
        assertEquals(
            listOf("a", "b", "c"),
            mergePackPkgs(listOf("a", "b"), listOf("b", "c"))
        )
        // Stale pack record: only still-pack packages stay.
        assertEquals(
            listOf("a"),
            reconcilePackPkgs(listOf("a", "b"), listOf("a", "c"))
        )
        // Pack version only on full success.
        assertEquals(
            "2026.12.19.2",
            packRecordVersion(true, "2026.12.19.1", "2026.12.19.2")
        )
        assertEquals(
            "2026.12.19.1",
            packRecordVersion(false, "2026.12.19.1", "2026.12.19.2")
        )
        assertEquals(
            "",
            packRecordVersion(false, null, "2026.12.19.2")
        )
    }

    @Test
    fun pinnedPackSignerIsTheRegionalSigner() {
        // The pack at regional-repo/pack/out
        // (Xanyme-Sources-2026.12.19.1) signer record.
        assertEquals(
            "f6a61adb600c040f57f3fd313bfc4c85cdc3fccedfa7b37b776aca6efafc6408",
            SourcePackImport.PACK_SIGNER_SHA256
        )
        assertEquals(
            "com.xanyme.sources.private",
            SourcePackImport.PACK_PACKAGE
        )
    }

    @Test
    fun migration67BackfillsOriginAndCreatesPackRecord() {
        val callback = object : SupportSQLiteOpenHelper.Callback(6) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE installed_sources (" +
                        "id TEXT NOT NULL, name TEXT NOT NULL, " +
                        "language TEXT NOT NULL, version TEXT NOT NULL, " +
                        "repoUrl TEXT NOT NULL, enabled INTEGER NOT NULL, " +
                        "pkg TEXT NOT NULL, apkUrl TEXT NOT NULL, " +
                        "versionCode INTEGER NOT NULL, PRIMARY KEY(id))"
                )
                // Built-in row, healed built-in row (repoUrl
                // lost), and an ordinary repo row.
                db.execSQL(
                    "INSERT INTO installed_sources VALUES " +
                        "('1','KickAssAnime','en','16.2','$REPO_BUILTIN',1," +
                        "'eu.kanade.tachiyomi.animeextension.all.kickassanime','asset://x',2)"
                )
                db.execSQL(
                    "INSERT INTO installed_sources VALUES " +
                        "('2','Miruro','en','16.3','',1," +
                        "'eu.kanade.tachiyomi.animeextension.all.miruro','',3)"
                )
                db.execSQL(
                    "INSERT INTO installed_sources VALUES " +
                        "('3','AniDB','en','16.9'," +
                        "'https://raw.githubusercontent.com/yuzono/anime-repo/repo/index.min.json',1," +
                        "'eu.kanade.tachiyomi.animeextension.en.anidb','https://x/y.apk',9)"
                )
            }

            override fun onUpgrade(
                db: SupportSQLiteDatabase,
                oldVersion: Int,
                newVersion: Int
            ) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration
            .builder(RuntimeEnvironment.getApplication())
            .name(null)
            .callback(callback)
            .build()
        val db = FrameworkSQLiteOpenHelperFactory()
            .create(config).writableDatabase

        AppDatabase.MIGRATION_6_7.migrate(db)

        val origins = mutableMapOf<String, String>()
        db.query(
            "SELECT name, origin FROM installed_sources ORDER BY id"
        ).use { c ->
            while (c.moveToNext()) {
                origins[c.getString(0)] = c.getString(1)
            }
        }
        assertEquals(
            mapOf(
                "KickAssAnime" to "builtin",
                "Miruro" to "builtin",
                "AniDB" to "repo"
            ),
            origins
        )
        var packTable = false
        db.query(
            "SELECT name FROM sqlite_master WHERE type='table' " +
                "AND name='source_packs'"
        ).use { c -> packTable = c.moveToFirst() }
        assertTrue("source_packs must exist after 6->7", packTable)
        db.query("SELECT COUNT(*) FROM source_packs").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.close()
    }
}
