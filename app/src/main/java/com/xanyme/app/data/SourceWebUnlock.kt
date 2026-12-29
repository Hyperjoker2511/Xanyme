package com.xanyme.app.data

import android.webkit.CookieManager
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * WebView unlock for blocked sources (the Cloudflare /
 * gateway solver): solve a site's check ONCE in an in-app
 * WebView, capture the cookies it earned, and reuse them in
 * extension HTTP through the shared [NetworkHelper] cookie
 * jar — the same jar `network.client` and
 * `network.cloudflareClient` already carry, so no extension
 * change is needed and any host works, not one named site.
 *
 * Shape: a tiny bus like QrPairingBus. Any screen calls
 * [request]; the overlay mounted at the app root
 * (WebUnlockPanel) shows the site; on solve/Done the panel
 * captures cookies for every host the WebView visited (a
 * gateway may bounce www → bare → a check host and back)
 * and calls [complete], which screens observing [completed]
 * use to retry the load that was blocked.
 *
 * Why the capture matters: Cloudflare's cf_clearance is
 * bound to the browser fingerprint + User-Agent + IP that
 * earned it. The panel therefore runs with the SAME default
 * User-Agent extension requests carry
 * ([NetworkHelper.defaultUserAgentProvider]); a source that
 * overrides its own UA per request may still be challenged
 * — that is named in the panel's plain words, not hidden.
 */
object SourceWebUnlock {

    /** Why the panel is open. CLEARANCE only on
     *  proven challenge evidence (true-pass gate
     *  unchanged). SESSION: no check proven yet —
     *  play once so the site saves its session,
     *  Done finishes, no verifying countdown; a
     *  check appearing upgrades to CLEARANCE.
     *  VIEW: look only, does not unlock playback. */
    enum class UnlockPurpose {
        CLEARANCE, SESSION, VIEW
    }

    data class UnlockRequest(
        val sourceId: Long,
        val sourceName: String,
        /** Page the WebView opens — the source's home/base,
         *  or a video server's root for a second-domain
         *  unlock ([videoServerHost] set). */
        val url: String,
        val host: String,
        /** Session identity: a new unlock of the same
         *  source is a new session (fresh panel state),
         *  while rotation keeps this same request. */
        val session: Long = 0L,
        /** Second-domain unlock: the video-server host
         *  whose own verification this panel passes,
         *  named by the source's stream-failure marker
         *  ([UnlockHostMarker]). Null is the ordinary
         *  Unlock site road for the source's own site. */
        val videoServerHost: String? = null,
        /** The door nonce that opened this panel (0 on
         *  the catalog road): reopening the same door
         *  after a cancel must not re-clear a clearance
         *  that never failed a retry (reviewer P1). */
        val doorNonce: Long = 0L,
        /** The exact failing page this panel opened
         *  (video-server embed/file page, or the exact
         *  challenged catalog URL), when one is known:
         *  that page itself loading clean is a true
         *  pass beside fresh clearance
         *  ([UnlockHostMarker.exactTargetProbePassed]).
         *  Null on the homepage road — a homepage with
         *  no check proves nothing. May carry a token:
         *  memory only, never shown/logged/persisted. */
        val exactTargetUrl: String? = null,
        /** The source's own home host (catalog road):
         *  the post-unlock retry forces network there
         *  too when the exact page sat on a sub/parent
         *  domain of it. */
        val homeHost: String = "",
        /** Watch-session door (1.22.53 Patch 2): the
         *  site saves its session in page storage after
         *  an episode plays / its check passes there.
         *  The panel probes that storage for the true
         *  pass, and the exact-page-clean probe does NOT
         *  pass this door (an episode page loads clean
         *  before any session exists). */
        val sessionDoor: Boolean = false,
        val purpose: UnlockPurpose =
            UnlockPurpose.CLEARANCE
    ) {
        override fun toString(): String =
            "UnlockRequest(sourceId=$sourceId, " +
                "sourceName=$sourceName, host=$host, " +
                "videoServerHost=$videoServerHost, " +
                "exactTarget=<hidden>)"
    }

    /** A finished unlock: which source, how many cookies
     *  were captured, and a nonce so a second unlock of the
     *  same source still retriggers observers. */
    data class UnlockDone(
        val sourceId: Long,
        val sourceName: String,
        val cookieCount: Int,
        val nonce: Long,
        /** A known clearance cookie was captured
         *  (yes/no only — never a value). */
        val clearance: Boolean = false,
        val host: String = "",
        /** Set when this was a second-domain video-server
         *  unlock, so catalog screens do not retry as if
         *  the source's own site was unlocked, and the
         *  player can retry the same episode/source. */
        val videoServerHost: String? = null,
        val purpose: UnlockPurpose =
            UnlockPurpose.CLEARANCE
    )

    /**
     * A video-server Unlock door a stream failure earned:
     * which source failed, the second-domain host its
     * marker named, and the episode it failed on. The
     * bridge records it (manual roads only); the player
     * offers it as a non-blocking action — failover to
     * another source still plays for a viewer who ignores
     * it, and the door stays reachable beside playback.
     */
    data class VideoServerDoor(
        val sourceId: Long,
        val sourceName: String,
        val host: String,
        val episodeNumber: Int,
        val nonce: Long,
        /** Show identity the failure belonged to: the
         *  AniList media id when the road knew it, and
         *  the source's own episode URL always. The
         *  player adopts only a door whose identity
         *  matches its own show/episode — never on
         *  episode number alone (reviewer P1). */
        val mediaId: Int? = null,
        val episodeUrl: String = "",
        /** The failed hoster's stated type / language /
         *  resolution, when its name stated them: the
         *  post-unlock retry asks for that same side
         *  (a Dub door retries Dub, not the viewer's
         *  Sub default) at that same quality. */
        val hosterType: String = "",
        val hosterLanguage: String = "",
        val resolution: Int? = null,
        /** The exact failing embed/file page the panel
         *  opens (host-synthesised door, or a marker
         *  door whose hoster URL sat on the marker
         *  host), so the check is met where it stands
         *  instead of on a homepage where none appears.
         *  Null keeps the host-root road. May carry a
         *  token: memory only, never shown (the viewer
         *  sees [host] alone), logged or persisted. */
        val targetUrl: String? = null,
        /** Watch-session door: [host] is the source's
         *  own effective site host and [targetUrl] its
         *  episode page there; the label and panel say
         *  Unlock <source> site, and the pass is the
         *  session earned in page storage. */
        val sessionDoor: Boolean = false
    ) {
        override fun toString(): String =
            "VideoServerDoor(sourceId=$sourceId, " +
                "sourceName=$sourceName, host=$host, " +
                "episodeNumber=$episodeNumber, " +
                "targetUrl=<hidden>)"
    }

    private val _videoServerDoor =
        MutableStateFlow<VideoServerDoor?>(null)
    val videoServerDoor: StateFlow<VideoServerDoor?> =
        _videoServerDoor.asStateFlow()

    /**
     * Record a door from one stream failure's [evidence]
     * when it carries a valid marker host and is not a
     * rate limit ([UnlockHostMarker.doorHost] decides;
     * [rateLimited] is the caller's typed 429 evidence).
     * Returns true when a door was recorded. Recording
     * never opens anything by itself — the viewer taps
     * the door, so a repeated failure can re-offer it
     * without ever looping or hammering.
     */
    fun noteVideoServerDoor(
        source: AnimeCatalogueSource,
        episodeNumber: Int,
        evidence: String?,
        rateLimited: Boolean = false,
        mediaId: Int? = null,
        episodeUrl: String = "",
        hosterType: String = "",
        hosterLanguage: String = "",
        resolution: Int? = null,
        targetUrl: String? = null,
        // Host-synthesised door: the caller derived
        // [hostOverride] + [targetUrl] from the failed
        // hoster's own embed URL on challenge evidence
        // ([UnlockHostMarker.synthesisedDoor]); both are
        // re-validated here, and a 429 in the evidence
        // still earns nothing.
        hostOverride: String? = null,
        sessionDoor: Boolean = false
    ): Boolean {
        if (rateLimited ||
            UnlockHostMarker.isRateLimitEvidence(evidence)
        ) {
            return false
        }
        val host = hostOverride
            ?.let { UnlockHostMarker.validHost(it) }
            ?: UnlockHostMarker.doorHost(evidence)
            ?: return false
        val target = targetUrl?.let {
            UnlockHostMarker.unlockTargetForDoor(host, it)
        }
        _videoServerDoor.value = VideoServerDoor(
            sourceId = source.id,
            sourceName = source.name,
            host = host,
            episodeNumber = episodeNumber,
            nonce = ++nonce,
            mediaId = mediaId,
            episodeUrl = episodeUrl,
            hosterType = hosterType,
            hosterLanguage = hosterLanguage,
            resolution = resolution,
            targetUrl = target,
            sessionDoor = sessionDoor
        )
        return true
    }

    private val _pending = MutableStateFlow<UnlockRequest?>(null)
    val pending: StateFlow<UnlockRequest?> = _pending.asStateFlow()

    private val _completed = MutableStateFlow<UnlockDone?>(null)
    val completed: StateFlow<UnlockDone?> = _completed.asStateFlow()

    private var nonce = 0L

    // One unlock session's memory (patch5 reviewer): the
    // stale-clearance snapshot taken before the site first
    // loaded, and every URL the WebView visited. Both live
    // HERE, not in the panel's remember, so a rotation /
    // activity recreation mid-session neither re-clears a
    // clearance already earned this session nor forgets
    // the gateway hops whose cookies capture must probe.
    // A genuinely new request (different source/url, or
    // after dismiss/complete) starts a fresh session.
    private var sessionUrl: String? = null
    private var sessionStale: Map<String, Set<Int>>? = null
    private val sessionVisited = LinkedHashSet<String>()

    private fun beginSession(url: String) {
        if (sessionUrl == url && _pending.value != null) return
        sessionUrl = url
        sessionStale = null
        sessionVisited.clear()
        sessionVisited += url
    }

    private fun endSession() {
        sessionUrl = null
        sessionStale = null
        sessionVisited.clear()
    }

    /** The panel reports each URL the WebView visits. */
    fun noteVisited(url: String) {
        if (url.isNotBlank()) sessionVisited += url
    }

    /** Every URL visited this session, for cookie capture. */
    fun visitedUrls(): Set<String> = sessionVisited.toSet()

    /** Ask for the unlock overlay for [source] (catalog
     *  road). Returns false when the source has no web
     *  address to open (not an HTTP source, or a
     *  blank/garbled base URL) — the caller then simply
     *  does not offer the door.
     *
     *  Exact failing URL first: when a recent GET to this
     *  site answered with a proven browser check
     *  (cf-mitigated, remembered by NetworkHelper), the
     *  panel opens THAT page — where the check actually
     *  stands — instead of the homepage where no check
     *  may appear and no clearance is earned. The exact
     *  page loading clean is then a true pass beside
     *  fresh clearance. Without a remembered challenged
     *  URL (or an unsafe one), the home page opens as
     *  before and only fresh clearance passes. */
    fun request(source: AnimeCatalogueSource): Boolean {
        val home = unlockUrlFor(source) ?: return false
        val homeHost = home.toHttpUrlOrNull()?.host
            ?: return false
        val failing = runCatching {
            NetworkHelper.get().lastChallengedUrlFor(homeHost)
        }.getOrNull()
        // Exact challenged page remapped onto the
        // effective domain (same path, new host).
        val remappedFailing = failing?.let {
            SourceDomain.rewriteForSource(source.id, it)
        }
        val target = UnlockHostMarker.catalogTarget(
            remappedFailing, home
        )
        val url = target ?: home
        val exact = target?.takeIf {
            failing != null &&
                UnlockHostMarker.isExactTargetUrl(it)
        }
        return openPanel(
            source, url,
            videoServerHost = null,
            doorNonce = 0L,
            exactTargetUrl = exact,
            homeHost = homeHost,
            // Proven challenged page = clearance;
            // no challenge evidence = session road,
            // never a countdown that cannot pass.
            purpose = if (exact != null) {
                UnlockPurpose.CLEARANCE
            } else {
                UnlockPurpose.SESSION
            }
        )
    }

    /** Ask for the second-domain overlay for [host] (a
     *  marker or host-synthesised host from a stream
     *  failure). The host is re-validated here —
     *  untrusted source input is never opened on the
     *  caller's word alone. [targetUrl] is the exact
     *  failing embed/file page when the door carries
     *  one: re-validated onto [host] (or its www twin)
     *  and opened instead of the host root, where no
     *  check appears; an invalid/off-host target falls
     *  back to the root, never to the target as given.
     *  The same panel and true-pass gate then run:
     *  stale clearance cleared first, fresh clearance
     *  (or the exact page probing clean) held stable on
     *  a non-check page, capture into the shared jar —
     *  and the earned clearance stays readable in the
     *  WebView CookieManager, where the source seeds
     *  from it on the retry. */
    fun requestVideoServer(
        source: AnimeCatalogueSource,
        host: String,
        doorNonce: Long = 0L,
        targetUrl: String? = null,
        sessionDoor: Boolean = false
    ): Boolean {
        val valid = UnlockHostMarker.validHost(host)
            ?: return false
        val target = targetUrl?.let {
            UnlockHostMarker.unlockTargetForDoor(valid, it)
        }
        val url = target ?: "https://$valid/"
        val exact = target?.takeIf {
            UnlockHostMarker.isExactTargetUrl(it)
        }
        return openPanel(
            source, url,
            videoServerHost = valid,
            doorNonce = doorNonce,
            // Session door: the episode page loading
            // clean proves nothing (it loads clean
            // before the session exists) — only the
            // earned session / fresh clearance passes.
            exactTargetUrl = if (sessionDoor) null else exact,
            homeHost = "",
            sessionDoor = sessionDoor,
            // No exact failing page = no proven
            // challenge: session road, challenge
            // upgrades in place. Exact = clearance.
            purpose = if (sessionDoor || exact == null) {
                UnlockPurpose.SESSION
            } else {
                UnlockPurpose.CLEARANCE
            }
        )
    }

    private fun openPanel(
        source: AnimeCatalogueSource,
        url: String,
        videoServerHost: String?,
        doorNonce: Long,
        exactTargetUrl: String?,
        homeHost: String,
        sessionDoor: Boolean = false,
        purpose: UnlockPurpose =
            UnlockPurpose.CLEARANCE
    ): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        val continuing = _pending.value?.takeIf {
            it.sourceId == source.id && it.url == url
        }
        beginSession(url)
        _pending.value = UnlockRequest(
            sourceId = source.id,
            sourceName = source.name,
            url = url,
            host = parsed.host,
            session = continuing?.session ?: ++nonce,
            videoServerHost = videoServerHost,
            doorNonce = doorNonce,
            exactTargetUrl = exactTargetUrl,
            homeHost = homeHost,
            sessionDoor = sessionDoor,
            purpose = purpose
        )
        return true
    }

    /** Close the overlay without marking an unlock done
     *  (cookies captured along the way are still kept —
     *  the panel captures before calling this). */
    fun dismiss() {
        _pending.value = null
        endSession()
    }

    /** The viewer solved the check (or tapped Done):
     *  record it so blocked screens retry, close overlay. */
    fun complete(
        request: UnlockRequest,
        cookieCount: Int,
        purposeOverride: UnlockPurpose? = null
    ) {
        nonce++
        // Post-Unlock retry must FORCE_NETWORK (1.22.37):
        // a cached check page must never answer it.
        runCatching {
            NetworkHelper.get().forceNetworkForHost(request.host)
            if (request.homeHost.isNotBlank() &&
                request.homeHost != request.host
            ) {
                NetworkHelper.get()
                    .forceNetworkForHost(request.homeHost)
            }
            request.videoServerHost?.let {
                NetworkHelper.get().forceNetworkForHost(it)
            }
        }
        _completed.value = UnlockDone(
            sourceId = request.sourceId,
            sourceName = request.sourceName,
            cookieCount = cookieCount,
            nonce = nonce,
            clearance = (visitedUrls() + request.url).any { clearanceFor(it) },
            host = request.host,
            videoServerHost = request.videoServerHost,
            purpose = purposeOverride ?: request.purpose
        )
        if (_pending.value == request) _pending.value = null
        endSession()
    }

    /** The page to open for [source]: its home URL when it
     *  declares one, else its base URL, normalized. Null
     *  when there is nothing web-shaped to open. */
    fun unlockUrlFor(source: AnimeCatalogueSource): String? {
        val http = source as? AnimeHttpSource ?: return null
        // Validated (Patch 4): a placeholder home/
        // base URL (cdn.…/….png) is site-not-stated;
        // Unlock opens the effective site, never
        // the placeholder.
        val declared = SourceDomain
            .validatedSiteBase(
                runCatching { http.getHomeUrl() }
                    .getOrNull()
            ) ?: SourceDomain.validatedSiteBase(
                runCatching { http.baseUrl }.getOrNull()
            )
        // Row 333: Unlock/Open always the EFFECTIVE
        // domain (main/mirror/clone), never the declared
        // old base. AniChan: the watch session is earned
        // on the new origin or not at all.
        val effective = SourceDomain.effectiveBase(
            source.id, declared
        )
        return normalizeUnlockUrl(effective ?: declared)
    }

    /** Open/Unlock a specific new site for [source]
     *  (Source Settings Open new site / Unlock new
     *  site): same panel, true-pass rules unchanged;
     *  playing an episode there earns that origin's
     *  session (AniChan watch-session gate). */
    fun requestSite(
        source: AnimeCatalogueSource,
        siteUrl: String,
        purpose: UnlockPurpose =
            UnlockPurpose.SESSION
    ): Boolean {
        val url = normalizeUnlockUrl(siteUrl)
            ?: return false
        val host = url.toHttpUrlOrNull()?.host
            ?: return false
        if (UnlockHostMarker.isPrivateOrLoopbackHost(host)) {
            return false
        }
        return openPanel(
            source, url,
            videoServerHost = null,
            doorNonce = 0L,
            exactTargetUrl = null,
            homeHost = host,
            // Open/Unlock new site is where a watch
            // session is earned (AniChan).
            sessionDoor = purpose ==
                UnlockPurpose.SESSION,
            purpose = purpose
        )
    }

    /**
     * Normalize a source-declared address into an openable
     * http(s) URL: schemeless hosts gain https://, anything
     * that is not http/https with a real host is refused
     * (a source must not be able to aim the unlock WebView
     * at file://, intent:// or a bare path).
     */
    internal fun normalizeUnlockUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val candidate = when {
            trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true) ->
                trimmed
            // Some other scheme (file:, javascript:, intent:)
            // is refused, never "fixed" into https.
            Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(trimmed) ->
                return null
            else -> "https://$trimmed"
        }
        val parsed = candidate.toHttpUrlOrNull() ?: return null
        if (parsed.host.isBlank() || !parsed.host.contains('.')) {
            return null
        }
        return parsed.toString()
    }

    /**
     * Cookie names that mean "the check was passed" when
     * they appear with a value: Cloudflare clearance and
     * DDoS-Guard's pair. Other gateways (age gates, login
     * walls, Sucuri-style) have no universal cookie name —
     * those finish on the viewer's Done tap, which captures
     * whatever the site set.
     */
    internal val CLEARANCE_COOKIES = setOf(
        "cf_clearance", "__ddg1_", "__ddg2_", "__ddg10_"
    )

    /** True when [cookieHeader] (CookieManager shape)
     *  carries a known clearance cookie with a value. */
    internal fun hasClearance(cookieHeader: String?): Boolean {
        if (cookieHeader.isNullOrBlank()) return false
        return cookieHeader.split(';').any { part ->
            val eq = part.indexOf('=')
            eq > 0 &&
                part.substring(0, eq).trim().lowercase() in
                CLEARANCE_COOKIES &&
                part.substring(eq + 1).trim().isNotEmpty()
        }
    }

    /**
     * Per-name hashes of the clearance cookies in
     * [cookieHeader]: cookie name -> fingerprints of its
     * values. The unlock gate judges freshness NAME BY
     * NAME (patch5 reviewer P1) — a combined hash let a
     * stale subset read as fresh (jar held cf+ddg, only
     * the stale cf survived, hash changed) and let one
     * variant's stale copy mask another variant's fresh
     * twin. Values themselves are never stored or logged.
     */
    internal fun clearanceFingerprints(
        cookieHeader: String?
    ): Map<String, Set<Int>> {
        if (cookieHeader.isNullOrBlank()) return emptyMap()
        val out = mutableMapOf<String, MutableSet<Int>>()
        for (part in cookieHeader.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val name = part.substring(0, eq).trim().lowercase()
            val value = part.substring(eq + 1).trim()
            if (name in CLEARANCE_COOKIES && value.isNotEmpty()) {
                out.getOrPut(name) { mutableSetOf() } +=
                    "$name=$value".hashCode()
            }
        }
        return out
    }

    /** Merge per-name fingerprints from several headers /
     *  URL variants into one name -> values map, so a
     *  fresh twin on any spelling is seen beside (never
     *  masked by) a stale copy on another. */
    internal fun mergeFingerprints(
        maps: Iterable<Map<String, Set<Int>>>
    ): Map<String, Set<Int>> {
        val out = mutableMapOf<String, MutableSet<Int>>()
        for (map in maps) {
            for ((name, values) in map) {
                out.getOrPut(name) { mutableSetOf() } += values
            }
        }
        return out
    }

    /**
     * Clear this host's stale clearance BEFORE a fresh
     * unlock session loads the site (row 304): remove it
     * from the shared jar and expire it in the WebView's
     * CookieManager under both host spellings, so the
     * check must be earned again instead of coasting on a
     * dead cookie that the catalog already 403'd with.
     * Session/login cookies are kept. Returns the stale
     * clearance fingerprints seen before clearing — the
     * gate refuses to count those values as a pass even
     * if an expire lags or a domain spelling was missed.
     * Judged per cookie name across the jar and BOTH host
     * spellings. Idempotent within a session: a rotation
     * recomposing the panel gets the same snapshot back
     * WITHOUT re-clearing — clearance earned this session
     * is never wiped by the panel merely reappearing.
     * Idempotent across sessions for one door too
     * ([doorNonce], reviewer P1): reopening the same
     * door after a cancel never re-clears.
     */
    // Door nonces whose stale clearance was already
    // cleared once (reviewer P1): reopening the same
    // door after a cancel — clearance earned, retry
    // never run, so never failed — must not wipe it.
    // Bounded: only the newest few doors can still be
    // reopened, older nonces are forgotten.
    private val clearedDoorNonces = LinkedHashSet<Long>()

    fun clearStaleClearance(
        url: String,
        doorNonce: Long = 0L
    ): Map<String, Set<Int>> {
        sessionStale?.let { if (sessionUrl == url) return it }
        if (!UnlockHostMarker.shouldClearStaleClearance(
                doorNonce, clearedDoorNonces
            )
        ) {
            // Same door reopened: whatever clearance is
            // present is the earned, unfailed one. No
            // stale fingerprints either — the gate must
            // count it as the fresh pass it is.
            if (sessionUrl == url) sessionStale = emptyMap()
            return emptyMap()
        }
        val parsed = url.toHttpUrlOrNull() ?: return emptyMap()
        val staleMaps = mutableListOf<Map<String, Set<Int>>>()
        val jar = runCatching { NetworkHelper.get().cookieJar }
            .getOrNull()
        if (jar != null) {
            val jarHeader = runCatching {
                jar.cookiesFor(parsed)
                    .filter {
                        it.name.lowercase() in CLEARANCE_COOKIES &&
                            it.value.isNotBlank()
                    }
                    .joinToString("; ") { "${it.name}=${it.value}" }
            }.getOrNull()
            staleMaps += clearanceFingerprints(jarHeader)
            runCatching {
                jar.removeNamedCookies(parsed.host, CLEARANCE_COOKIES)
            }
        }
        val manager = runCatching { CookieManager.getInstance() }
            .getOrNull()
        if (manager != null) {
            for (variant in hostVariants(url)) {
                staleMaps += clearanceFingerprints(
                    runCatching { manager.getCookie(variant) }
                        .getOrNull()
                )
                val variantHost = variant.toHttpUrlOrNull()?.host
                    ?: continue
                for (name in CLEARANCE_COOKIES) {
                    // Expire host-only and both Domain
                    // spellings: CookieManager files a
                    // Domain=.example.com clearance where a
                    // host-only expire cannot reach it.
                    val expired = "$name=; Path=/; " +
                        "Expires=Thu, 01 Jan 1970 00:00:00 GMT"
                    runCatching { manager.setCookie(variant, expired) }
                    runCatching {
                        manager.setCookie(
                            variant, "$expired; Domain=$variantHost"
                        )
                    }
                    runCatching {
                        manager.setCookie(
                            variant,
                            "$expired; Domain=." +
                                variantHost.removePrefix("www.")
                        )
                    }
                }
            }
            runCatching { manager.flush() }
        }
        val stale = mergeFingerprints(staleMaps)
        if (sessionUrl == url) sessionStale = stale
        if (doorNonce != 0L) {
            clearedDoorNonces += doorNonce
            while (clearedDoorNonces.size > 8) {
                clearedDoorNonces.remove(
                    clearedDoorNonces.first()
                )
            }
        }
        return stale
    }

    /**
     * True while the WebView is still showing a check page
     * rather than the site: Cloudflare's interstitial title
     * / challenge path, or a generic "checking your
     * browser" title. Clearance cookies can land a beat
     * before the redirect off the check page — completing
     * then would close the overlay mid-bounce and lose the
     * cookies the landing page sets.
     */
    internal fun isChallengePage(url: String?, title: String?): Boolean {
        val u = url.orEmpty().lowercase()
        if (u.contains("/cdn-cgi/challenge") ||
            u.contains("/cdn-cgi/l/chk_") ||
            u.contains("__cf_chl") ||
            u.contains("/.well-known/ddos-guard") ||
            u.contains("challenges.cloudflare.com") ||
            u.contains("/turnstile")
        ) {
            return true
        }
        val t = title.orEmpty().trim().lowercase()
        return t == "just a moment..." ||
            t.startsWith("just a moment") ||
            t.contains("checking your browser") ||
            t.contains("checking if the site connection is secure") ||
            t.contains("attention required") ||
            t.contains("verify you are human") ||
            t.contains("ddos-guard") ||
            t.startsWith("un instant") ||
            t.startsWith("um momento") ||
            t.startsWith("ein moment") ||
            t.startsWith("un momento") ||
            t.startsWith("bir dakika") ||
            t.contains("稍候") ||
            t.contains("お待ちください") ||
            t.contains("잠시만") ||
            t.contains("подождите")
    }

    /**
     * Host spellings worth probing for cookies when the
     * check was solved on [url]: the host itself and its
     * www/bare twin. CookieManager answers per URL and a
     * Domain=.example.com cookie is returned for both —
     * probing both spellings is what makes the capture
     * generic instead of exact-host lucky.
     */
    internal fun hostVariants(url: String): List<String> {
        val parsed = url.toHttpUrlOrNull() ?: return emptyList()
        val host = parsed.host
        val twin = if (host.startsWith("www.")) {
            host.removePrefix("www.")
        } else {
            "www.$host"
        }
        return listOf(host, twin).distinct().map { h ->
            HttpUrl.Builder()
                .scheme(parsed.scheme)
                .host(h)
                .build()
                .toString()
        }
    }

    /** Clearance yes/no for [url] from the shared jar
     *  (names only — values never leave the jar). */
    fun clearanceFor(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        val jar = runCatching { NetworkHelper.get().cookieJar }
            .getOrNull() ?: return false
        return runCatching {
            jar.cookiesFor(parsed).any {
                it.name.lowercase() in CLEARANCE_COOKIES &&
                    it.value.isNotBlank()
            }
        }.getOrDefault(false)
    }

    /** Cookie count for [url] in the shared jar. */
    fun cookieCountFor(url: String): Int {
        val parsed = url.toHttpUrlOrNull() ?: return 0
        val jar = runCatching { NetworkHelper.get().cookieJar }
            .getOrNull() ?: return 0
        return runCatching { jar.cookiesFor(parsed).size }
            .getOrDefault(0)
    }

    /**
     * Cookie-count dedupe (patch6 reviewer P2): capture
     * probes every visited URL plus its www/bare twin,
     * and a Domain cookie answers on both spellings —
     * importing and counting it per probe inflated
     * "Saved N cookies" and rewrote the same jar entry.
     * Given the identities already captured this capture
     * ([seen]: import-domain|name -> value), returns the
     * pairs still worth importing for [domain] (new
     * identities, plus a changed value under a known
     * identity) and how many of them are NEW identities
     * — the honest addition to the saved count. [seen]
     * is updated in place.
     */
    internal fun freshCookiePairs(
        domain: String,
        header: String?,
        seen: MutableMap<String, String>
    ): Pair<List<Pair<String, String>>, Int> {
        if (header.isNullOrBlank()) return emptyList<Pair<String, String>>() to 0
        val pairs = mutableListOf<Pair<String, String>>()
        var newIdentities = 0
        for (part in header.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val name = part.substring(0, eq).trim()
            val value = part.substring(eq + 1).trim()
            if (name.isEmpty() ||
                name.any { it.isWhitespace() }
            ) {
                continue
            }
            val identity = domain.lowercase() + "|" +
                name.lowercase()
            val previous = seen[identity]
            if (previous == value) continue
            if (previous == null) newIdentities++
            seen[identity] = value
            pairs += name to value
        }
        return pairs to newIdentities
    }

    /**
     * Capture the WebView's cookies for every URL in [urls]
     * (plus each one's www/bare twin) into the shared
     * extension cookie jar. Returns the total stored.
     * Main-thread friendly: CookieManager reads are cheap
     * and the jar write is a small SharedPreferences edit.
     */
    fun captureCookies(
        urls: Collection<String>,
        includeClearance: Boolean = true
    ): Int {
        val jar = runCatching { NetworkHelper.get().cookieJar }
            .getOrNull() ?: return 0
        val manager = runCatching { CookieManager.getInstance() }
            .getOrNull() ?: return 0
        var stored = 0
        // One count per real cookie identity across every
        // probe spelling (patch6 dedupe, above).
        val seenCookies = mutableMapOf<String, String>()
        val probes = LinkedHashSet<String>()
        for (url in urls) {
            probes += url
            probes += hostVariants(url)
        }
        for (probe in probes) {
            val parsed = probe.toHttpUrlOrNull() ?: continue
            var header = runCatching { manager.getCookie(probe) }
                .getOrNull()
            if (!includeClearance && header != null) {
                // Closing before a true pass must not import
                // an unverified clearance into the jar (it
                // would also refresh its 30-day TTL and be
                // replayed as if earned — row 304). Ordinary
                // cookies still ride in.
                header = header.split(';')
                    .map { it.trim() }
                    .filter { part ->
                        val eq = part.indexOf('=')
                        eq <= 0 || part.substring(0, eq).trim()
                            .lowercase() !in CLEARANCE_COOKIES
                    }
                    .joinToString("; ")
                    .ifBlank { null }
            }
            val (pairs, newIdentities) = freshCookiePairs(
                eu.kanade.tachiyomi.network.AndroidCookieJar
                    .importDomainFor(parsed.host),
                header,
                seenCookies
            )
            if (pairs.isNotEmpty()) {
                val imported = jar.importCookieHeader(
                    parsed,
                    pairs.joinToString("; ") {
                        "${it.first}=${it.second}"
                    }
                )
                // Changed-value re-imports refresh the jar
                // entry but are not new cookies saved.
                stored += minOf(imported, newIdentities)
            }
        }
        runCatching { manager.flush() }
        return stored
    }

    /** Snapshot current clearance fingerprints across
     *  [urls] and their www/bare twins without clearing
     *  anything — used by SESSION-mode Unlock so newly
     *  earned clearance cookies are kept on Done while
     *  stale pre-existing ones are not re-imported. */
    fun snapshotClearanceFingerprints(
        urls: Collection<String>
    ): Map<String, Set<Int>> {
        val manager = runCatching { CookieManager.getInstance() }
            .getOrNull() ?: return emptyMap()
        val maps = mutableListOf<Map<String, Set<Int>>>()
        val probes = LinkedHashSet<String>()
        for (url in urls) {
            probes += url
            probes += hostVariants(url)
        }
        for (probe in probes) {
            maps += clearanceFingerprints(
                runCatching { manager.getCookie(probe) }.getOrNull()
            )
        }
        return mergeFingerprints(maps)
    }

    /** Capture ordinary cookies plus any clearance cookie
     *  whose value was freshly earned/changed compared to
     *  [baselineClearance]. Stale pre-existing clearance
     *  values are skipped honestly. */
    fun captureCookiesWithFreshClearance(
        urls: Collection<String>,
        baselineClearance: Map<String, Set<Int>>
    ): Int {
        val jar = runCatching { NetworkHelper.get().cookieJar }
            .getOrNull() ?: return 0
        val manager = runCatching { CookieManager.getInstance() }
            .getOrNull() ?: return 0
        var stored = 0
        val seenCookies = mutableMapOf<String, String>()
        val probes = LinkedHashSet<String>()
        for (url in urls) {
            probes += url
            probes += hostVariants(url)
        }
        for (probe in probes) {
            val parsed = probe.toHttpUrlOrNull() ?: continue
            val rawHeader = runCatching { manager.getCookie(probe) }
                .getOrNull() ?: continue
            val filtered = rawHeader.split(';')
                .map { it.trim() }
                .filter { part ->
                    val eq = part.indexOf('=')
                    if (eq <= 0) return@filter false
                    val name = part.substring(0, eq).trim().lowercase()
                    val value = part.substring(eq + 1).trim()
                    if (name !in CLEARANCE_COOKIES) return@filter true
                    val fp = "$name=$value".hashCode()
                    value.isNotEmpty() &&
                        fp !in baselineClearance[name].orEmpty()
                }
                .joinToString("; ")
                .ifBlank { null }
            val (pairs, newIdentities) = freshCookiePairs(
                eu.kanade.tachiyomi.network.AndroidCookieJar
                    .importDomainFor(parsed.host),
                filtered,
                seenCookies
            )
            if (pairs.isNotEmpty()) {
                val imported = jar.importCookieHeader(
                    parsed,
                    pairs.joinToString("; ") {
                        "${it.first}=${it.second}"
                    }
                )
                stored += minOf(imported, newIdentities)
            }
        }
        runCatching { manager.flush() }
        return stored
    }

    /**
     * True-pass replay (Patch 4): GET the exact
     * failing page through OkHttp with the cookies
     * captured from the WebView (CookieManager, fresh
     * this session, winning over the jar's copies)
     * and the exact User-Agent the WebView earned
     * them under ([capturedUserAgent]). Only a
     * non-challenge response passes ([UnlockReplay]
     * judges); page-finished in the WebView proves
     * nothing here. Bounded: one call, short timeouts,
     * body read capped, no cache (a cached check page
     * must never answer), redirects followed and the
     * FINAL hop judged. A passed replay's rotated
     * cookies are imported into the jar so the retry
     * presents exactly what just proved itself; a
     * failed/challenge replay imports nothing.
     * Runs on the caller's IO dispatcher. Cookie and
     * URL values never leave this call.
     */
    fun replayExactRequest(
        plan: UnlockReplay.Plan,
        capturedUserAgent: String?
    ): UnlockReplay.Verdict {
        val target = plan.url.toHttpUrlOrNull()
            ?: return UnlockReplay.Verdict.FAILED
        if (UnlockHostMarker.isPrivateOrLoopbackHost(
                target.host
            )
        ) {
            return UnlockReplay.Verdict.FAILED
        }
        val network = runCatching { NetworkHelper.get() }
            .getOrNull() ?: return UnlockReplay.Verdict.FAILED
        val manager = runCatching {
            CookieManager.getInstance()
        }.getOrNull()
        // Captured cookies: jar first, WebView's fresh
        // copies last (they win per name in the merge).
        val jarHeader = runCatching {
            network.cookieJar.loadForRequest(target)
                .joinToString("; ") {
                    "${it.name}=${it.value}"
                }
        }.getOrNull()
        val webHeaders = (listOf(plan.url) +
            hostVariants(plan.url)).map { probe ->
            runCatching { manager?.getCookie(probe) }
                .getOrNull()
        }
        val cookieHeader = UnlockReplay.mergeCookieHeaders(
            listOf(jarHeader) + webHeaders
        )
        val ua = capturedUserAgent?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: runCatching {
                network.defaultUserAgentProvider()
            }.getOrNull()
        val requestBuilder = okhttp3.Request.Builder()
            .url(target)
            .get()
            .cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
            .header(
                "Accept",
                "text/html,application/xhtml+xml," +
                    "application/json;q=0.9,*/*;q=0.8"
            )
        if (ua != null) {
            requestBuilder.header("User-Agent", ua)
        }
        if (cookieHeader != null) {
            requestBuilder.header("Cookie", cookieHeader)
        }
        // No app interceptors on this road: no domain
        // rewrite (the exact page is already on the
        // effective host), no deadline registration, no
        // ledger line claiming a source call. Same DNS
        // and connection pool as the shared client.
        val client = network.client.newBuilder()
            .apply {
                interceptors().clear()
                networkInterceptors().clear()
            }
            .cookieJar(okhttp3.CookieJar.NO_COOKIES)
            .cache(null)
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        return try {
            client.newCall(requestBuilder.build())
                .execute().use { response ->
                    val snippet = runCatching {
                        response.body?.byteStream()?.use {
                            stream ->
                            val buffer = ByteArray(65_536)
                            var total = 0
                            while (total < buffer.size) {
                                val read = stream.read(
                                    buffer, total,
                                    buffer.size - total
                                )
                                if (read < 0) break
                                total += read
                            }
                            String(
                                buffer, 0, total,
                                Charsets.UTF_8
                            )
                        }
                    }.getOrNull()
                    val verdict = UnlockReplay.judge(
                        targetUrl = plan.url,
                        finalUrl = response.request.url
                            .toString(),
                        statusCode = response.code,
                        cfMitigated = response.header(
                            "cf-mitigated"
                        ),
                        bodySnippet = snippet
                    )
                    if (verdict ==
                        UnlockReplay.Verdict.PASSED
                    ) {
                        // Rotated cookies from the proved
                        // response ride into the jar for
                        // the retry (names/values only,
                        // final host only).
                        val pairs = response.headers(
                            "Set-Cookie"
                        ).mapNotNull { header ->
                            val first = header
                                .substringBefore(';').trim()
                            first.takeIf {
                                it.contains('=')
                            }
                        }
                        if (pairs.isNotEmpty()) {
                            runCatching {
                                network.cookieJar
                                    .importCookieHeader(
                                        response.request.url,
                                        pairs.joinToString(
                                            "; "
                                        )
                                    )
                            }
                        }
                    }
                    verdict
                }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) {
                throw t
            }
            UnlockReplay.Verdict.FAILED
        }
    }

    /**
     * UA lockstep (Patch 4): remember the exact UA
     * this session earned clearance under for every
     * host it visited, so OkHttp replays that UA for
     * those hosts (NetworkHelper.applyUserAgent).
     * Called only on a finished unlock, never on a
     * cancel that earned nothing.
     */
    fun rememberCapturedUserAgent(
        urls: Collection<String>,
        capturedUserAgent: String?
    ) {
        val ua = capturedUserAgent?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return
        val network = runCatching { NetworkHelper.get() }
            .getOrNull() ?: return
        for (url in urls) {
            val host = url.toHttpUrlOrNull()?.host
                ?: continue
            runCatching {
                network.rememberUnlockUserAgent(host, ua)
            }
        }
    }

    /**
     * Seed the WebView with cookies the jar already holds
     * for [url], so a site logged into through extension
     * HTTP does not start from a blank browser. Clearance
     * cookies are NEVER seeded (row 304): the panel only
     * opens because the catalog was just blocked, so any
     * clearance in the jar is the dead one — seeding it
     * made the old panel auto-close on the first poll as
     * if the check had passed. Clearance is earned fresh
     * in the WebView, then captured back into the same
     * jar under the same User-Agent extension HTTP uses.
     */
    fun seedWebViewCookies(url: String) {
        val parsed = url.toHttpUrlOrNull() ?: return
        val jar = runCatching { NetworkHelper.get().cookieJar }
            .getOrNull() ?: return
        val manager = runCatching { CookieManager.getInstance() }
            .getOrNull() ?: return
        for (cookie in jar.cookiesFor(parsed)) {
            if (cookie.name.lowercase() in CLEARANCE_COOKIES) {
                continue
            }
            // CookieManager wants a Set-Cookie shaped value;
            // name=value + Domain/Path is enough for it to
            // file the cookie where getCookie will find it.
            val value = "${cookie.name}=${cookie.value}" +
                "; Domain=${cookie.domain}; Path=${cookie.path}" +
                if (cookie.secure) "; Secure" else ""
            runCatching { manager.setCookie(url, value) }
        }
        runCatching { manager.flush() }
    }
}
