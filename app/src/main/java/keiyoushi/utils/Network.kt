package keiyoushi.utils

import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.normalizeUrlForHttp
import okhttp3.CacheControl
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * Host copy of the extensions-lib's keiyoushi.utils network helpers
 * (completed in 1.1.5). Extensions do not bundle this file's class —
 * they link against the host's NetworkKt. Up to 1.1.4 the host
 * carried only the three Response helpers at the bottom; the current
 * lib's common-empty values and suspend get/post were missing, and
 * bundled lib classes inside extensions (PlaylistUtils,
 * VidMolyExtractor) call getCommonEmptyHeaders — the corrected
 * full-catalogue linkage audit (audit v3.1) counted 279 unresolved
 * NetworkKt references against 1.1.4. Signatures match the lib's
 * descriptors exactly (verified against a bundled copy's dex).
 */

val commonEmptyHeaders: Headers by lazy { Headers.Builder().build() }

val commonEmptyRequestBody: RequestBody by lazy { "".toRequestBody() }

suspend fun OkHttpClient.get(
    url: String,
    headers: Headers = commonEmptyHeaders,
    cache: CacheControl = CacheControl.FORCE_NETWORK,
): Response {
    return newCall(
        Request.Builder()
            .url(normalizeUrlForHttp(url) ?: url)
            .headers(headers)
            .cacheControl(cache)
            .build(),
    ).await()
}

suspend fun OkHttpClient.get(
    url: HttpUrl,
    headers: Headers = commonEmptyHeaders,
    cache: CacheControl = CacheControl.FORCE_NETWORK,
): Response {
    return newCall(
        Request.Builder()
            .url(url)
            .headers(headers)
            .cacheControl(cache)
            .build(),
    ).await()
}

suspend fun OkHttpClient.post(
    url: String,
    headers: Headers = commonEmptyHeaders,
    body: RequestBody = commonEmptyRequestBody,
    cache: CacheControl = CacheControl.FORCE_NETWORK,
): Response {
    return newCall(
        Request.Builder()
            .url(normalizeUrlForHttp(url) ?: url)
            .headers(headers)
            .cacheControl(cache)
            .post(body)
            .build(),
    ).await()
}

/** Parse an OkHttp response body as a Jsoup document. */
fun Response.asJsoup(): Document = Jsoup.parse(body.string(), request.url.toString())

fun Response.useAsJsoup(): Document = use { it.asJsoup() }

fun Response.bodyString(): String = use { it.body.string() }
