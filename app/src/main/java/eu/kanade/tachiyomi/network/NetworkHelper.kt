package eu.kanade.tachiyomi.network

import android.content.Context
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Host-side network helper. Extensions get a shared OkHttpClient through
 * this class (via [AnimeHttpSource.network] and the Injekt registry).
 * Xanyme supplies the app context once at startup.
 *
 * The shared client carries a persistent cookie jar ([AndroidCookieJar]),
 * a 10 MB disk cache, and a User-Agent interceptor that adds the default
 * UA only when the request does not already carry one — the same shape
 * as Aniyomi's NetworkHelper.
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

    val client: OkHttpClient = OkHttpClient.Builder()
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

    fun defaultUserAgentProvider(): String =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

    companion object {
        private const val CACHE_SIZE_BYTES = 10L * 1024 * 1024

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
