package eu.kanade.tachiyomi.network

import android.content.Context
import android.preference.PreferenceManager
import okhttp3.Cache
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.File
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.ThreadContextElement

/** DNS modes for the DNS-over-HTTPS setting (Settings → Connection). */
const val DNS_MODE_CLOUDFLARE = "cloudflare"
const val DNS_MODE_GOOGLE = "google"
const val DNS_MODE_ADGUARD = "adguard"
const val DNS_MODE_QUAD9 = "quad9"
const val DNS_MODE_NEXTDNS = "nextdns"
const val DNS_MODE_OFF = "off"
const val DNS_MODE_CUSTOM = "custom"
const val PREF_DNS_CUSTOM_URL = "dns_custom_url"
const val PREF_DNS_MODE = "dns_mode"

/**
 * Turn whatever the viewer typed/pasted for a custom DNS into
 * a real DNS-over-HTTPS URL, or null when it cannot be one.
 * Nobody should have to know the https://…/dns-query shape:
 * the well-known plain names convert to their preset
 * endpoints ("one.one.one.one", "dns.adguard.com",
 * "dns.quad9.net", "8.8.8.8"…), a NextDNS address carrying
 * its config id converts to that config's endpoint, and any
 * other bare host (optionally with a path) becomes
 * https://host/path ("/dns-query" when no path was given).
 * A bare "dns.nextdns.io" has no config id in it, so it
 * honestly returns null — the Settings dialog asks for the
 * id instead of inventing one.
 */
fun normalizeDnsInput(raw: String?): String? {
    val input = raw?.trim()?.takeIf { it.isNotEmpty() }
        ?: return null
    if (input.contains(' ') || input.contains('\t')) return null
    // Fragment is never sent to a server; drop it. The query
    // is KEPT (reviewer P2): some DoH endpoints carry a
    // token/config in it, and silently dropping it — or a
    // non-default port — produced a different endpoint than
    // the viewer pasted.
    val noFragment = input.substringBefore('#')
    val schemeEnd = noFragment.indexOf("://")
    val noScheme = if (schemeEnd >= 0) {
        val scheme = noFragment.substring(0, schemeEnd)
        if (!scheme.equals("https", true) &&
            !scheme.equals("http", true)
        ) {
            return null
        }
        noFragment.substring(schemeEnd + 3)
    } else {
        noFragment
    }
    val authorityEnd = noScheme.indexOfFirst { it == '/' || it == '?' }
        .let { if (it < 0) noScheme.length else it }
    // Userinfo (a possible secret) never survives into the
    // stored endpoint, as before.
    val authority = noScheme.substring(0, authorityEnd)
        .substringAfterLast('@')
    val rest = noScheme.substring(authorityEnd)
    val path = rest.substringBefore('?').trim('/')
    val query = rest.substringAfter('?', "")
        .takeIf { it.isNotEmpty() }
    // Host + optional port, bracketed IPv6 included.
    val host: String
    val port: Int?
    if (authority.startsWith("[")) {
        val close = authority.indexOf(']')
        if (close < 0) return null
        host = authority.substring(0, close + 1).lowercase()
        val tail = authority.substring(close + 1)
        port = when {
            tail.isEmpty() -> null
            tail.startsWith(":") ->
                tail.substring(1).toIntOrNull() ?: return null
            else -> return null
        }
    } else {
        val colon = authority.lastIndexOf(':')
        if (colon >= 0) {
            host = authority.substring(0, colon)
                .lowercase().trimEnd('.')
            port = authority.substring(colon + 1)
                .toIntOrNull() ?: return null
        } else {
            host = authority.lowercase().trimEnd('.')
            port = null
        }
    }
    if (port != null && port !in 1..65535) return null
    if (host.isEmpty() ||
        (!host.contains('.') && !host.startsWith("[") &&
            host !in setOf(
                "adguard", "quad9", "nextdns", "cloudflare", "google"
            ))
    ) {
        return null
    }
    // Assemble https://host[:port]/path[?query]; the default
    // 443 is dropped, every other port is preserved.
    fun endpoint(
        endpointHost: String,
        defaultPath: String,
        pathOverride: String? = null
    ): String {
        val usePath = pathOverride ?: path.ifEmpty { defaultPath }
        val portPart = if (port != null && port != 443) {
            ":$port"
        } else {
            ""
        }
        val queryPart = if (query != null) "?$query" else ""
        return "https://$endpointHost$portPart/$usePath$queryPart"
    }
    return when (host) {
        "one.one.one.one", "1.1.1.1", "1.0.0.1",
        "cloudflare-dns.com", "cloudflare" ->
            endpoint("cloudflare-dns.com", "dns-query")
        "dns.google", "8.8.8.8", "8.8.4.4", "google" ->
            endpoint("dns.google", "dns-query")
        "dns.adguard.com", "dns.adguard-dns.com",
        "94.140.14.14", "94.140.15.15", "adguard" ->
            endpoint("dns.adguard-dns.com", "dns-query")
        "dns.quad9.net", "9.9.9.9", "149.112.112.112",
        "quad9" ->
            endpoint("dns.quad9.net", "dns-query")
        "dns.nextdns.io", "nextdns.io", "nextdns" -> {
            // The first path segment IS the config id; without
            // one there is no endpoint to build (never fake it).
            val id = path.substringBefore('/').lowercase()
            if (id.matches(Regex("[a-z0-9]{4,32}"))) {
                // Any extra path/query/port the viewer gave
                // is preserved past the id (id lowercased,
                // as NextDNS issues it).
                val restPath = path.substringAfter('/', "")
                endpoint(
                    "dns.nextdns.io", id,
                    pathOverride = if (restPath.isEmpty()) {
                        id
                    } else {
                        "$id/$restPath"
                    }
                )
            } else {
                null
            }
        }
        else -> {
            // A host must look like one: dot-separated labels
            // of letters/digits/hyphens, or a bracketed IPv6.
            val ipv6 = host.startsWith("[") && host.endsWith("]") &&
                host.contains(':')
            if (!ipv6 && !host.matches(
                    Regex("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+")
                )
            ) {
                null
            } else {
                endpoint(host, "dns-query")
            }
        }
    }
}

/** The NextDNS config id inside a stored custom URL, or ""
 *  when the stored value is not a NextDNS endpoint — the
 *  dialog prefills from this and never shows a made-up id.
 *  Port/query past the id do not hide it. */
fun nextDnsIdOf(url: String?): String {
    val normalized = normalizeDnsInput(url) ?: return ""
    val prefix = "https://dns.nextdns.io"
    if (!normalized.startsWith(prefix)) return ""
    val tail = normalized.removePrefix(prefix)
    val pathPart = when {
        tail.startsWith("/") -> tail.substring(1)
        tail.startsWith(":") ->
            tail.substringAfter('/', "")
        else -> return ""
    }
    return pathPart.substringBefore('/').substringBefore('?')
}

/**
 * A [Dns] whose delegate can be swapped at runtime. Every client in
 * the app resolves through ONE SwappableDns instance, so changing
 * the DNS mode takes effect on the next lookup everywhere — even in
 * extension sources that captured their OkHttpClient long ago (they
 * hold the client, but each new connection still asks its Dns).
 */
class SwappableDns(private val provider: (String) -> Dns) : Dns {
    @Volatile
    private var delegate: Dns = Dns.SYSTEM

    @Volatile
    var mode: String = DNS_MODE_CLOUDFLARE
        private set

    fun setMode(newMode: String) {
        mode = newMode
        delegate = provider(newMode)
    }

    override fun lookup(hostname: String): List<InetAddress> = delegate.lookup(hostname)
}

/**
 * Host-side network helper. Extensions get a shared OkHttpClient through
 * this class (via [AnimeHttpSource.network] and the Injekt registry).
 * Xanyme supplies the app context once at startup.
 *
 * The shared client carries a persistent cookie jar ([AndroidCookieJar]),
 * a 10 MB disk cache, and a User-Agent interceptor that adds the default
 * UA only when the request does not already carry one — the same shape
 * as Aniyomi's NetworkHelper.
 *
 * DNS-over-HTTPS (1.1.4): lookups default to Cloudflare over HTTPS,
 * the way Aniyomi does it. The owner's ISP resolver sinkholes source
 * domains (two unrelated source domains resolved to one dead address
 * in the ISP's own range while the sites were up), so resolving
 * through the ISP is not an option for source traffic. The mode is a
 * Settings choice — Cloudflare / Google / Off — persisted in the
 * default SharedPreferences and applied live through [SwappableDns].
 */
/** Primary resolver with a system fallback (1.18.2 custom
 *  DNS): a wrong/unreachable custom DoH must never silently
 *  break all networking — lookups fall back to system DNS
 *  and the Settings screen says so in plain words. */
class FallbackDns(private val primary: Dns) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        try {
            primary.lookup(hostname).ifEmpty {
                Dns.SYSTEM.lookup(hostname)
            }
        } catch (e: Exception) {
            Dns.SYSTEM.lookup(hostname)
        }
}


/**
 * One deadline road for every host client shape
 * (1.22.54 Patch 1): super.client (scoped),
 * network.client and cloudflareClient (shared
 * interceptor), and Seanime fetch (scoped) all read
 * the candidate deadline the bridge registered for
 * the source, shrink their per-request timeouts to
 * what remains, and register their OkHttp call so
 * abandoning the candidate CANCELS the actual HTTP
 * call — extension HTTP dies at the candidate
 * deadline instead of lingering and poisoning
 * siblings. Honest limit: a source that builds a
 * brand-new OkHttpClient with none of the host
 * interceptors cannot be cancelled from here; the
 * walk still moves on at the deadline and the manual
 * lane is never cap-refused behind it.
 */
object RequestDeadline {
    class Entry internal constructor(
        val token: Long,
        val sourceId: Long,
        val deadlineAtMs: Long,
        val manual: Boolean,
        // Nesting depth in the candidate tree (stage >
        // walk > hoster leg). Parallel siblings share a
        // depth; that is how an unattributed request
        // knows it cannot be told apart from a sibling.
        val depth: Int = 0,
        // Exact parent candidate (the entry attributed
        // on this thread when begin ran), or null for a
        // root. A serial stage > leg chain is then a
        // fact, not a depth guess: unattributed HTTP
        // rides the deepest leg only when every live
        // entry sits on ONE unbranched chain.
        val parentToken: Long? = null
    ) {
        // Abandoned candidate: its HTTP is cancelled
        // and it must NEVER govern a later request.
        // The entry object outlives abandonment until
        // the lingering child thread dies; without
        // this flag its past deadline shrank every
        // later same-source (and shared-client)
        // request to 1ms — a manual retry after a
        // slow source could never play (reviewer P0).
        val cancelled =
            java.util.concurrent.atomic.AtomicBoolean(false)
    }

    private val seq =
        java.util.concurrent.atomic.AtomicLong(0L)
    private val entries =
        java.util.concurrent.ConcurrentHashMap<
            Long, Entry>()
    private val calls =
        java.util.concurrent.ConcurrentHashMap<
            Long, MutableSet<okhttp3.Call>>()

    // Per-candidate attribution (second-review P1):
    // parallel candidates of ONE source each carry
    // their own entry in the coroutine context, the
    // way SourceUrlContext carries the source base.
    // The interceptor runs on the thread executing
    // the extension's call, so the ThreadLocal half
    // names exactly whose HTTP this is — abandoning
    // one candidate cancels ONLY its own calls,
    // never a sibling's. Before this, the shared
    // client attributed every parallel sibling to
    // the earliest deadline and one abandon killed
    // them all.
    @PublishedApi internal val local =
        ThreadLocal<Entry?>()

    /** The candidate this thread is working for. */
    fun currentEntry(): Entry? = local.get()

    /** Coroutine element carrying [entry]; install
     *  it on the candidate's own child job. */
    fun element(entry: Entry): CoroutineContext =
        DeadlineContextElement(entry)

    /** Plain-thread road (Seanime's executor): run
     *  [block] attributed to [entry], restoring
     *  whatever attribution the thread had. */
    inline fun <T> withEntry(
        entry: Entry?, block: () -> T
    ): T {
        val previous = local.get()
        if (entry != null) local.set(entry)
        else local.remove()
        try {
            return block()
        } finally {
            if (previous != null) local.set(previous)
            else local.remove()
        }
    }

    fun begin(
        sourceId: Long, budgetMs: Long, manual: Boolean
    ): Entry {
        val entry = Entry(
            seq.incrementAndGet(), sourceId,
            System.currentTimeMillis() +
                budgetMs.coerceAtLeast(1L),
            manual,
            depth = (local.get()?.depth ?: -1) + 1,
            parentToken = local.get()?.token
        )
        entries[entry.token] = entry
        return entry
    }

    fun end(entry: Entry) {
        entries.remove(entry.token)
        calls.remove(entry.token)
    }

    /** Entries that may still govern a NEW request:
     *  not cancelled and deadline not yet past. An
     *  abandoned/expired candidate governs nothing. */
    private fun liveEntries(): List<Entry> {
        val now = System.currentTimeMillis()
        return entries.values.filter {
            !it.cancelled.get() && it.deadlineAtMs > now
        }
    }

    /** Exact attribution or none (1.23.18): this
     *  thread's own entry, else the single live entry
     *  in scope, else the deepest entry of ONE serial
     *  chain (stage > hoster leg, parent recorded at
     *  begin — the AnimeX serial shape, where the leg
     *  is the only candidate that can be running).
     *  Depth-guessing stays gone: parallel siblings
     *  branch the chain (or stand as separate roots)
     *  and govern NOTHING unattributed, because a
     *  guess here cancels a sibling's calls on
     *  abandon. A chain spanning sources governs
     *  nothing either. No attribution keeps the
     *  client's own timeouts; the walk still moves on
     *  at its deadline. */
    private fun singleLive(
        live: List<Entry>
    ): Entry? {
        if (live.size <= 1) return live.singleOrNull()
        if (live.map { it.sourceId }.distinct().size != 1) {
            return null
        }
        val byToken = live.associateBy { it.token }
        // Roots: no parent, or parent already ended /
        // expired out of the live set.
        val roots = live.filter {
            it.parentToken == null ||
                it.parentToken !in byToken
        }
        if (roots.size != 1) return null
        var current = roots[0]
        var seen = 0
        while (true) {
            seen++
            if (seen > live.size) return null
            val children = live.filter {
                it.parentToken == current.token
            }
            when (children.size) {
                0 -> return if (seen == live.size) {
                    current
                } else {
                    null
                }
                1 -> current = children[0]
                else -> return null
            }
        }
    }

    /** The governing entry for a source: this
     *  candidate's own entry when the context names
     *  one for the source (even cancelled/expired —
     *  its late HTTP dies with it, never rides a
     *  sibling's budget), else the single live entry
     *  for that source, else none. Cross-source
     *  entries never govern. */
    fun governing(sourceId: Long): Entry? {
        local.get()?.takeIf {
            it.sourceId == sourceId
        }?.let { return it }
        if (local.get() != null) return null
        return singleLive(
            liveEntries().filter {
                it.sourceId == sourceId
            }
        )
    }

    /** Governing entry when the client shape does not
     *  know its source (network.client /
     *  cloudflareClient): this candidate's own entry
     *  from the context, else the single live entry
     *  overall, else none. Playback/download app-road
     *  calls carry a marker and are never attributed. */
    fun governingUnknownSource(): Entry? =
        local.get() ?: singleLive(liveEntries())

    /** Attribution label for the call ledger
     *  (1.23.18): mismatch is VISIBLE, never silent —
     *  "exact", "single-live", "unattributed",
     *  "other-source" or "global" (the shared-client
     *  road, sourceId 0). Hosts/counts only. */
    fun attributionOf(sourceId: Long): String {
        val own = local.get()
        return when {
            // Global road (sourceId 0, shared client):
            // it legitimately carries any source's and
            // the app's own traffic, so a live entry
            // for a real source is not a mismatch —
            // "other-source" here was a mislabel (P2).
            // "global" stays visible in the ledger
            // line, honestly unnamed-source.
            sourceId == 0L -> "global"
            own != null && own.sourceId == sourceId ->
                "exact"
            own != null -> "other-source"
            governing(sourceId) != null -> "single-live"
            else -> "unattributed"
        }
    }

    /** Remaining budget of THIS candidate (context
     *  first), else the single live candidate for the
     *  source — exact or none, same rule as governing.
     *  Negative when already expired: callers sizing
     *  a provider timeout must see the expiry, not
     *  fall back to a long default. */
    fun remainingMs(sourceId: Long): Long? {
        val own = local.get()?.takeIf {
            it.sourceId == sourceId &&
                !it.cancelled.get()
        }
        val entry = own ?: if (local.get() != null) {
            null
        } else {
            singleLive(
                entries.values.filter {
                    it.sourceId == sourceId &&
                        !it.cancelled.get() &&
                        it.deadlineAtMs >
                        System.currentTimeMillis()
                }
            )
        }
        return entry?.let {
            it.deadlineAtMs -
                System.currentTimeMillis()
        }
    }

    fun isManual(sourceId: Long): Boolean {
        local.get()?.takeIf {
            it.sourceId == sourceId &&
                !it.cancelled.get()
        }?.let { return it.manual }
        if (local.get() != null) return false
        return singleLive(
            entries.values.filter {
                it.sourceId == sourceId &&
                    !it.cancelled.get() &&
                    it.deadlineAtMs >
                    System.currentTimeMillis()
            }
        )?.manual ?: false
    }

    fun registerCall(entry: Entry?, call: okhttp3.Call) {
        if (entry == null) return
        if (entry.cancelled.get()) {
            // Started after abandonment: dies now,
            // never runs past the candidate.
            runCatching { call.cancel() }
            return
        }
        calls.computeIfAbsent(entry.token) {
            java.util.Collections.newSetFromMap(
                java.util.concurrent.ConcurrentHashMap()
            )
        } += call
        // Abandon raced the registration.
        if (entry.cancelled.get()) {
            runCatching { call.cancel() }
        }
    }

    fun unregisterCall(entry: Entry?, call: okhttp3.Call) {
        if (entry == null) return
        calls[entry.token]?.remove(call)
    }

    /** Cancel every HTTP call this candidate started
     *  and stop it governing any later request. */
    fun cancel(entry: Entry) {
        entry.cancelled.set(true)
        calls[entry.token]?.toList()?.forEach { call ->
            runCatching { call.cancel() }
        }
    }

    fun cancelSource(sourceId: Long) {
        entries.values
            .filter { it.sourceId == sourceId }
            .forEach { cancel(it) }
    }

    /** Shrink a chain's timeouts to the deadline that
     *  remains (never lengthen past the client's own). */
    fun applyToChain(
        chain: Interceptor.Chain, entry: Entry?
    ): Interceptor.Chain {
        if (entry == null) return chain
        val remaining = (entry.deadlineAtMs -
            System.currentTimeMillis())
            .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        var out = chain
        if (remaining < chain.connectTimeoutMillis()) {
            out = out.withConnectTimeout(
                remaining, TimeUnit.MILLISECONDS
            )
        }
        if (remaining < chain.readTimeoutMillis()) {
            out = out.withReadTimeout(
                remaining, TimeUnit.MILLISECONDS
            )
        }
        if (remaining < chain.writeTimeoutMillis()) {
            out = out.withWriteTimeout(
                remaining, TimeUnit.MILLISECONDS
            )
        }
        return out
    }
}

/** Coroutine-context half of deadline attribution:
 *  re-installs the candidate entry on every resume,
 *  restores the previous one on suspend — parallel
 *  siblings resuming on shared IO threads each read
 *  their OWN entry. */
internal class DeadlineContextElement(
    private val entry: RequestDeadline.Entry
) : ThreadContextElement<RequestDeadline.Entry?>,
    CoroutineContext.Element {
    companion object Key :
        CoroutineContext.Key<DeadlineContextElement>

    override val key: CoroutineContext.Key<*> get() = Key

    override fun updateThreadContext(
        context: CoroutineContext
    ): RequestDeadline.Entry? {
        val previous = RequestDeadline.local.get()
        RequestDeadline.local.set(entry)
        return previous
    }

    override fun restoreThreadContext(
        context: CoroutineContext,
        oldState: RequestDeadline.Entry?
    ) {
        if (oldState != null) {
            RequestDeadline.local.set(oldState)
        } else {
            RequestDeadline.local.remove()
        }
    }
}

class NetworkHelper(context: Context) {

    private val appContext: Context = context.applicationContext

    /**
     * The one cookie jar every extension client shares.
     * Public so the WebView unlock (SourceWebUnlock) can
     * import cookies earned solving a site's check and seed
     * the unlock page with cookies already held — solve
     * once in the WebView, reuse in extension HTTP.
     */
    val cookieJar = AndroidCookieJar(appContext)

    // UA lockstep (1.22.55 Patch 4): clearance earned
    // in the Unlock WebView is bound to the exact
    // User-Agent that earned it. The panel captures
    // that UA and it is replayed here for that host
    // (www/bare twins share one entry), overriding a
    // source's own per-request UA on that host only —
    // a mismatched UA is the classic reason a solved
    // check "doesn't stick" on the app road. Every
    // other host is untouched: one map lookup, the
    // happy playback path pays nothing. Reviewer
    // fix: entries EXPIRE (30 days, about a
    // clearance cookie's own lifetime) — a lockstep
    // UA remembered forever would keep overriding
    // a source's own UA on that host long after
    // the clearance died, with no way to clear it.
    // Bounded to the newest few hosts.
    private val unlockUserAgents =
        java.util.concurrent.ConcurrentHashMap<String, String>()
    private val unlockUserAgentAt =
        java.util.concurrent.ConcurrentHashMap<String, Long>()

    init {
        runCatching {
            val prefs = appContext.getSharedPreferences(
                "unlock_ua_lockstep", Context.MODE_PRIVATE
            )
            val now = System.currentTimeMillis()
            for ((host, ua) in prefs.all) {
                val key = com.xanyme.app.data.UnlockReplay
                    .userAgentHostKey(host)
                // Stored as "<earnedAtMs>|<ua>".
                val value = ua as? String
                val at = value?.substringBefore('|')
                    ?.toLongOrNull()
                val agent = value?.substringAfter('|', "")
                if (key != null && at != null &&
                    !agent.isNullOrBlank() &&
                    now - at < UNLOCK_UA_TTL_MS
                ) {
                    unlockUserAgents[key] = agent
                    unlockUserAgentAt[key] = at
                }
            }
        }
    }

    /** Record the UA an Unlock session earned its
     *  clearance under, for [host] and its twin. */
    fun rememberUnlockUserAgent(host: String, userAgent: String) {
        // Browse isolation: lockstep belongs to the
        // Unlock HOME host only. An API subdomain
        // (graphql./api.) the WebView happened to visit
        // never earns a lockstep entry — replaying a
        // WebView UA there overrode the source's own
        // exact headers on the catalog API.
        if (isApiSubdomainHost(host)) return
        val key = com.xanyme.app.data.UnlockReplay
            .userAgentHostKey(host) ?: return
        val ua = userAgent.trim()
            .takeIf { it.isNotEmpty() && it.length <= 512 }
            ?: return
        val now = System.currentTimeMillis()
        unlockUserAgents[key] = ua
        unlockUserAgentAt[key] = now
        runCatching {
            val prefs = appContext.getSharedPreferences(
                "unlock_ua_lockstep", Context.MODE_PRIVATE
            )
            val edit = prefs.edit()
                .putString(key, "$now|$ua")
            // Bounded: forget hosts beyond the newest
            // few (their clearance has long expired).
            val keys = prefs.all.keys + key
            if (keys.size > 16) {
                for (old in keys.take(keys.size - 16)) {
                    if (old != key) {
                        edit.remove(old)
                        unlockUserAgents.remove(old)
                        unlockUserAgentAt.remove(old)
                    }
                }
            }
            edit.apply()
        }
    }

    /** The lockstep UA for [host], or null when
     *  none stands or it has expired. */
    fun unlockUserAgentFor(host: String): String? {
        // Stale API-subdomain entries from older
        // builds are inert: lockstep never applies
        // to an API door, the source's own UA stands.
        if (isApiSubdomainHost(host)) return null
        val key = com.xanyme.app.data.UnlockReplay
            .userAgentHostKey(host) ?: return null
        val at = unlockUserAgentAt[key] ?: return null
        if (System.currentTimeMillis() - at >=
            UNLOCK_UA_TTL_MS
        ) {
            unlockUserAgents.remove(key)
            unlockUserAgentAt.remove(key)
            return null
        }
        return unlockUserAgents[key]
    }

    /** Forget stored Unlock UA lockstep entries for
     *  [host]'s whole family (home, www twin and any
     *  subdomain entry, API doors included) — clearing
     *  a home host must not leave a stale subdomain
     *  lockstep behind to poison Browse again. */
    fun clearUnlockUserAgentFor(host: String) {
        val root = hostFamilyRoot(host)
        if (root.isEmpty()) return
        val doomed = (unlockUserAgents.keys +
            unlockUserAgentAt.keys)
            .filter { isHostInFamily(it, root) }
            .toSet()
        doomed.forEach {
            unlockUserAgents.remove(it)
            unlockUserAgentAt.remove(it)
        }
        runCatching {
            val prefs = appContext.getSharedPreferences(
                "unlock_ua_lockstep", Context.MODE_PRIVATE
            )
            val edit = prefs.edit()
            (prefs.all.keys + doomed)
                .filter { isHostInFamily(it, root) }
                .forEach { edit.remove(it) }
            edit.apply()
        }
    }

    /**
     * The one UA write for every OkHttp road: the
     * host's captured Unlock UA when one stands
     * (lockstep, overriding), else the app default
     * when the request carries none. A source's own
     * UA on a non-unlocked host is never touched.
     */
    private fun applyUserAgent(
        builder: okhttp3.Request.Builder,
        request: okhttp3.Request
    ): okhttp3.Request.Builder {
        // Headers exact: a User-Agent the request
        // itself states is never overridden — not by
        // the default, not by Unlock lockstep. Lockstep
        // and the default only fill an unstated UA.
        if (request.header("User-Agent") != null) {
            return builder
        }
        val lockstep = unlockUserAgentFor(request.url.host)
        return builder.header(
            "User-Agent",
            lockstep ?: defaultUserAgentProvider()
        )
    }

    // Post-Unlock force-network (1.22.37, universal):
    // hosts whose check was just passed in the WebView.
    // The next requests to such a host bypass the HTTP
    // cache (FORCE_NETWORK) so a cached browser-check
    // page is never replayed as the catalog. Bounded:
    // a host leaves the set after 8 forced requests or
    // 2 minutes, whichever comes first.
    private val forceNetworkHosts =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Long>>()

    fun forceNetworkForHost(host: String) {
        // www/bare twins share one token.
        val h = com.xanyme.app.data.SourceDomain
            .forceNetworkHostKey(host)
        if (h.isNotBlank()) {
            forceNetworkHosts[h] =
                8 to (System.currentTimeMillis() + 120_000L)
        }
    }

    private fun consumeForceNetwork(host: String): Boolean {
        val h = com.xanyme.app.data.SourceDomain
            .forceNetworkHostKey(host)
        val entry = forceNetworkHosts[h] ?: return false
        if (System.currentTimeMillis() > entry.second ||
            entry.first <= 0
        ) {
            forceNetworkHosts.remove(h)
            return false
        }
        if (entry.first <= 1) {
            forceNetworkHosts.remove(h)
        } else {
            forceNetworkHosts[h] = (entry.first - 1) to entry.second
        }
        return true
    }

    // Exact failing catalog URL (patch 3): when a GET
    // answers with a proven browser check
    // (cf-mitigated: challenge — the only signal that
    // proves a check, never a plain 403), remember that
    // exact URL per host, briefly, so Unlock site can
    // open the page that actually failed instead of
    // the homepage where no check may stand. Memory
    // only: the URL may carry a query token, so it is
    // never logged, shown or persisted — the panel
    // names the host alone. Bounded and short-lived.
    private val challengedUrls =
        java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()

    /** The exact challenged URL last seen for [host] or
     *  a sub/parent domain of it, inside its short
     *  life, else null. Caller re-validates safety. */
    fun lastChallengedUrlFor(host: String): String? {
        val h = host.trim().lowercase()
            .removePrefix("www.")
        if (h.isBlank()) return null
        val now = System.currentTimeMillis()
        var best: Pair<String, Long>? = null
        for ((key, value) in challengedUrls) {
            if (now - value.second > 600_000L) {
                challengedUrls.remove(key)
                continue
            }
            if (key == h || key.endsWith(".$h") ||
                h.endsWith(".$key")
            ) {
                if (best == null || value.second > best.second) {
                    best = value
                }
            }
        }
        if (best != null) return best.first
        // API-host sources (Unlock fix): browse runs
        // on a different host family than the home
        // page (graphql./api. on another domain), so
        // the family match finds nothing and Unlock
        // fell back to the homepage. The most recent
        // proven-challenged URL inside its short life
        // is the exact failing page of the load the
        // viewer just tapped Unlock on; the caller
        // re-validates it (https, exact-page shape)
        // before opening.
        return challengedUrls.values
            .filter { now - it.second <= 600_000L }
            .maxByOrNull { it.second }?.first
    }

    /** Record the exact challenged URL (all roads):
     *  scoped, cloudflare/shared and Seanime fetch all
     *  funnel here, so Unlock opens the page that
     *  actually failed — never the homepage. */
    fun recordChallengedIfProven(
        method: String,
        url: String,
        host: String,
        code: Int,
        cfMitigated: String?
    ) {
        if (!com.xanyme.app.data.SourceDomain
                .shouldRecordChallenged(
                    method, code, cfMitigated
                )
        ) {
            return
        }
        if (challengedUrls.size > 16) {
            challengedUrls.clear()
        }
        challengedUrls[host.lowercase()
            .removePrefix("www.")] =
            url to System.currentTimeMillis()
    }

    /** Post-Unlock cache bypass, shared by all roads. */
    fun consumeForceNetworkFor(host: String): Boolean =
        consumeForceNetwork(host)

    /** CallLedger record for one finished call
     *  (Patch 3). Gate first, before any cookie-jar
     *  read: armed browse/Test/self-test sessions
     *  record every call; unarmed scoped calls
     *  record failures only; the global road
     *  (sourceId 0, shared client, app traffic too)
     *  records only while armed. Hosts/counts only
     *  — no path, query or header value is stored.
     *  Redirect hops each get a line. Never throws
     *  into the request road. */
    private fun ledgerRecord(
        sourceId: Long,
        originalHost: String?,
        sent: okhttp3.Request,
        response: okhttp3.Response?,
        error: Throwable?,
        stageSuffix: String = ""
    ) {
        runCatching {
            val ledger = com.xanyme.app.data.CallLedger
            val armed = ledger.isArmed(sourceId)
            if (!armed && (sourceId == 0L ||
                    !ledger.shouldRecordUnarmed(
                        response?.code, error != null
                    ))
            ) {
                return
            }
            val domain = com.xanyme.app.data.SourceDomain
            val profile = if (sourceId == 0L) {
                null
            } else {
                domain.profileForLedger(sourceId)
            }
            val oldHost = profile?.let {
                domain.hostOf(it.rewriteFromBase)
            }
            val newHost = profile?.let {
                domain.hostOf(it.mainBase)
                    ?: it.mirrors.firstOrNull()
                        ?.let { m -> domain.hostOf(m) }
            }
            val removed = profile?.removedHosts
                ?: emptySet()
            val stage = ledger.stageFor(sourceId)
                .ifBlank { "failure" } + stageSuffix
            val ua = sent.header("User-Agent")
            val uaAligned = ua?.let {
                it == defaultUserAgentProvider() ||
                    it == unlockUserAgentFor(sent.url.host)
            }
            val attribution = RequestDeadline
                .attributionOf(sourceId)
            val cookies = runCatching {
                cookieJar.loadForRequest(sent.url).size +
                    (sent.header("Cookie")
                        ?.split(';')
                        ?.count { it.isNotBlank() } ?: 0)
            }.getOrNull()
            val now = System.currentTimeMillis()
            if (response == null) {
                ledger.record(
                    sourceId,
                    com.xanyme.app.data.CallLedger.Entry(
                        atMs = now,
                        stage = stage,
                        method = sent.method,
                        host = sent.url.host,
                        originalHost = originalHost
                            ?.takeIf {
                                it != sent.url.host
                            },
                        uaAligned = uaAligned,
                        attribution = attribution,
                        cookiesSent = cookies,
                        annotation = ledger.annotate(
                            originalHost, sent.url.host,
                            sent.url.host, oldHost,
                            newHost, removed
                        ),
                        error = error?.let { ledgerErrorLabel(it) }
                    )
                )
                return
            }
            val hops = mutableListOf<okhttp3.Response>()
            var hop: okhttp3.Response? = response
            while (hop != null && hops.size < 6) {
                hops += hop
                hop = hop.priorResponse
            }
            for (h in hops.asReversed()) {
                val hopHost = h.request.url.host
                ledger.record(
                    sourceId,
                    com.xanyme.app.data.CallLedger.Entry(
                        atMs = now,
                        stage = stage,
                        method = h.request.method,
                        host = hopHost,
                        originalHost = originalHost
                            ?.takeIf { it != hopHost },
                        status = h.code,
                        contentType = h.header(
                            "Content-Type"
                        )?.substringBefore(';')?.trim(),
                        sizeBytes = h.header(
                            "Content-Length"
                        )?.toLongOrNull()
                            ?.takeIf { it >= 0 },
                        uaAligned = uaAligned,
                        attribution = attribution,
                        cookiesSent = cookies,
                        annotation = ledger.annotate(
                            originalHost,
                            sent.url.host, hopHost,
                            oldHost, newHost, removed
                        )
                    )
                )
            }
        }
    }

    /** Safe allow-list error label for CallLedger: never echoes raw messages or URLs. */
    private fun ledgerErrorLabel(error: Throwable): String {
        error.message?.takeIf { it.startsWith("blocked:") }?.let { return it }
        val simple = error::class.simpleName ?: "network error"
        val msg = error.message?.lowercase().orEmpty()
        if (error is java.net.SocketException) {
            val kind = when {
                msg.contains("reset") -> "reset"
                msg.contains("broken pipe") -> "broken pipe"
                msg.contains("closed") -> "closed"
                msg.contains("abort") -> "aborted"
                msg.contains("unreachable") -> "unreachable"
                msg.contains("permission") || msg.contains("eperm") -> "permission"
                else -> null
            }
            return if (kind != null) "$simple ($kind)" else simple
        }
        return simple
    }

    // Transient-connection rule lives pure in
    // NetworkIsolation.kt (isTransientConnectionFailure):
    // socket close/EOF, stall timeouts, protocol
    // truncation, DNS and TLS-reset shapes all earn
    // the one fresh-socket retry; permission,
    // cancellation and certificate failures never do.

    /** Deadline-shrunk retry client: a FRESH
     *  connection pool per retry — never evictAll on
     *  any shared pool. Evicting per retry killed
     *  every other host's pooled retry connection
     *  (and concurrent retries' sockets) for one
     *  failed connection; a throwaway pool plus
     *  Connection: close guarantees the fresh socket
     *  and touches nobody else. Timeouts cap at the
     *  governing deadline's remaining budget
     *  (freshSocketRetryCapMs — a stall retry never
     *  outlives the budget); UA/cookie ride the sent
     *  request and shared jar exactly as first sent. */
    private fun retryClientFor(
        deadlineEntry: RequestDeadline.Entry?
    ): OkHttpClient {
        val remaining = deadlineEntry?.let {
            it.deadlineAtMs - System.currentTimeMillis()
        }
        val cap = freshSocketRetryCapMs(remaining)
        return http1RetryClient.newBuilder()
            .connectionPool(
                okhttp3.ConnectionPool(
                    0, 1, TimeUnit.SECONDS
                )
            )
            .callTimeout(cap, TimeUnit.MILLISECONDS)
            .connectTimeout(
                minOf(cap, 15_000L), TimeUnit.MILLISECONDS
            )
            .readTimeout(cap, TimeUnit.MILLISECONDS)
            .writeTimeout(
                minOf(cap, 15_000L), TimeUnit.MILLISECONDS
            )
            .build()
    }

    /**
     * Replay rule for the ONE fresh-socket retry.
     * GET/HEAD as before, plus exactly one POST shape:
     * a proven read-only catalog query (a GraphQL
     * query document on any host/path, or a
     * source-marked read-only catalog POST; see
     * NetworkIsolation.kt). Every other POST is never
     * replayed, however replayable its body looks —
     * the first attempt may have reached the server.
     * This runs only after a transient connection
     * failure with NO response: a 403/429 (or any
     * status) is an answer, never retried here. Body
     * must be small, known-length and re-readable;
     * headers ride byte-exact on the retry (only
     * Connection: close is added, to force the fresh
     * socket).
     */
    private fun canReplayForSocketRetry(
        request: okhttp3.Request,
        call: okhttp3.Call,
        deadlineEntry: RequestDeadline.Entry?
    ): Boolean {
        if (call.isCanceled()) return false
        if (deadlineEntry?.cancelled?.get() == true) return false
        val remaining = deadlineEntry?.let { it.deadlineAtMs - System.currentTimeMillis() }
        if (remaining != null && remaining < 2_000L) return false
        val body = request.body
        if (body != null && (body.isOneShot() || body.isDuplex())) {
            return false
        }
        if (request.method in setOf("GET", "HEAD")) {
            return true
        }
        if (request.method != "POST" || body == null) {
            return false
        }
        val length = runCatching { body.contentLength() }
            .getOrDefault(-1L)
        if (length !in 1..MAX_CATALOG_POST_BYTES) {
            return false
        }
        val bodyText = runCatching {
            val buffer = okio.Buffer()
            body.writeTo(buffer)
            buffer.readUtf8()
        }.getOrNull() ?: return false
        return isReadOnlyCatalogPost(
            method = request.method,
            host = request.url.host,
            pathSegments = request.url.pathSegments,
            contentType = body.contentType()?.toString()
                ?: request.header("Content-Type"),
            bodyText = bodyText,
            marked = request.isReadOnlyCatalogMarked()
        )
    }

    /** Outcome of [proceedWithFreshSocketRetry]:
     *  the response and whether the fresh-socket
     *  retry produced it (ledger-visible). */
    private class SocketRetryOutcome(
        val response: okhttp3.Response,
        val retried: Boolean
    )

    /**
     * One logical request, one fresh-socket retry:
     * [proceed] runs the first attempt; on a transient
     * connection failure (close/EOF, stall timeout,
     * protocol truncation, DNS/TLS reset — see
     * isTransientConnectionFailure) with a replayable
     * request
     * (see [canReplayForSocketRetry]) the SAME request
     * — same URL/server, same exact headers — runs
     * once more on the dedicated HTTP/1.1 retry pool
     * with Connection: close. Any HTTP status (403,
     * 429, …) is returned as-is, never retried. The
     * first failure and the retry outcome are both
     * ledger-visible through the callbacks; a final
     * failure is reported exactly once, then thrown.
     * No classification here drops or re-types a
     * request: video/audio/subtitle GETs keep their
     * existing retry, catalog POSTs gain theirs.
     */
    private fun proceedWithFreshSocketRetry(
        sentRequest: okhttp3.Request,
        call: okhttp3.Call,
        deadlineEntry: RequestDeadline.Entry?,
        onFirstFailure: (java.io.IOException) -> Unit,
        onFinalFailure: (
            okhttp3.Request, java.io.IOException, Boolean
        ) -> Unit,
        proceed: () -> okhttp3.Response
    ): SocketRetryOutcome {
        try {
            return SocketRetryOutcome(proceed(), false)
        } catch (e: java.io.IOException) {
            if (!isTransientConnectionFailure(e) ||
                !canReplayForSocketRetry(
                    sentRequest, call, deadlineEntry
                )
            ) {
                onFinalFailure(sentRequest, e, false)
                throw e
            }
            onFirstFailure(e)
            val retryReq = sentRequest.newBuilder()
                .header("Connection", "close")
                .build()
            val retryCall = retryClientFor(deadlineEntry)
                .newCall(retryReq)
            RequestDeadline.registerCall(
                deadlineEntry, retryCall
            )
            try {
                return SocketRetryOutcome(
                    retryCall.execute(), true
                )
            } catch (retryErr: java.io.IOException) {
                onFinalFailure(retryReq, retryErr, true)
                throw retryErr
            } finally {
                RequestDeadline.unregisterCall(
                    deadlineEntry, retryCall
                )
            }
        }
    }

    // Domain-changer redirect guard: a request the
    // changer rewrote to a new https site carries
    // this tag (never sent; OkHttp carries tags
    // across redirect hops, unlike a header this
    // interceptor would strip). Every hop of THAT
    // request is checked before it is sent: a
    // redirect to a private/local address or down
    // to http is refused. Untagged traffic is
    // untouched, so local proxy servers keep
    // working.
    private class DomainRewriteTag

    private val domainRewriteGuard =
        Interceptor { chain ->
            val req = chain.request()
            if (req.tag(DomainRewriteTag::class.java)
                != null &&
                com.xanyme.app.data.SourceDomain
                    .rewrittenHopRefused(
                        req.url.scheme, req.url.host
                    )
            ) {
                throw java.io.IOException(
                    "New site sent this request " +
                        "to an unsafe address"
                )
            }
            chain.proceed(req)
        }

    private val userAgentInterceptor = Interceptor { chain ->
        val originalRequest = chain.request()
        // Patch 2 mirror host-rewrite: a source with no
        // domain setting of its own gets its site-host
        // requests sent to the saved mirror. Only the
        // exact site host rewrites (SourceDomain rules);
        // other hosts, and sources with their own HTTP
        // client, are untouched — the Source settings
        // copy says so plainly. Referer/Origin naming the
        // old host are rewritten with it so the mirror
        // does not refuse its own pages.
        val rewrittenUrl = runCatching {
            com.xanyme.app.data.SourceDomain
                .rewriteRequestUrl(originalRequest.url.toString())
        }.getOrDefault(originalRequest.url.toString())
        val request = if (rewrittenUrl ==
            originalRequest.url.toString()
        ) {
            originalRequest
        } else {
            val rb = originalRequest.newBuilder()
                .url(rewrittenUrl)
                .tag(
                    DomainRewriteTag::class.java,
                    DomainRewriteTag()
                )
            // Row 333: no old cookies/Auth/Host cross
            // to a different domain.
            if (originalRequest.url.host !=
                rewrittenUrl.substringAfter("://")
                    .substringBefore("/").substringBefore(":")
            ) {
                rb.removeHeader("Authorization")
                rb.removeHeader("Cookie")
                rb.removeHeader("Host")
            }
            for (name in listOf("Referer", "Origin")) {
                originalRequest.header(name)?.let { value ->
                    val rewritten =
                        com.xanyme.app.data.SourceDomain
                            .rewriteRequestUrl(value)
                    // Origin is scheme://host only,
                    // never a path (the scoped road
                    // already did this; the global
                    // road kept the path).
                    rb.header(
                        name,
                        if (name == "Origin") {
                            com.xanyme.app.data
                                .SourceDomain
                                .hostOf(rewritten)
                                ?.let { "https://$it" }
                                ?: rewritten
                        } else {
                            rewritten
                        }
                    )
                }
            }
            rb.build()
        }
        var builder = applyUserAgent(
            request.newBuilder(), request
        )
        if (consumeForceNetwork(request.url.host)) {
            builder = builder.cacheControl(
                okhttp3.CacheControl.FORCE_NETWORK
            )
        }
        runCatching {
            com.xanyme.app.data.SourceDomain
                .recordAuditHost(0L, request.url.host)
        }
        // One deadline road (1.22.54): shrink timeouts
        // to the live candidate deadline and register
        // the call so abandoning the candidate cancels
        // this HTTP call too. App-road calls (playback
        // stream, downloads) carry a marker header —
        // stripped here, never sent — so a candidate
        // abandon can never cancel the playing video
        // that shares this client.
        val appRoad = builder.build().header(
            "X-Xanyme-App-Road"
        ) != null ||
            // Known app-service hosts sharing this
            // client (posters via Coil, skip times,
            // AniZip, filler, update check) are never
            // a candidate's extension HTTP: attributing
            // them shrank/cancelled unrelated app
            // traffic while a source resolved.
            listOf(
                "anilist.co", "myanimelist.net",
                "github.com", "githubusercontent.com",
                "aniskip.com", "ani.zip",
                "animefillerlist.com"
            ).any { suffix ->
                request.url.host == suffix ||
                    request.url.host.endsWith(".$suffix")
            }
        if (builder.build().header(
                "X-Xanyme-App-Road"
            ) != null
        ) {
            builder.removeHeader("X-Xanyme-App-Road")
        }
        val deadlineEntry = if (appRoad) {
            null
        } else {
            RequestDeadline.governingUnknownSource()
        }
        RequestDeadline.registerCall(
            deadlineEntry, chain.call()
        )
        val sentRequest = builder.build()
        // Exact ledger attribution on the global road:
        // this thread's OWN candidate entry names the
        // source; no entry, no guess — the honest
        // global ring (0) keeps the line.
        val ledgerSourceId = if (appRoad) {
            0L
        } else {
            RequestDeadline.currentEntry()?.sourceId ?: 0L
        }
        val outcome = try {
            if (appRoad) {
                // App road (playback/download/app
                // services): no socket retry here —
                // the player owns its own recovery and
                // a replayed stream GET helps nobody.
                SocketRetryOutcome(
                    RequestDeadline
                        .applyToChain(chain, deadlineEntry)
                        .proceed(sentRequest),
                    false
                )
            } else {
                proceedWithFreshSocketRetry(
                    sentRequest, chain.call(),
                    deadlineEntry,
                    onFirstFailure = { e ->
                        ledgerRecord(
                            ledgerSourceId, originalRequest.url.host,
                            sentRequest, null, e,
                            stageSuffix = " (global road, " +
                                "socket close — retrying)"
                        )
                    },
                    onFinalFailure = { req, e, retried ->
                        // Global road ledger: armed
                        // sessions only (Patch 3).
                        ledgerRecord(
                            ledgerSourceId, originalRequest.url.host,
                            req, null, e,
                            stageSuffix = if (retried) {
                                " (global road, h1 retry)"
                            } else {
                                " (global road)"
                            }
                        )
                    }
                ) {
                    RequestDeadline
                        .applyToChain(chain, deadlineEntry)
                        .proceed(sentRequest)
                }
            }
        } finally {
            RequestDeadline.unregisterCall(
                deadlineEntry, chain.call()
            )
        }
        val response = outcome.response
        if (!appRoad) {
            ledgerRecord(
                ledgerSourceId, originalRequest.url.host,
                sentRequest, response, null,
                stageSuffix = if (outcome.retried) {
                    " (global road, fresh-socket retry)"
                } else {
                    " (global road)"
                }
            )
        }
        // Proven check only, GET only, never 429.
        // Final hop is the challenged page when a
        // redirect landed on the check.
        recordChallengedIfProven(
            request.method,
            response.request.url.toString(),
            response.request.url.host,
            response.code,
            response.header("cf-mitigated")
        )
        runCatching {
            // Global road audit (re-review P1): every
            // hop incl. the FINAL redirect host, and
            // a redirect landing back on the old/
            // removed domain is noted against the
            // running Test — this road used to be
            // invisible to the staged Test.
            var hop: okhttp3.Response? = response
            while (hop != null) {
                com.xanyme.app.data.SourceDomain
                    .recordAuditHost(
                        0L, hop.request.url.host
                    )
                hop = hop.priorResponse
            }
            com.xanyme.app.data.SourceDomain
                .noteGlobalRedirectIfOld(
                    response.request.url.host,
                    response.priorResponse != null
                )
        }
        response
    }

    // The DoH endpoints are reached through a plain bootstrap client
    // (system DNS) at well-known IPs pinned in the DnsOverHttps
    // builders below, so the encrypted resolver never depends on the
    // resolver it replaces. Its small cache keeps repeat lookups off
    // the wire (DnsOverHttps answers from HTTP cache per TTL).
    private val bootstrapClient: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(appContext.cacheDir, "dns_cache"), DNS_CACHE_SIZE_BYTES))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /** One DoH resolver, always behind [FallbackDns]
     *  (reviewer P2): a preset whose endpoint/bootstrap IPs
     *  are unreachable on this network used to break ALL
     *  networking with no way back except changing the
     *  setting blind; now every mode degrades to system DNS
     *  per-lookup, exactly as Custom already did. */
    private fun doh(
        url: String,
        bootstrap: List<InetAddress> = emptyList()
    ): Dns = FallbackDns(
        DnsOverHttps.Builder()
            .client(bootstrapClient)
            .url(url.toHttpUrl())
            .apply {
                if (bootstrap.isNotEmpty()) {
                    bootstrapDnsHosts(bootstrap)
                }
            }
            .build()
    )

    private fun ips(vararg addresses: String): List<InetAddress> =
        addresses.map { InetAddress.getByName(it) }

    /** Bootstrap pins for a custom endpoint's host, where
     *  they are knowable (reviewer P2): the well-known
     *  providers' anycast IPs, NextDNS's, or the host
     *  itself when it IS an IP literal. An arbitrary custom
     *  hostname has no knowable pin — it bootstraps through
     *  system DNS once, and FallbackDns covers failure. */
    private fun bootstrapFor(host: String): List<InetAddress> =
        when (host.lowercase()) {
            "cloudflare-dns.com", "one.one.one.one" ->
                ips("1.1.1.1", "1.0.0.1")
            "dns.google" -> ips("8.8.8.8", "8.8.4.4")
            "dns.adguard-dns.com", "dns.adguard.com" ->
                ips("94.140.14.14", "94.140.15.15")
            "dns.quad9.net" ->
                ips("9.9.9.9", "149.112.112.112")
            "dns.nextdns.io" ->
                ips("45.90.28.0", "45.90.30.0")
            else -> {
                val literal = host.trim('[', ']')
                val isIpLiteral = literal.all {
                    it.isDigit() || it == '.'
                } && literal.contains('.') || literal.contains(':')
                if (isIpLiteral) {
                    runCatching { ips(literal) }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
        }

    private fun dohFor(mode: String): Dns = when (mode) {
        DNS_MODE_GOOGLE -> doh(
            "https://dns.google/dns-query",
            ips("8.8.8.8", "8.8.4.4")
        )
        DNS_MODE_ADGUARD -> doh(
            "https://dns.adguard-dns.com/dns-query",
            ips("94.140.14.14", "94.140.15.15")
        )
        DNS_MODE_QUAD9 -> doh(
            "https://dns.quad9.net/dns-query",
            ips("9.9.9.9", "149.112.112.112")
        )
        DNS_MODE_CUSTOM, DNS_MODE_NEXTDNS -> {
            // Stored values from before normalizeDnsInput (or
            // a plain name typed by hand) convert on read too.
            val url = normalizeDnsInput(customDnsUrl) ?: customDnsUrl.trim()
            val parsed = runCatching { url.toHttpUrl() }.getOrNull()
            if (parsed == null || parsed.scheme != "https") {
                Dns.SYSTEM
            } else {
                doh(url, bootstrapFor(parsed.host))
            }
        }
        DNS_MODE_OFF -> Dns.SYSTEM
        else -> doh(
            "https://cloudflare-dns.com/dns-query",
            ips("1.1.1.1", "1.0.0.1")
        )
    }

    /** The shared resolver — app-side clients (repo index, extension
     *  downloads, AniList, Coil, the player) resolve through this
     *  same instance, so one Settings choice governs them all. */
    @Volatile
    var customDnsUrl: String = ""
        private set

    val dns: SwappableDns = SwappableDns { mode -> dohFor(mode) }

    val client: OkHttpClient = OkHttpClient.Builder()
        .dns(dns)
        .cookieJar(cookieJar)
        .cache(Cache(File(appContext.cacheDir, "http_cache"), CACHE_SIZE_BYTES))
        .addInterceptor(userAgentInterceptor)
        .addNetworkInterceptor(domainRewriteGuard)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * Client for sources that ask for the Cloudflare variant. It shares
     * the cookie jar and cache with [client] (built from it), so session
     * and clearance cookies carry over. The WebView unlock
     * (SourceWebUnlock + WebUnlockPanel) is the solver: the viewer
     * passes a site's check once in-app and the captured cookies land
     * in this same jar, so both clients reuse them on every host of
     * the site until the site expires them.
     */
    /**
     * Client for SOURCE calls (row 184, endless loading):
     * same DNS/cookies/cache as [client], plus a hard
     * callTimeout so one hung source request actually dies
     * instead of holding its stage forever. The shared
     * [client] deliberately has NO callTimeout — it carries
     * playback and downloads, where a long call is the
     * video itself. 45 s is generous for a catalogue/video
     * page; the bridge's stage timeouts sit above it.
     */
    val sourceClient: OkHttpClient = client.newBuilder()
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    // Dedicated fresh-socket HTTP/1.1 client used ONLY for a single retry
    // after a transient SocketException / EOFException / HTTP/2 reset.
    // Shares DNS, cookieJar, cache, and domainRewriteGuard, with no
    // userAgentInterceptor to avoid recursive retry.
    private val http1RetryClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(dns)
            .cookieJar(cookieJar)
            .cache(client.cache)
            .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
            .connectionPool(okhttp3.ConnectionPool(2, 30, TimeUnit.SECONDS))
            .retryOnConnectionFailure(true)
            .addNetworkInterceptor(domainRewriteGuard)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /** Row 333 source-scoped client, reviewer-fixed:
     *  rewrite uses ONLY this source's domain profile
     *  (same-host sources cannot collide), mirrors are
     *  fallbacks on network failure (declared/main
     *  first), Referer/Origin follow, old Cookie/Auth/
     *  Host never cross domains, signed URLs untouched,
     *  a removed old host with no covering rewrite is
     *  blocked plainly, hosts audited incl. the FINAL
     *  redirect hop, redirect back to old/removed is
     *  surfaced against the TEST profile when testing.
     *  Exact challenged-URL recording and post-Unlock
     *  force-network live HERE too — clearing the
     *  shared interceptors must not delete them
     *  (reviewer P0: Unlock opened the homepage and
     *  the retry replayed the cached check page). */
    fun scopedSourceClient(sourceId: Long): OkHttpClient {
        val builder = sourceClient.newBuilder()
        builder.interceptors().clear()
        builder.addInterceptor { chain ->
            val original = chain.request()
            val domain = com.xanyme.app.data.SourceDomain
            // True no-op fast path (1.22.54): no domain
            // profile for this source = no candidate
            // computation, no audit, no profile prefs
            // read per request. UA, post-Unlock force-
            // network, challenged-page record, cookies
            // (jar on the client) and the candidate
            // deadline all still apply exactly.
            if (!runCatching {
                    domain.hasActiveProfile(sourceId)
                }.getOrDefault(true)
            ) {
                val rb = applyUserAgent(
                    original.newBuilder(), original
                )
                if (consumeForceNetwork(original.url.host)) {
                    rb.cacheControl(
                        okhttp3.CacheControl.FORCE_NETWORK
                    )
                }
                val entry = RequestDeadline
                    .governing(sourceId)
                RequestDeadline.registerCall(
                    entry, chain.call()
                )
                val sentFast = rb.build()
                val outcome = try {
                    proceedWithFreshSocketRetry(
                        sentFast, chain.call(), entry,
                        onFirstFailure = { e ->
                            ledgerRecord(
                                sourceId, original.url.host,
                                sentFast, null, e,
                                stageSuffix =
                                    " (socket close — retrying)"
                            )
                        },
                        onFinalFailure = { req, e, retried ->
                            // Armed browse/Test records
                            // even on the no-profile fast
                            // path; unarmed failures
                            // record too (gate inside).
                            ledgerRecord(
                                sourceId, original.url.host,
                                req, null, e,
                                stageSuffix = if (retried) {
                                    " (h1 retry)"
                                } else {
                                    ""
                                }
                            )
                        }
                    ) {
                        RequestDeadline
                            .applyToChain(chain, entry)
                            .proceed(sentFast)
                    }
                } finally {
                    RequestDeadline.unregisterCall(
                        entry, chain.call()
                    )
                }
                val resp = outcome.response
                ledgerRecord(
                    sourceId, original.url.host,
                    sentFast, resp, null,
                    stageSuffix = if (outcome.retried) {
                        " (fresh-socket retry)"
                    } else {
                        ""
                    }
                )
                recordChallengedIfProven(
                    original.method,
                    resp.request.url.toString(),
                    resp.request.url.host,
                    resp.code,
                    resp.header("cf-mitigated")
                )
                return@addInterceptor resp
            }
            val scopedStartedAt =
                System.currentTimeMillis()
            val candidates = runCatching {
                domain.rewriteCandidatesForSource(
                    sourceId, original.url.toString()
                )
            }.getOrDefault(
                listOf(original.url.toString())
            )
            // Removed old host, nothing covering it:
            // block plainly, never silently call it.
            if (candidates.size == 1 &&
                candidates.first() ==
                original.url.toString() &&
                runCatching {
                    domain.isBlockedRemovedHost(
                        sourceId, original.url.host
                    )
                }.getOrDefault(false)
            ) {
                ledgerRecord(
                    sourceId, original.url.host, original,
                    null,
                    java.io.IOException(
                        "blocked: removed old host"
                    )
                )
                throw java.io.IOException(
                    "Old domain " + original.url.host +
                        " was removed for this source — " +
                        "set a main domain or Restore " +
                        "source default in Source settings"
                )
            }
            var lastError: java.io.IOException? = null
            var response: okhttp3.Response? = null
            val forceConsumedHosts = mutableSetOf<String>()
            for ((index, candidate) in
                candidates.withIndex()) {
                val request = if (candidate ==
                    original.url.toString()
                ) {
                    original
                } else {
                    val rb = original.newBuilder()
                        .url(candidate)
                        .tag(
                            DomainRewriteTag::class.java,
                            DomainRewriteTag()
                        )
                    val newHost = candidate
                        .substringAfter("://")
                        .substringBefore("/")
                        .substringBefore(":")
                    if (!newHost.equals(
                            original.url.host, true
                        )
                    ) {
                        rb.removeHeader("Authorization")
                        rb.removeHeader("Cookie")
                        rb.removeHeader("Host")
                    }
                    for (name in listOf(
                        "Referer", "Origin"
                    )) {
                        original.header(name)?.let { value ->
                            rb.header(
                                name,
                                domain
                                    .rewriteHeaderForSource(
                                        sourceId, name, value
                                    )
                            )
                        }
                    }
                    rb.build()
                }
                val rb = applyUserAgent(
                    request.newBuilder(), request
                )
                // Post-Unlock: bypass cached check page.
                // Each candidate actually sent may
                // consume ITS host's token (re-review
                // P2: a mirror fallback never consumed
                // the mirror host's token before), once
                // per host per logical request.
                val forceKey = com.xanyme.app.data
                    .SourceDomain.forceNetworkHostKey(
                        request.url.host
                    )
                if (forceKey !in forceConsumedHosts &&
                    consumeForceNetwork(request.url.host)
                ) {
                    forceConsumedHosts += forceKey
                    rb.cacheControl(
                        okhttp3.CacheControl.FORCE_NETWORK
                    )
                }
                runCatching {
                    domain.recordAuditHost(
                        sourceId, request.url.host
                    )
                }
                val deadlineEntry = RequestDeadline
                    .governing(sourceId)
                RequestDeadline.registerCall(
                    deadlineEntry, chain.call()
                )
                val sentCandidate = rb.build()
                try {
                    // Fresh-socket retry lives on this
                    // road too (browse isolation): a
                    // socket close on a read-only
                    // catalog POST retries the SAME
                    // candidate once before any mirror
                    // logic — a POST is still never
                    // replayed TO a mirror below.
                    val outcome =
                        proceedWithFreshSocketRetry(
                            sentCandidate, chain.call(),
                            deadlineEntry,
                            onFirstFailure = { e ->
                                ledgerRecord(
                                    sourceId,
                                    original.url.host,
                                    sentCandidate, null, e,
                                    stageSuffix = " (socket " +
                                        "close — retrying)"
                                )
                            },
                            onFinalFailure = { req, e, retried ->
                                ledgerRecord(
                                    sourceId,
                                    original.url.host,
                                    req, null, e,
                                    stageSuffix = if (retried) {
                                        " (h1 retry)"
                                    } else {
                                        ""
                                    }
                                )
                            }
                        ) {
                            RequestDeadline
                                .applyToChain(
                                    chain, deadlineEntry
                                )
                                .proceed(sentCandidate)
                        }
                    val resp = outcome.response
                    // Every candidate attempt is ledger
                    // evidence while armed (fallback
                    // attempts included); unarmed only
                    // failures pass the gate inside.
                    ledgerRecord(
                        sourceId, original.url.host,
                        sentCandidate, resp, null,
                        stageSuffix = if (outcome.retried) {
                            " (fresh-socket retry)"
                        } else {
                            ""
                        }
                    )
                    // Fallback where appropriate
                    // (re-review P1): a 403 from the OLD
                    // declared/removed host, or a
                    // redirect landing back on old/
                    // removed, tries the next candidate
                    // instead of dying on the old domain
                    // while a mirror stands ready. Reads
                    // only; last candidate always kept.
                    // Automatic recovery (1.22.53 Patch
                    // 2): a 403 / 502 / 503 / 504 from
                    // ANY candidate (main included) with
                    // a saved mirror behind it also tries
                    // the mirror — the failing source
                    // changes domain by itself instead of
                    // dying while its mirror stands
                    // ready. Never on 429 (rate limit
                    // says stop; hammering the mirror is
                    // still hammering), never a POST,
                    // candidates bounded by the saved
                    // profile, signed URLs stay single-
                    // candidate upstream.
                    val testProfile = runCatching {
                        domain.activeTestProfile(sourceId)
                    }.getOrNull()
                    val profile = testProfile
                        ?: runCatching {
                            domain.profileFor(
                                appContext, sourceId
                            )
                        }.getOrNull()
                    // Rewrite-from (declared, else
                    // observed — Patch 3): a placeholder-
                    // declared source's old host is the
                    // observed one; judging redirect-to-
                    // old against declared alone missed
                    // it entirely.
                    val oldHost = profile?.let {
                        domain.hostOf(it.rewriteFromBase)
                    }
                    val redirectToOld = profile != null &&
                        resp.priorResponse != null &&
                        domain.isRedirectToOld(
                            resp.request.url.host,
                            oldHost,
                            profile.removedHosts,
                            domain.hostOf(profile.mainBase)
                        )
                    if (index < candidates.lastIndex &&
                        // Never double a slow failing GET
                        // past the candidate deadline
                        // (1.22.54): replay only while
                        // the mirror can still answer
                        // inside what remains. Candidates
                        // themselves only ever name the
                        // declared/mapped host with a
                        // saved mirror — third-party
                        // embed/API hosts are single-
                        // candidate upstream.
                        com.xanyme.app.data
                            .StreamWalkPolicy
                            .mirrorFallbackAllowed(
                                System.currentTimeMillis() -
                                    scopedStartedAt,
                                RequestDeadline
                                    .remainingMs(sourceId)
                            ) &&
                        original.method in setOf(
                            "GET", "HEAD"
                        ) && ((resp.code in setOf(
                            403, 502, 503, 504
                        ) && testProfile == null) ||
                            // Reviewer P1: during a
                            // staged Test the typed
                            // domain must answer for
                            // itself — a saved mirror
                            // quietly carrying a 403
                            // typed domain would let
                            // Test say Works for a
                            // domain that failed.
                            // Redirect-to-old still
                            // falls through, and the
                            // verdict flags it.
                            redirectToOld)
                    ) {
                        runCatching {
                            var hop: okhttp3.Response? =
                                resp
                            while (hop != null) {
                                domain.recordAuditHost(
                                    sourceId,
                                    hop.request.url.host
                                )
                                hop = hop.priorResponse
                            }
                            if (redirectToOld) {
                                domain.noteRedirectToRemoved(
                                    sourceId,
                                    resp.request.url.host
                                )
                            }
                        }
                        recordChallengedIfProven(
                            original.method,
                            resp.request.url.toString(),
                            resp.request.url.host,
                            resp.code,
                            resp.header("cf-mitigated")
                        )
                        resp.close()
                        continue
                    }
                    response = resp
                    break
                } catch (e: java.io.IOException) {
                    // Failure already ledger-recorded
                    // exactly once by onFinalFailure
                    // above (retry-aware suffix).
                    RequestDeadline.unregisterCall(
                        deadlineEntry, chain.call()
                    )
                    // A slow network failure does not
                    // replay to the mirror past the
                    // candidate deadline either.
                    if (index < candidates.lastIndex &&
                        !com.xanyme.app.data
                            .StreamWalkPolicy
                            .mirrorFallbackAllowed(
                                System.currentTimeMillis() -
                                    scopedStartedAt,
                                RequestDeadline
                                    .remainingMs(sourceId)
                            )
                    ) {
                        throw e
                    }
                    lastError = e
                    // Fallback only on network failure,
                    // and only for idempotent reads: a
                    // POST is never replayed to a mirror.
                    if (index == candidates.lastIndex ||
                        original.method !in setOf(
                            "GET", "HEAD"
                        )
                    ) {
                        throw e
                    }
                }
            }
            RequestDeadline.unregisterCall(
                RequestDeadline.governing(sourceId),
                chain.call()
            )
            val resp = response ?: throw (lastError
                ?: java.io.IOException("Request failed"))
            // Exact challenged page (final hop), so
            // Unlock opens it, not the homepage.
            recordChallengedIfProven(
                original.method,
                resp.request.url.toString(),
                resp.request.url.host,
                resp.code,
                resp.header("cf-mitigated")
            )
            // Audit every hop incl. the FINAL response
            // host; redirect landing on old/removed
            // (test profile honoured) is surfaced.
            runCatching {
                var hop: okhttp3.Response? = resp
                while (hop != null) {
                    domain.recordAuditHost(
                        sourceId, hop.request.url.host
                    )
                    hop = hop.priorResponse
                }
                val profile = domain
                    .activeTestProfile(sourceId)
                    ?: domain.profileFor(
                        appContext, sourceId
                    )
                val oldHost = domain.hostOf(
                    profile.rewriteFromBase
                )
                val newHost = domain.hostOf(
                    profile.mainBase
                )
                if (resp.priorResponse != null &&
                    domain.isRedirectToOld(
                        resp.request.url.host,
                        oldHost,
                        profile.removedHosts,
                        newHost
                    )
                ) {
                    domain.noteRedirectToRemoved(
                        sourceId, resp.request.url.host
                    )
                }
            }
            resp
        }
        return builder.build()
    }

    // Source road too: same callTimeout bound as sourceClient.
    val cloudflareClient: OkHttpClient = client.newBuilder()
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    init {
        @Suppress("DEPRECATION")
        val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
        customDnsUrl = prefs.getString(PREF_DNS_CUSTOM_URL, "") ?: ""
        dns.setMode(prefs.getString(PREF_DNS_MODE, DNS_MODE_CLOUDFLARE) ?: DNS_MODE_CLOUDFLARE)
    }

    /** The active DNS mode (one of the DNS_MODE_* values). */
    fun dnsMode(): String = dns.mode

    /** Persist and apply a new DNS mode — live for every client that
     *  resolves through [dns], on its next lookup. */
    /** Persist + apply the owner's own DoH URL (1.18.2). */
    fun setCustomDnsUrl(url: String) {
        // Plain names ("dns.adguard.com", "one.one.one.one")
        // are stored as the real endpoint they mean.
        val stored = normalizeDnsInput(url) ?: url.trim()
        @Suppress("DEPRECATION")
        val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
        prefs.edit().putString(PREF_DNS_CUSTOM_URL, stored).apply()
        customDnsUrl = stored
        if (dns.mode == DNS_MODE_CUSTOM || dns.mode == DNS_MODE_NEXTDNS) {
            dns.setMode(dns.mode)
        }
    }

    fun setDnsMode(mode: String) {
        @Suppress("DEPRECATION")
        val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
        prefs.edit().putString(PREF_DNS_MODE, mode).apply()
        dns.setMode(mode)
    }

    fun defaultUserAgentProvider(): String =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

    companion object {
        private const val CACHE_SIZE_BYTES = 10L * 1024 * 1024
        private const val UNLOCK_UA_TTL_MS =
            30L * 24 * 60 * 60 * 1000
        private const val DNS_CACHE_SIZE_BYTES = 1L * 1024 * 1024

        /** Largest catalog POST body the socket-retry
         *  rule will read to prove it read-only. */
        private const val MAX_CATALOG_POST_BYTES =
            128L * 1024

        @Volatile
        private var instance: NetworkHelper? = null

        fun init(context: Context): NetworkHelper =
            instance ?: synchronized(this) {
                instance ?: NetworkHelper(context.applicationContext).also { instance = it }
            }

        fun get(): NetworkHelper = instance
            ?: throw IllegalStateException("NetworkHelper not initialized — call NetworkHelper.init(context) first")
    }
}
