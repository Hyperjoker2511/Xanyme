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

/** DNS modes for the DNS-over-HTTPS setting (Settings → Connection). */
const val DNS_MODE_CLOUDFLARE = "cloudflare"
const val DNS_MODE_GOOGLE = "google"
const val DNS_MODE_OFF = "off"
const val PREF_DNS_MODE = "dns_mode"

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
class NetworkHelper(context: Context) {

    private val appContext: Context = context.applicationContext

    private val cookieJar = AndroidCookieJar(appContext)

    private val userAgentInterceptor = Interceptor { chain ->
        val request = chain.request()
        val proceeded = if (request.header("User-Agent") == null) {
            request.newBuilder()
                .header("User-Agent", defaultUserAgentProvider())
                .build()
        } else {
            request
        }
        chain.proceed(proceeded)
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

    private fun dohFor(mode: String): Dns = when (mode) {
        DNS_MODE_GOOGLE -> DnsOverHttps.Builder()
            .client(bootstrapClient)
            .url("https://dns.google/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("8.8.8.8"),
                InetAddress.getByName("8.8.4.4")
            )
            .build()
        DNS_MODE_OFF -> Dns.SYSTEM
        else -> DnsOverHttps.Builder()
            .client(bootstrapClient)
            .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("1.1.1.1"),
                InetAddress.getByName("1.0.0.1")
            )
            .build()
    }

    /** The shared resolver — app-side clients (repo index, extension
     *  downloads, AniList, Coil, the player) resolve through this
     *  same instance, so one Settings choice governs them all. */
    val dns: SwappableDns = SwappableDns { mode -> dohFor(mode) }

    val client: OkHttpClient = OkHttpClient.Builder()
        .dns(dns)
        .cookieJar(cookieJar)
        .cache(Cache(File(appContext.cacheDir, "http_cache"), CACHE_SIZE_BYTES))
        .addInterceptor(userAgentInterceptor)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * Client for sources that ask for the Cloudflare variant. It shares
     * the cookie jar and cache with [client] (built from it), so session
     * and clearance cookies carry over — but no WebView challenge solver
     * is included, so a site that actively challenges will still fail.
     */
    val cloudflareClient: OkHttpClient = client.newBuilder().build()

    init {
        @Suppress("DEPRECATION")
        val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
        dns.setMode(prefs.getString(PREF_DNS_MODE, DNS_MODE_CLOUDFLARE) ?: DNS_MODE_CLOUDFLARE)
    }

    /** The active DNS mode (one of the DNS_MODE_* values). */
    fun dnsMode(): String = dns.mode

    /** Persist and apply a new DNS mode — live for every client that
     *  resolves through [dns], on its next lookup. */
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
        private const val DNS_CACHE_SIZE_BYTES = 1L * 1024 * 1024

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
