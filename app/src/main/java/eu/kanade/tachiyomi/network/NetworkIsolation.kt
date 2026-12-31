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

/** Clearance cookie names a WebView check earns.
 *  A parent-domain copy of one of these riding into
 *  an API subdomain is stale-session injection (the
 *  AnimeX shape), even when it predates provenance
 *  tracking in the jar. */
private val WEBVIEW_CLEARANCE_NAMES = setOf(
    "cf_clearance", "__ddg1_", "__ddg2_", "__ddg10_"
)

/**
 * True when a stored cookie must NOT ride a request
 * to API host [requestHost]:
 *  - any cookie imported from the WebView session
 *    ([webViewImported] provenance), whatever domain
 *    it was scoped to; or
 *  - a legacy parent-domain clearance cookie (earned
 *    before provenance existed, scoped wider than the
 *    API host itself).
 * Cookies the API host set over HTTP, scoped to
 * itself or its parent by the server, still ride —
 * only the WebView session is kept out. Non-API
 * hosts are never filtered here.
 */
internal fun dropCookieForApiHost(
    cookieName: String,
    cookieDomain: String,
    requestHost: String,
    webViewImported: Boolean
): Boolean {
    if (!isApiSubdomainHost(requestHost)) return false
    if (webViewImported) return true
    val domain = cookieDomain.trim().trim('.').lowercase()
    val host = requestHost.trim().trim('.').lowercase()
    return domain != host &&
        cookieName.lowercase() in WEBVIEW_CLEARANCE_NAMES
}

/**
 * The one replayable POST shape: a read-only catalog
 * query. True only when ALL of these hold:
 *  - method POST with a body the caller already
 *    proved replayable (checked in NetworkHelper);
 *  - either explicitly marked read-only catalog by
 *    the source ([marked]), or a GraphQL door
 *    (graphql/gql host label or path segment);
 *  - the body is a GraphQL *query* (anonymous or
 *    `query …`), never a mutation/subscription, and
 *    never an unparseable/opaque body.
 * A marked POST whose body still reads as a GraphQL
 * mutation is refused — the marker never widens
 * replay past a write. Ordinary form/JSON POSTs to
 * ordinary hosts are never replayed.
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
    val cleanHost = host.trim().trim('.').lowercase()
    val firstLabel = cleanHost.substringBefore('.')
    val graphQlDoor = firstLabel in setOf("graphql", "gql") ||
        pathSegments.any {
            it.equals("graphql", true) ||
                it.equals("gql", true)
        }
    if (!graphQlDoor) return false
    return operation == GraphQlOperation.READ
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
        else -> extractJsonQueryString(body) ?: return
            GraphQlOperation.UNKNOWN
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
