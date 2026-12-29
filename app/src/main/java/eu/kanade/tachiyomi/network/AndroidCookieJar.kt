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
 */
class AndroidCookieJar(context: Context) : CookieJar {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(prefs) {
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
        val byIdentity = LinkedHashMap<String, Cookie>()
        for (key in domainKeysFor(url.host)) {
            val stored = loadStored(key)
            val alive = stored.filter { it.expiresAt > now }
            if (alive.size != stored.size) {
                synchronized(prefs) { persist(key, alive) }
            }
            for (cookie in alive) {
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
        val presentNames = byIdentity.values.mapTo(mutableSetOf()) {
            it.name.lowercase()
        }
        runCatching {
            val manager = android.webkit.CookieManager.getInstance()
            val header = manager.getCookie(url.toString())
            val domain = importDomainFor(url.host)
            val expiresAt = now + IMPORT_TTL_MS
            for ((name, value) in parseCookieHeader(header)) {
                if (name.lowercase() in presentNames) continue
                val bridged = runCatching {
                    Cookie.Builder()
                        .name(name)
                        .value(value)
                        .domain(domain)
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
        saveFromResponse(url, cookies)
        return cookies.size
    }

    /** Stored cookies that would ride a request to [url] —
     *  used to seed the unlock WebView so a site already
     *  unlocked in the jar opens unlocked there too. */
    fun cookiesFor(url: HttpUrl): List<Cookie> = loadForRequest(url)

    /**
     * Remove cookies named in [names] (case-insensitive)
     * stored for [host] under every key they could live
     * under (host, parents, www/bare twin — see
     * [removalKeysFor]). The WebView unlock clears a host's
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
            for (key in removalKeysFor(host)) {
                val stored = loadStored(key)
                val kept = stored.filter {
                    it.name.lowercase() !in wanted
                }
                if (kept.size != stored.size) {
                    removed += stored.size - kept.size
                    persist(key, kept)
                }
            }
        }
        return removed
    }

    /** Remove EVERY cookie stored for [host] (Patch 2
     *  domain/mirror change or reset): a clearance or
     *  session earned on the old domain must never ride
     *  to the mirror, and resetting must not leave stale
     *  cookies behind. Parent-domain keys are swept only
     *  for cookies whose own domain matches this site —
     *  a sibling subdomain's cookies stay. Returns how
     *  many were removed. */
    fun clearForHost(host: String): Int {
        val clean = host.trim().trim('.').lowercase()
        if (clean.isEmpty()) return 0
        val bare = clean.removePrefix("www.")
        var removed = 0
        synchronized(prefs) {
            for (key in removalKeysFor(clean)) {
                val stored = loadStored(key)
                if (stored.isEmpty()) continue
                val kept = stored.filter { cookie ->
                    val d = cookie.domain.lowercase()
                        .removePrefix("www.")
                    d != bare && !bare.endsWith(".$d")
                }
                // Exact-host keys clear whole; parent keys
                // keep cookies scoped to other subdomains.
                val finalKept = if (key == clean ||
                    key == bare || key == "www.$bare"
                ) {
                    kept.filter {
                        it.domain.lowercase()
                            .removePrefix("www.") != bare
                    }
                } else {
                    kept
                }
                if (finalKept.size != stored.size) {
                    removed += stored.size - finalKept.size
                    persist(key, finalKept)
                }
            }
        }
        // Keep WebView CookieManager in sync so cleared
        // old-domain cookies are not resurrected by the
        // WebView bridge on the next request.
        runCatching {
            val manager = android.webkit.CookieManager.getInstance()
            val twin = if (clean.startsWith("www.")) bare else "www.$bare"
            for (h in listOf(clean, twin).distinct()) {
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
