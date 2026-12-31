package com.xanyme.app

import com.xanyme.app.data.plainReason
import eu.kanade.tachiyomi.network.isReadOnlyCatalogPost
import eu.kanade.tachiyomi.network.isTransientConnectionFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/**
 * Browse connection recovery (1.23.20, owner video:
 * Popular/Latest skeleton then "connection broke",
 * on repeat). The earlier isolation fix retried
 * only socket-close/EOF and only for a GraphQL POST
 * at a graphql-shaped door, and an internal
 * cancellation stranded the skeleton with no error.
 * These gates pin the universal road: every
 * transient connection shape earns the one
 * fresh-socket retry, a proven GraphQL query
 * document replays on any host/path, writes and
 * opaque POSTs still never replay, and no browse
 * exit leaves loading standing. Pure helpers driven
 * directly; wiring source-traced (device proof
 * owed).
 */
class BrowseConnectionRecoveryTest {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        return File(root, path).readText()
    }

    @Test
    fun stallAndResetShapesAreTransient() {
        // The shapes the old rule missed: a dead
        // pooled connection stalls until timeout
        // instead of closing.
        assertTrue(
            isTransientConnectionFailure(
                SocketTimeoutException("Read timed out")
            )
        )
        // OkHttp callTimeout's exact shape.
        assertTrue(
            isTransientConnectionFailure(
                InterruptedIOException("timeout")
            )
        )
        assertTrue(
            isTransientConnectionFailure(
                ProtocolException(
                    "unexpected end of stream"
                )
            )
        )
        assertTrue(
            isTransientConnectionFailure(
                UnknownHostException("graphql.example.one")
            )
        )
        assertTrue(
            isTransientConnectionFailure(
                SSLHandshakeException("handshake reset")
            )
        )
        // Shapes the old rule already covered stay.
        assertTrue(
            isTransientConnectionFailure(
                SocketException("Connection reset")
            )
        )
        assertTrue(
            isTransientConnectionFailure(
                ConnectException("Failed to connect")
            )
        )
        assertTrue(
            isTransientConnectionFailure(EOFException())
        )
    }

    @Test
    fun nonTransientShapesNeverRetry() {
        // Cancellation (deadline/abandon) must not
        // resurrect a call the viewer left.
        assertFalse(
            isTransientConnectionFailure(
                IOException("Canceled")
            )
        )
        // Local permission failure.
        assertFalse(
            isTransientConnectionFailure(
                SocketException(
                    "socket failed: EPERM " +
                        "(Operation not permitted)"
                )
            )
        )
        // Certificate validation, anywhere in the
        // chain: a fresh socket must not re-ask a
        // bad certificate.
        assertFalse(
            isTransientConnectionFailure(
                SSLHandshakeException("bad cert").apply {
                    initCause(
                        java.security.cert
                            .CertificateException(
                                "not trusted"
                            )
                    )
                }
            )
        )
        // A plain IOException with no connection
        // shape (domain-guard refusal class).
        assertFalse(
            isTransientConnectionFailure(
                IOException(
                    "New site sent this request " +
                        "to an unsafe address"
                )
            )
        )
    }

    @Test
    fun graphQlQueryReplaysOnAnyDoor() {
        fun post(
            body: String,
            host: String = "animex.one",
            path: List<String> = listOf("api", "anime"),
            contentType: String? = "application/json"
        ) = isReadOnlyCatalogPost(
            "POST", host, path, contentType, body,
            marked = false
        )
        // Catalog API mounted off a graphql door.
        assertTrue(
            post(
                """{"query":"query Popular { Page { media { id } } }"}"""
            )
        )
        // Raw document under a plain content type.
        assertTrue(
            post(
                "query Latest { Page { media { id } } }",
                contentType = "text/plain"
            )
        )
        assertTrue(
            post(
                "{ Page { media { id } } }",
                contentType = "text/plain"
            )
        )
        // Writes refuse on every door, raw or JSON.
        assertFalse(
            post(
                """{"query":"mutation Save { SaveMediaListEntry { id } }"}"""
            )
        )
        assertFalse(
            post(
                "mutation Save { SaveMediaListEntry { id } }",
                contentType = "text/plain"
            )
        )
        // Opaque bodies stay opaque: a JSON object
        // is not an anonymous GraphQL operation, and
        // a form field named query is not a document.
        assertFalse(post("""{"page":1,"sort":"popular"}"""))
        assertFalse(
            post(
                "query=popular&page=1",
                contentType =
                    "application/x-www-form-urlencoded"
            )
        )
        assertFalse(post(""))
    }

    @Test
    fun callTimeoutReadsAsTooLongNotBroke() {
        assertEquals(
            "The site took too long to answer",
            plainReason(InterruptedIOException("timeout"))
        )
        assertEquals(
            "The site took too long to answer",
            plainReason(
                SocketTimeoutException("Read timed out")
            )
        )
        // A real socket close still reads as broke.
        assertEquals(
            "The connection to the site broke",
            plainReason(
                SocketException("Connection reset")
            )
        )
    }

    @Test
    fun wiringTraces() {
        val net = src(
            "eu/kanade/tachiyomi/network/NetworkHelper.kt"
        )
        // One retry road, widened classifier, no
        // narrow socket-only rule left behind.
        assertTrue(
            net.contains("isTransientConnectionFailure")
        )
        assertFalse(net.contains("isTransientSocketFailure"))
        // Still no status retry in the helper: a
        // 403/429 answer is never replayed here.
        val helper = net.substringAfter(
            "private fun proceedWithFreshSocketRetry"
        ).substringBefore("    // Domain-changer")
        assertFalse(helper.contains("403"))
        assertFalse(helper.contains("429"))

        // Bridge: internal cancellation becomes a
        // bounded timeout for a live caller; only a
        // cancelled caller propagates cancellation.
        val bridge = src(
            "com/xanyme/app/data/ExtensionBridge.kt"
        )
        assertTrue(
            bridge.contains(
                "Internal cancellation is a FAILURE"
            )
        )
        assertTrue(
            bridge.contains(
                "cancelled its own call"
            )
        )

        // Browse screen: skeleton safety net in
        // finally, cancellation surfaces an error
        // when this generation owns the screen, and
        // a reset clears a superseded page load.
        val browse = src(
            "com/xanyme/app/ui/screens/" +
                "SourceBrowseScreen.kt"
        )
        assertTrue(browse.contains("Skeleton safety net"))
        assertTrue(
            browse.contains(
                "Cancellation with no replacement load"
            )
        )
        val loadPage = browse.substringAfter(
            "suspend fun loadPage"
        ).substringBefore(
            "    // Debounce the in-source search box"
        )
        assertTrue(loadPage.contains("loadingMore = false"))
        assertTrue(
            loadPage.contains("if (!stale()) {\n" +
                "                if (reset) loading = false")
        )
    }
}
