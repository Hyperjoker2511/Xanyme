package com.xanyme.app

import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.POSTReadOnlyCatalog
import eu.kanade.tachiyomi.network.dropCookieForApiHost
import eu.kanade.tachiyomi.network.hostFamilyKeys
import eu.kanade.tachiyomi.network.isApiSubdomainHost
import eu.kanade.tachiyomi.network.isHostInFamily
import eu.kanade.tachiyomi.network.isReadOnlyCatalogMarked
import eu.kanade.tachiyomi.network.isReadOnlyCatalogPost
import eu.kanade.tachiyomi.network.normalizeUrlForHttp
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * AnimeX Browse isolation gates: read-only catalog
 * GraphQL POST fresh-socket retry (never a general
 * POST replay, never 403/429), no WebView session /
 * UA lockstep into API subdomains, host-family clear
 * sweep, self-test without triple catalog POST and
 * manual superseding background, ledger-visible
 * retry. Pure helpers driven directly; wiring
 * source-traced (device proof owed). Behaviour
 * reference only (AniZen/Aniyomi/Anikku class apps);
 * all code here is our own.
 */
class AnimeXBrowseIsolationContractTest {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        return File(root, path).readText()
    }

    private fun catalogPost(
        body: String,
        host: String = "graphql.animex.one",
        path: List<String> = listOf("graphql"),
        contentType: String? = "application/json",
        marked: Boolean = false,
        method: String = "POST"
    ): Boolean = isReadOnlyCatalogPost(
        method, host, path, contentType, body, marked
    )

    @Test
    fun graphQlQueryPostIsReplayableShape() {
        assertTrue(
            catalogPost(
                """{"query":"query Popular { Page { media { id } } }","variables":{"page":1}}"""
            )
        )
        // Anonymous operation.
        assertTrue(
            catalogPost("""{"query":"{ Page { media { id } } }"}""")
        )
        // Escaped newlines / quotes inside the document.
        assertTrue(
            catalogPost(
                """{"query":"query Search(${'$'}q: String) {\n  Page(search: \"x\") { id }\n}"}"""
            )
        )
        // The word mutation inside VARIABLES is not a write.
        assertTrue(
            catalogPost(
                """{"query":"query Q { Page { id } }","variables":{"q":"mutation subscription"}}"""
            )
        )
        // Fragment before the operation.
        assertTrue(
            catalogPost(
                """{"query":"fragment F on Media { id } query Q { Page { ...F } }"}"""
            )
        )
        // GraphQL path on an ordinary host.
        assertTrue(
            catalogPost(
                """{"query":"query Q { Page { id } }"}""",
                host = "animex.one",
                path = listOf("api", "graphql")
            )
        )
        // Raw application/graphql document.
        assertTrue(
            catalogPost(
                "query Q { Page { id } }",
                contentType = "application/graphql"
            )
        )
    }

    @Test
    fun graphQlWriteAndOpaquePostsNeverReplay() {
        assertFalse(
            catalogPost(
                """{"query":"mutation Save { SaveMediaListEntry { id } }"}"""
            )
        )
        assertFalse(
            catalogPost(
                """{"query":"subscription S { ticks }"}"""
            )
        )
        // Batch with one write refuses the whole replay.
        assertFalse(
            catalogPost(
                """[{"query":"query Q { a }"},{"query":"mutation M { b }"}]"""
            )
        )
        // Opaque / form / empty bodies are not proven reads.
        assertFalse(catalogPost("""{"page":1}"""))
        assertFalse(catalogPost("page=1&sort=popular"))
        assertFalse(catalogPost(""))
        // A proven GraphQL query document replays on
        // ANY host/path (1.23.20): the document is
        // the read-only proof, not a graphql-shaped
        // door. Opaque bodies above still never do.
        assertTrue(
            catalogPost(
                """{"query":"query Q { Page { id } }"}""",
                host = "animex.one",
                path = listOf("search")
            )
        )
        // GET is handled by the GET rule, not this one.
        assertFalse(
            catalogPost(
                """{"query":"query Q { a }"}""",
                method = "GET"
            )
        )
    }

    @Test
    fun markedCatalogPostReplaysUnlessBodyProvesWrite() {
        // Plain JSON catalog search, explicitly marked.
        assertTrue(
            catalogPost(
                """{"page":1,"sort":"popular"}""",
                host = "api.example.one",
                path = listOf("search"),
                marked = true
            )
        )
        // Marker never widens past a GraphQL write.
        assertFalse(
            catalogPost(
                """{"query":"mutation M { save }"}""",
                marked = true
            )
        )
        // Marker door builds a tagged request, exact
        // headers and sanitized URL.
        val headers = Headers.Builder()
            .add("Referer", "https://animex.one/")
            .add("X-Custom", "exact value")
            .build()
        val body = """{"page":1}"""
            .toRequestBody("application/json".toMediaType())
        val req = POSTReadOnlyCatalog(
            "graphql.animex.one/graphql", headers, body
        )
        assertTrue(req.isReadOnlyCatalogMarked())
        assertEquals(
            "https://graphql.animex.one/graphql",
            req.url.toString()
        )
        assertEquals(
            "exact value", req.header("X-Custom")
        )
        assertEquals(
            "https://animex.one/", req.header("Referer")
        )
        // Unmarked POST carries no marker.
        assertFalse(
            POST("https://animex.one/search", headers, body)
                .isReadOnlyCatalogMarked()
        )
    }

    @Test
    fun apiSubdomainHostsAreNotUnlockHomes() {
        assertTrue(isApiSubdomainHost("graphql.animex.one"))
        assertTrue(isApiSubdomainHost("api.example.co.uk"))
        assertTrue(isApiSubdomainHost("gql.example.one"))
        assertFalse(isApiSubdomainHost("animex.one"))
        assertFalse(isApiSubdomainHost("www.animex.one"))
        assertFalse(isApiSubdomainHost("anime.example.one"))
        // Two-label api.* is a site of its own.
        assertFalse(isApiSubdomainHost("api.example"))
        assertFalse(isApiSubdomainHost(""))
        assertFalse(isApiSubdomainHost(null))
    }

    @Test
    fun webViewSessionNeverInjectsIntoApiHost() {
        // Imported (WebView) cookie: dropped for API
        // host whatever its scope, kept for home.
        assertTrue(
            dropCookieForApiHost(
                "session", "animex.one",
                "graphql.animex.one", webViewImported = true
            )
        )
        assertFalse(
            dropCookieForApiHost(
                "session", "animex.one",
                "animex.one", webViewImported = true
            )
        )
        // Legacy parent-domain clearance: dropped.
        assertTrue(
            dropCookieForApiHost(
                "cf_clearance", "animex.one",
                "graphql.animex.one", webViewImported = false
            )
        )
        // Cookie the API host itself set: rides.
        assertFalse(
            dropCookieForApiHost(
                "cf_clearance", "graphql.animex.one",
                "graphql.animex.one", webViewImported = false
            )
        )
        // Legacy parent-domain session (any name, no
        // provenance): swept out of the API host.
        assertTrue(
            dropCookieForApiHost(
                "session", "animex.one",
                "graphql.animex.one", webViewImported = false
            )
        )
        // Unless the API host itself set it (parent-
        // scoped by the API): then it rides.
        assertFalse(
            dropCookieForApiHost(
                "session", "animex.one",
                "graphql.animex.one",
                webViewImported = false, apiSet = true
            )
        )
        // WebView-imported never rides, API-set or not.
        assertTrue(
            dropCookieForApiHost(
                "session", "animex.one",
                "graphql.animex.one",
                webViewImported = true, apiSet = true
            )
        )
        // Parent cookie still rides the home host.
        assertFalse(
            dropCookieForApiHost(
                "session", "animex.one",
                "www.animex.one", webViewImported = false
            )
        )
    }

    @Test
    fun clearSweepsWholeHostFamilyOnly() {
        val keys = listOf(
            "animex.one", "www.animex.one",
            "graphql.animex.one", "api.animex.one",
            "cdn.other.one", "notanimex.one",
            "__xanyme_webview_imported__"
        )
        val swept = hostFamilyKeys(keys, "animex.one")
        assertEquals(
            setOf(
                "animex.one", "www.animex.one",
                "graphql.animex.one", "api.animex.one"
            ),
            swept.toSet()
        )
        assertTrue(isHostInFamily("graphql.animex.one", "animex.one"))
        assertTrue(isHostInFamily("www.animex.one", "animex.one"))
        assertFalse(isHostInFamily("notanimex.one", "animex.one"))
        assertFalse(isHostInFamily("animex.one.evil.one", "animex.one"))
        // Parent keys are inspected for a subdomain
        // clear (parent-domain cookie riding into it).
        assertTrue(
            "animex.one" in hostFamilyKeys(
                keys, "graphql.animex.one"
            )
        )
        assertFalse(
            "api.animex.one" in hostFamilyKeys(
                keys, "graphql.animex.one"
            )
        )
    }

    @Test
    fun linkShapesPassNetworkDoorsUntyped() {
        // Scheme-less, protocol-relative, blob, escaped
        // and relative shapes sanitize; extensionless
        // and .txt playlist shapes pass byte-identical
        // (typing is never a network-door rejection).
        assertEquals(
            "https://cdn.example.one/v/1080",
            normalizeUrlForHttp("cdn.example.one/v/1080")
        )
        assertEquals(
            "https://cdn.example.one/list.txt?tok=1",
            normalizeUrlForHttp(
                "https://cdn.example.one/list.txt?tok=1"
            )
        )
        assertEquals(
            "https://cdn.example.one/master",
            normalizeUrlForHttp(
                "blob:https://cdn.example.one/master"
            )
        )
        assertEquals(
            "https://cdn.example.one/a.m3u8?x=1&y=2",
            normalizeUrlForHttp(
                "https:\\/\\/cdn.example.one\\/a.m3u8?x=1&amp;y=2"
            )
        )
        assertEquals(
            "https://animex.one/watch/1",
            normalizeUrlForHttp(
                "/watch/1", "https://animex.one/home"
            )
        )
        // Headers exact through the GET door, subtitle
        // and audio shapes included — no classification
        // drops a track request here.
        val headers = Headers.Builder()
            .add("Referer", "https://animex.one/")
            .add("Cookie", "a=b; c=d")
            .build()
        for (shape in listOf(
            "https://cdn.example.one/subs/en",
            "https://cdn.example.one/audio/jp.txt",
            "https://cdn.example.one/master.m3u8"
        )) {
            val req = GET(shape, headers)
            assertEquals(shape, req.url.toString())
            assertEquals("a=b; c=d", req.header("Cookie"))
            assertEquals(
                "https://animex.one/",
                req.header("Referer")
            )
        }
    }

    @Test
    fun wiringTraces() {
        val net = src(
            "eu/kanade/tachiyomi/network/NetworkHelper.kt"
        )
        val jar = src(
            "eu/kanade/tachiyomi/network/AndroidCookieJar.kt"
        )
        val selfTest = src(
            "com/xanyme/app/data/SourceSelfTest.kt"
        )
        // One fresh-socket retry helper, all three
        // roads, ledger-visible both ways.
        assertTrue(net.contains("proceedWithFreshSocketRetry"))
        assertTrue(net.contains("socket close — retrying"))
        assertTrue(net.contains("fresh-socket retry"))
        assertTrue(net.contains("isReadOnlyCatalogPost"))
        // Retry only on socket/EOF failure: no status
        // retry is introduced anywhere in the helper.
        val helper = net.substringAfter(
            "private fun proceedWithFreshSocketRetry"
        ).substringBefore("    // Domain-changer")
        assertTrue(
            helper.contains(
                "isTransientConnectionFailure"
            )
        )
        assertFalse(helper.contains("403"))
        assertFalse(helper.contains("429"))
        // Lockstep: home host only, family clear.
        assertTrue(net.contains("isApiSubdomainHost(host)"))
        assertTrue(net.contains("isHostInFamily(it, root)"))
        // Cookie jar: provenance, API bridge/import
        // guards, family clear sweep.
        assertTrue(jar.contains("__xanyme_webview_imported__"))
        assertTrue(jar.contains("dropCookieForApiHost"))
        assertTrue(jar.contains("hostFamilyKeys"))
        assertTrue(
            jar.contains(
                "if (isApiSubdomainHost(url.host)) return 0"
            )
        )
        // Self-test: one catalogue fallback page (no
        // Latest behind Popular), manual supersedes
        // background instead of running beside it.
        val evidence = selfTest.substringAfter(
            "private suspend fun catalogueEvidence"
        ).substringBefore("    /**\n     * One check, bounded")
        assertTrue(evidence.contains("ExtensionBridge.popular"))
        assertFalse(evidence.contains("ExtensionBridge.latest"))
        assertTrue(selfTest.contains("superseded?.cancel()"))
        assertTrue(selfTest.contains("inFlightManual"))
        // Import-domain helper still folds www only.
        assertEquals(
            "animex.one",
            AndroidCookieJar.importDomainFor("www.animex.one")
        )
        assertEquals(
            "graphql.animex.one",
            AndroidCookieJar.importDomainFor(
                "graphql.animex.one"
            )
        )
    }
}
