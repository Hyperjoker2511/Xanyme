package eu.kanade.tachiyomi.network

/**
 * Browse-isolation rules (AnimeX Popular diagnosis):
 * a catalog GraphQL POST to an API subdomain
 * (graphql.animex.one shape) died intermittently on
 * a socket close and was never replayed, while stale
 * WebView session cookies / Unlock UA lockstep from
 * the home host rode into that API host. Details and
 * play worked — only browse was poisoned.
 *
 * This file is the pure, testable half of the fix.
 * Code map:
 *  - [isApiSubdomainHost]: which hosts are API doors,
 *    never Unlock home hosts.
 *  - [isReadOnlyCatalogPost]: the ONE POST shape a
 *    fresh-socket retry may replay (read-only GraphQL
 *    catalog query, or an explicitly marked catalog
 *    POST). Every other POST is never replayed.
 *  - [dropCookieForApiHost]: WebView-earned session
 *    cookies never inject into an API subdomain;
 *    cookies the API host itself set over HTTP stay.
 *  - [hostFamilyKeys] / [isHostInFamily]: clearing a
 *    home host sweeps its whole host family
 *    (subdomains included), never a sibling site.
 *
 * Wiring lives in NetworkHelper (retry + lockstep)
 * and AndroidCookieJar (provenance + clear sweep).
 * Nothing here classifies servers, tracks or links:
 * audio/subtitle/video requests are never dropped
 * or re-typed by these rules, and explicit request
 * headers (Cookie, Referer, UA) pass byte-exact.
 *
 * 1.23.20 follow-up (owner video: Popular/Latest
 * skeleton, then "connection broke", on repeat):
 * the isolation half above was not the whole road.
 * A catalog call that STALLS (read/call timeout on
 * a dead pooled connection) or dies as a protocol /
 * DNS / TLS-reset failure never reached the
 * fresh-socket retry — only socket-close/EOF did —
 * and a proven GraphQL query POST was refused
 * replay unless its host/path spelled graphql.
 * [isTransientConnectionFailure] and the doorless
 * GraphQL-read rule below close those two holes
 * for every source, not one site.
 */

/** First labels that name an API door, not a home page. */
private val API_HOST_LABELS = setOf(
    "api", "graphql", "gql", "rest", "backend"
)

/**
 * True when [host] is an API subdomain
 * (graphql.example.one, api.example.co.uk): a known
 * API first label with a real site behind it. A bare
 * "api.example" two-label host is a site of its own,
 * not a subdomain of anything, and stays a home host.
 */
internal fun isApiSubdomainHost(host: String?): Boolean {
    val clean = host?.trim()?.trim('.')?.lowercase()
        .orEmpty()
    if (clean.isEmpty()) return false
    val labels = clean.split('.').filter { it.isNotEmpty() }
    return labels.size >= 3 && labels.first() in API_HOST_LABELS
}

/** Family root of [host]: the host with a leading
 *  "www." folded away (www.example.one and
 *  example.one are one family; graphql.example.one
 *  is a member of it, not its root). */
internal fun hostFamilyRoot(host: String): String =
    host.trim().trim('.').lowercase().removePrefix("www.")

/** True when [host] is [root] itself, its www twin,
 *  or any subdomain of it. A sibling site that merely
 *  shares a suffix string ("notexample.one" vs
 *  "example.one") is never family. */
internal fun isHostInFamily(host: String, root: String): Boolean {
    val h = host.trim().trim('.').lowercase()
    val r = hostFamilyRoot(root)
    if (h.isEmpty() || r.isEmpty()) return false
    return h == r || h.endsWith(".$r")
}

/**
 * Stored-cookie keys a clear of [host] must inspect:
 * every key inside the host family (home, www twin,
 * API and other subdomains) plus the family's parent
 * keys, where a parent-domain cookie that rides into
 * the family is filed. Keys of other sites, and the
 * jar's own bookkeeping keys, are untouched.
 */
internal fun hostFamilyKeys(
    allKeys: Collection<String>,
    host: String
): List<String> {
    val root = hostFamilyRoot(host)
    if (root.isEmpty()) return emptyList()
    val parents = AndroidCookieJar.domainKeysFor(root)
    return allKeys.filter { key ->
        !key.startsWith("__") &&
            (isHostInFamily(key, root) || key in parents)
    }.distinct()
}

/**
 * True when a stored cookie must NOT ride a request
 * to API host [requestHost]:
 *  - any cookie imported from the WebView session
 *    ([webViewImported] provenance), whatever domain
 *    it was scoped to; or
 *  - ANY parent-domain cookie (scoped wider than the
 *    API host itself), whatever its name — legacy
 *    cookies earned before provenance tracking, and
 *    home-host session/clearance cookies alike, are
 *    swept out of API subdomains. The one exception:
 *    a cookie the API host itself set over HTTP
 *    ([apiSet] provenance, recorded by the jar from
 *    the response host) rides even when the API
 *    scoped it to its parent domain, and a cookie
 *    scoped to the API host exactly always rides.
 * Non-API hosts are never filtered here, and explicit
 * Cookie headers are never touched by this rule.
 */
internal fun dropCookieForApiHost(
    cookieName: String,
    cookieDomain: String,
    requestHost: String,
    webViewImported: Boolean,
    apiSet: Boolean = false
): Boolean {
    if (!isApiSubdomainHost(requestHost)) return false
    if (webViewImported) return true
    val domain = cookieDomain.trim().trim('.').lowercase()
    val host = requestHost.trim().trim('.').lowercase()
    if (domain == host) return false
    if (apiSet) return false
    // Parent-domain scope: rides into the API host
    // only by domain matching, never set by it.
    return domain.isNotEmpty() &&
        host.endsWith(".$domain")
}

/**
 * Fresh-socket retry timeout cap: never more than
 * the governing deadline's remaining budget (a stall
 * retry must not outlive the budget the first attempt
 * already burned into), never more than the retry
 * client's own 30s ceiling, and no floor that could
 * push it past the remaining budget. Null remaining
 * (no governing deadline) keeps the 30s ceiling.
 * Pure.
 */
internal fun freshSocketRetryCapMs(
    remainingMs: Long?
): Long = when {
    remainingMs == null -> 30_000L
    remainingMs <= 0L -> 1L
    else -> minOf(remainingMs, 30_000L)
}

/**
 * The one replayable POST shape: a read-only catalog
 * query. True only when ALL of these hold:
 *  - method POST with a body the caller already
 *    proved replayable (checked in NetworkHelper);
 *  - either explicitly marked read-only catalog by
 *    the source ([marked]), or the body itself
 *    proves a GraphQL *query* (anonymous or
 *    `query …`), never a mutation/subscription, and
 *    never an unparseable/opaque body.
 * A marked POST whose body still reads as a GraphQL
 * mutation is refused — the marker never widens
 * replay past a write. Ordinary form/JSON POSTs are
 * never replayed.
 *
 * The GraphQL-read proof is the DOCUMENT, not the
 * door shape: requiring a graphql/gql host label or
 * path segment (the earlier rule) refused replay to
 * every catalog API mounted at /api/… or on the
 * home host, however plainly its body read as a
 * query — one more skeleton-then-broke road. A
 * GraphQL query is read-only by the protocol's own
 * definition, on any host; [host]/[pathSegments]
 * stay in the signature for the caller's ledger
 * shape and future narrowing, but no longer gate.
 */
internal fun isReadOnlyCatalogPost(
    method: String,
    host: String,
    pathSegments: List<String>,
    contentType: String?,
    bodyText: String?,
    marked: Boolean
): Boolean {
    if (!method.equals("POST", ignoreCase = true)) {
        return false
    }
    val body = bodyText?.trim().orEmpty()
    if (body.isEmpty()) return false
    val operation = graphQlOperationKind(body, contentType)
    if (operation == GraphQlOperation.WRITE) return false
    if (marked) {
        // Explicit catalog declaration: replayable
        // unless the body itself proves a write
        // (above). A non-GraphQL catalog body (plain
        // JSON search) is exactly what the marker is
        // for.
        return true
    }
    return operation == GraphQlOperation.READ
}

/**
 * True when [error] is a transient CONNECTION
 * failure — no HTTP answer was received and a fresh
 * socket can plausibly succeed: socket close/reset,
 * EOF, a stall (socket read/connect timeout, or
 * OkHttp's callTimeout InterruptedIOException), a
 * protocol-level truncation ("unexpected end of
 * stream"), a DNS miss, a TLS handshake reset, or
 * an HTTP/2 stream/connection shutdown.
 *
 * The earlier rule named only socket-close/EOF (and
 * the two HTTP/2 shapes), so the commonest dead-
 * pooled-connection shape — the server/edge holds
 * the socket and says nothing until read/call
 * timeout — was never retried: skeleton for the
 * whole timeout, "connection broke", and Retry
 * walked the same road. This runs only after a
 * failure with NO response (a 403/429 status is an
 * answer and never reaches here), only for a
 * replayable request (GET/HEAD, or a proven
 * read-only catalog POST), and only inside the
 * governing deadline (NetworkHelper caps both).
 *
 * Never transient: a local permission failure, a
 * cancellation (deadline/abandon — retrying would
 * resurrect a call the viewer already left), and a
 * certificate-validation failure anywhere in the
 * cause chain (a fresh socket must not be used to
 * re-ask a bad certificate).
 */
internal fun isTransientConnectionFailure(
    error: java.io.IOException
): Boolean {
    var cur: Throwable? = error
    while (cur != null) {
        val name = cur::class.simpleName.orEmpty()
        if (name.contains("Certificate") ||
            name.contains("CertPathValidator")
        ) {
            return false
        }
        cur = cur.cause
    }
    val msg = error.message?.lowercase().orEmpty()
    if (msg.contains("permission") ||
        msg.contains("eperm") ||
        msg == "canceled" || msg == "cancelled"
    ) {
        return false
    }
    if (error is java.net.SocketException ||
        error is java.io.EOFException ||
        error is java.net.SocketTimeoutException ||
        error is java.io.InterruptedIOException ||
        error is java.net.ProtocolException ||
        error is java.net.UnknownHostException ||
        error is javax.net.ssl.SSLException
    ) {
        return true
    }
    val name = error::class.simpleName.orEmpty()
    return name == "StreamResetException" ||
        name == "ConnectionShutdownException"
}

internal enum class GraphQlOperation { READ, WRITE, UNKNOWN }

/**
 * Classify a GraphQL request body without a JSON
 * library: JSON bodies carry the document in their
 * "query" string (unescaped here); a raw
 * application/graphql body IS the document. Only
 * the operation keyword decides — a variable value
 * containing the word "mutation" is not a write.
 */
internal fun graphQlOperationKind(
    body: String,
    contentType: String?
): GraphQlOperation {
    val type = contentType?.lowercase().orEmpty()
    val document = when {
        "graphql" in type && "json" !in type -> body
        else -> extractJsonQueryString(body)
            // Raw document under a plain/absent
            // content type (text/plain GraphQL is a
            // real catalog shape). A JSON object
            // also starts with "{" — its first key
            // is quoted, an anonymous GraphQL
            // operation's first field is not — so a
            // quoted-key body stays UNKNOWN here
            // and opaque bodies are never reads.
            ?: run {
                val trimmed = body.trimStart()
                val afterBrace = trimmed
                    .removePrefix("{").trimStart()
                if (trimmed.startsWith("{") &&
                    afterBrace.startsWith("\"")
                ) {
                    return GraphQlOperation.UNKNOWN
                }
                return graphQlDocumentKind(body)
            }
    }
    return graphQlDocumentKind(document)
}

private fun graphQlDocumentKind(
    document: String
): GraphQlOperation {
    // Strip comments and string literals so a field
    // argument mentioning "mutation" cannot decide.
    var text = document.trim('\uFEFF', ' ', '\t', '\n', '\r')
        .replace(Regex("#[^\\n]*"), " ")
        .replace(Regex("\"\"\"[\\s\\S]*?\"\"\""), "\"\"")
        .replace(Regex("\"(?:\\\\.|[^\"\\\\])*\""), "\"\"")
        .trim()
    // Leading fragment definitions may precede the
    // operation; skip each balanced fragment block.
    while (text.startsWith("fragment ") ||
        text.startsWith("fragment\t") ||
        text.startsWith("fragment\n")
    ) {
        val open = text.indexOf('{')
        if (open < 0) return GraphQlOperation.UNKNOWN
        var depth = 0
        var end = -1
        for (i in open until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        end = i
                        break
                    }
                }
            }
        }
        if (end < 0) return GraphQlOperation.UNKNOWN
        text = text.substring(end + 1).trim()
    }
    return when {
        text.startsWith("{") -> GraphQlOperation.READ
        Regex("^query(\\s|\\(|\\{|@|$)").containsMatchIn(text) ->
            GraphQlOperation.READ
        Regex("^(mutation|subscription)(\\s|\\(|\\{|@|$)")
            .containsMatchIn(text) ->
            GraphQlOperation.WRITE
        else -> GraphQlOperation.UNKNOWN
    }
}

/** The unescaped value of a JSON body's top-level
 *  "query" string, or null when there is none.
 *  A batch array's first document decides only when
 *  every entry is a read — handled by refusing a
 *  batch that contains any write document. */
private fun extractJsonQueryString(body: String): String? {
    val trimmed = body.trim()
    if (trimmed.startsWith("[")) {
        // Batch: collect every "query" document; one
        // write anywhere refuses the whole replay.
        val docs = mutableListOf<String>()
        var from = 0
        while (true) {
            val found = findJsonQueryString(trimmed, from)
                ?: break
            docs += found.first
            from = found.second
        }
        if (docs.isEmpty()) return null
        if (docs.any {
                graphQlDocumentKind(it) !=
                    GraphQlOperation.READ
            }
        ) {
            // Signal WRITE through a synthetic document.
            return "mutation"
        }
        return docs.first()
    }
    return findJsonQueryString(trimmed, 0)?.first
}

/** Find the next `"query" : "…"` string at or after
 *  [from]; returns its unescaped value and the index
 *  just past it. */
private fun findJsonQueryString(
    body: String,
    from: Int
): Pair<String, Int>? {
    var searchFrom = from
    while (searchFrom < body.length) {
        val keyAt = body.indexOf("\"query\"", searchFrom)
        if (keyAt < 0) return null
        var i = keyAt + "\"query\"".length
        while (i < body.length && body[i].isWhitespace()) i++
        if (i >= body.length || body[i] != ':') {
            searchFrom = keyAt + 1
            continue
        }
        i++
        while (i < body.length && body[i].isWhitespace()) i++
        if (i >= body.length || body[i] != '"') {
            searchFrom = keyAt + 1
            continue
        }
        val out = StringBuilder()
        i++
        while (i < body.length) {
            val c = body[i]
            when {
                c == '"' -> return out.toString() to (i + 1)
                c == '\\' && i + 1 < body.length -> {
                    when (val esc = body[i + 1]) {
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        'r' -> out.append('\r')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'u' -> {
                            val hex = body.substring(
                                i + 2,
                                minOf(i + 6, body.length)
                            )
                            val code = hex.toIntOrNull(16)
                            if (code != null &&
                                hex.length == 4
                            ) {
                                out.append(code.toChar())
                                i += 4
                            } else {
                                out.append('u')
                            }
                        }
                        else -> out.append(esc)
                    }
                    i += 2
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return null
    }
    return null
}
