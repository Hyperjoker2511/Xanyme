package com.xanyme.app.data

import android.content.Context
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-source domain / mirror (Patch 2), honest tiers:
 *
 *  - NATIVE: the source itself declares a domain/base
 *    preference (its own ConfigurableAnimeSource screen).
 *    Saving writes that preference — the source reads it
 *    itself, exactly like Aniyomi. Our sources that
 *    declare one get this road too.
 *  - HOST_REWRITE: no domain preference declared. The
 *    app rewrites requests to the source's own site host
 *    onto the mirror host inside the shared network
 *    client. Plain limits, stated in the UI: a source
 *    that builds its own HTTP client, or calls other
 *    hosts (API/CDN subdomains, video hosters), is not
 *    covered — those requests keep their original host.
 *
 * One mirror per source, persisted per source id.
 * HTTPS only, no credentials/query/fragment in a mirror.
 * Saving or resetting clears that site's stale cookies
 * and the source's rate-limit breakers/health, so an old
 * domain's clearance or cooldown never poisons the new
 * one. The mirror test is ONE bounded request.
 */
object SourceDomain {

    enum class Tier { NATIVE, HOST_REWRITE }

    private const val PREFS = "source_domains"

    // original host -> mirror base, for the shared-client
    // interceptor. Keyed by host because that is all a
    // request carries; two sources on the SAME host share
    // one rewrite (stated limit, last save wins).
    // host -> (original base, mirror). The original
    // base rides along so a base PATH is stripped
    // before the mirror path joins (Patch 4 reviewer:
    // host-only registry doubled the path).
    private val rewrites =
        ConcurrentHashMap<String, Pair<String, String>>()

    /** Validate + normalize a typed mirror. Returns the
     *  canonical "https://host[:port][/path]" or null.
     *  A bare host is accepted and https is added — the
     *  stored form is always HTTPS. Pure. */
    fun normalizeMirror(raw: String?): String? {
        var input = raw?.trim().orEmpty()
        if (input.isEmpty()) return null
        if (input.any { it.isWhitespace() }) return null
        if ('?' in input || '#' in input) return null
        if (!input.contains("://")) input = "https://$input"
        val uri = runCatching { URI(input) }.getOrNull()
            ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return null
        }
        if (uri.userInfo != null) return null
        val host = uri.host?.lowercase()?.trimEnd('.')
            ?: return null
        if (!isValidHost(host)) return null
        // A mirror is where source traffic is SENT:
        // private/loopback/reserved hosts are refused,
        // same rule as Unlock/Seanime (a typed LAN or
        // metadata address must never become a source's
        // site). Patch 4 reviewer.
        if (UnlockHostMarker.isPrivateOrLoopbackHost(host)) {
            return null
        }
        val port = uri.port
        if (port != -1 && port !in 1..65535) return null
        val path = (uri.path ?: "").trimEnd('/')
        if (path.contains("..")) return null
        val portPart = if (port == -1 || port == 443) {
            ""
        } else {
            ":$port"
        }
        return "https://$host$portPart$path"
    }

    fun isValidHost(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        if (host.startsWith("[") && host.endsWith("]")) {
            return host.contains(':')
        }
        if (!host.contains('.')) return false
        return host.split('.').all { label ->
            label.isNotEmpty() && label.length <= 63 &&
                !label.startsWith("-") && !label.endsWith("-") &&
                label.all { it.isLetterOrDigit() || it == '-' }
        }
    }

    fun hostOf(url: String?): String? =
        runCatching { URI(url?.trim().orEmpty()).host }
            .getOrNull()?.lowercase()?.trimEnd('.')

    /** Rewrite [url] from [originalBase]'s host onto
     *  [mirror], preserving path/query/fragment. Only an
     *  exact host match (www/bare twin included) rewrites;
     *  subdomains and other hosts pass through untouched.
     *  Pure. */
    fun rewriteUrl(
        url: String,
        originalBase: String?,
        mirror: String?
    ): String {
        val m = normalizeMirror(mirror) ?: return url
        val originalHost = hostOf(originalBase) ?: return url
        val uri = runCatching { URI(url.trim()) }.getOrNull()
            ?: return url
        val host = uri.host?.lowercase()?.trimEnd('.')
            ?: return url
        if (!sameSiteHost(host, originalHost)) return url
        val originalPath = (URI(originalBase!!.trim()).path ?: "")
            .trimEnd('/')
        var path = uri.rawPath ?: ""
        if (originalPath.isNotEmpty() &&
            (path == originalPath ||
                path.startsWith("$originalPath/"))
        ) {
            path = path.removePrefix(originalPath)
        }
        val out = StringBuilder(m)
        if (path.isNotEmpty() && !path.startsWith("/")) {
            out.append('/')
        }
        out.append(path)
        uri.rawQuery?.let { out.append('?').append(it) }
        uri.rawFragment?.let { out.append('#').append(it) }
        return out.toString()
    }

    fun sameSiteHost(a: String, b: String): Boolean {
        val x = a.lowercase().removePrefix("www.")
        val y = b.lowercase().removePrefix("www.")
        return x == y
    }

    /** Is this preference key/title the source's own
     *  domain setting? Conservative: key or title must
     *  name domain/base-url/mirror/site-url. Pure. */
    fun isDomainPreference(key: String?, title: String?): Boolean {
        val k = key.orEmpty().lowercase()
            .filter { it.isLetterOrDigit() }
        if (k in setOf(
                "domain", "baseurl", "mirror", "siteurl",
                "host", "hostname", "customdomain",
                "preferreddomain", "sitedomain", "url"
            )
        ) {
            return true
        }
        val t = title.orEmpty().lowercase()
        return t.contains("domain") || t.contains("mirror") ||
            t.contains("base url") || t.contains("site url")
    }

    fun tier(hasDomainPreference: Boolean): Tier =
        if (hasDomainPreference) Tier.NATIVE
        else Tier.HOST_REWRITE

    fun tierWords(tier: Tier, isOurs: Boolean): String =
        when (tier) {
            Tier.NATIVE ->
                if (isOurs) {
                    "Our source — the mirror is saved in " +
                        "the source itself."
                } else {
                    "This source has its own domain " +
                        "setting — the mirror is saved there."
                }
            Tier.HOST_REWRITE ->
                "This source has no domain setting of its " +
                    "own, so Xanyme sends its site requests " +
                    "to the mirror instead. Requests the " +
                    "source makes to other hosts (its API, " +
                    "images or video servers) keep their " +
                    "original address, so a mirror may not " +
                    "fix everything."
        }

    // ---- persistence + live registry ----

    private fun prefs(context: Context) =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mirrorFor(context: Context, sourceId: Long): String? =
        prefs(context).getString("mirror_$sourceId", null)
            ?.let { normalizeMirror(it) }

    fun originalFor(context: Context, sourceId: Long): String? =
        prefs(context).getString("original_$sourceId", null)

    /** Save (or clear, when [mirror] is null/blank) one
     *  source's mirror and refresh the live rewrite for
     *  its original host. Caller clears cookies/breakers. */
    fun save(
        context: Context,
        sourceId: Long,
        originalBase: String?,
        mirror: String?
    ) {
        val editor = prefs(context).edit()
        val normalized = normalizeMirror(mirror)
        if (normalized == null) {
            editor.remove("mirror_$sourceId")
                .remove("original_$sourceId")
        } else {
            editor.putString("mirror_$sourceId", normalized)
            if (!originalBase.isNullOrBlank()) {
                editor.putString(
                    "original_$sourceId", originalBase.trim()
                )
            } else {
                // Native road: record only, no rewrite.
                editor.remove("original_$sourceId")
            }
        }
        editor.apply()
        reload(context)
    }

    /** Rebuild the host->mirror registry from storage.
     *  Called at startup and after every save/reset. */
    fun reload(context: Context) {
        val all = prefs(context).all
        val next = HashMap<String, Pair<String, String>>()
        for ((key, value) in all) {
            if (!key.startsWith("mirror_")) continue
            val id = key.removePrefix("mirror_")
            val mirror = (value as? String)
                ?.let { normalizeMirror(it) } ?: continue
            val original = all["original_$id"] as? String
                ?: continue
            val host = hostOf(original) ?: continue
            val entry = original to mirror
            next[host] = entry
            next[host.removePrefix("www.")] = entry
            if (!host.startsWith("www.")) {
                next["www.$host"] = entry
            }
        }
        rewrites.clear()
        rewrites.putAll(next)
    }

    /** Interceptor road: rewrite one request URL when its
     *  host has a saved mirror. No mirror = untouched. */
    fun rewriteRequestUrl(url: String): String {
        if (rewrites.isEmpty()) return url
        val host = hostOf(url) ?: return url
        val (original, mirror) = rewrites[host] ?: return url
        return rewriteUrl(url, original, mirror)
    }

    fun hasRewriteFor(host: String): Boolean =
        rewrites.containsKey(host.lowercase())
}
