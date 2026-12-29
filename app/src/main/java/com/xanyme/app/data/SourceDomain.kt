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
    // ===== File map (modularisation candidates) =====
    // 1. Mirror/host validation + declared-base
    //    validation + Now derivation + pref scoring
    // 2. Persistence + live registry (identity-keyed)
    // 3. Domain profile encode/decode + save/clear
    // 4. Effective base + Test profile + host audit
    // 5. Signed-URL guard + redirect/still-old judges
    // 6. Rewrite candidates + host mappings
    // 7. Observed-base choice/sanitizers + verdict
    // Split candidates when safe: validation,
    // profile store, audit/verdict. Not split in
    // Patch 4 (behaviour-preserving only).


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
    // Live profiles + rewrites as ONE immutable
    // snapshot swapped atomically (final review P2):
    // reload() used clear()+putAll() on both maps, so
    // a request landing mid-reload saw an EMPTY table,
    // rewrote nothing, and called the removed old
    // host as-is. Readers now see the whole old table
    // or the whole new one, never the gap.
    // Patch 3 twins: profiles keyed by IDENTITY
    // (origin + package + name + language); a legacy
    // id-keyed profile lives under "id:<id>" and
    // applies only while that id is unambiguous.
    // Id-based roads below resolve to the ACTIVE
    // copy's identity, so a twin never inherits the
    // other copy's domain.
    private data class LiveState(
        val profiles: Map<String, Profile>,
        val rewrites: Map<String, Pair<String, String>>
    )

    @Volatile
    private var live = LiveState(emptyMap(), emptyMap())
    private val liveLock = Any()
    private val profiles: Map<String, Profile>
        get() = live.profiles
    private val rewrites: Map<String, Pair<String, String>>
        get() = live.rewrites

    private fun keyForId(sourceId: Long): String =
        LoadedExtensions.activeIdentityForId(sourceId)
            ?: "id:$sourceId"

    /** Identity key for per-copy evidence stores
     *  (CallLedger rings, Test evidence): twins
     *  never share evidence, same rule as profiles. */
    fun identityKeyForId(sourceId: Long): String =
        keyForId(sourceId)

    private fun legacyApplies(sourceId: Long): Boolean =
        !LoadedExtensions.isTwinAmbiguous(sourceId)

    /** Stored prefs key for one identity profile.
     *  Base64url so any identity shape round-trips.
     *  Pure. */
    fun identityProfileKey(identity: String): String =
        "profile2_" + java.util.Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                identity.toByteArray(Charsets.UTF_8)
            )

    fun identityFromProfileKey(key: String): String? {
        if (!key.startsWith("profile2_")) return null
        return runCatching {
            String(
                java.util.Base64.getUrlDecoder().decode(
                    key.removePrefix("profile2_")
                ),
                Charsets.UTF_8
            )
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun putLiveProfile(
        key: String,
        profile: Profile
    ) {
        synchronized(liveLock) {
            live = live.copy(
                profiles = live.profiles + (key to profile)
            )
        }
    }

    private fun removeLiveProfile(key: String) {
        synchronized(liveLock) {
            live = live.copy(
                profiles = live.profiles - key
            )
        }
    }

    private fun liveProfileForId(
        sourceId: Long
    ): Profile? =
        profiles[keyForId(sourceId)]
            ?: if (legacyApplies(sourceId)) {
                profiles["id:$sourceId"]
            } else {
                null
            }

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
        // A typed new SITE address is a website, not
        // an image/API/CDN host (1.22.54 Patch 4):
        // cdn./img./static./api. or an image/placeholder
        // path can never be the site Now/Open/Unlock
        // point at.
        if (!isSiteHost(host) ||
            isPlaceholderPath(uri.path)
        ) {
            return null
        }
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

    // ---- Patch 4: declared-base validation ----
    // API-only sources declare a placeholder baseUrl
    // (Miruro.tv: https://cdn.dribbble.com/….png).
    // That is "site not stated", never the site:
    // Now/Open/Unlock/Test must not trust it.
    private val nonSiteFirstLabels = setOf(
        "cdn", "img", "imgs", "image", "images",
        "static", "assets", "asset", "media",
        "api", "backend", "gw", "gateway",
        "thumb", "thumbs", "thumbnail", "thumbnails",
        "poster", "posters", "cover", "covers",
        "upload", "uploads", "files", "file",
        "video", "videos", "stream", "streams",
        "embed", "player", "download", "downloads",
        "subtitle", "subtitles", "subs"
    )

    /** A host that can be a source's website.
     *  cdn./img./static./api. and friends are not
     *  the site (Patch 4). Pure. */
    fun isSiteHost(host: String?): Boolean {
        val h = host?.lowercase()?.trimEnd('.')
            ?: return false
        if (!isValidHost(h)) return false
        if (UnlockHostMarker
                .isPrivateOrLoopbackHost(h)
        ) {
            return false
        }
        val labels = h.split('.')
        if (labels.first() in nonSiteFirstLabels) {
            return false
        }
        // Placeholder hosts by name.
        if (labels.any {
                it in setOf(
                    "placeholder", "dummyimage",
                    "placehold"
                )
            }
        ) {
            return false
        }
        if (h in setOf(
                "example.com", "example.org",
                "example.net", "localhost"
            )
        ) {
            return false
        }
        return true
    }

    private val mediaExtensions = setOf(
        "png", "jpg", "jpeg", "gif", "webp", "avif",
        "svg", "ico", "bmp", "mp4", "mkv", "webm",
        "m3u8", "mpd", "mp3", "m4a", "srt", "vtt",
        "ass", "zip", "apk"
    )

    /** Image/media/placeholder path: a baseUrl
     *  pointing at a picture is a placeholder, not
     *  a site. Pure. */
    fun isPlaceholderPath(path: String?): Boolean {
        val p = path.orEmpty().lowercase()
        if (p.isBlank() || p == "/") return false
        val last = p.trimEnd('/').substringAfterLast('/')
        val ext = last.substringAfterLast('.', "")
        if (ext in mediaExtensions) return true
        return listOf(
            "placeholder", "dummy", "no-image",
            "noimage", "no_image", "default-cover",
            "default_cover", "blank.", "sample-image"
        ).any { it in p }
    }

    /** Validate a declared/stated base everywhere
     *  (Patch 4): returns the canonical site base
     *  or null = site not stated. Rejects image/
     *  query placeholders and cdn./img./static./
     *  api. hosts. A bare site host is accepted.
     *  Pure. */
    fun validatedSiteBase(raw: String?): String? {
        var input = raw?.trim().orEmpty()
        if (input.isEmpty()) return null
        if (input.any { it.isWhitespace() }) return null
        if ('?' in input || '#' in input) return null
        if (!input.contains("://")) input = "https://$input"
        val uri = runCatching { URI(input) }.getOrNull()
            ?: return null
        if (!uri.scheme.equals("https", true) &&
            !uri.scheme.equals("http", true)
        ) {
            return null
        }
        if (uri.userInfo != null) return null
        val host = uri.host?.lowercase()?.trimEnd('.')
            ?: return null
        if (!isSiteHost(host)) return null
        if (isPlaceholderPath(uri.path)) return null
        val port = uri.port
        if (port != -1 && port !in 1..65535) return null
        val path = (uri.path ?: "").trimEnd('/')
        if (path.contains("..")) return null
        val portPart = if (port == -1 || port == 443 ||
            port == 80
        ) {
            ""
        } else {
            ":$port"
        }
        return "https://$host$portPart$path"
    }

    /** Current native domain-pref value as a site
     *  base (bare host or URL), validated. Pure. */
    fun nativeCurrentBase(raw: String?): String? =
        validatedSiteBase(raw)

    /** Now derivation (Patch 4), in order: saved
     *  main -> native pref current -> validated
     *  declared -> observed catalog/Test website
     *  host. Never a CDN/API/placeholder. Null =
     *  not stated by this source. Pure. */
    fun nowBase(
        mainBase: String?,
        nativeCurrent: String?,
        declaredBase: String?,
        observedBase: String?
    ): String? =
        validatedSiteBase(mainBase)
            ?: nativeCurrentBase(nativeCurrent)
            ?: validatedSiteBase(declaredBase)
            ?: validatedSiteBase(observedBase)

    /** Observed website host from catalog result
     *  URLs (majority validated site host; poster/
     *  thumbnail URLs are never passed here).
     *  Pure. */
    fun observedWebsiteFromUrls(
        urls: List<String>
    ): String? {
        val hosts = urls.mapNotNull {
            validatedSiteBase(it)
        }.mapNotNull { hostOf(it) }
            .map { it.removePrefix("www.") }
        if (hosts.isEmpty()) return null
        val best = hosts.groupingBy { it }
            .eachCount().entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> {
                    it.value
                }.thenBy { it.key }
            ).first().key
        return "https://$best"
    }

    /** Observed OLD website from a Test audit: the
     *  stated old host when known, else the parent
     *  of an api./backend. host actually called,
     *  else a validated website host actually
     *  called that is not the typed new host.
     *  CDN/video/image hosts never count. Pure. */
    fun observedWebsiteFromAudit(
        auditHosts: Set<String>,
        oldHost: String?,
        newHost: String?
    ): String? {
        val new = newHost?.lowercase()
            ?.removePrefix("www.")
        val old = oldHost?.lowercase()
            ?.removePrefix("www.")
        if (old != null && isSiteHost(old) &&
            old != new
        ) {
            return "https://$old"
        }
        val hosts = auditHosts.map {
            it.lowercase().trimEnd('.')
        }.filter { it.removePrefix("www.") != new }
        for (h in hosts.sorted()) {
            val label = h.substringBefore('.')
            if (label in setOf("api", "backend", "gw")) {
                val parent = h.substringAfter('.', "")
                if (isSiteHost(parent) &&
                    parent.removePrefix("www.") != new
                ) {
                    return "https://" +
                        parent.removePrefix("www.")
                }
            }
        }
        val site = hosts.filter { isSiteHost(it) }
            .sortedWith(
                compareBy<String> {
                    it.removePrefix("www.")
                        .count { c -> c == '.' }
                }.thenBy { it }
            ).firstOrNull() ?: return null
        return "https://" + site.removePrefix("www.")
    }

    /** Old website from api./backend. hosts
     *  actually called only — strong evidence,
     *  safe mid-Test for the verdict (an unrelated
     *  site host in the audit must never become
     *  the judged old domain). Pure. */
    fun observedWebsiteFromApiAudit(
        auditHosts: Set<String>,
        newHost: String?
    ): String? {
        val new = newHost?.lowercase()
            ?.removePrefix("www.")
        for (h in auditHosts.map {
            it.lowercase().trimEnd('.')
        }.sorted()) {
            val label = h.substringBefore('.')
            if (label in setOf("api", "backend", "gw")) {
                val parent = h.substringAfter('.', "")
                    .removePrefix("www.")
                if (isSiteHost(parent) && parent != new) {
                    return "https://$parent"
                }
            }
        }
        return null
    }

    /** Clone/Set-main host mappings carried from a
     *  Test audit (Patch 4 — the only road for a
     *  placeholder-baseUrl source): website host
     *  and api./backend. hosts actually called map
     *  onto the typed new site. Video/CDN/image/
     *  subtitle hosts are never mapped. Pure. */
    fun auditHostMappings(
        oldWebsiteHost: String?,
        newBase: String?,
        auditHosts: Set<String>
    ): Map<String, String> {
        val newHost = hostOf(
            validatedSiteBase(newBase) ?: newBase
        )?.removePrefix("www.") ?: return emptyMap()
        val observed = observedWebsiteFromAudit(
            auditHosts, oldWebsiteHost, newHost
        )
        val old = hostOf(observed)
            ?.removePrefix("www.") ?: return emptyMap()
        if (old == newHost) return emptyMap()
        val out = LinkedHashMap<String, String>()
        // Website itself always maps (catalog may
        // call it even when this Test did not).
        out[old] = newHost
        for (raw in auditHosts) {
            val h = raw.lowercase().trimEnd('.')
            val bare = h.removePrefix("www.")
            if (bare == newHost || bare == old) continue
            if (!h.endsWith(".$old")) continue
            val prefix = h.removeSuffix(".$old")
            if (prefix in setOf(
                    "api", "www-api", "backend", "gw",
                    "www"
                )
            ) {
                out[h] = if (prefix == "www") {
                    newHost
                } else {
                    "$prefix.$newHost"
                }
            }
            // cdn./video./img. under the old site:
            // never mapped (signed/media roads).
        }
        return out
    }

    /** One native preference as a domain-pref
     *  candidate (Patch 4 scoring). [values] are
     *  the list entry values, or the single current
     *  value for a text preference. Pure data. */
    data class DomainPrefCandidate(
        val key: String?,
        val title: String?,
        val currentValue: String?,
        val values: List<String>,
        val isList: Boolean
    )

    private val nonDomainPrefWords = listOf(
        "server", "quality", "audio", "subtitle",
        "language", "image", "thumbnail", "poster",
        "cdn", "proxy", "dns", "doh", "resolution",
        "format", "type", "category", "sort",
        "filter", "player", "download"
    )

    /** Score a domain-pref candidate; <= 0 means
     *  not the domain setting. Server/quality/
     *  image prefs are rejected outright; every
     *  stated value must parse as a site host;
     *  bare url/host keys count only when the
     *  values corroborate them. Pure. */
    fun scoreDomainPref(c: DomainPrefCandidate): Int {
        val key = c.key.orEmpty().lowercase()
        val keyFlat = key.filter { it.isLetterOrDigit() }
        val title = c.title.orEmpty().lowercase()
        if (nonDomainPrefWords.any {
                it in key || it in title
            }
        ) {
            return 0
        }
        val stated = (c.values +
            listOfNotNull(c.currentValue))
            .map { it.trim() }.filter { it.isNotEmpty() }
        // A list whose entries are not site hosts
        // (server names, qualities) is not a domain
        // list, whatever its key claims.
        if (c.isList && stated.isNotEmpty() &&
            stated.any { validatedSiteBase(it) == null }
        ) {
            return 0
        }
        if (!c.isList && c.currentValue
                ?.isNotBlank() == true &&
            validatedSiteBase(c.currentValue) == null
        ) {
            return 0
        }
        val valuesCorroborate = stated.isNotEmpty() &&
            stated.all { validatedSiteBase(it) != null }
        var score = 0
        when (keyFlat) {
            "domain", "baseurl", "mirror", "siteurl",
            "customdomain", "preferreddomain",
            "sitedomain", "customurl", "websiteurl",
            "siteaddress", "altdomain", "fallbackdomain" -> score += 50
            "hostname", "host", "url" -> {
                // Bare url/host only corroborated.
                if (!valuesCorroborate) return 0
                score += 20
            }
            else -> {
                if (keyFlat.contains("domain") ||
                    keyFlat.contains("mirror") ||
                    keyFlat.contains("baseurl") ||
                    keyFlat.contains("siteurl") ||
                    keyFlat.contains("customurl") ||
                    keyFlat.contains("websiteurl")
                ) {
                    score += 30
                }
            }
        }
        if (title.contains("domain") ||
            title.contains("mirror") ||
            title.contains("base url") ||
            title.contains("site url") ||
            title.contains("website")
        ) {
            score += 30
        }
        if (score == 0) return 0
        if (valuesCorroborate) score += 10
        return score
    }

    /** List-only native pref + typed domain not
     *  listed = host-rewrite fallback, never a
     *  refusal (Patch 4). Pure. */
    fun listOnlyFallback(
        isListPreference: Boolean,
        nativeWriteOk: Boolean
    ): Boolean = isListPreference && !nativeWriteOk

    /** Best domain-pref candidate, or null. Pure. */
    fun chooseDomainPref(
        candidates: List<DomainPrefCandidate>
    ): DomainPrefCandidate? =
        candidates.map { it to scoreDomainPref(it) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .firstOrNull()?.first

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
        // Target may be a mapped API host
        // (api.new) — normalizeMirror rightly
        // rejects that as a SITE, but a confirmed
        // host mapping must still rewrite (Patch
        // 4). Image/placeholder/private targets
        // never rewrite.
        val m = normalizeRewriteTarget(mirror)
            ?: return url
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

    /** Rewrite target: site OR mapped api/backend
     *  host; never image/placeholder/private.
     *  Pure. */
    fun normalizeRewriteTarget(raw: String?): String? {
        var input = raw?.trim().orEmpty()
        if (input.isEmpty()) return null
        if (input.any { it.isWhitespace() }) return null
        if ('?' in input || '#' in input) return null
        if (!input.contains("://")) input = "https://$input"
        val uri = runCatching { URI(input) }.getOrNull()
            ?: return null
        if (!uri.scheme.equals("https", true)) return null
        if (uri.userInfo != null) return null
        val host = uri.host?.lowercase()?.trimEnd('.')
            ?: return null
        if (!isValidHost(host)) return null
        if (UnlockHostMarker
                .isPrivateOrLoopbackHost(host)
        ) {
            return null
        }
        if (isPlaceholderPath(uri.path)) return null
        val first = host.substringBefore('.')
        if (first in setOf(
                "cdn", "img", "images", "static",
                "video", "embed", "thumb", "poster"
            )
        ) {
            return null
        }
        val port = uri.port
        val portPart = if (port == -1 || port == 443) {
            ""
        } else {
            ":$port"
        }
        val path = (uri.path ?: "").trimEnd('/')
        return "https://$host$portPart$path"
    }

    fun sameSiteHost(a: String, b: String): Boolean {
        val x = a.lowercase().removePrefix("www.")
        val y = b.lowercase().removePrefix("www.")
        return x == y
    }

    /** Force-network token key: www/bare twins share
     *  one token (re-review P2 — Unlock earned on
     *  www.old never bypassed the cache for old). */
    fun forceNetworkHostKey(host: String): String =
        host.trim().lowercase().trimEnd('.')
            .removePrefix("www.")

    /** Is this preference key/title the source's own
     *  domain setting? Conservative: key or title must
     *  name domain/base-url/mirror/site-url. Pure. */
    fun isDomainPreference(key: String?, title: String?): Boolean {
        // Server/quality/image prefs never count,
        // whatever else their key contains (Patch 4;
        // the panel scores candidates with values).
        val rawKey = key.orEmpty().lowercase()
        val rawTitle = title.orEmpty().lowercase()
        if (nonDomainPrefWords.any {
                it in rawKey || it in rawTitle
            }
        ) {
            return false
        }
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

    fun mirrorFor(context: Context, sourceId: Long): String? {
        // Active copy's profile first; the legacy
        // mirror key only while unambiguous.
        profileFor(context, sourceId).mainBase
            ?.let { return it }
        if (!legacyApplies(sourceId)) return null
        return prefs(context)
            .getString("mirror_$sourceId", null)
            ?.let { normalizeMirror(it) }
    }

    fun originalFor(context: Context, sourceId: Long): String? {
        profileFor(context, sourceId).rewriteFromBase
            ?.let { return it }
        if (!legacyApplies(sourceId)) return null
        return validatedSiteBase(
            prefs(context)
                .getString("original_$sourceId", null)
        )
    }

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
            val validOriginal =
                validatedSiteBase(originalBase)
            if (validOriginal != null) {
                editor.putString(
                    "original_$sourceId", validOriginal
                )
            } else {
                // Native road: record only, no rewrite.
                editor.remove("original_$sourceId")
            }
        }
        editor.apply()
        // Patch 3: the same save lands under the
        // active copy's identity; with twins present
        // the legacy keys above are removed again so
        // neither copy inherits through them.
        val key = keyForId(sourceId)
        if (!key.startsWith("id:")) {
            val identityEditor = prefs(context).edit()
            if (normalized == null) {
                identityEditor.remove(identityProfileKey(key))
            } else {
                identityEditor.putString(
                    identityProfileKey(key),
                    encodeProfile(
                        Profile(
                            declaredBase = validatedSiteBase(
                                originalBase
                            ),
                            mainBase = normalized,
                            mode = Mode.MAIN
                        )
                    )
                )
            }
            if (!legacyApplies(sourceId)) {
                identityEditor
                    .remove("profile_$sourceId")
                    .remove("mirror_$sourceId")
                    .remove("original_$sourceId")
            }
            identityEditor.apply()
        }
        reload(context)
    }

    /** Rebuild the host->mirror registry from storage.
     *  Called at startup and after every save/reset.
     *  Global (unscoped) road rules, reviewer fix:
     *  only a MAIN/CLONE replacement rewrites here —
     *  a mirror is a fallback, never a silent global
     *  replacement; and when two sources declare the
     *  SAME host with different mains, the global road
     *  rewrites NEITHER (a request on this road carries
     *  no source identity, so guessing would send one
     *  source's traffic to another's domain). Their
     *  scoped clients still rewrite per source. Legacy
     *  mirror_/original_ keys count only for a source
     *  with no profile, under the same collision rule. */
    /** Pure stored-map -> profiles, legacy included
     *  (re-review P1): a pre-333 mirror_/original_
     *  pair with no profile_ key becomes a MAIN
     *  profile in the live map at reload, so the
     *  FIRST scoped catalog request after restart
     *  rewrites — before, only profile_ keys loaded,
     *  the scoped chain had cleared the global
     *  interceptor, and the legacy mirror was inert
     *  until Source settings happened to open. */
    fun profilesFromStored(
        all: Map<String, *>
    ): Map<Long, Profile> {
        val out = HashMap<Long, Profile>()
        for ((key, value) in all) {
            if (!key.startsWith("profile_")) continue
            val id = key.removePrefix("profile_")
                .toLongOrNull() ?: continue
            decodeProfile(value as? String)?.let {
                out[id] = it
            }
        }
        for ((key, value) in all) {
            if (!key.startsWith("mirror_")) continue
            val id = key.removePrefix("mirror_")
                .toLongOrNull() ?: continue
            if (out.containsKey(id)) continue
            val mirror = normalizeMirror(value as? String)
                ?: continue
            out[id] = Profile(
                declaredBase = all["original_$id"]
                    as? String,
                mainBase = mirror, mode = Mode.MAIN
            )
        }
        return out
    }

    /** Identity-keyed profiles from storage (Patch
     *  3): profile2_ keys by identity, legacy
     *  profile_/mirror_ keys under "id:<id>". Pure. */
    fun identityProfilesFromStored(
        all: Map<String, *>
    ): Map<String, Profile> {
        val out = HashMap<String, Profile>()
        for ((key, value) in all) {
            val identity = identityFromProfileKey(key)
                ?: continue
            decodeProfile(value as? String)?.let {
                out[identity] = it
            }
        }
        for ((id, profile) in profilesFromStored(all)) {
            out.putIfAbsent("id:$id", profile)
        }
        return out
    }

    /** Global rewrite table from live profiles.
     *  Only ACTIVE identities claim a host once the
     *  registry knows the copies (an inactive twin's
     *  domain must never move the active copy's
     *  traffic on the identity-less global road);
     *  legacy id profiles claim only while
     *  unambiguous. Same-host differing mains claim
     *  neither (existing collision rule). */
    internal fun computeRewrites(
        profiles: Map<String, Profile>
    ): Map<String, Pair<String, String>> {
        val registered = LoadedExtensions.allRegistered()
        val activeIdentities = registered
            .filter { it.active }.map { it.identity }
            .toSet()
        val claims =
            HashMap<String, MutableSet<Pair<String, String>>>()
        fun claim(original: String?, main: String?) {
            val host = hostOf(original) ?: return
            val m = normalizeMirror(main) ?: return
            if (original.isNullOrBlank()) return
            claims.getOrPut(host.removePrefix("www.")) {
                mutableSetOf()
            }.add(original to m)
        }
        for ((key, profile) in profiles) {
            val claimsHost = when {
                key.startsWith("id:") -> {
                    val id = key.removePrefix("id:")
                        .toLongOrNull()
                    id == null || legacyApplies(id)
                }
                registered.isEmpty() -> true
                else -> activeIdentities.any {
                    identityKeysMatch(it, key)
                }
            }
            if (claimsHost) {
                val mainTarget = profile.mainBase
                    ?: profile.mirrors.firstOrNull()?.takeIf {
                        val fromHost = hostOf(profile.rewriteFromBase)
                            ?.removePrefix("www.")
                        fromHost != null && fromHost in profile.removedHosts.map { r ->
                            r.lowercase().removePrefix("www.")
                        }
                    }
                claim(profile.rewriteFromBase, mainTarget)
                for ((oldMapped, newMapped) in profile.hostMappings) {
                    val o = oldMapped.lowercase().trimEnd('.')
                    val n = normalizeRewriteTarget(newMapped) ?: continue
                    val oBare = o.removePrefix("www.")
                    if (oBare.isBlank()) continue
                    claims.getOrPut(oBare) { mutableSetOf() }
                        .add("https://$oBare" to n)
                }
            }
        }
        val next = HashMap<String, Pair<String, String>>()
        for ((host, entries) in claims) {
            if (entries.map { it.second }
                    .distinct().size != 1
            ) {
                continue
            }
            val entry = entries.first()
            next[host] = entry
            next["www.$host"] = entry
        }
        return next
    }

    /** Recompute the global rewrite table after a
     *  twin switch / registration change. */
    fun refreshGlobalRewrites() {
        synchronized(liveLock) {
            live = live.copy(
                rewrites = computeRewrites(live.profiles)
            )
        }
    }

    fun reload(context: Context) {
        appContext = context.applicationContext
        val all = prefs(context).all
        val nextProfiles = identityProfilesFromStored(all)
        val next = computeRewrites(nextProfiles)
        // One atomic swap of profiles+rewrites.
        synchronized(liveLock) {
            live = LiveState(nextProfiles, next)
        }
    }

    /** Interceptor road: rewrite one request URL when its
     *  host has a saved mirror. No mirror = untouched. */
    fun rewriteRequestUrl(url: String): String {
        // Signed/token URLs are never rewritten on ANY
        // road, /api/ included (reviewer fix).
        if (looksSigned(url)) return url
        val table = rewrites
        if (table.isEmpty()) return url
        val host = hostOf(url) ?: return url
        val (original, mirror) = table[host] ?: return url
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
        val previousEncoded: String? = null,
        /** Website host observed from catalog/Test
         *  when the declared base is a placeholder
         *  or unstated (Patch 4). Identity-keyed
         *  with the profile; never a CDN/API host. */
        val observedBase: String? = null
    ) {
        /** Main/clone replaces; a mirror alone is a
         *  FALLBACK (declared tried first, mirror on
         *  failure — see rewriteCandidatesForSource),
         *  never a silent replacement. Declared and
         *  observed are validated: a placeholder
         *  baseUrl is never effective (Patch 4). */
        val effectiveBase: String?
            get() = validatedSiteBase(mainBase)
                ?: validatedSiteBase(declaredBase)
                ?: mirrors.firstOrNull()
                ?: validatedSiteBase(observedBase)

        /** Rewrite-from base: validated declared,
         *  else observed website. Pure. */
        val rewriteFromBase: String?
            get() = validatedSiteBase(declaredBase)
                ?: validatedSiteBase(observedBase)
    }

    // Pure encode/decode (no org.json: JVM-testable).
    // V2 length-prefixed fields ("P2" + "<len>:<value>"
    // per field): previousEncoded is itself an encoded
    // profile, so any separator-joined form corrupts
    // the clone snapshot nested inside it (reviewer
    // P0 — Restore fell through to clearProfile and
    // destroyed the prior setup). Length prefixes make
    // nesting exact at any depth. Legacy separator
    // form still decodes (its snapshot was already
    // lost when written; nothing more is lost).
    fun encodeProfile(p: Profile): String {
        val fields = listOf(
            p.declaredBase.orEmpty(), p.mainBase.orEmpty(),
            p.mirrors.joinToString("\u0002"),
            p.removedHosts.joinToString("\u0002"),
            p.hostMappings.entries.joinToString("\u0003") {
                "${it.key}=${it.value}"
            },
            p.mode.name, p.nativeKey.orEmpty(),
            p.nativeBefore.orEmpty(),
            p.previousEncoded.orEmpty(),
            p.observedBase.orEmpty()
        )
        return buildString {
            append("P2")
            for (f in fields) {
                append(f.length).append(':').append(f)
            }
        }
    }

    private fun decodeFields(raw: String): List<String>? {
        if (!raw.startsWith("P2")) {
            return raw.split("\u0001")
        }
        val out = mutableListOf<String>()
        var i = 2
        while (i < raw.length) {
            val colon = raw.indexOf(':', i)
            if (colon < 0) return null
            val len = raw.substring(i, colon)
                .toIntOrNull() ?: return null
            if (len < 0 || colon + 1 + len > raw.length) {
                return null
            }
            out += raw.substring(colon + 1, colon + 1 + len)
            i = colon + 1 + len
        }
        return out
    }

    fun decodeProfile(raw: String?): Profile? {
        if (raw.isNullOrBlank()) return null
        val f = decodeFields(raw) ?: return null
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
            // A saved placeholder declared base is
            // cleaned on decode (Patch 4): it was
            // never the site.
            declaredBase = validatedSiteBase(
                f[0].ifBlank { null }
            ),
            mainBase = f[1].ifBlank { null }
                ?.let { normalizeMirror(it) },
            mirrors = listAt(2)
                .mapNotNull { normalizeMirror(it) }
                .distinct().take(5),
            removedHosts = listAt(3)
                .map { it.lowercase() }.toSet(),
            hostMappings = mappings.filter {
                isValidHost(it.key.lowercase()) &&
                    isValidHost(it.value.lowercase()) &&
                    !UnlockHostMarker
                        .isPrivateOrLoopbackHost(
                            it.value.lowercase()
                        )
            }.mapKeys { it.key.lowercase() }
                .mapValues { it.value.lowercase() },
            mode = runCatching {
                Mode.valueOf(f[5])
            }.getOrDefault(Mode.DEFAULT),
            nativeKey = f.getOrNull(6)?.ifBlank { null },
            nativeBefore = f.getOrNull(7)?.ifBlank { null },
            previousEncoded = f.getOrNull(8)
                ?.ifBlank { null },
            observedBase = validatedSiteBase(
                f.getOrNull(9)?.ifBlank { null }
            )
        )
    }

    // Staged-Test profiles keyed by identity too:
    // a Test on the active copy never rewrites the
    // twin (which makes no requests while inactive).
    private val testProfiles =
        ConcurrentHashMap<String, Profile>()
    @Volatile
    private var appContext: Context? = null

    fun profileFor(
        context: Context, sourceId: Long
    ): Profile {
        val key = keyForId(sourceId)
        profiles[key]?.let { return it }
        if (!key.startsWith("id:")) {
            val stored = decodeProfile(
                prefs(context).getString(
                    identityProfileKey(key), null
                )
            )
            if (stored != null) {
                putLiveProfile(key, stored)
                return stored
            }
            // No identity profile yet. A legacy
            // id-keyed profile migrates to this copy
            // ONLY while the id is unambiguous; with
            // twins present it stays parked and this
            // copy starts from its own declared base.
            if (!legacyApplies(sourceId)) {
                return Profile()
            }
        }
        val stored = decodeProfile(
            prefs(context)
                .getString("profile_$sourceId", null)
        )
        if (stored != null) {
            putLiveProfile(key, stored)
            return stored
        }
        // Legacy one-mirror migration: it was main
        // replacement behaviour, labelled as such.
        val legacy = prefs(context)
            .getString("mirror_$sourceId", null)
            ?.let { normalizeMirror(it) }
        val original = validatedSiteBase(
            prefs(context)
                .getString("original_$sourceId", null)
        )
        return if (legacy != null) {
            Profile(
                declaredBase = original,
                mainBase = legacy, mode = Mode.MAIN
            ).also { putLiveProfile(key, it) }
        } else {
            Profile(declaredBase = original)
        }
    }

    /** Claim a legacy id-keyed profile for the copy
     *  that was active when its twin installed, and
     *  remove the legacy keys so neither copy can
     *  inherit through them afterwards. */
    fun claimLegacyForIdentity(
        context: Context,
        sourceId: Long,
        identity: String
    ) {
        val legacy = profiles["id:$sourceId"]
            ?: decodeProfile(
                prefs(context)
                    .getString("profile_$sourceId", null)
            )
            ?: prefs(context)
                .getString("mirror_$sourceId", null)
                ?.let { normalizeMirror(it) }
                ?.let { mirror ->
                    Profile(
                        declaredBase = prefs(context)
                            .getString(
                                "original_$sourceId", null
                            ),
                        mainBase = mirror,
                        mode = Mode.MAIN
                    )
                }
        val editor = prefs(context).edit()
            .remove("profile_$sourceId")
            .remove("mirror_$sourceId")
            .remove("original_$sourceId")
        if (legacy != null &&
            profiles[identity] == null &&
            prefs(context).getString(
                identityProfileKey(identity), null
            ) == null
        ) {
            editor.putString(
                identityProfileKey(identity),
                encodeProfile(legacy)
            )
            putLiveProfile(identity, legacy)
        }
        editor.apply()
        removeLiveProfile("id:$sourceId")
        refreshGlobalRewrites()
    }

    fun saveProfile(
        context: Context, sourceId: Long, profile: Profile
    ) {
        val key = keyForId(sourceId)
        val editor = prefs(context).edit()
        if (key.startsWith("id:")) {
            editor.putString(
                "profile_$sourceId", encodeProfile(profile)
            )
        } else {
            editor.putString(
                identityProfileKey(key),
                encodeProfile(profile)
            )
            // With twins present the legacy keys must
            // not carry this copy's domain to the
            // other copy: remove, never write.
            if (!legacyApplies(sourceId)) {
                editor.remove("profile_$sourceId")
                    .remove("mirror_$sourceId")
                    .remove("original_$sourceId")
                editor.apply()
                putLiveProfile(key, profile)
                reload(context)
                return
            }
            editor.putString(
                "profile_$sourceId", encodeProfile(profile)
            )
        }
        // Legacy keys kept in step for older roads
        // (unambiguous id only): MAIN only — writing
        // a fallback mirror here made the global road
        // silently replace the declared domain.
        val effective = profile.mainBase
        if (effective == null) {
            editor.remove("mirror_$sourceId")
        } else {
            editor.putString("mirror_$sourceId", effective)
        }
        val rewriteFrom = profile.rewriteFromBase
        if (rewriteFrom == null) {
            editor.remove("original_$sourceId")
        } else {
            editor.putString(
                "original_$sourceId", rewriteFrom
            )
        }
        editor.apply()
        putLiveProfile(key, profile)
        reload(context)
    }

    fun clearProfile(context: Context, sourceId: Long) {
        val key = keyForId(sourceId)
        val editor = prefs(context).edit()
        if (!key.startsWith("id:")) {
            editor.remove(identityProfileKey(key))
        }
        // Clearing the active copy also drops legacy
        // keys: a parked legacy profile must never
        // resurrect onto either twin.
        editor.remove("profile_$sourceId")
            .remove("mirror_$sourceId")
            .remove("original_$sourceId")
            .apply()
        removeLiveProfile(key)
        removeLiveProfile("id:$sourceId")
        reload(context)
    }

    /** Forget ONE copy's domain profile (uninstall).
     *  The twin's profile is untouched. */
    fun removeIdentityProfile(
        context: Context,
        identity: String,
        sourceId: Long
    ) {
        val editor = prefs(context).edit()
            .remove(identityProfileKey(identity))
        val active = LoadedExtensions
            .activeIdentityForId(sourceId)
        if (active == null ||
            identityKeysMatch(active, identity) ||
            !legacyApplies(sourceId)
        ) {
            editor.remove("profile_$sourceId")
                .remove("mirror_$sourceId")
                .remove("original_$sourceId")
            removeLiveProfile("id:$sourceId")
        }
        editor.apply()
        removeLiveProfile(identity)
        reload(context)
    }

    /** Effective base everywhere host-controlled.
     *  Main/clone wins; mirror alone does NOT replace
     *  the declared/observed base (fallback semantics). */
    fun effectiveBase(
        sourceId: Long, declaredBase: String?
    ): String? {
        val p = activeTestProfile(sourceId)
            ?: liveProfileForId(sourceId)
            ?: appContext?.let {
                runCatching { profileFor(it, sourceId) }
                    .getOrNull()
            }
        // Validated everywhere (Patch 4): a
        // placeholder declared base never becomes
        // the effective Open/Unlock site.
        return validatedSiteBase(p?.mainBase)
            ?: validatedSiteBase(declaredBase)
            ?: validatedSiteBase(p?.declaredBase)
            ?: p?.mirrors?.firstOrNull()
            ?: validatedSiteBase(p?.observedBase)
    }

    // Test profile: bounded to the audit window with a
    // hard expiry, so a crashed/abandoned Test can
    // never keep rewriting this source. Honest limit:
    // during the bounded Test itself, a concurrent
    // resolve for the SAME source rides the typed
    // domain too — requests carry no test identity an
    // interceptor could separate by.
    private val testExpiry =
        ConcurrentHashMap<String, Long>()

    /** Longer than the whole staged-Test budget
     *  (site 15s + catalog 45s + episodes 45s +
     *  servers 60s + Seanime video 60s = 225s;
     *  re-review P2: 180s expired mid-Test and the
     *  later stages silently ran on the saved
     *  domain). Stages also extend it while running. */
    const val TEST_PROFILE_TTL_MS = 420_000L

    fun setTestProfile(sourceId: Long, profile: Profile?) {
        val key = keyForId(sourceId)
        if (profile == null) {
            testProfiles.remove(key)
            testExpiry.remove(key)
        } else {
            testProfiles[key] = profile
            testExpiry[key] =
                System.currentTimeMillis() +
                    TEST_PROFILE_TTL_MS
        }
    }

    /** Keep a running Test's profile alive between
     *  stages; no-op when no Test is running. */
    fun extendTestProfile(sourceId: Long) {
        val key = keyForId(sourceId)
        if (testProfiles.containsKey(key)) {
            testExpiry[key] =
                System.currentTimeMillis() +
                    TEST_PROFILE_TTL_MS
        }
    }

    /** True when this source has a domain profile that
     *  can actually move/block a request (main, mirror,
     *  removed host, confirmed mapping, or a staged
     *  Test). The scoped client's fast path (1.22.54)
     *  is a true no-op only when this is false; a
     *  declared-only profile moves nothing. */
    fun hasActiveProfile(sourceId: Long): Boolean {
        if (activeTestProfile(sourceId) != null) {
            return true
        }
        val p = liveProfileForId(sourceId) ?: return false
        return p.mainBase != null ||
            p.mirrors.isNotEmpty() ||
            p.removedHosts.isNotEmpty() ||
            p.hostMappings.isNotEmpty()
    }

    fun activeTestProfile(sourceId: Long): Profile? {
        val key = keyForId(sourceId)
        val p = testProfiles[key] ?: return null
        val expiry = testExpiry[key] ?: 0L
        if (System.currentTimeMillis() > expiry ||
            !audit.containsKey(key)
        ) {
            testProfiles.remove(key)
            testExpiry.remove(key)
            return null
        }
        return p
    }

    /** Running staged Test observes the real old base
     *  mid-stage (final review P1): fill the TEST
     *  profile's blank declaredBase at once, so later
     *  stages rewrite old->new and the verdict can
     *  judge still-old against the observed host.
     *  No-op outside a Test or when already stated. */
    fun updateTestDeclaredBaseIfBlank(
        sourceId: Long, base: String?
    ) {
        // Validated (Patch 4): a placeholder/CDN
        // base observed mid-Test is not the old site.
        val valid = validatedSiteBase(base) ?: return
        val test = activeTestProfile(sourceId) ?: return
        if (!test.declaredBase.isNullOrBlank()) return
        val host = hostOf(valid)
            ?.removePrefix("www.") ?: return
        // Defence (row 339 re-review): a observed host
        // equal to the typed new host is NEVER the old
        // domain — it is the effective test mainBase
        // read back (Seanime baseUrl) or a result URL
        // already rewritten onto the new domain.
        // Accepting it made oldHost == newHost, so
        // still-old could never flag and the verdict
        // went false-green. Refuse: old stays unknown
        // and the verdict cap applies.
        val mainHost = hostOf(test.mainBase)
            ?.removePrefix("www.")
        if (host == mainHost) return
        setTestProfile(
            sourceId, test.copy(
                declaredBase = valid,
                observedBase = test.observedBase ?: valid
            )
        )
    }

    /** A source that observes its real base late
     *  (Seanime observedBaseUrl) fills a blank saved
     *  declaredBase, so a profile saved while blank
     *  starts rewriting instead of staying inert.
     *  The running Test profile is filled first and
     *  unconditionally (final review P1): the saved
     *  profile may be empty, but the Test verdict
     *  must still know the old host it called. */
    fun updateDeclaredBaseIfBlank(
        context: Context, sourceId: Long, base: String
    ) {
        val valid = validatedSiteBase(base) ?: return
        updateTestDeclaredBaseIfBlank(sourceId, valid)
        val p = profileFor(context, sourceId)
        if (!p.declaredBase.isNullOrBlank()) return
        if (p.mainBase == null && p.mirrors.isEmpty() &&
            p.hostMappings.isEmpty()
        ) {
            // Still observe the website host for Now
            // (Patch 4), even with no domain change
            // saved yet.
            observeWebsiteBase(context, sourceId, valid)
            return
        }
        // Same defence for the saved profile: a base
        // observed on the saved main domain itself is
        // not the old domain; filling declaredBase
        // with it would poison later Tests the same
        // way (oldHost == newHost false green).
        val host = hostOf(valid)
            ?.removePrefix("www.") ?: return
        if (host == hostOf(p.mainBase)
                ?.removePrefix("www.")
        ) {
            return
        }
        saveProfile(
            context, sourceId, p.copy(
                declaredBase = valid,
                observedBase = p.observedBase ?: valid
            )
        )
    }

    // Observed website hosts already persisted this
    // process, per identity: catalog observing is a
    // no-op after the first save (Patch 1 fast path
    // stays fast; no prefs write per catalog page).
    private val observedCache =
        ConcurrentHashMap<String, String>()

    /** Persist a observed website host on this
     *  copy's identity profile (Patch 4). Never
     *  the saved main/mirror host (that is the new
     *  domain read back, not the old site), never
     *  a CDN/API/placeholder host. */
    fun observeWebsiteBase(
        context: Context, sourceId: Long, base: String?
    ) {
        val valid = validatedSiteBase(base) ?: return
        val host = hostOf(valid)
            ?.removePrefix("www.") ?: return
        val key = keyForId(sourceId)
        if (observedCache[key] == host) return
        val p = profileFor(context, sourceId)
        val effective = effectiveHosts(
            p.mainBase, p.mirrors
        )
        if (host in effective) return
        if (hostOf(p.observedBase)
                ?.removePrefix("www.") == host
        ) {
            observedCache[key] = host
            return
        }
        observedCache[key] = host
        saveProfile(
            context, sourceId,
            p.copy(observedBase = valid)
        )
    }

    /** Catalog observing entry (Patch 4): majority
     *  website host of result URLs, identity-keyed.
     *  Uses the app context captured at reload;
     *  no-op before that. */
    fun observeWebsiteFromCatalog(
        sourceId: Long, urls: List<String>
    ) {
        val context = appContext ?: return
        val observed = observedWebsiteFromUrls(urls)
            ?: return
        runCatching {
            observeWebsiteBase(context, sourceId, observed)
        }
    }

    // Host audit for staged Test: hosts actually called,
    // host only, never query/token.
    private val audit =
        ConcurrentHashMap<String, MutableSet<String>>()

    fun beginAudit(sourceId: Long) {
        // BOTH buckets (re-review P1): the scoped road
        // records under [sourceId], the global shared/
        // cloudflare/network.client road has no source
        // identity and records under 0L. Creating only
        // the scoped bucket made every global-road call
        // vanish, so a source still calling its old
        // domain through network.client tested green.
        audit[keyForId(sourceId)] =
            java.util.Collections.newSetFromMap(
                ConcurrentHashMap<String, Boolean>()
            )
        audit["id:0"] =
            java.util.Collections.newSetFromMap(
                ConcurrentHashMap<String, Boolean>()
            )
        redirectRemoved.remove(keyForId(sourceId))
        redirectRemoved.remove("id:0")
    }

    fun recordAuditHost(sourceId: Long, host: String?) {
        val h = host?.lowercase()?.trimEnd('.')
            ?.takeIf { it.isNotBlank() } ?: return
        audit[keyForId(sourceId)]?.add(h)
        audit["id:0"]?.add(h)
    }

    fun auditHosts(sourceId: Long): Set<String> =
        (audit[keyForId(sourceId)].orEmpty() +
            audit["id:0"].orEmpty()).toSet()

    fun endAudit(sourceId: Long) {
        audit.remove(keyForId(sourceId))
        audit.remove("id:0")
    }

    private val redirectRemoved =
        ConcurrentHashMap<String, MutableSet<String>>()

    fun noteRedirectToRemoved(
        sourceId: Long, host: String
    ) {
        redirectRemoved.getOrPut(keyForId(sourceId)) {
            java.util.Collections.newSetFromMap(
                ConcurrentHashMap<String, Boolean>()
            )
        }.add(host.lowercase())
    }

    fun redirectsToRemoved(sourceId: Long): Set<String> =
        (redirectRemoved[keyForId(sourceId)].orEmpty() +
            redirectRemoved["id:0"].orEmpty()).toSet()

    fun clearRedirectNotes(sourceId: Long) {
        redirectRemoved.remove(keyForId(sourceId))
        redirectRemoved.remove("id:0")
    }

    /** Global-road redirect judgement (re-review P1):
     *  the shared/cloudflare/network.client interceptor
     *  carries no source identity, so during a staged
     *  Test judge the final hop against every active
     *  test profile (in practice one) and note it
     *  against that source and the global bucket.
     *  Outside a Test this is a no-op. */
    fun noteGlobalRedirectIfOld(
        finalHost: String?, hadRedirect: Boolean
    ) {
        if (!hadRedirect || finalHost.isNullOrBlank()) {
            return
        }
        for ((key, profile) in testProfiles) {
            val id = LoadedExtensions.allRegistered()
                .firstOrNull {
                    identityKeysMatch(it.identity, key)
                }?.source?.id
                ?: key.removePrefix("id:")
                    .toLongOrNull()
                ?: continue
            if (activeTestProfile(id) == null) continue
            if (isRedirectToOld(
                    finalHost,
                    hostOf(profile.rewriteFromBase),
                    profile.removedHosts,
                    hostOf(profile.mainBase)
                )
            ) {
                noteRedirectToRemoved(id, finalHost)
                noteRedirectToRemoved(0L, finalHost)
            }
        }
    }

    /** Signed/token URLs are never rewritten (CDN/video/
     *  subtitle/image roads keep their exact address),
     *  on any road, /api/ included. Query-key shapes
     *  plus path-token shapes (segment named token/sig/
     *  exp/h/md5, a 32-hex md5 segment, a long opaque
     *  segment beside a media extension). Pure. */
    fun looksSigned(url: String): Boolean {
        val noFragment = url.substringBefore('#')
        val q = noFragment.substringAfter('?', "")
            .lowercase()
        if (q.isNotBlank()) {
            val pairs = q.split('&').map {
                it.substringBefore('=').trim() to
                    it.substringAfter('=', "")
            }
            val signedKeys = setOf(
                "sig", "signature", "token", "expires",
                "exp", "auth", "policy", "x-amz-signature",
                "x-amz-credential", "x-amz-expires",
                "x-goog-signature", "x-goog-credential",
                "md5", "hash", "ttl", "validto",
                "access_token", "api_key", "apikey",
                "key-pair-id", "expiresat"
            )
            if (pairs.any { it.first in signedKeys }) {
                return true
            }
            // e/st/h are ordinary API parameters too
            // (episode/status/height — re-review P2:
            // treating every one as signed stopped
            // ordinary API URLs rewriting). They count
            // as signed only with a token-shaped value:
            // a long opaque string, or (e/st) an epoch
            // expiry of 9+ digits.
            if (pairs.any { (key, value) ->
                    key in setOf("e", "st", "h") &&
                        isTokenShapedValue(key, value)
                }
            ) {
                return true
            }
            if (q.contains("x-amz-") ||
                q.contains("x-goog-")
            ) {
                return true
            }
        }
        val path = noFragment.substringBefore('?')
            .substringAfter("://", noFragment)
            .substringAfter('/', "")
            .lowercase()
        if (path.isBlank()) return false
        val segments = path.split('/').filter {
            it.isNotBlank()
        }
        for ((i, seg) in segments.withIndex()) {
            if (seg in setOf(
                    "token", "sig", "signature", "exp",
                    "expires", "md5", "auth"
                ) && i < segments.lastIndex
            ) {
                return true
            }
            // md5-shaped path segment.
            if (seg.matches(Regex("[0-9a-f]{32}"))) {
                return true
            }
            // name=<opaque> path token (h=…, exp=…);
            // e/st/h narrowed the same way as query.
            val eq = seg.indexOf('=')
            if (eq > 0) {
                val name = seg.substring(0, eq)
                val value = seg.substring(eq + 1)
                if (name in setOf(
                        "exp", "md5", "token", "sig",
                        "hash"
                    ) || (name in setOf("h", "st", "e") &&
                        isTokenShapedValue(name, value))
                ) {
                    return true
                }
            }
        }
        return false
    }

    /** Token-shaped value for the ambiguous e/st/h
     *  keys: 16+ opaque chars, or an epoch expiry
     *  (9+ digits) for e/st. Short/plain values
     *  (e=1, st=ok, h=720) are ordinary API data. */
    private fun isTokenShapedValue(
        key: String, value: String
    ): Boolean {
        val v = value.trim()
        if (v.length >= 16 &&
            v.all { it.isLetterOrDigit() || it in "-_." }
        ) {
            return true
        }
        return key in setOf("e", "st") &&
            v.length >= 9 && v.all { it.isDigit() }
    }

    /** Challenged-URL recording decision, shared by
     *  every client road (scoped, cloudflare, shared,
     *  Seanime fetch): GET only, proven cf-mitigated
     *  challenge only, never 429. Pure. */
    fun shouldRecordChallenged(
        method: String, code: Int, cfMitigated: String?
    ): Boolean =
        // Any method (Unlock fix): pack/API sources
        // browse by POST GraphQL / API hosts — a GET-
        // only record meant Unlock never learned the
        // exact failing page and opened the homepage,
        // where no check stands and no true pass is
        // possible. The recorded URL is the exact
        // request that was challenged; opening /
        // replaying it as GET proves that host's
        // clearance. 429 still never records.
        code != 429 &&
            cfMitigated?.contains(
                "challenge", ignoreCase = true
            ) == true

    /** Redirect-to-old judgement (reviewer P0): the
     *  FINAL hop host decides, not an intermediate.
     *  True when the final host is the old declared
     *  host (www twin included) or a removed host,
     *  and it is not the typed new host itself. Pure. */
    fun isRedirectToOld(
        finalHost: String?,
        oldHost: String?,
        removedHosts: Set<String>,
        newHost: String?
    ): Boolean {
        val fin = finalHost?.lowercase()
            ?.removePrefix("www.") ?: return false
        val new = newHost?.lowercase()
            ?.removePrefix("www.")
        if (fin == new) return false
        val old = oldHost?.lowercase()
            ?.removePrefix("www.")
        if (old != null && fin == old) return true
        return removedHosts.any {
            it.lowercase().removePrefix("www.") == fin
        }
    }

    /** Is [host] a removed old host for this source
     *  with no rewrite covering it? Then the scoped
     *  road blocks it plainly instead of silently
     *  calling the removed domain. */
    fun isBlockedRemovedHost(
        sourceId: Long, host: String
    ): Boolean {
        val p = activeTestProfile(sourceId)
            ?: liveProfileForId(sourceId) ?: return false
        val h = host.lowercase().removePrefix("www.")
        if (h !in p.removedHosts.map {
                it.lowercase().removePrefix("www.")
            }
        ) {
            return false
        }
        // Covered when a main/clone rewrites the
        // declared host, or a confirmed mapping moves
        // this exact host.
        if (h in p.hostMappings.keys.map {
                it.lowercase().removePrefix("www.")
            }
        ) {
            return false
        }
        val declaredHost = hostOf(p.rewriteFromBase)
            ?.removePrefix("www.")
        return !(p.mainBase != null && h == declaredHost)
    }

    /** Ordered candidate URLs for one scoped request:
     *  main/clone first then mirrors as fallbacks; a
     *  mirror alone keeps the declared URL first and
     *  mirrors as fallbacks on network failure. Signed
     *  URLs and unmapped third-party hosts: themselves
     *  only. Confirmed host mappings: mapped only. */
    fun rewriteCandidatesForSource(
        sourceId: Long, url: String
    ): List<String> {
        val p = activeTestProfile(sourceId)
            ?: liveProfileForId(sourceId)
            ?: return listOf(url)
        return candidatesForProfile(p, url)
    }

    /** Pure candidate road for one profile (split out
     *  so contract tests can prove it without storage).
     *  Removed-host rule (re-review P1): a removed
     *  declared host is NEVER a candidate as-is —
     *  mirror-only + Remove old means mirrors only,
     *  exactly what the UI promises. A removed
     *  non-declared host (api.old) with no confirmed
     *  mapping stays a single untouched candidate so
     *  the scoped road blocks it plainly instead of
     *  calling it. */
    fun candidatesForProfile(
        p: Profile, url: String
    ): List<String> {
        if (looksSigned(url)) return listOf(url)
        val host = hostOf(url) ?: return listOf(url)
        val mapped = p.hostMappings[host]
            ?: p.hostMappings[host.removePrefix("www.")]
        if (mapped != null) {
            return listOf(
                rewriteUrl(
                    url, "https://$host", "https://$mapped"
                )
            )
        }
        // Placeholder declared: rewrite from the
        // observed website host instead (Patch 4).
        val declared = p.rewriteFromBase
            ?: return listOf(url)
        val declaredHost = hostOf(declared)
            ?: return listOf(url)
        val removed = p.removedHosts.map {
            it.lowercase().removePrefix("www.")
        }.toSet()
        val hostBare = host.removePrefix("www.")
        if (!sameSiteHost(host, declaredHost)) {
            // Third-party host: untouched. Removed
            // api.old with no mapping: single candidate,
            // blocked plainly by the scoped road.
            return listOf(url)
        }
        val declaredRemoved =
            declaredHost.removePrefix("www.") in removed ||
                hostBare in removed
        val out = mutableListOf<String>()
        if (p.mainBase != null) {
            out += rewriteUrl(url, declared, p.mainBase)
            for (mirror in p.mirrors) {
                out += rewriteUrl(url, declared, mirror)
            }
        } else if (p.mirrors.isNotEmpty()) {
            if (!declaredRemoved) {
                // Mirror semantics: declared first,
                // mirror only when declared fails.
                out += url
            }
            // Removed declared: mirrors ONLY — the old
            // host is never tried as-is.
            for (mirror in p.mirrors) {
                out += rewriteUrl(url, declared, mirror)
            }
        } else {
            out += url
        }
        return out.distinct()
    }

    /** Source-scoped rewrite (first candidate): only
     *  THIS source's profile moves its declared host +
     *  user-confirmed host mappings. Same-host sources
     *  cannot collide here. */
    fun rewriteForSource(sourceId: Long, url: String): String =
        rewriteCandidatesForSource(sourceId, url).first()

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
        val oldHost = hostOf(
            validatedSiteBase(declaredBase)
        )?.removePrefix("www.") ?: return emptyMap()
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

    /** Re-derivation choice for a staged Test whose
     *  old base was blank at start (row 339
     *  re-review P1). SeanimeSource IS an
     *  AnimeHttpSource subclass, so an elvis chain
     *  statedBaseUrl ?: baseUrl fell through a blank
     *  stated base to the baseUrl GETTER — which
     *  during a Test is the effective typed new
     *  domain — making oldHost == newHost, still-old
     *  unflaggable, and the verdict false-green
     *  while the old API answered. Branch on type
     *  FIRST: a Seanime source's old base is its
     *  stated/observed base only, never baseUrl (the
     *  caller does not even read baseUrl for it);
     *  other HTTP sources state theirs in baseUrl.
     *  Defence: a observed host equal to the typed
     *  new host is refused as old whoever states it.
     *  Null = never observed / refused: old host stays
     *  unknown and the verdict cap applies. Pure. */
    fun chooseObservedOldBase(
        isSeanime: Boolean,
        statedBaseUrl: String?,
        httpBaseUrl: String?,
        newHost: String?
    ): String? {
        val candidate = if (isSeanime) {
            statedBaseUrl
        } else {
            httpBaseUrl
        }?.takeIf { it.isNotBlank() } ?: return null
        // Validated (Patch 4): a placeholder/CDN
        // baseUrl is not the old site.
        val valid = validatedSiteBase(candidate)
            ?: return null
        val host = hostOf(valid)
            ?.removePrefix("www.") ?: return null
        val new = newHost?.lowercase()
            ?.removePrefix("www.")
        if (host == new) return null
        return valid
    }

    /** Panel declared base, branch on type FIRST
     *  (row 339 replacement-4 re-review P1): the
     *  panel read AnimeHttpSource.baseUrl for every
     *  source, but SeanimeSource's baseUrl getter is
     *  the EFFECTIVE main/mirror — a blank-stated
     *  Seanime source with a saved main/mirror thus
     *  showed that new domain as its "declared" old
     *  domain, poisoning profile state, applyProfile
     *  saves, prefill/display, Clone/Save-mirror
     *  guards, reopened Tests (oldHost == newHost,
     *  refresh early-return, false green) and Remove
     *  old (targeting the new host). A Seanime
     *  source's declared base is its stated/observed
     *  base only — the caller does not even read
     *  baseUrl for it; other HTTP sources state
     *  theirs in baseUrl. Blank/hostless = not
     *  stated. Pure. */
    fun panelDeclaredBase(
        isSeanime: Boolean,
        statedBaseUrl: String?,
        httpBaseUrl: String?
    ): String? {
        val candidate = if (isSeanime) {
            statedBaseUrl
        } else {
            httpBaseUrl
        }?.trim()?.takeIf { it.isNotBlank() }
            ?: return null
        // Validated (Patch 4): Miruro.tv declares
        // cdn.dribbble.com/….png — site not stated,
        // never Now/Open/Unlock/Test poison.
        return validatedSiteBase(candidate)
    }

    private fun bareHostOf(base: String?): String? =
        hostOf(base)?.removePrefix("www.")

    private fun effectiveHosts(
        mainBase: String?,
        mirrors: List<String>
    ): Set<String> =
        (listOf(mainBase) + mirrors)
            .mapNotNull { bareHostOf(it) }.toSet()

    /** Declared base that may be trusted as the OLD
     *  domain (replacement-4 re-review P1). A saved
     *  declaredBase equal to the saved main/mirror
     *  is exactly the poison the type-blind panel
     *  wrote (effective read back as declared), so
     *  it counts only when genuinely stated
     *  evidence corroborates it: [panelDeclaredBase]
     *  is type-first stated evidence (Seanime
     *  statedBaseUrl / other HTTP baseUrl). A saved
     *  declared differing from every effective host
     *  is non-effective evidence and stands (the
     *  historical old domain, e.g. AniChan .net
     *  after the source itself moved to .to).
     *  Poisoned/blank saved falls back to the stated
     *  panel base, itself possibly null = unknown.
     *  Pure. */
    fun sanitizedDeclaredBase(
        savedDeclaredBase: String?,
        panelDeclaredBase: String?,
        mainBase: String?,
        mirrors: List<String>
    ): String? {
        // Both sides validated (Patch 4): a saved
        // or stated placeholder base never stands.
        val saved = validatedSiteBase(savedDeclaredBase)
        val stated = validatedSiteBase(panelDeclaredBase)
        val savedHost = bareHostOf(saved)
        val statedHost = bareHostOf(stated)
        if (savedHost != null &&
            (savedHost == statedHost ||
                savedHost !in effectiveHosts(
                    mainBase, mirrors
                ))
        ) {
            return saved
        }
        return stated
    }

    /** Staged-Test INITIAL old base (replacement-4
     *  re-review P1): reopening Test with a poisoned
     *  saved declaredBase == saved main/mirror ==
     *  typed new host (www twin included) made
     *  oldHost == newHost at start, refreshObserved
     *  Base early-returned, still-old could never
     *  flag, and the verdict went false-green while
     *  the old API answered. Initial old == new is
     *  therefore UNKNOWN (null: refresh may observe
     *  the stated base, else the verdict cap
     *  applies) unless genuinely stated: the
     *  type-first stated base itself, or a saved
     *  declared that is non-effective evidence
     *  (differs from main/mirrors — testing the
     *  declared domain itself). Pure. */
    fun initialOldBase(
        savedDeclaredBase: String?,
        panelDeclaredBase: String?,
        mainBase: String?,
        mirrors: List<String>,
        newBase: String?
    ): String? {
        val base = sanitizedDeclaredBase(
            savedDeclaredBase, panelDeclaredBase,
            mainBase, mirrors
        ) ?: return null
        val host = bareHostOf(base) ?: return null
        val newHost = bareHostOf(newBase)
        if (host != newHost) return base
        // old == new at start: genuine only when
        // stated evidence says so, or the saved
        // declared is non-effective evidence.
        val statedHost = bareHostOf(panelDeclaredBase)
        val savedHost = bareHostOf(savedDeclaredBase)
        val genuine = host == statedHost ||
            (host == savedHost && host !in
                effectiveHosts(mainBase, mirrors))
        return if (genuine) base else null
    }

    /** Removed hosts that may stand: never the
     *  current main, a mirror, or the typed new
     *  host (www twins included) — a poisoned
     *  Remove-old could otherwise keep blocking
     *  the domain the user moved TO. Pure. */
    fun sanitizedRemovedHosts(
        removedHosts: Set<String>,
        mainBase: String?,
        mirrors: List<String>,
        newBase: String? = null
    ): Set<String> {
        val protected = effectiveHosts(mainBase, mirrors) +
            listOfNotNull(bareHostOf(newBase))
        return removedHosts.filter { host ->
            host.lowercase().trimEnd('.')
                .removePrefix("www.") !in protected
        }.toSet()
    }

    /** One guard for Set as main / Save as mirror /
     *  Clone (replacement-4 re-review P1: only Set
     *  as main was guarded, and its guard read the
     *  poisoned effective declaredBase, so a
     *  blank-stated Seanime source could Clone/Save
     *  a mirror with no known old domain at all).
     *  A domain change needs a known old domain to
     *  rewrite from, or the source's own native
     *  domain preference to write into. Pure. */
    fun domainChangeAllowed(
        knownDeclaredBase: String?,
        hasNativeDomainPreference: Boolean,
        hasObservedOrAuditMappings: Boolean = false
    ): Boolean =
        validatedSiteBase(knownDeclaredBase) != null ||
            hasNativeDomainPreference ||
            // Patch 4: a placeholder-baseUrl source
            // with a observed website host or Test-
            // audit mappings has a road (Clone
            // carries the mappings).
            hasObservedOrAuditMappings

    /** Remove-old target (replacement-4 re-review
     *  P1): the declared old host, or null when it
     *  is unknown OR is the current main, a mirror,
     *  or the typed new host (www twins included) —
     *  Remove old must never target the domain the
     *  user is moving to. Pure. */
    fun removeOldTarget(
        declaredBase: String?,
        mainBase: String?,
        mirrors: List<String>,
        typedNewBase: String?
    ): String? {
        val old = bareHostOf(
            validatedSiteBase(declaredBase)
        ) ?: return null
        val protected = effectiveHosts(mainBase, mirrors) +
            listOfNotNull(bareHostOf(typedNewBase))
        return if (old in protected) null else old
    }

    /** Still-old judgement (final review P1): any
     *  audited host that IS the old host or under it
     *  (api.old), and is not the typed new host.
     *  Unknown old host = false here; the verdict
     *  cap below handles that honestly instead of
     *  letting it read as success. Genuinely stated
     *  old == new (testing the declared domain
     *  itself) is never still-old: api.new is the
     *  new API, not the old one. Pure. */
    fun stillCallsOld(
        auditHosts: Set<String>,
        oldHost: String?,
        newHost: String?
    ): Boolean {
        val old = oldHost?.lowercase()
            ?.removePrefix("www.") ?: return false
        val new = newHost?.lowercase()
            ?.removePrefix("www.")
        if (old == new) return false
        return auditHosts.any { h ->
            val host = h.lowercase().removePrefix("www.")
            host != new &&
                (host == old || host.endsWith(".$old"))
        }
    }

    // ===== Patch 3: Test evidence + atomic carry =====
    // A staged Test observes the old website host and
    // the website/API hosts actually called. That
    // evidence must reach Clone/Set-main/Save-mirror
    // ATOMICALLY with the profile save: the Miruro
    // seam (1.22.54) was the panel saving its own
    // stale copy — observedBase/audit mappings the
    // Test (or catalog observing) had just earned
    // were missing or clobbered, so the saved Clone
    // profile had no rewrite-from host and live
    // browse kept calling the old domain (catalog
    // 0) while Test had passed. Evidence is kept
    // per identity in memory (never persisted into
    // the saved profile by Test alone — mappings to
    // an un-saved typed domain must not move live
    // traffic), so closing/reopening the panel in
    // the same process still carries it into Clone.

    data class TestEvidence(
        val mirror: String,
        val observedBase: String?,
        val auditHosts: Set<String>,
        val atMs: Long
    )

    private val testEvidence =
        ConcurrentHashMap<String, TestEvidence>()

    fun rememberTestEvidence(
        sourceId: Long,
        mirror: String,
        observedBase: String?,
        auditHosts: Set<String>
    ) {
        testEvidence[keyForId(sourceId)] = TestEvidence(
            mirror = mirror,
            observedBase = validatedSiteBase(observedBase),
            auditHosts = auditHosts,
            atMs = System.currentTimeMillis()
        )
    }

    /** Evidence for THIS typed address only; a Test
     *  of a different address never carries over. */
    fun testEvidenceFor(
        sourceId: Long, mirror: String
    ): TestEvidence? =
        testEvidence[keyForId(sourceId)]
            ?.takeIf { it.mirror == mirror }

    /** Atomic carry merge for Clone/Set-main/Save-
     *  mirror (pure): the profile about to be saved
     *  is completed from the FRESH stored profile
     *  (catalog/Test observing may have landed after
     *  the panel snapshot) and the Test evidence
     *  for this exact typed address, in one object
     *  the caller persists with one saveProfile.
     *  Observed base: next -> evidence -> stored,
     *  never the typed new host itself. Host
     *  mappings: stored + next + audit mappings
     *  from evidence (evidence wins per host).
     *  Declared base: next -> stored (sanitising
     *  against effective hosts stays the caller's
     *  applyProfile step). Pure. */
    fun mergeCarriedProfile(
        next: Profile,
        stored: Profile,
        evidence: TestEvidence?,
        mirror: String
    ): Profile {
        val newHost = hostOf(mirror)
            ?.removePrefix("www.")
        fun usableObserved(base: String?): String? =
            validatedSiteBase(base)?.takeIf {
                hostOf(it)?.removePrefix("www.") !=
                    newHost
            }
        // Evidence for a different typed mirror never
        // carries its observed base into this profile.
        val observed = usableObserved(next.observedBase)
            ?: usableObserved(
                evidence?.takeIf { it.mirror == mirror }
                    ?.observedBase
            )
            ?: usableObserved(stored.observedBase)
        val auditMappings = if (evidence != null &&
            evidence.mirror == mirror
        ) {
            auditHostMappings(
                hostOf(
                    observed ?: next.declaredBase
                        ?: stored.declaredBase
                ),
                mirror, evidence.auditHosts
            )
        } else {
            emptyMap()
        }
        return next.copy(
            declaredBase = next.declaredBase
                ?: stored.declaredBase,
            observedBase = observed,
            hostMappings = stored.hostMappings +
                next.hostMappings + auditMappings
        )
    }

    /** Hosts-only profile line for a CallLedger
     *  report: mode, old (rewrite-from), new/main,
     *  mirrors, removed, mapped hosts. Never a
     *  full URL. Pure given a profile. */
    fun ledgerProfileLine(p: Profile?): String {
        if (p == null) return "Domain: source default"
        val parts = mutableListOf(
            "Domain mode: ${p.mode.name.lowercase()}"
        )
        hostOf(p.rewriteFromBase)?.let {
            parts += "old host $it"
        } ?: run { parts += "old host not stated" }
        hostOf(p.mainBase)?.let {
            parts += "main host $it"
        }
        if (p.mirrors.isNotEmpty()) {
            parts += "mirrors " + p.mirrors
                .mapNotNull { hostOf(it) }
                .joinToString(",")
        }
        if (p.removedHosts.isNotEmpty()) {
            parts += "removed " +
                p.removedHosts.sorted().joinToString(",")
        }
        if (p.hostMappings.isNotEmpty()) {
            parts += "mapped " + p.hostMappings.entries
                .sortedBy { it.key }
                .joinToString(",") {
                    "${it.key}->${it.value}"
                }
        }
        return parts.joinToString(" · ")
    }

    /** Profile a ledger entry is judged against:
     *  the running Test profile, else the saved
     *  live profile. No prefs read per call. */
    fun profileForLedger(sourceId: Long): Profile? =
        activeTestProfile(sourceId)
            ?: liveProfileForId(sourceId)

    /** Live profile line for [sourceId] (Test
     *  profile while a Test runs, else saved). */
    fun ledgerProfileLineFor(sourceId: Long): String =
        ledgerProfileLine(
            activeTestProfile(sourceId)
                ?: liveProfileForId(sourceId)
        )

    /** Catalog-path honesty for staged Test (pure):
     *  WHICH road answered — Popular or Search —
     *  so a Search success never masks a broken
     *  Popular tab (the live browse road). Counts
     *  named; empty/failed Popular said plainly. */
    fun catalogPathNote(
        popularTried: Boolean,
        popularCount: Int,
        popularFailed: Boolean,
        searchTried: Boolean,
        searchCount: Int
    ): String = when {
        popularTried && popularCount > 0 ->
            "Catalog road: Popular list answered " +
                "($popularCount shows)."
        searchTried && searchCount > 0 &&
            popularTried && popularFailed ->
            "Catalog road: Popular failed, Search " +
                "\"demon\" answered ($searchCount " +
                "shows) — the Popular tab may " +
                "still fail."
        searchTried && searchCount > 0 &&
            popularTried ->
            "Catalog road: Popular returned " +
                "nothing, Search \"demon\" answered " +
                "($searchCount shows) — the " +
                "Popular tab may still be empty."
        searchTried && searchCount > 0 ->
            "Catalog road: Search \"demon\" " +
                "answered ($searchCount shows); " +
                "this source has no Popular road " +
                "in this check."
        popularTried && searchTried ->
            "Catalog road: Popular and Search " +
                "both returned nothing."
        popularTried ->
            "Catalog road: Popular returned " +
                "nothing."
        searchTried ->
            "Catalog road: Search returned nothing."
        else -> "Catalog road: not reached."
    }

    /** Bounded total staged-Test budget (Patch 3):
     *  stages used to allow 15+45+45+60(+60)s.
     *  Each stage now gets the smaller of its own
     *  cap and what remains of the total; 0 means
     *  the budget is used up and the stage is
     *  skipped with an honest note, never silently
     *  run past the bound. Pure. */
    const val TEST_TOTAL_BUDGET_MS = 120_000L

    fun testStageTimeoutMs(
        stageCapMs: Long,
        elapsedMs: Long,
        totalBudgetMs: Long = TEST_TOTAL_BUDGET_MS
    ): Long {
        val remaining = totalBudgetMs - elapsedMs
        if (remaining <= 0) return 0L
        return minOf(stageCapMs, remaining)
    }

    /** A request the domain changer rewrote to a
     *  new https site must never be redirected to
     *  a private/local address or down to http:
     *  that hop is refused before it is sent.
     *  Ordinary (unrewritten) source traffic is
     *  untouched — local proxy servers keep
     *  working. Pure. */
    fun rewrittenHopRefused(
        scheme: String?, host: String?
    ): Boolean =
        !scheme.equals("https", true) ||
            UnlockHostMarker
                .isPrivateOrLoopbackHost(host)

    /** Plain staged verdict. [serversError] naming a
     *  WebView/session/play-once gate (AniChan shape)
     *  is "needs Unlock on new site", never generic
     *  failure and never stream success. Unknown old
     *  host caps every success (final review P1):
     *  a Seanime/no-website source whose base was
     *  blank at Test start and never observed cannot
     *  prove the old API was not the one answering.
     *  Pure. */
    fun stagedVerdict(
        siteAnswered: Boolean,
        catalogOk: Boolean,
        episodesOk: Boolean?,
        serversOk: Boolean?,
        serversError: String?,
        rateLimited: Boolean,
        redirectToOld: Boolean,
        stillCallsOldApi: Boolean,
        catalogCloudflare: Boolean = false,
        oldHostKnown: Boolean = true,
        detailsOk: Boolean? = null
    ): String = when {
        rateLimited ->
            "Rate limited (429) — wait and try later. " +
                "This is not an Unlock check."
        redirectToOld ->
            "New site sends back to the old domain."
        !siteAnswered ->
            "New site did not answer. Check the address."
        !catalogOk && catalogCloudflare ->
            "Catalog is blocked by the new site's " +
                "browser check (403) — Unlock new " +
                "site, pass its check, then Check again."
        !catalogOk && stillCallsOldApi ->
            "Site answers, but this source still calls " +
                "its old API — a domain change alone " +
                "cannot fix it."
        !catalogOk ->
            "Site answers, but the source catalog did " +
                "not work through the new domain."
        // Still-old outranks every success below
        // (re-review P1): servers answering while the
        // source still calls its old domain/API is
        // NOT proof the new domain works.
        stillCallsOldApi ->
            "Catalog answered, but this source still " +
                "calls its old domain or old API — " +
                "not proof the new domain works. Update the source, or confirm " +
                "the API host mapping, then Check again."
        // Unknown old host (final review P1): catalog
        // answered, but with no stated old domain we
        // cannot tell new-domain answers from old-API
        // answers — cap the verdict, never success.
        !oldHostKnown ->
            "Catalog answered, but old domain not " +
                "stated — cannot prove new domain " +
                "alone works. Open the source once so " +
                "it states its site, then Check again."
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
                "earn its watch session, then check again. " +
                "Mirror saved does not yet mean stream " +
                "works."
        detailsOk == false ->
            "Catalog works, but the show page did " +
                "not answer through the new domain."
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
                "not answer. Playing is not ready yet."
        serversOk == true ->
            "Works through the new domain: catalog" +
                (if (detailsOk == true) {
                    ", show page"
                } else {
                    ""
                }) +
                ", episodes and servers answered. " +
                "Play one episode to check playing."
        else ->
            "Catalog works through the new domain. " +
                "Servers were not checked."
    }

}
