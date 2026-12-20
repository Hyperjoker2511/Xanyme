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
        appContext = context.applicationContext
        val all = prefs(context).all
        // Row 333 profiles into memory for scoped roads.
        for ((key, value) in all) {
            if (!key.startsWith("profile_")) continue
            val id = key.removePrefix("profile_")
                .toLongOrNull() ?: continue
            decodeProfile(value as? String)?.let {
                profiles[id] = it
            }
        }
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

    // ---- Row 333: universal domain profile ----
    // Declared / main / mirrors / removed / confirmed
    // host mappings (website AND API hosts separately),
    // clone snapshot for revert. AniChan gate
    // (DIAG-ANICHAN-DOMAIN-API-MIRROR): website+API share
    // one baseUrl, no separate api host, API shape changed
    // (tier/server names) and servers need a WebView
    // watch session earned on the NEW origin. So the
    // effective base must move everywhere host-controlled
    // (catalog/search/details/episodes/servers/Unlock/
    // Open/referer) and Test must say "needs Unlock on
    // new site" when the session gate is what failed —
    // mirror success is never claimed as stream success.
    enum class Mode { DEFAULT, MAIN, MIRROR, CLONE }

    data class Profile(
        val declaredBase: String? = null,
        val mainBase: String? = null,
        val mirrors: List<String> = emptyList(),
        val removedHosts: Set<String> = emptySet(),
        val hostMappings: Map<String, String> = emptyMap(),
        val mode: Mode = Mode.DEFAULT,
        val nativeKey: String? = null,
        val nativeBefore: String? = null,
        val previousEncoded: String? = null
    ) {
        val effectiveBase: String?
            get() = mainBase ?: mirrors.firstOrNull()
                ?: declaredBase
    }

    // Pure encode/decode (no org.json: JVM-testable).
    // Fields separated by \u0001, lists by \u0002,
    // mappings by \u0003 key=value. URLs/hosts never
    // contain those controls (normalizeMirror refuses
    // whitespace; hosts are validated).
    fun encodeProfile(p: Profile): String = listOf(
        p.declaredBase.orEmpty(), p.mainBase.orEmpty(),
        p.mirrors.joinToString("\u0002"),
        p.removedHosts.joinToString("\u0002"),
        p.hostMappings.entries.joinToString("\u0003") {
            "${it.key}=${it.value}"
        },
        p.mode.name, p.nativeKey.orEmpty(),
        p.nativeBefore.orEmpty(),
        p.previousEncoded.orEmpty()
    ).joinToString("\u0001")

    fun decodeProfile(raw: String?): Profile? {
        if (raw.isNullOrBlank()) return null
        val f = raw.split("\u0001")
        if (f.size < 6) return null
        fun listAt(i: Int) = f.getOrNull(i).orEmpty()
            .split("\u0002").filter { it.isNotBlank() }
        val mappings = f.getOrNull(4).orEmpty()
            .split("\u0003").filter { it.contains('=') }
            .associate {
                it.substringBefore('=') to
                    it.substringAfter('=')
            }
        return Profile(
            declaredBase = f[0].ifBlank { null },
            mainBase = f[1].ifBlank { null }
                ?.let { normalizeMirror(it) },
            mirrors = listAt(2)
                .mapNotNull { normalizeMirror(it) }
                .distinct().take(5),
            removedHosts = listAt(3)
                .map { it.lowercase() }.toSet(),
            hostMappings = mappings.filterKeys {
                isValidHost(it.lowercase())
            }.mapValues { it.value.lowercase() },
            mode = runCatching {
                Mode.valueOf(f[5])
            }.getOrDefault(Mode.DEFAULT),
            nativeKey = f.getOrNull(6)?.ifBlank { null },
            nativeBefore = f.getOrNull(7)?.ifBlank { null },
            previousEncoded = f.getOrNull(8)
                ?.ifBlank { null }
        )
    }

    private val profiles =
        ConcurrentHashMap<Long, Profile>()
    private val testProfiles =
        ConcurrentHashMap<Long, Profile>()
    @Volatile
    private var appContext: Context? = null

    fun profileFor(
        context: Context, sourceId: Long
    ): Profile {
        profiles[sourceId]?.let { return it }
        val stored = decodeProfile(
            prefs(context)
                .getString("profile_$sourceId", null)
        )
        if (stored != null) {
            profiles[sourceId] = stored
            return stored
        }
        // Legacy one-mirror migration: it was main
        // replacement behaviour, labelled as such.
        val legacy = mirrorFor(context, sourceId)
        val original = originalFor(context, sourceId)
        return if (legacy != null) {
            Profile(
                declaredBase = original,
                mainBase = legacy, mode = Mode.MAIN
            ).also { profiles[sourceId] = it }
        } else {
            Profile(declaredBase = original)
        }
    }

    fun saveProfile(
        context: Context, sourceId: Long, profile: Profile
    ) {
        val editor = prefs(context).edit()
        editor.putString(
            "profile_$sourceId", encodeProfile(profile)
        )
        // Legacy keys kept in step for older roads.
        val effective = profile.mainBase
            ?: profile.mirrors.firstOrNull()
        if (effective == null) {
            editor.remove("mirror_$sourceId")
        } else {
            editor.putString("mirror_$sourceId", effective)
        }
        if (profile.declaredBase.isNullOrBlank()) {
            editor.remove("original_$sourceId")
        } else {
            editor.putString(
                "original_$sourceId", profile.declaredBase
            )
        }
        editor.apply()
        profiles[sourceId] = profile
        reload(context)
    }

    fun clearProfile(context: Context, sourceId: Long) {
        prefs(context).edit()
            .remove("profile_$sourceId")
            .remove("mirror_$sourceId")
            .remove("original_$sourceId").apply()
        profiles.remove(sourceId)
        reload(context)
    }

    /** Effective base everywhere host-controlled. */
    fun effectiveBase(
        sourceId: Long, declaredBase: String?
    ): String? {
        val p = testProfiles[sourceId]
            ?: profiles[sourceId]
            ?: appContext?.let {
                runCatching { profileFor(it, sourceId) }
                    .getOrNull()
            }
        return p?.mainBase ?: p?.mirrors?.firstOrNull()
            ?: declaredBase ?: p?.declaredBase
    }

    fun setTestProfile(sourceId: Long, profile: Profile?) {
        if (profile == null) {
            testProfiles.remove(sourceId)
        } else {
            testProfiles[sourceId] = profile
        }
    }

    // Host audit for staged Test: hosts actually called,
    // host only, never query/token.
    private val audit =
        ConcurrentHashMap<Long, MutableSet<String>>()

    fun beginAudit(sourceId: Long) {
        audit[sourceId] =
            java.util.Collections.newSetFromMap(
                ConcurrentHashMap<String, Boolean>()
            )
    }

    fun recordAuditHost(sourceId: Long, host: String?) {
        val h = host?.lowercase()?.trimEnd('.')
            ?.takeIf { it.isNotBlank() } ?: return
        audit[sourceId]?.add(h)
        audit[0L]?.add(h)
    }

    fun auditHosts(sourceId: Long): Set<String> =
        (audit[sourceId].orEmpty() +
            audit[0L].orEmpty()).toSet()

    fun endAudit(sourceId: Long) {
        audit.remove(sourceId)
        audit.remove(0L)
    }

    private val redirectRemoved =
        ConcurrentHashMap<Long, MutableSet<String>>()

    fun noteRedirectToRemoved(
        sourceId: Long, host: String
    ) {
        redirectRemoved.getOrPut(sourceId) {
            java.util.Collections.newSetFromMap(
                ConcurrentHashMap<String, Boolean>()
            )
        }.add(host.lowercase())
    }

    fun redirectsToRemoved(sourceId: Long): Set<String> =
        redirectRemoved[sourceId].orEmpty().toSet()

    fun clearRedirectNotes(sourceId: Long) {
        redirectRemoved.remove(sourceId)
    }

    /** Signed/token URLs are never rewritten (CDN/video/
     *  subtitle/image roads keep their exact address). */
    fun looksSigned(url: String): Boolean {
        val q = url.substringAfter('?', "")
            .substringBefore('#').lowercase()
        if (q.isBlank()) return false
        return listOf(
            "sig=", "signature=", "token=", "expires=",
            "auth=", "x-amz-signature", "policy="
        ).any { it in q }
    }

    /** Source-scoped rewrite: only THIS source's profile
     *  moves its declared host + user-confirmed host
     *  mappings. Same-host sources cannot collide here. */
    fun rewriteForSource(sourceId: Long, url: String): String {
        val p = testProfiles[sourceId]
            ?: profiles[sourceId] ?: return url
        val main = p.mainBase
            ?: p.mirrors.firstOrNull() ?: return url
        val host = hostOf(url) ?: return url
        // Confirmed API/other host mapping first.
        val mapped = p.hostMappings[host]
            ?: p.hostMappings[host.removePrefix("www.")]
        if (mapped != null) {
            if (looksSigned(url)) return url
            return rewriteUrl(
                url, "https://$host", "https://$mapped"
            )
        }
        val declared = p.declaredBase ?: return url
        val declaredHost = hostOf(declared) ?: return url
        if (!sameSiteHost(host, declaredHost) &&
            host !in p.removedHosts &&
            host.removePrefix("www.") !in p.removedHosts
        ) {
            return url
        }
        if (looksSigned(url) &&
            !url.contains("/api/", ignoreCase = true)
        ) {
            return url
        }
        return rewriteUrl(url, declared, main)
    }

    /** Referer/Origin follow the same source profile;
     *  Origin becomes scheme://host with no path. */
    fun rewriteHeaderForSource(
        sourceId: Long, name: String, value: String
    ): String {
        val rewritten = rewriteForSource(sourceId, value)
        return if (name.equals("Origin", true)) {
            val h = hostOf(rewritten) ?: return rewritten
            "https://$h"
        } else {
            rewritten
        }
    }

    /** API-host suggestion from audit evidence only:
     *  api.old was actually called and a new main exists
     *  -> offer api.new for user confirmation. Never
     *  auto-mapped, never wildcard. Pure. */
    fun suggestHostMappings(
        declaredBase: String?,
        newBase: String?,
        auditHosts: Set<String>
    ): Map<String, String> {
        val oldHost = hostOf(declaredBase)
            ?.removePrefix("www.") ?: return emptyMap()
        val newHost = hostOf(newBase)
            ?.removePrefix("www.") ?: return emptyMap()
        if (oldHost == newHost) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (host in auditHosts) {
            val h = host.lowercase().removePrefix("www.")
            if (h == oldHost || h == newHost) continue
            if (h.endsWith(".$oldHost")) {
                val prefix = h.removeSuffix(".$oldHost")
                // Video/image/subtitle CDNs are never
                // suggested; api-style hosts only.
                if (prefix in setOf(
                        "api", "www-api", "backend", "gw"
                    )
                ) {
                    out[h] = "$prefix.$newHost"
                }
            }
        }
        return out
    }

    /** Plain staged verdict. [serversError] naming a
     *  WebView/session/play-once gate (AniChan shape)
     *  is "needs Unlock on new site", never generic
     *  failure and never stream success. Pure. */
    fun stagedVerdict(
        siteAnswered: Boolean,
        catalogOk: Boolean,
        episodesOk: Boolean?,
        serversOk: Boolean?,
        serversError: String?,
        rateLimited: Boolean,
        redirectToOld: Boolean,
        stillCallsOldApi: Boolean
    ): String = when {
        rateLimited ->
            "Rate limited (429) — wait and try later. " +
                "This is not an Unlock check."
        redirectToOld ->
            "New site sends back to the old domain."
        !siteAnswered ->
            "New site did not answer. Check the address."
        !catalogOk && stillCallsOldApi ->
            "Site answers, but this source still calls " +
                "its old API — a domain change alone " +
                "cannot fix it."
        !catalogOk ->
            "Site answers, but the source catalog did " +
                "not work through the new domain."
        serversError != null && (
            serversError.contains("session", true) ||
                serversError.contains("WebView", true) ||
                serversError.contains(
                    "play an episode", true
                )
            ) ->
            "Catalog works on the new site. Servers " +
                "need Unlock on new site: open the new " +
                "site and play an episode there once to " +
                "earn its watch session, then test again. " +
                "Mirror saved does not yet mean stream " +
                "works."
        episodesOk == false ->
            "Catalog works, episodes did not answer " +
                "through the new domain."
        serversOk == false && stillCallsOldApi ->
            "Catalog and episodes work, but servers " +
                "still call the old API — its shape may " +
                "have changed. Update the source, or " +
                "confirm the API host mapping."
        serversOk == false ->
            "Catalog and episodes work, servers did " +
                "not answer. Stream is not proved."
        serversOk == true ->
            "Works through the new domain: catalog, " +
                "episodes and servers answered. Play " +
                "one episode to prove the stream."
        else ->
            "Catalog works through the new domain. " +
                "Servers were not tested."
    }

}
