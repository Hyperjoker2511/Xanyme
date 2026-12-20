package com.xanyme.app

import com.xanyme.app.data.CustomRepos
import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.InstalledSource
import com.xanyme.app.data.RepoId
import com.xanyme.app.data.RepoSettings
import com.xanyme.app.data.SourceDomain
import com.xanyme.app.data.SourceOrigin
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.UnlockHostMarker
import com.xanyme.app.data.seanimeHostIsPrivate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Patch 4 fresh-reviewer pure contracts: identity
 *  hiding, both-side type, Ask auto-next, exact probe,
 *  mirror/Add-Repo refusals, private-host shapes. */
class Patch4ReviewerContractTest {

    private fun row(
        name: String,
        pkg: String,
        repoUrl: String,
        origin: SourceOrigin = SourceOrigin.REPO
    ) = InstalledSource(
        id = name + pkg,
        name = name,
        language = "en",
        version = "1.0",
        repoUrl = repoUrl,
        enabled = true,
        pkg = pkg,
        origin = origin
    )

    // ---- Repo vanish keys on identity, not name ----

    @Test
    fun repoOffHidesOnlyThatReposTwin() {
        val ours = row(
            "KickAssAnime",
            "eu.kanade.tachiyomi.animeextension.all.kickassanime",
            "pack",
            SourceOrigin.PACK
        )
        val repo = row(
            "KickAssAnime",
            "eu.kanade.tachiyomi.animeextension.en.kickassanime",
            "https://raw.githubusercontent.com/yuzono/" +
                "anime-repo/repo/index.min.json"
        )
        val all = listOf(ours, repo)
        // Yuzono off: hidden rows = [repo]. Our pack
        // copy (same name, other package) stays visible.
        assertFalse(
            RepoSettings.isHiddenByRows(
                ours.pkg, ours.name, listOf(repo), all
            )
        )
        assertTrue(
            RepoSettings.isHiddenByRows(
                repo.pkg, repo.name, listOf(repo), all
            )
        )
        // Nothing hidden = nothing hidden.
        assertFalse(
            RepoSettings.isHiddenByRows(
                repo.pkg, repo.name, emptyList(), all
            )
        )
    }

    @Test
    fun packageUnknownFallsBackOnlyWithoutVisibleTwin() {
        val repo = row("Solo", "pkg.solo", "https://x.test/i.json")
        assertTrue(
            RepoSettings.isHiddenByRows(
                null, "Solo", listOf(repo), listOf(repo)
            )
        )
        val twin = row(
            "Solo", "pkg.other", "pack", SourceOrigin.PACK
        )
        // A visible twin means the name cannot decide.
        assertFalse(
            RepoSettings.isHiddenByRows(
                null, "Solo", listOf(repo), listOf(repo, twin)
            )
        )
    }

    @Test
    fun repoOfUrlNeedsOwnerPathNotBareWord() {
        assertEquals(
            RepoId.YUZONO,
            RepoSettings.repoOfUrl(
                "https://raw.githubusercontent.com/yuzono/" +
                    "anime-repo/repo/index.min.json"
            )
        )
        // A viewer's own repo merely mentioning the word
        // is a custom repo, not Yuzono.
        assertNull(
            RepoSettings.repoOfUrl(
                "https://example.com/yuzono-fans/index.min.json"
            )
        )
        assertNull(
            RepoSettings.repoOfUrl(
                "https://example.com/seanime-mirror/index.json"
            )
        )
        assertEquals(
            RepoId.SEANIME,
            RepoSettings.repoOfUrl(
                "https://raw.githubusercontent.com/Bas1874/" +
                    "Seanime-Marketplace/main/marketplace.json"
            )
        )
    }

    // ---- Both-side servers are mixed, never Dub ----

    @Test
    fun subDubBothSideIsUnstated() {
        assertEquals(
            "", StreamWalkPolicy.statedType("Sub/Dub · Vid")
        )
        assertEquals(
            "", StreamWalkPolicy.statedType("Dub + Soft Sub")
        )
        assertEquals(
            "dub", StreamWalkPolicy.statedType("Dub · Vid")
        )
        assertEquals(
            "soft", StreamWalkPolicy.statedType("Soft Sub")
        )
        assertEquals(
            "hard", StreamWalkPolicy.statedType("Hard Sub")
        )
    }

    // ---- Ask asks every time, auto-next included ----

    @Test
    fun askNeverCarriesExternalIntoAutoNext() {
        assertFalse(
            ExternalPlayer.continueExternalOnAutoNext(
                ExternalPlayer.MODE_ASK
            )
        )
        assertTrue(
            ExternalPlayer.continueExternalOnAutoNext(
                ExternalPlayer.MODE_EXTERNAL
            )
        )
        assertTrue(
            ExternalPlayer.continueExternalOnAutoNext(
                ExternalPlayer.MODE_INTERNAL
            )
        )
    }

    // ---- Exact probe: query is part of the page ----

    @Test
    fun exactProbeNeedsSameQuery() {
        val target = "https://embed-site.com/embed?id=42"
        assertTrue(
            UnlockHostMarker.exactTargetProbePassed(
                target,
                "https://www.embed-site.com/embed?id=42",
                challengePage = false,
                mainFrameHttpStatus = 200
            )
        )
        assertFalse(
            UnlockHostMarker.exactTargetProbePassed(
                target,
                "https://embed-site.com/embed?id=7",
                challengePage = false,
                mainFrameHttpStatus = 200
            )
        )
        assertFalse(
            UnlockHostMarker.exactTargetProbePassed(
                target,
                "https://embed-site.com/embed",
                challengePage = false,
                mainFrameHttpStatus = 200
            )
        )
    }

    // ---- Private hosts, mapped IPv6 included ----

    @Test
    fun mappedIpv6JudgesAsItsIpv4() {
        assertTrue(
            UnlockHostMarker.isPrivateOrLoopbackHost(
                "::ffff:127.0.0.1"
            )
        )
        assertTrue(seanimeHostIsPrivate("::ffff:192.168.1.5"))
        assertFalse(seanimeHostIsPrivate("::ffff:8.8.8.8"))
        assertFalse(
            UnlockHostMarker.isPrivateOrLoopbackHost(
                "example.com"
            )
        )
    }

    // ---- Mirror / Add Repo refusals ----

    @Test
    fun mirrorRefusesPrivateHost() {
        assertNull(SourceDomain.normalizeMirror("192.168.1.10"))
        assertNull(
            SourceDomain.normalizeMirror("https://127.0.0.1")
        )
        assertEquals(
            "https://mirror.example.com",
            SourceDomain.normalizeMirror("mirror.example.com")
        )
    }

    @Test
    fun addRepoRefusesCredentialsAndPrivateHost() {
        assertNull(
            CustomRepos.normalize(
                "https://user:pass@example.com/index.min.json"
            )
        )
        assertNull(
            CustomRepos.normalize(
                "https://192.168.1.10/index.min.json"
            )
        )
        assertEquals(
            "https://raw.githubusercontent.com/keiyoushi/" +
                "extensions/repo/index.min.json",
            CustomRepos.normalize(
                "https://raw.githubusercontent.com/keiyoushi/" +
                    "extensions/repo/index.min.json"
            )
        )
    }
}
