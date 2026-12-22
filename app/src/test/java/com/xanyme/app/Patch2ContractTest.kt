package com.xanyme.app

import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.CustomRepos
import com.xanyme.app.data.InstalledSource
import com.xanyme.app.data.RepoIndex
import com.xanyme.app.data.SourceInfo
import com.xanyme.app.data.mergePartialCatalogue
import com.xanyme.app.data.REPO_SALMAN
import com.xanyme.app.data.REPO_SEANIME
import com.xanyme.app.data.REPO_YUZONO
import com.xanyme.app.data.RepoId
import com.xanyme.app.data.RepoSettings
import com.xanyme.app.data.SourceDomain
import com.xanyme.app.data.SourceOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Patch 2 pure contracts: external guards, domain
 *  mirror tiers/validation/rewrite, repository switches. */
class Patch2ContractTest {

    // ---- External: Ask is ONE ask ----

    @Test
    fun askModePickerIsTheSingleAsk() {
        // Ask always shows the picker (which also offers
        // Watch in Xanyme) — no dialog before it.
        assertTrue(
            ExternalPlayer.mustPickPlayer(
                ExternalPlayer.MODE_ASK,
                forcePicker = false,
                hasRemembered = true,
                rememberedFailed = false
            )
        )
    }

    @Test
    fun externalModeRememberedNeverAsks() {
        assertFalse(
            ExternalPlayer.mustPickPlayer(
                ExternalPlayer.MODE_EXTERNAL,
                forcePicker = false,
                hasRemembered = true,
                rememberedFailed = false
            )
        )
        // First pick / bounce / explicit choose-another do.
        assertTrue(
            ExternalPlayer.mustPickPlayer(
                ExternalPlayer.MODE_EXTERNAL,
                forcePicker = false,
                hasRemembered = false,
                rememberedFailed = false
            )
        )
        assertTrue(
            ExternalPlayer.mustPickPlayer(
                ExternalPlayer.MODE_EXTERNAL,
                forcePicker = false,
                hasRemembered = true,
                rememberedFailed = true
            )
        )
        assertTrue(
            ExternalPlayer.mustPickPlayer(
                ExternalPlayer.MODE_INTERNAL,
                forcePicker = true,
                hasRemembered = true,
                rememberedFailed = false
            )
        )
    }

    @Test
    fun failoverIsNamedNeverSilent() {
        assertEquals(
            "Miruro couldn't play — opening Gotaku · " +
                "Soft sub in the other player",
            ExternalPlayer.externalFailoverNote(
                "Miruro", "Gotaku", "Soft sub"
            )
        )
        assertNull(
            ExternalPlayer.externalFailoverNote(
                "Gotaku", "Gotaku", "Soft sub"
            )
        )
        assertNull(
            ExternalPlayer.externalFailoverNote(
                "Miruro", "", "Soft sub"
            )
        )
    }

    @Test
    fun pendingPickGoesExternalOnlyOnExternalRoad() {
        assertTrue(
            ExternalPlayer.pendingPickGoesExternal(
                ExternalPlayer.MODE_EXTERNAL, false
            )
        )
        assertTrue(
            ExternalPlayer.pendingPickGoesExternal(
                ExternalPlayer.MODE_ASK, true
            )
        )
        assertFalse(
            ExternalPlayer.pendingPickGoesExternal(
                ExternalPlayer.MODE_INTERNAL, false
            )
        )
        assertFalse(
            ExternalPlayer.pendingPickGoesExternal(
                ExternalPlayer.MODE_ASK, false
            )
        )
    }

    @Test
    fun noReportPreservesPlace() {
        // ASK (no report) and BOUNCE park at the kept
        // place, never at a missing/0:04 report.
        assertEquals(
            600_000L,
            ExternalPlayer.returnParkMs(
                ExternalPlayer.ReturnVerdict.ASK,
                null, 600_000L, 1_400_000L
            )
        )
        assertEquals(
            600_000L,
            ExternalPlayer.returnParkMs(
                ExternalPlayer.ReturnVerdict.BOUNCE,
                4_000L, 600_000L, 1_400_000L
            )
        )
        assertEquals(
            900_000L,
            ExternalPlayer.returnParkMs(
                ExternalPlayer.ReturnVerdict.PLACE,
                900_000L, 600_000L, 1_400_000L
            )
        )
        // Place clamps inside the episode.
        assertEquals(
            1_399_000L,
            ExternalPlayer.returnParkMs(
                ExternalPlayer.ReturnVerdict.PLACE,
                1_400_000L, 600_000L, 1_400_000L
            )
        )
    }

    @Test
    fun vlcAndMxReturnShapesDiffer() {
        // VLC: no completion word — >=92% place after a
        // real watch is FINISHED; MX end_by completion
        // with no place likewise; a quick completion
        // claim mid-episode is a bounce either way.
        assertEquals(
            ExternalPlayer.ReturnVerdict.FINISHED,
            ExternalPlayer.returnVerdict(
                elapsedMs = 600_000L,
                returnedPosMs = 1_350_000L,
                resumeMs = 0L,
                completed = false,
                durationMs = 1_400_000L
            )
        )
        assertEquals(
            ExternalPlayer.ReturnVerdict.FINISHED,
            ExternalPlayer.returnVerdict(
                elapsedMs = 600_000L,
                returnedPosMs = null,
                resumeMs = 0L,
                completed = true,
                durationMs = 1_400_000L
            )
        )
        assertEquals(
            ExternalPlayer.ReturnVerdict.BOUNCE,
            ExternalPlayer.returnVerdict(
                elapsedMs = 4_000L,
                returnedPosMs = null,
                resumeMs = 600_000L,
                completed = true,
                durationMs = 1_400_000L
            )
        )
        // Long watch, no report at all: ASK, place kept.
        assertEquals(
            ExternalPlayer.ReturnVerdict.ASK,
            ExternalPlayer.returnVerdict(
                elapsedMs = 600_000L,
                returnedPosMs = null,
                resumeMs = 600_000L,
                completed = false,
                durationMs = 1_400_000L
            )
        )
    }

    // ---- Domain / mirror ----

    @Test
    fun mirrorValidationHttpsOnly() {
        assertEquals(
            "https://mirror.example.com",
            SourceDomain.normalizeMirror(
                "https://mirror.example.com/"
            )
        )
        assertEquals(
            "https://mirror.example.com",
            SourceDomain.normalizeMirror("mirror.example.com")
        )
        assertEquals(
            "https://mirror.example.com:8443/site",
            SourceDomain.normalizeMirror(
                "https://Mirror.Example.com:8443/site/"
            )
        )
        assertNull(
            SourceDomain.normalizeMirror(
                "http://mirror.example.com"
            )
        )
        assertNull(
            SourceDomain.normalizeMirror(
                "https://user:pass@mirror.example.com"
            )
        )
        assertNull(
            SourceDomain.normalizeMirror(
                "https://mirror.example.com/?x=1"
            )
        )
        assertNull(SourceDomain.normalizeMirror("not a host"))
        assertNull(SourceDomain.normalizeMirror(""))
        assertNull(
            SourceDomain.normalizeMirror("https://localhost")
        )
    }

    @Test
    fun hostRewriteOnlyExactSiteHost() {
        val mirror = "https://mirror.example.net"
        assertEquals(
            "https://mirror.example.net/watch/1?ep=2",
            SourceDomain.rewriteUrl(
                "https://www.site.example.com/watch/1?ep=2",
                "https://site.example.com",
                mirror
            )
        )
        // API subdomain and video hoster untouched.
        assertEquals(
            "https://api.site.example.com/v1",
            SourceDomain.rewriteUrl(
                "https://api.site.example.com/v1",
                "https://site.example.com",
                mirror
            )
        )
        assertEquals(
            "https://cdn.other.example/v.mp4",
            SourceDomain.rewriteUrl(
                "https://cdn.other.example/v.mp4",
                "https://site.example.com",
                mirror
            )
        )
        // No mirror = untouched.
        assertEquals(
            "https://site.example.com/watch/1",
            SourceDomain.rewriteUrl(
                "https://site.example.com/watch/1",
                "https://site.example.com",
                null
            )
        )
    }

    @Test
    fun domainPreferenceDetectionAndTiers() {
        assertTrue(
            SourceDomain.isDomainPreference("baseUrl", null)
        )
        assertTrue(
            SourceDomain.isDomainPreference(
                "preferred_domain", "Preferred domain"
            )
        )
        assertTrue(
            SourceDomain.isDomainPreference(null, "Mirror")
        )
        assertFalse(
            SourceDomain.isDomainPreference(
                "preferred_quality", "Preferred quality"
            )
        )
        assertEquals(
            SourceDomain.Tier.NATIVE,
            SourceDomain.tier(true)
        )
        assertEquals(
            SourceDomain.Tier.HOST_REWRITE,
            SourceDomain.tier(false)
        )
        // Host-rewrite words state the limit plainly.
        assertTrue(
            SourceDomain.tierWords(
                SourceDomain.Tier.HOST_REWRITE, false
            ).contains("other hosts")
        )
    }

    // ---- Repositories ----

    private fun row(
        name: String,
        repoUrl: String,
        origin: String
    ) = InstalledSource(
        id = name, name = name, language = "en",
        version = "16.1", repoUrl = repoUrl,
        pkg = "pkg.$name", origin = origin
    )

    @Test
    fun repoDefaultsAndIdentity() {
        assertTrue(RepoId.YUZONO.defaultEnabled)
        assertTrue(RepoId.SALMAN.defaultEnabled)
        assertFalse(RepoId.SEANIME.defaultEnabled)
        // Seanime marketplace URL is set; the repo
        // stays OFF by default (owner rule).
        assertEquals(REPO_SEANIME, RepoId.SEANIME.repoUrl)
        assertEquals(
            RepoId.YUZONO, RepoSettings.repoOfUrl(REPO_YUZONO)
        )
        assertEquals(
            RepoId.SALMAN, RepoSettings.repoOfUrl(REPO_SALMAN)
        )
        assertNull(
            RepoSettings.repoOfUrl(
                "https://example.com/index.min.json"
            )
        )
    }

    @Test
    fun disablingRepoHidesOnlyItsInstalledSources() {
        val yuzono = row("A", REPO_YUZONO, SourceOrigin.REPO)
        val salman = row("B", REPO_SALMAN, SourceOrigin.REPO)
        val ours = row("C", REPO_YUZONO, SourceOrigin.PACK)
        val file = row("D", "", SourceOrigin.FILE)
        val rows = listOf(yuzono, salman, ours, file)
        val yuzonoOff = setOf(RepoId.SALMAN)
        assertEquals(
            listOf(salman, ours, file),
            RepoSettings.visibleRows(rows, yuzonoOff)
        )
        // Re-enable: everything back, data untouched.
        assertEquals(
            rows,
            RepoSettings.visibleRows(
                rows,
                setOf(RepoId.YUZONO, RepoId.SALMAN)
            )
        )
        // Catalogue: hidden repo rows hide, except the
        // repo explicitly opened from Repositories.
        assertFalse(
            RepoSettings.isCatalogueVisible(
                REPO_YUZONO, yuzonoOff
            )
        )
        assertTrue(
            RepoSettings.isCatalogueVisible(
                REPO_YUZONO, yuzonoOff, RepoId.YUZONO
            )
        )
        assertTrue(
            RepoSettings.isCatalogueVisible(
                "https://example.com/index.min.json",
                yuzonoOff
            )
        )
    }

    // ---- Add Repo (owner exact link) ----

    @Test
    fun addRepoExactAniyomiLinkShapes() {
        val exact = "https://raw.githubusercontent.com/" +
            "aniyomiorg/aniyomi-extensions/repo/" +
            "index.min.json"
        assertEquals(exact, CustomRepos.normalize(exact))
        assertEquals(
            exact, CustomRepos.normalize("$exact/")
        )
        assertEquals(
            "$exact?token=abc",
            CustomRepos.normalize("$exact?token=abc")
        )
        assertEquals(
            exact, CustomRepos.normalize("$exact#top")
        )
        assertEquals(
            "https://raw.githubusercontent.com/" +
                "aniyomiorg/aniyomi-extensions/repo/" +
                "index.json",
            CustomRepos.normalize(
                "https://raw.githubusercontent.com/" +
                    "aniyomiorg/aniyomi-extensions/repo/" +
                    "index.json"
            )
        )
        // github.com blob page converts to raw.
        assertEquals(
            exact,
            CustomRepos.normalize(
                "https://github.com/aniyomiorg/" +
                    "aniyomi-extensions/blob/repo/" +
                    "index.min.json"
            )
        )
        // Folder link gains the index name.
        assertEquals(
            exact,
            CustomRepos.normalize(
                "https://raw.githubusercontent.com/" +
                    "aniyomiorg/aniyomi-extensions/repo/"
            )
        )
        assertNull(
            CustomRepos.normalize(
                "http://raw.githubusercontent.com/x/y/" +
                    "index.min.json"
            )
        )
    }

    @Test
    fun addRepoExactLinkIndexShapeParses() {
        // Fixture in the real shape of the owner's exact
        // link (fetched 2026-12-20: Google Drive,
        // GoogleDriveIndex, Jellyfin entries).
        val repo = "https://raw.githubusercontent.com/" +
            "aniyomiorg/aniyomi-extensions/repo/" +
            "index.min.json"
        val body = """
        [{"name":"Aniyomi: Google Drive",
          "pkg":"eu.kanade.tachiyomi.animeextension.all.googledrive",
          "apk":"aniyomi-all.googledrive-v14.15.apk",
          "lang":"all","code":15,"version":"14.15","nsfw":0,
          "sources":[{"name":"Google Drive","lang":"all",
            "id":"4222017068256633289",
            "baseUrl":"https://drive.google.com"}]},
         {"name":"Aniyomi: Jellyfin",
          "pkg":"eu.kanade.tachiyomi.animeextension.all.jellyfin",
          "apk":"aniyomi-all.jellyfin-v14.17.apk",
          "lang":"all","code":17,"version":"14.17","nsfw":0,
          "sources":[{"name":"Jellyfin (1)","lang":"all",
            "id":"1100359934660540567","baseUrl":""}]}]
        """.trimIndent()
        val rows = RepoIndex.parseIndexBody(body, repo)
        assertEquals(2, rows?.size)
        assertEquals("Google Drive", rows!![0].name)
        assertEquals(repo, rows[0].repoUrl)
        assertEquals(
            "https://raw.githubusercontent.com/" +
                "aniyomiorg/aniyomi-extensions/repo/apk/" +
                "aniyomi-all.googledrive-v14.15.apk",
            rows[0].apkUrl
        )
        // index.json shape: apk dir still beside index.
        assertEquals(
            "https://example.com/repo/apk/",
            RepoIndex.apkBaseFor(
                "https://example.com/repo/index.json?x=1"
            )
        )
        assertNull(RepoIndex.parseIndexBody("not json", repo))
        assertEquals(
            0, RepoIndex.parseIndexBody("[]", repo)?.size
        )
    }

    @Test
    fun partialFetchNeverDiscardsAddedRepo() {
        fun info(name: String, repo: String) = SourceInfo(
            id = name, name = name, language = "en",
            version = "1", repoUrl = repo,
            implemented = true, pkg = "pkg.$name",
            apkUrl = "https://example.com/$name.apk",
            versionCode = 1
        )
        val cached = listOf(
            info("OldYuzono", REPO_YUZONO),
            info("OldSalman", REPO_SALMAN)
        )
        val addedRepo = "https://raw.githubusercontent.com/" +
            "aniyomiorg/aniyomi-extensions/repo/" +
            "index.min.json"
        // Salman failed; Yuzono + the added repo answered.
        val fetched = listOf(
            info("NewYuzono", REPO_YUZONO),
            info("Google Drive", addedRepo)
        )
        val merged = mergePartialCatalogue(
            cached, fetched,
            listOf(REPO_YUZONO, addedRepo)
        )
        assertEquals(
            listOf("OldSalman", "NewYuzono", "Google Drive"),
            merged.map { it.name }
        )
    }
}
