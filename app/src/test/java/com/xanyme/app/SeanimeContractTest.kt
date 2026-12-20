package com.xanyme.app

import com.xanyme.app.data.CustomRepos
import com.xanyme.app.data.InstalledSource
import com.xanyme.app.data.REPO_SEANIME
import com.xanyme.app.data.RepoId
import com.xanyme.app.data.RepoIndex
import com.xanyme.app.data.RepoSettings
import com.xanyme.app.data.SeanimeTsStrip
import com.xanyme.app.data.SourceOrigin
import com.xanyme.app.data.parseSeanimeManifest
import com.xanyme.app.data.parseSeanimeMarketplace
import com.xanyme.app.data.seanimeHostIsPrivate
import com.xanyme.app.data.seanimeIsNsfw
import com.xanyme.app.data.seanimePkg
import com.xanyme.app.data.seanimeResolutionOf
import com.xanyme.app.data.seanimeServerName
import com.xanyme.app.data.seanimeSourceId
import com.xanyme.app.data.seanimeVersionCode
import com.xanyme.app.data.seanimeVideoTitle
import com.xanyme.app.data.seanimeUsesChromeDp
import com.xanyme.app.ui.screens.ManageFilter
import com.xanyme.app.ui.screens.repoDisplayName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Patch 3 pure contracts: Seanime marketplace /
 *  manifest parsing, NSFW denylist, sandbox host
 *  rules, Sub/Dub mapping, TS stripping, the exact
 *  Aniyomi Add Repo link road, and the Manage
 *  filter/label changes (no Ours tab, storage
 *  section, normal pack labels). */
class SeanimeContractTest {

    // ---- Marketplace parse ----

    private val marketplace = """
        [
          {"id":"animesalt","name":"AnimeSalt","version":"1.0.3",
           "author":"mohaisreal","type":"onlinestream-provider",
           "language":"typescript","lang":"multi",
           "manifestURI":"https://example.com/salt/manifest.json",
           "payloadURI":"https://example.com/salt/main.ts",
           "workingTag":true},
          {"id":"italian-one","name":"ItalianOne","version":"2.0.0",
           "type":"onlinestream-provider","language":"javascript",
           "lang":"it",
           "manifestURI":"https://example.com/it/manifest.json",
           "brokenTag":true},
          {"id":"hanime-online","name":"Hanime","version":"1.0.0",
           "type":"onlinestream-provider","language":"javascript",
           "lang":"en",
           "manifestURI":"https://example.com/h/manifest.json"},
          {"id":"manga-one","name":"MangaOne","version":"1.0.0",
           "type":"manga-provider","language":"javascript",
           "lang":"en",
           "manifestURI":"https://example.com/m/manifest.json"},
          {"id":"cleartext","name":"Cleartext","version":"1.0.0",
           "type":"onlinestream-provider","language":"javascript",
           "lang":"en",
           "manifestURI":"http://example.com/c/manifest.json"}
        ]
    """.trimIndent()

    @Test
    fun marketplaceKeepsOnlinestreamAllLanguagesHidesNsfw() {
        val entries = parseSeanimeMarketplace(marketplace)!!
        // ALL languages list as authored (multi + it);
        // manga type, NSFW denylist and cleartext
        // manifest are out.
        assertEquals(
            listOf("animesalt", "italian-one"),
            entries.map { it.id }.sorted()
        )
        val salt = entries.first { it.id == "animesalt" }
        assertTrue(salt.isTypeScript)
        assertEquals("TypeScript", salt.note)
        val italian = entries.first { it.id == "italian-one" }
        assertEquals(
            "JavaScript · reported broken", italian.note
        )
        val row = salt.toSourceInfo()
        assertEquals(REPO_SEANIME, row.repoUrl)
        assertEquals("seanime.animesalt", row.pkg)
        assertEquals(
            "https://example.com/salt/manifest.json",
            row.apkUrl
        )
        assertEquals(10003, row.versionCode)
    }

    @Test
    fun marketplaceNonArrayIsNullEmptyIsEmpty() {
        assertNull(parseSeanimeMarketplace("{}"))
        assertNull(parseSeanimeMarketplace("not json"))
        assertEquals(
            emptyList<Any>(), parseSeanimeMarketplace("[]")
        )
    }

    @Test
    fun nsfwDenylistIdentityAndDescription() {
        assertTrue(seanimeIsNsfw("hentaihaven", "HentaiHaven", ""))
        assertTrue(seanimeIsNsfw("oppai-stream", "Oppai", ""))
        assertTrue(
            seanimeIsNsfw("plain", "Plain", "hentai streams")
        )
        assertFalse(
            seanimeIsNsfw(
                "animesalt", "AnimeSalt",
                "Hindi Tamil Telugu English streams"
            )
        )
        assertFalse(
            seanimeIsNsfw(
                "adult-swim", "Adult Swim",
                "adult animation block"
            )
        )
    }

    // ---- Manifest parse ----

    @Test
    fun manifestParsesUserConfigAndPayload() {
        val manifest = parseSeanimeManifest(
            """
            {"id":"demo","name":"Demo","version":"1.2.3",
             "language":"typescript",
             "type":"onlinestream-provider","lang":"en",
             "manifestURI":"https://example.com/demo.json",
             "payloadURI":"https://example.com/demo.ts",
             "website":"https://demo.example",
             "userConfig":[
               {"type":"text","name":"apiUrl","label":"API URL",
                "default":"https://api.example"},
               {"type":"switch","name":"dubFirst",
                "label":"Dub first","default":"true"},
               {"type":"select","name":"quality",
                "label":"Quality","default":"720",
                "options":[{"value":"720","label":"720p"},
                           {"value":"1080","label":"1080p"}]}
             ]}
            """.trimIndent(),
            "https://example.com/demo.json"
        )!!
        assertEquals("demo", manifest.id)
        assertTrue(manifest.isTypeScript)
        assertEquals(3, manifest.userConfig.size)
        assertEquals("apiUrl", manifest.userConfig[0].name)
        assertEquals(
            listOf("720" to "720p", "1080" to "1080p"),
            manifest.userConfig[2].options
        )
    }

    @Test
    fun manifestRejectsOtherTypesAndCleartextPayload() {
        assertNull(
            parseSeanimeManifest(
                """{"id":"x","name":"X","type":"manga-provider",
                    "payloadURI":"https://e.com/x.js"}""",
                ""
            )
        )
        assertNull(
            parseSeanimeManifest(
                """{"id":"x","name":"X",
                    "type":"onlinestream-provider",
                    "payloadURI":"http://e.com/x.js"}""",
                ""
            )
        )
    }

    @Test
    fun chromeDpDetectedPlainly() {
        assertTrue(
            seanimeUsesChromeDp(
                "const b = ChromeDP.newBrowser()"
            )
        )
        assertFalse(seanimeUsesChromeDp("class Provider {}"))
    }

    // ---- Sandbox host rules ----

    @Test
    fun privateHostsRefusedPublicAllowed() {
        for (host in listOf(
            "localhost", "box.local", "192.168.1.5",
            "10.0.0.2", "172.16.0.9", "127.0.0.1",
            "169.254.169.254", "[::1]", "nas",
            "100.64.1.1", "0.0.0.0"
        )) {
            assertTrue(host, seanimeHostIsPrivate(host))
        }
        for (host in listOf(
            "animesalt.cx", "raw.githubusercontent.com",
            "8.8.8.8", "172.32.0.1"
        )) {
            assertFalse(host, seanimeHostIsPrivate(host))
        }
    }

    // ---- Mapping ----

    @Test
    fun subDubServerAndVideoNamesPlain() {
        assertEquals(
            "Sub · Ravok", seanimeServerName("sub", "Ravok")
        )
        assertEquals(
            "Dub · MegaPlay",
            seanimeServerName("dub", "MegaPlay")
        )
        assertEquals(
            "Sub/Dub · Default",
            seanimeServerName("both", "Default")
        )
        assertEquals(
            "Server", seanimeServerName("", "")
        )
        assertEquals(
            "Sub · 1080p",
            seanimeVideoTitle("sub", "1080p", "")
        )
        assertEquals(
            "Dub · HD · Hindi",
            seanimeVideoTitle("dub", "HD", "Hindi")
        )
        assertEquals(720, seanimeResolutionOf("720p"))
        assertNull(seanimeResolutionOf("HD"))
    }

    @Test
    fun versionCodeAndIdentityStable() {
        assertEquals(10003, seanimeVersionCode("1.0.3"))
        assertEquals(20000, seanimeVersionCode("2.0.0"))
        assertTrue(
            seanimeVersionCode("1.1.0") >
                seanimeVersionCode("1.0.9")
        )
        assertEquals(
            "seanime.anime-salt", seanimePkg("Anime-Salt")
        )
        assertEquals(
            seanimeSourceId("animesalt"),
            seanimeSourceId("ANIMESALT")
        )
        assertTrue(seanimeSourceId("animesalt") > 0)
    }

    // ---- Repo switch vanish/reappear ----

    @Test
    fun seanimeRowHidesWhenRepoOffReturnsWhenOn() {
        val row = InstalledSource(
            id = seanimeSourceId("animesalt").toString(),
            name = "AnimeSalt",
            language = "multi",
            version = "1.0.3",
            repoUrl = REPO_SEANIME,
            pkg = "seanime.animesalt",
            origin = SourceOrigin.REPO
        )
        assertEquals(RepoId.SEANIME, RepoSettings.repoOf(row))
        assertFalse(
            RepoSettings.isRowVisible(
                row, setOf(RepoId.YUZONO, RepoId.SALMAN)
            )
        )
        assertTrue(
            RepoSettings.isRowVisible(
                row,
                setOf(
                    RepoId.YUZONO, RepoId.SALMAN,
                    RepoId.SEANIME
                )
            )
        )
        // OFF by default (owner ruling).
        assertFalse(RepoId.SEANIME.defaultEnabled)
        assertEquals(REPO_SEANIME, RepoId.SEANIME.repoUrl)
    }

    // ---- Manage UI contracts (Patch 3 add) ----

    @Test
    fun manageHasNoOursTabStorageSectionExists() {
        assertEquals(
            listOf("All", "Installed", "Storage", "Repo"),
            ManageFilter.entries.map { it.name }
        )
    }

    @Test
    fun normalLabelsPackStorageSeanimeAniyomi() {
        assertEquals(
            "Sources pack",
            repoDisplayName("pack://xanyme/sources")
        )
        assertEquals(
            "Installed from storage",
            repoDisplayName("file://xanyme/import")
        )
        assertEquals("Seanime", repoDisplayName(REPO_SEANIME))
        assertEquals(
            "Aniyomi",
            repoDisplayName(
                "https://raw.githubusercontent.com/" +
                    "aniyomiorg/aniyomi-extensions/repo/" +
                    "index.min.json"
            )
        )
    }

    // ---- Add Repo: exact Aniyomi link road ----

    @Test
    fun aniyomiExactLinkNormalizesAndParses() {
        val link = "https://raw.githubusercontent.com/" +
            "aniyomiorg/aniyomi-extensions/repo/" +
            "index.min.json"
        assertEquals(link, CustomRepos.normalize(link))
        assertEquals(
            "https://raw.githubusercontent.com/" +
                "aniyomiorg/aniyomi-extensions/repo/apk/",
            RepoIndex.apkBaseFor(link)
        )
        // The live index shape (verified 2026-12-20):
        // apk is a bare filename under repo/apk/.
        val body = """
            [{"name":"Aniyomi: Google Drive",
              "pkg":"eu.kanade.tachiyomi.animeextension.all.googledrive",
              "apk":"aniyomi-all.googledrive-v14.15.apk",
              "lang":"all","code":15,"version":"14.15",
              "nsfw":0,
              "sources":[{"name":"Google Drive",
                          "lang":"all",
                          "id":"4222017068256633289",
                          "baseUrl":"https://drive.google.com"}]}]
        """.trimIndent()
        val rows = RepoIndex.parseIndexBody(body, link)!!
        assertEquals(1, rows.size)
        assertEquals("Google Drive", rows[0].name)
        assertEquals(link, rows[0].repoUrl)
        assertEquals(
            "https://raw.githubusercontent.com/" +
                "aniyomiorg/aniyomi-extensions/repo/apk/" +
                "aniyomi-all.googledrive-v14.15.apk",
            rows[0].apkUrl
        )
    }

    // ---- TS stripper ----

    @Test
    fun stripTypesInterfacesAndAnnotations() {
        val out = SeanimeTsStrip.strip(
            """
            /// <reference path="./provider.d.ts" />
            type Mode = "sub" | "dub"
            interface SearchResult { id: string; title: string }
            class Provider {
                private baseUrl: string = "https://example.com"
                getSettings(): Settings {
                    return { episodeServers: ["A"], supportsDub: true }
                }
                async search(opts: SearchOptions): Promise<SearchResult[]> {
                    const res = await fetch(this.baseUrl + "/?s=" + opts.query)
                    const html: string = await res.text()
                    const results: SearchResult[] = []
                    return results
                }
            }
            """.trimIndent()
        )
        assertFalse(out.contains("interface"))
        assertFalse(out.contains("SearchOptions"))
        assertFalse(out.contains("Promise<"))
        assertFalse(out.contains("async"))
        assertFalse(out.contains("await"))
        assertFalse(out.contains("private"))
        assertTrue(out.contains("class Provider"))
        assertTrue(out.contains("search(opts)"))
        assertTrue(out.contains("const res = fetch("))
        // Object literal colons survive.
        assertTrue(out.contains("episodeServers:"))
        assertTrue(out.contains("supportsDub: true"))
    }

    @Test
    fun stripCastsGenericsEnumsAndModifiers() {
        val out = SeanimeTsStrip.strip(
            """
            enum Quality { Low, High = 1080 }
            class Provider {
                protected readonly seen = new Set<string>()
                find(id: string): EpisodeServer {
                    const data = JSON.parse("{}") as EpisodeServer
                    const q = Quality.High
                    return data!
                }
            }
            """.trimIndent()
        )
        assertTrue(out.contains("const Quality = {"))
        assertTrue(out.contains("Low: 0"))
        assertTrue(out.contains("High: 1080"))
        assertTrue(out.contains("new Set()"))
        assertFalse(out.contains("as EpisodeServer"))
        assertFalse(out.contains("protected"))
        assertFalse(out.contains("readonly"))
        assertTrue(out.contains("return data"))
    }

    @Test
    fun stripKeepsStringsRegexAndTemplates() {
        val out = SeanimeTsStrip.strip(
            """
            class Provider {
                async search(opts: SearchOptions) {
                    const pattern = /<a[^>]+href=["']([^"']+)["']/g
                    const label = "type: interface async await"
                    const url = `${'$'}{this.base}/x?y=1`
                    return []
                }
            }
            """.trimIndent()
        )
        assertTrue(out.contains("href=[\"']"))
        assertTrue(
            out.contains("\"type: interface async await\"")
        )
        assertTrue(out.contains("search(opts)"))
    }

    @Test
    fun stripJavaScriptAsyncAwaitOnly() {
        val out = SeanimeTsStrip.strip(
            """
            class Provider {
                async findEpisodes(id) {
                    const res = await fetch("https://e.com/" + id)
                    return await res.json()
                }
            }
            """.trimIndent()
        )
        assertFalse(out.contains("async"))
        assertFalse(out.contains("await"))
        assertTrue(out.contains("return res.json()"))
    }
}
