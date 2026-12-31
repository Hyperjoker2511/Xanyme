package eu.kanade.tachiyomi.network

import android.content.Context
import android.content.SharedPreferences
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Persistent [CookieJar] backed by SharedPreferences ("network_cookies").
 * Cookies are stored per cookie DOMAIN, serialized with
 * [Cookie.toString] and restored with [Cookie.parse]. Expired
 * cookies are dropped on both save and load; session cookies
 * (no expiry) are persisted the same way and come back as
 * session cookies.
 *
 * Generic-host rule (WebView unlock): a clearance cookie is
 * usually set for the parent domain (Domain=.example.com)
 * while the extension asks www.example.com, api.example.com
 * or the bare host. Storage is therefore keyed by the
 * cookie's own domain and a load walks the request host's
 * parent suffixes, so one solved check is reused on every
 * host of that site — not only the exact host that set it.
 * Entries written by older builds (keyed by response host)
 * are still found: the walk starts at the exact host.
 *
 * Browse isolation (AnimeX diagnosis): cookies earned
 * in the Unlock WebView carry provenance
 * ([IMPORTED_KEY]) and never inject into an API
 * subdomain (graphql./api. — see NetworkIsolation.kt);
 * a stale home-host session riding into the catalog
 * API was poisoning Browse while Details/play worked.
 * Legacy sweep: EVERY parent-domain cookie is kept
 * out of API subdomains unless the API host itself
 * set it ([API_SET_KEY] provenance from the response
 * host) — cookies predating provenance have no mark
 * and are swept by that rule. Explicit Cookie
 * headers are never touched here, and clearing a
 * home host sweeps its whole host family so no
 * subdomain copy survives to resurrect the session.
 */
class AndroidCookieJar(context: Context) : CookieJar {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        saveInternal(url, cookies, webViewImported = false)
    }

    /** [webViewImported] marks provenance: true only
     *  for cookies captured from the Unlock WebView
     *  ([importCookieHeader]). A server setting the
     *  same cookie over HTTP clears the mark — from
     *  then on it is the server's own cookie. */
    private fun saveInternal(
        url: HttpUrl,
        cookies: List<Cookie>,
        webViewImported: Boolean
    ) {
        if (cookies.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(prefs) {
            val imported = loadImportedIdentities()
                .toMutableSet()
            val apiSet = loadApiSetIdentities()
                .toMutableSet()
            val setterIsApi = !webViewImported &&
                isApiSubdomainHost(url.host)
            for (cookie in cookies) {
                if (webViewImported &&
                    cookie.expiresAt > now
                ) {
                    imported += cookie.identityKey()
                } else {
                    imported -= cookie.identityKey()
                }
                // Latest setter wins: a cookie the API
                // host set rides back into it even
                // parent-scoped; the same identity
                // re-set by a home host loses that.
                if (setterIsApi &&
                    cookie.expiresAt > now
                ) {
                    apiSet += cookie.identityKey()
                } else {
                    apiSet -= cookie.identityKey()
                }
            }
            persistImportedIdentities(imported)
            persistApiSetIdentities(apiSet)
            // Group by the cookie's own domain: a Domain=
            // parent cookie must be findable from every
            // subdomain, and a host-only cookie only its host
            // (Cookie.matches enforces that on load).
            for ((domain, incoming) in cookies.groupBy { it.domain }) {
                val stored = loadStored(domain)
                    .filter { it.expiresAt > now }
                    .toMutableList()
                for (cookie in incoming) {
                    stored.removeAll { it.sameIdentityAs(cookie) }
                    if (cookie.expiresAt > now) {
                        stored += cookie
                    }
                }
                persist(domain, stored)
            }
        }
        // Mirror OkHttp Set-Cookie headers into WebView's
        // CookieManager so extensions that run an internal
        // WebView see session/auth cookies earned over HTTP.
        runCatching {
            val manager = android.webkit.CookieManager.getInstance()
            val target = url.toString()
            for (cookie in cookies) {
                manager.setCookie(target, cookie.toString())
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val imported = loadImportedIdentities()
        val apiSet = loadApiSetIdentities()
        val byIdentity = LinkedHashMap<String, Cookie>()
        for (key in domainKeysFor(url.host)) {
            val stored = loadStored(key)
            val alive = stored.filter { it.expiresAt > now }
            if (alive.size != stored.size) {
                synchronized(prefs) {
                    persist(key, alive)
                    // Expired imports lose provenance too.
                    val dead = stored.filter {
                        it.expiresAt <= now
                    }.map { it.identityKey() }.toSet()
                    if (dead.isNotEmpty()) {
                        persistImportedIdentities(
                            loadImportedIdentities() - dead
                        )
                        persistApiSetIdentities(
                            loadApiSetIdentities() - dead
                        )
                    }
                }
            }
            for (cookie in alive) {
                // Browse isolation: no WebView session
                // into an API subdomain (see header).
                if (dropCookieForApiHost(
                        cookie.name, cookie.domain,
                        url.host,
                        cookie.identityKey() in imported,
                        cookie.identityKey() in apiSet
                    )
                ) {
                    continue
                }
                // First key wins: exact host before parents,
                // so a host-specific cookie shadows a parent
                // one of the same name/path.
                byIdentity.putIfAbsent(cookie.identityKey(), cookie)
            }
        }
        // WebView bridge: extensions that solve checks or
        // store tokens inside their own WebView write only
        // to CookieManager. Read any missing cookies from
        // there (never overwriting jar entries; safely
        // no-ops on JVM unit tests where CookieManager is stubbed).
        // Browse isolation: never bridge a WebView
        // session into an API subdomain — the catalog
        // API gets only cookies it earned over HTTP.
        if (isApiSubdomainHost(url.host)) {
            return byIdentity.values.filter { it.matches(url) }
        }
        val presentNames = byIdentity.values.mapTo(mutableSetOf()) {
            it.name.lowercase()
        }
        runCatching {
            val manager = android.webkit.CookieManager.getInstance()
            val header = manager.getCookie(url.toString())
            val expiresAt = now + IMPORT_TTL_MS
            for ((name, value) in parseCookieHeader(header)) {
                if (name.lowercase() in presentNames) continue
                // Bridge exact host only: a bridged
                // cookie is host-only for the exact
                // request host — never folded to the
                // parent domain, so a www session
                // cannot widen into sibling/API hosts.
                val bridged = runCatching {
                    Cookie.Builder()
                        .name(name)
                        .value(value)
                        .hostOnlyDomain(url.host)
                        .path("/")
                        .expiresAt(expiresAt)
                        .apply { if (url.isHttps) secure() }
                        .build()
                }.getOrNull() ?: continue
                if (bridged.matches(url)) {
                    byIdentity.putIfAbsent(bridged.identityKey(), bridged)
                    presentNames += name.lowercase()
                }
            }
        }
        return byIdentity.values.filter { it.matches(url) }
    }

    /**
     * Import a WebView `CookieManager` header ("a=b; c=d") for
     * [url] into this jar, so cookies earned by solving a
     * site's check in the unlock WebView are reused by every
     * extension request on the shared client. CookieManager
     * hands back name=value pairs only — no Domain/Path/
     * Expires — so imported cookies are scoped to the site's
     * registrable host (a leading "www." is folded to the
     * parent, matching how clearance cookies are issued),
     * path "/", secure on https, and kept for
     * [IMPORT_TTL_MS]: the viewer solved the check once and
     * asked the app to remember it. A cookie the site has
     * since expired server-side is simply re-challenged and
     * overwritten by the next unlock. Returns how many
     * cookies were stored.
     */
    fun importCookieHeader(url: HttpUrl, header: String?): Int {
        // Browse isolation: an API subdomain is never
        // an Unlock home host — a WebView session is
        // not imported into it at all.
        if (isApiSubdomainHost(url.host)) return 0
        val pairs = parseCookieHeader(header)
        if (pairs.isEmpty()) return 0
        val domain = importDomainFor(url.host)
        val expiresAt = System.currentTimeMillis() + IMPORT_TTL_MS
        val cookies = pairs.mapNotNull { (name, value) ->
            runCatching {
                Cookie.Builder()
                    .name(name)
                    .value(value)
                    .domain(domain)
                    .path("/")
                    .expiresAt(expiresAt)
                    .apply { if (url.isHttps) secure() }
                    .build()
            }.getOrNull()
        }
        if (cookies.isEmpty()) return 0
        saveInternal(url, cookies, webViewImported = true)
        return cookies.size
    }

    /** Stored cookies that would ride a request to [url] —
     *  used to seed the unlock WebView so a site already
     *  unlocked in the jar opens unlocked there too. */
    fun cookiesFor(url: HttpUrl): List<Cookie> = loadForRequest(url)

    /**
     * Remove cookies named in [names] (case-insensitive)
     * stored for [host]'s family under every key they
     * could live under (host, parents, www/bare twin
     * and subdomain keys — see [removalKeysFor] and
     * hostFamilyKeys). The WebView unlock clears a host's
     * stale clearance this way before a fresh earn: a dead
     * clearance left in the jar would be replayed into the
     * next 403 and, seeded into the WebView, would make
     * the check look already passed (row 304). Other
     * cookies (session, login) are untouched. Returns how
     * many were removed.
     */
    fun removeNamedCookies(host: String, names: Set<String>): Int {
        if (names.isEmpty()) return 0
        val wanted = names.map { it.lowercase() }.toSet()
        var removed = 0
        synchronized(prefs) {
            // Host family, not only the exact host: a
            // stale clearance filed under an API
            // subdomain must not survive a home-host
            // clear and resurrect into Browse.
            val keys = (removalKeysFor(host) +
                hostFamilyKeys(prefs.all.keys, host))
                .distinct()
            val imported = loadImportedIdentities()
                .toMutableSet()
            val apiSet = loadApiSetIdentities()
                .toMutableSet()
            for (key in keys) {
                val stored = loadStored(key)
                val kept = stored.filter {
                    it.name.lowercase() !in wanted
                }
                if (kept.size != stored.size) {
                    removed += stored.size - kept.size
                    stored.filter {
                        it.name.lowercase() in wanted
                    }.forEach {
                        imported -= it.identityKey()
                        apiSet -= it.identityKey()
                    }
                    persist(key, kept)
                }
            }
            persistImportedIdentities(imported)
            persistApiSetIdentities(apiSet)
        }
        return removed
    }

    /** Remove EVERY cookie stored for [host]'s whole
     *  family (Patch 2 domain/mirror change or reset;
     *  browse isolation): home, www twin and every
     *  subdomain key (graphql./api. included) clear
     *  whole, and parent-domain keys lose every cookie
     *  scoped to this family or riding into it from a
     *  parent. A sibling site's cookies stay — family
     *  is exact suffix membership, never a string
     *  prefix. WebView CookieManager is expired for
     *  the same family hosts so the bridge cannot
     *  resurrect a cleared session. Returns how many
     *  jar cookies were removed. */
    fun clearForHost(host: String): Int {
        val clean = host.trim().trim('.').lowercase()
        if (clean.isEmpty()) return 0
        val bare = hostFamilyRoot(clean)
        var removed = 0
        val familyHosts = mutableSetOf(clean, bare, "www.$bare")
        synchronized(prefs) {
            val keys = (removalKeysFor(clean) +
                hostFamilyKeys(prefs.all.keys, clean))
                .distinct()
            val imported = loadImportedIdentities()
                .toMutableSet()
            val apiSet = loadApiSetIdentities()
                .toMutableSet()
            for (key in keys) {
                if (isHostInFamily(key, bare)) {
                    familyHosts += key
                }
                val stored = loadStored(key)
                if (stored.isEmpty()) continue
                val kept = if (isHostInFamily(key, bare)) {
                    // Family keys clear whole: every
                    // cookie filed under a family host
                    // belongs to that host.
                    emptyList()
                } else {
                    // Parent key: drop cookies scoped
                    // to this family and parent-domain
                    // cookies that ride into it; a
                    // sibling subdomain's own cookies
                    // stay.
                    stored.filter { cookie ->
                        val d = cookie.domain.lowercase()
                        !isHostInFamily(d, bare) &&
                            !bare.endsWith(".$d")
                    }
                }
                if (kept.size != stored.size) {
                    removed += stored.size - kept.size
                    val keptIds = kept.map {
                        it.identityKey()
                    }.toSet()
                    stored.filter {
                        it.identityKey() !in keptIds
                    }.forEach {
                        imported -= it.identityKey()
                        apiSet -= it.identityKey()
                    }
                    persist(key, kept)
                }
            }
            persistImportedIdentities(imported)
            persistApiSetIdentities(apiSet)
        }
        // Keep WebView CookieManager in sync so cleared
        // cookies are not resurrected by the WebView
        // bridge on the next request — same family.
        runCatching {
            val manager = android.webkit.CookieManager.getInstance()
            for (h in familyHosts) {
                val target = "https://$h/"
                val header = manager.getCookie(target) ?: continue
                for ((name, _) in parseCookieHeader(header)) {
                    val exp = "$name=; Path=/; Expires=Thu, 01 Jan 1970 00:00:00 GMT"
                    manager.setCookie(target, exp)
                    manager.setCookie(target, "$exp; Domain=$h")
                    manager.setCookie(target, "$exp; Domain=.$bare")
                }
            }
            manager.flush()
        }
        return removed
    }

    /** Identities of WebView-imported cookies. */
    private fun loadImportedIdentities(): Set<String> =
        prefs.getStringSet(IMPORTED_KEY, emptySet())
            .orEmpty().toSet()

    private fun persistImportedIdentities(
        identities: Set<String>
    ) {
        val editor = prefs.edit()
        if (identities.isEmpty()) {
            editor.remove(IMPORTED_KEY)
        } else {
            editor.putStringSet(IMPORTED_KEY, identities)
        }
        editor.apply()
    }

    /** Identities of cookies an API host itself set. */
    private fun loadApiSetIdentities(): Set<String> =
        prefs.getStringSet(API_SET_KEY, emptySet())
            .orEmpty().toSet()

    private fun persistApiSetIdentities(
        identities: Set<String>
    ) {
        val editor = prefs.edit()
        if (identities.isEmpty()) {
            editor.remove(API_SET_KEY)
        } else {
            editor.putStringSet(API_SET_KEY, identities)
        }
        editor.apply()
    }

    private fun loadStored(key: String): List<Cookie> {
        val raw = prefs.getStringSet(key, emptySet()).orEmpty()
        if (raw.isEmpty()) return emptyList()
        val url = HttpUrl.Builder().scheme("https").host(key).build()
        return raw.mapNotNull { entry -> Cookie.parse(url, entry) }
    }

    private fun persist(key: String, cookies: List<Cookie>) {
        val editor = prefs.edit()
        if (cookies.isEmpty()) {
            editor.remove(key)
        } else {
            editor.putStringSet(key, cookies.map { it.toString() }.toSet())
        }
        editor.apply()
    }

    private fun Cookie.sameIdentityAs(other: Cookie): Boolean =
        name == other.name && domain == other.domain && path == other.path

    private fun Cookie.identityKey(): String = "$name|$domain|$path"

    companion object {
        private const val PREFS_NAME = "network_cookies"

        /** Bookkeeping key (never a cookie domain):
         *  identities imported from the WebView. */
        private const val IMPORTED_KEY =
            "__xanyme_webview_imported__"

        /** Bookkeeping key (never a cookie domain):
         *  identities set by an API host itself. */
        private const val API_SET_KEY =
            "__xanyme_api_set__"

        /** How long a WebView-captured cookie is remembered. */
        const val IMPORT_TTL_MS = 30L * 24 * 60 * 60 * 1000

        /**
         * Storage keys to consult for [host]: the host itself,
         * then each parent suffix down to two labels
         * (www.api.example.com → api.example.com →
         * example.com). Never a bare TLD, never empty.
         */
        internal fun domainKeysFor(host: String): List<String> {
            val clean = host.trim().trim('.').lowercase()
            if (clean.isEmpty()) return emptyList()
            val labels = clean.split('.').filter { it.isNotEmpty() }
            if (labels.size <= 2) return listOf(clean)
            return (0..labels.size - 2).map { i ->
                labels.drop(i).joinToString(".")
            }
        }

        /**
         * Domain an imported WebView cookie is scoped to:
         * the host with a leading "www." folded away, so a
         * check solved on www.example.com also unlocks
         * example.com (and the reverse, via domain-cookie
         * matching). Any other host is kept whole — folding
         * api.example.com to example.com would widen a
         * cookie the site may have meant for one host.
         */
        internal fun importDomainFor(host: String): String {
            val clean = host.trim().trim('.').lowercase()
            return if (clean.startsWith("www.") &&
                clean.count { it == '.' } >= 2
            ) {
                clean.removePrefix("www.")
            } else {
                clean
            }
        }

        /**
         * Storage keys a cookie for [host] could be filed
         * under: the host's own parent walk plus its
         * www/bare twin's walk. A clearance solved on
         * www.example.com is imported under example.com,
         * but a server-set Domain=www.example.com cookie
         * files under the www key — removal must sweep
         * both spellings or the stale copy survives.
         */
        internal fun removalKeysFor(host: String): List<String> {
            val clean = host.trim().trim('.').lowercase()
            if (clean.isEmpty()) return emptyList()
            val twin = if (clean.startsWith("www.")) {
                clean.removePrefix("www.")
            } else {
                "www.$clean"
            }
            return (domainKeysFor(clean) + domainKeysFor(twin))
                .distinct()
        }

        /**
         * Parse a CookieManager header into name/value pairs.
         * Values may contain '=' (base64 padding, tokens);
         * only the first '=' splits. Blank names, attribute
         * fragments without '=', and duplicates (last wins,
         * as a browser would send the newest) are handled.
         */
        internal fun parseCookieHeader(
            header: String?
        ): List<Pair<String, String>> {
            if (header.isNullOrBlank()) return emptyList()
            val byName = LinkedHashMap<String, String>()
            for (part in header.split(';')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val name = part.substring(0, eq).trim()
                val value = part.substring(eq + 1).trim()
                if (name.isEmpty() || name.any { it.isWhitespace() }) {
                    continue
                }
                byName[name] = value
            }
            return byName.entries.map { it.key to it.value }
        }
    }
}
