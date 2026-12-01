package eu.kanade.tachiyomi.network

import android.content.Context
import android.content.SharedPreferences
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Persistent [CookieJar] backed by SharedPreferences ("network_cookies").
 * Cookies are stored per host, serialized with [Cookie.toString] and
 * restored with [Cookie.parse]. Expired cookies are dropped on both
 * save and load; session cookies (no expiry) are persisted the same
 * way and come back as session cookies.
 */
class AndroidCookieJar(context: Context) : CookieJar {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val now = System.currentTimeMillis()
        val host = url.host
        synchronized(prefs) {
            val stored = loadStored(host)
                .filter { it.expiresAt > now }
                .toMutableList()
            for (cookie in cookies) {
                stored.removeAll { it.sameIdentityAs(cookie) }
                if (cookie.expiresAt > now) {
                    stored += cookie
                }
            }
            persist(host, stored)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val stored = loadStored(url.host)
        val alive = stored.filter { it.expiresAt > now }
        if (alive.size != stored.size) {
            synchronized(prefs) { persist(url.host, alive) }
        }
        return alive.filter { it.matches(url) }
    }

    private fun loadStored(host: String): List<Cookie> {
        val raw = prefs.getStringSet(host, emptySet()).orEmpty()
        if (raw.isEmpty()) return emptyList()
        val url = HttpUrl.Builder().scheme("https").host(host).build()
        return raw.mapNotNull { entry -> Cookie.parse(url, entry) }
    }

    private fun persist(host: String, cookies: List<Cookie>) {
        val editor = prefs.edit()
        if (cookies.isEmpty()) {
            editor.remove(host)
        } else {
            editor.putStringSet(host, cookies.map { it.toString() }.toSet())
        }
        editor.apply()
    }

    private fun Cookie.sameIdentityAs(other: Cookie): Boolean =
        name == other.name && domain == other.domain && path == other.path

    private companion object {
        const val PREFS_NAME = "network_cookies"
    }
}
