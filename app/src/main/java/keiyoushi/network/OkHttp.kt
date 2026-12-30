package keiyoushi.network

import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.SourceUrlContext
import eu.kanade.tachiyomi.network.requireHttpUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import java.util.concurrent.TimeUnit

internal fun throwForHttpError(res: Response): Nothing {
    val err = HttpException(res.code).apply {
        cfMitigated = res.header("cf-mitigated")
        server = res.header("Server")
        retryAfter = res.header("Retry-After")
    }
    res.close()
    throw err
}

/**
 * Suspend HTTP helpers, mirroring the extension API's keiyoushi.network.
 * `get`/`head` default to a 10-minute cache; all default to
 * `ensureSuccess = true` (throws on non-2xx).
 */
suspend fun OkHttpClient.get(
    url: String,
    headers: Headers? = null,
    cache: CacheControl = CacheControl.Builder().maxAge(10, TimeUnit.MINUTES).build(),
    ensureSuccess: Boolean = true,
): Response {
    // Source base rides the coroutine context element
    // across dispatchers; carry it explicitly into IO.
    val base = SourceUrlContext.currentBase()
    val httpUrl = SourceUrlContext.withBase(base) {
        requireHttpUrl(url)
    }
    return withContext(
        Dispatchers.IO + SourceUrlContext.element(base)
    ) {
    val req = Request.Builder().url(httpUrl).cacheControl(cache).apply {
        if (headers != null) this.headers(headers)
    }.build()
    val res = newCall(req).await()
    if (ensureSuccess && !res.isSuccessful) {
        throwForHttpError(res)
    }
    res
    }
}

suspend fun OkHttpClient.get(
    url: String,
    headers: Headers,
    cache: CacheControl = CacheControl.Builder().maxAge(10, TimeUnit.MINUTES).build(),
): Response = get(url, headers as Headers?, cache)

suspend fun OkHttpClient.post(
    url: String,
    body: RequestBody,
    headers: Headers? = null,
    ensureSuccess: Boolean = true,
): Response {
    // Source base rides the coroutine context element
    // across dispatchers; carry it explicitly into IO.
    val base = SourceUrlContext.currentBase()
    val httpUrl = SourceUrlContext.withBase(base) {
        requireHttpUrl(url)
    }
    return withContext(
        Dispatchers.IO + SourceUrlContext.element(base)
    ) {
    val req = Request.Builder().url(httpUrl).post(body).apply {
        if (headers != null) this.headers(headers)
    }.build()
    val res = newCall(req).await()
    if (ensureSuccess && !res.isSuccessful) {
        throwForHttpError(res)
    }
    res
    }
}

suspend fun OkHttpClient.put(
    url: String,
    body: RequestBody,
    headers: Headers? = null,
    ensureSuccess: Boolean = true,
): Response {
    // Source base rides the coroutine context element
    // across dispatchers; carry it explicitly into IO.
    val base = SourceUrlContext.currentBase()
    val httpUrl = SourceUrlContext.withBase(base) {
        requireHttpUrl(url)
    }
    return withContext(
        Dispatchers.IO + SourceUrlContext.element(base)
    ) {
    val req = Request.Builder().url(httpUrl).put(body).apply {
        if (headers != null) this.headers(headers)
    }.build()
    val res = newCall(req).await()
    if (ensureSuccess && !res.isSuccessful) {
        throwForHttpError(res)
    }
    res
    }
}

suspend fun OkHttpClient.head(
    url: String,
    headers: Headers? = null,
    ensureSuccess: Boolean = true,
): Response {
    // Source base rides the coroutine context element
    // across dispatchers; carry it explicitly into IO.
    val base = SourceUrlContext.currentBase()
    val httpUrl = SourceUrlContext.withBase(base) {
        requireHttpUrl(url)
    }
    return withContext(
        Dispatchers.IO + SourceUrlContext.element(base)
    ) {
    val req = Request.Builder().url(httpUrl).head().apply {
        if (headers != null) this.headers(headers)
    }.build()
    val res = newCall(req).await()
    if (ensureSuccess && !res.isSuccessful) {
        throwForHttpError(res)
    }
    res
    }
}
