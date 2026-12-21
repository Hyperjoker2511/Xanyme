package com.xanyme.app.data

import android.content.Context
import android.util.Base64
import android.util.Log
import app.cash.quickjs.QuickJs
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import eu.kanade.tachiyomi.network.NetworkHelper
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Seanime JS runtime (Patch 3): one QuickJS isolate
 * per installed provider, host bindings only.
 *
 * Engine choice, honestly: app.cash.quickjs 0.9.2 is
 * ALREADY in the app (extension host contract), its
 * AAR ships arm64-v8a + armeabi-v7a native libs
 * (verified by inspecting the AAR; ~854 KB / ~538 KB
 * .so, already counted in the APK), so Seanime adds
 * no new native dependency and no size. The sandbox
 * is QuickJS itself: provider code gets no Java, no
 * filesystem, no network except the host fetch road
 * below. Limits of this engine version, stated
 * plainly: evaluate() has no Promise road (hence
 * synchronous host answers + async/await stripping
 * in SeanimeTsStrip + a synchronous Promise shim),
 * and it exposes no interrupt/memory-limit API — a
 * provider stuck in a pure-JS loop is bounded by
 * the bridge's stage timeout/abandon cap above this
 * layer, and by payload/fetch/sleep caps here.
 *
 * Fetch rides the shared NetworkHelper source client:
 * same cookie jar (Unlock clearance replay), same
 * User-Agent, same DNS. Private/loopback/LAN hosts
 * are refused before any request, on every redirect
 * hop, and resolved addresses are checked too.
 */

/** Host bridge exposed to JS as `__xanymeHost`.
 *  String-in/String-out JSON envelopes only — the
 *  QuickJS binding supports a small type set and
 *  JSON keeps every shape explicit. Public because
 *  the binding reflects over the interface. */
interface SeanimeHostBridge {
    fun fetch(requestJson: String): String
    fun docQuery(html: String, selector: String): String
    fun crypto(requestJson: String): String
    fun pref(name: String): String
    fun storeGet(key: String): String
    fun storeSet(key: String, value: String): String
    fun sleepMs(ms: Int)
    fun log(level: String, message: String)
}

class SeanimeProviderException(message: String) :
    Exception(message)

private const val SEANIME_FETCH_MAX_BYTES = 8 * 1024 * 1024
private const val SEANIME_DOC_MAX_ELEMENTS = 500
private const val SEANIME_SLEEP_MAX_MS = 10_000

/**
 * At most two provider isolates run at once (2 GB TV
 * budget). Priority gate (1.22.54): a MANUAL call
 * (the viewer's Play/switch) jumps ahead of queued
 * background calls instead of waiting behind matcher/
 * prefetch work; every wait is bounded by the
 * caller's remaining walk budget, never a fixed 30s.
 */
private class SeanimeRunGate(private val permits: Int) {
    private val lock =
        java.util.concurrent.locks.ReentrantLock()
    private var running = 0
    private val waiters = ArrayDeque<Waiter>()

    private inner class Waiter(val manual: Boolean) {
        val condition = lock.newCondition()
        var granted = false
    }

    fun acquire(manual: Boolean, timeoutMs: Long): Boolean {
        lock.lock()
        try {
            if (running < permits &&
                waiters.isEmpty()
            ) {
                running++
                return true
            }
            val waiter = Waiter(manual)
            if (manual) {
                val idx = waiters.indexOfFirst {
                    !it.manual
                }
                if (idx < 0) waiters.addLast(waiter)
                else waiters.add(idx, waiter)
            } else {
                waiters.addLast(waiter)
            }
            var leftNanos = java.util.concurrent
                .TimeUnit.MILLISECONDS.toNanos(
                    timeoutMs.coerceAtLeast(1L)
                )
            while (!waiter.granted) {
                if (leftNanos <= 0) {
                    waiters.remove(waiter)
                    return false
                }
                try {
                    leftNanos = waiter.condition
                        .awaitNanos(leftNanos)
                } catch (e: InterruptedException) {
                    waiters.remove(waiter)
                    if (waiter.granted) releaseLocked()
                    Thread.currentThread().interrupt()
                    throw e
                }
            }
            return true
        } finally {
            lock.unlock()
        }
    }

    fun release() {
        lock.lock()
        try {
            releaseLocked()
        } finally {
            lock.unlock()
        }
    }

    private fun releaseLocked() {
        val next = waiters.removeFirstOrNull()
        if (next != null) {
            next.granted = true
            next.condition.signal()
        } else if (running > 0) {
            running--
        }
    }
}

private val seanimeRunGate = SeanimeRunGate(2)

class SeanimeSession(
    private val context: Context,
    private val manifest: SeanimeManifest,
    private val sourceId: Long,
    strippedPayload: String
) : AutoCloseable {

    private val gson = Gson()
    private val logs = mutableListOf<String>()
    private var quickJs: QuickJs? = null
    private var closed = false

    /** True once this isolate is gone (closed, or
     *  poisoned by a stack overflow). The source
     *  replaces a closed session instead of reusing
     *  an isolate whose state cannot be trusted. */
    val isClosed: Boolean
        get() = closed

    /** A provider call is executing in this isolate
     *  right now. A manual call must not queue on
     *  this session's monitor behind a wedged
     *  background call (reviewer P1): the source
     *  gives it a fresh isolate instead. */
    @Volatile
    var inCall: Boolean = false
        private set

    init {
        val qjs = QuickJs.create()
        quickJs = qjs
        qjs.set(
            "__xanymeHost",
            SeanimeHostBridge::class.java,
            HostBridge()
        )
        try {
            qjs.evaluate(SEANIME_PRELUDE, "xanyme-prelude.js")
            // Provider is a lexical class binding: it
            // must be instantiated in the same evaluate
            // that defines it, then kept as a global.
            qjs.evaluate(
                strippedPayload +
                    "\n;var __provider = new Provider();",
                manifest.id + ".js"
            )
        } catch (t: Throwable) {
            runCatching { qjs.close() }
            quickJs = null
            closed = true
            throw SeanimeProviderException(
                plainJsError(t, manifest.name)
            )
        }
    }

    /** Compile-check a stripped payload without
     *  keeping the isolate (install road). */
    companion object {
        fun compileCheck(
            strippedPayload: String,
            name: String
        ): String? {
            // Row 349: compile on the same big-stack
            // road as provider calls — a deeply
            // nested payload must not overflow the
            // install thread's default stack and read
            // as "cannot run".
            var result: String? = null
            var failure: Throwable? = null
            val thread = Thread(
                null,
                {
                    val qjs = QuickJs.create()
                    try {
                        qjs.compile(
                            SEANIME_PRELUDE + "\n" +
                                strippedPayload +
                                "\n;var __provider = " +
                                "new Provider();",
                            "provider.js"
                        )
                    } catch (t: Throwable) {
                        failure = t
                    } finally {
                        runCatching { qjs.close() }
                    }
                },
                "seanime-compile",
                16L * 1024 * 1024
            ).apply { isDaemon = true }
            thread.start()
            try {
                thread.join(30_000)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw e
            }
            if (thread.isAlive) {
                return "$name took too long to check " +
                    "and was stopped"
            }
            failure?.let {
                result = plainJsError(it, name)
            }
            return result
        }

        /** A stack overflow, in whichever words the
         *  engine or the JVM states it. */
        fun isStackOverflow(t: Throwable): Boolean =
            t is StackOverflowError ||
                isStackOverflowMessage(t.message.orEmpty())

        fun isStackOverflowMessage(msg: String): Boolean =
            msg.contains("Maximum call stack", true) ||
                msg.contains("stack overflow", true) ||
                msg.contains("too much recursion", true) ||
                msg.contains("call stack size exceeded", true)

        fun plainJsError(t: Throwable, name: String): String {
            val msg = t.message.orEmpty()
            return when {
                isStackOverflow(t) ->
                    "$name ran in circles and was " +
                        "stopped (stack overflow) — " +
                        "try another server or source"
                msg.contains("ChromeDP") ->
                    "$name needs ChromeDP (a desktop " +
                        "browser) — the app " +
                        SEANIME_CANNOT_RUN_YET +
                        " it on Android"
                msg.contains("Provider is not defined") ||
                    msg.contains("'Provider'") ->
                    "$name does not expose a Provider " +
                        "the app can run"
                else ->
                    "$name could not start: " +
                        msg.lineSequence().firstOrNull()
                            .orEmpty().take(160)
                            .ifBlank { "script error" }
            }
        }
    }

    /**
     * Call one Provider method with a JSON argument
     * (or no argument when [argJson] is null) and
     * return its JSON result. Synchronized: one
     * isolate, one call at a time.
     */
    @Synchronized
    fun call(
        method: String,
        argJson: String?,
        secondArgJson: String? = null,
        manual: Boolean = false,
        timeoutMs: Long = 30_000L
    ): JsonElement? {
        check(!closed && quickJs != null) {
            "Seanime session closed"
        }
        // Bounded, priority acquire (1.22.54): manual
        // jumps the background queue; the wait is the
        // caller's remaining walk budget.
        if (!seanimeRunGate.acquire(manual, timeoutMs)) {
            throw SeanimeProviderException(
                manifest.name + " is busy — another " +
                    "provider call is stuck; try again " +
                    "in a moment"
            )
        }
        inCall = true
        try {
            val arg = argJson ?: "undefined"
            val script =
                "__xanymeCall(" +
                    gson.toJson(method) + ", " + arg +
                    ", " + (secondArgJson ?: "undefined") +
                    ")"
            val raw = try {
                quickJs!!.evaluate(script, "xanyme-call.js")
            } catch (t: Throwable) {
                // A stack overflow leaves the isolate
                // in a state nothing can vouch for:
                // close it; the source builds a fresh
                // one for the next call.
                if (isStackOverflow(t)) close()
                throw SeanimeProviderException(
                    plainJsError(t, manifest.name)
                )
            }
            val text = raw as? String
                ?: throw SeanimeProviderException(
                    manifest.name + " returned nothing usable"
                )
            val envelope = try {
                JsonParser.parseString(text).asJsonObject
            } catch (t: StackOverflowError) {
                // Pathologically nested provider data
                // (the prelude bounds depth first;
                // this is the second net).
                close()
                throw SeanimeProviderException(
                    manifest.name + " returned data " +
                        "nested too deep to use"
                )
            } catch (t: Throwable) {
                null
            } ?: throw SeanimeProviderException(
                manifest.name + " returned nothing usable"
            )
            if (envelope.get("ok")?.asBoolean != true) {
                val error = envelope.get("error")
                    ?.takeIf { it.isJsonPrimitive }
                    ?.asString.orEmpty()
                if (isStackOverflowMessage(error)) {
                    close()
                    throw SeanimeProviderException(
                        manifest.name + " ran in " +
                            "circles and was stopped " +
                            "(stack overflow) — try " +
                            "another server or source"
                    )
                }
                if (error.startsWith("XANYME_CF:")) {
                    val code = error.removePrefix("XANYME_CF:")
                        .toIntOrNull() ?: 403
                    throw SourceCloudflareChallengeException(code)
                }
                throw SeanimeProviderException(
                    error.lineSequence().firstOrNull()
                        .orEmpty().take(200)
                        .ifBlank {
                            manifest.name + " failed"
                        }
                )
            }
            return envelope.get("value")
                ?.takeUnless { it.isJsonNull }
        } finally {
            inCall = false
            seanimeRunGate.release()
        }
    }

    fun recentLogs(): List<String> = synchronized(logs) {
        logs.toList()
    }

    /** Stall eviction: mark dead without closing the
     *  native isolate from another thread while a
     *  call may still be evaluating in it. The source
     *  replaces this session; the abandoned call is
     *  bounded by the run gate + fetch/sleep caps. */
    fun abandon() {
        closed = true
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        runCatching { quickJs?.close() }
        quickJs = null
    }

    // ---- Host bridge implementation ----

    private inner class HostBridge : SeanimeHostBridge {

        override fun log(level: String, message: String) {
            val line = "[$level] " + message.take(500)
            synchronized(logs) {
                logs += line
                while (logs.size > 50) logs.removeAt(0)
            }
            Log.d("Seanime:" + manifest.id, line)
        }

        override fun sleepMs(ms: Int) {
            val capped = ms.coerceIn(0, SEANIME_SLEEP_MAX_MS)
            if (capped > 0) Thread.sleep(capped.toLong())
        }

        /** Domain changer: a domain-like userConfig
         *  value still naming the provider's stated
         *  old site reads as the effective new site
         *  (same format: bare host stays bare), so
         *  the provider builds its addresses on the
         *  new domain even when its own setting
         *  could not be written. Other fields and
         *  other values are untouched. */
        private fun domainValue(
            name: String, value: String
        ): String {
            val field = manifest.userConfig
                .firstOrNull { it.name == name }
                ?: return value
            if (!SourceDomain.isDomainPreference(
                    field.name, field.label
                )
            ) {
                return value
            }
            val stated = SourceDomain
                .validatedSiteBase(manifest.website)
                ?: return value
            val effective = SourceDomain
                .effectiveBase(sourceId, stated)
                ?: return value
            if (SourceDomain.sameSiteHost(
                    SourceDomain.hostOf(effective)
                        .orEmpty(),
                    SourceDomain.hostOf(stated)
                        .orEmpty()
                )
            ) {
                return value
            }
            val valueHost = SourceDomain.hostOf(value)
                ?: SourceDomain.hostOf(
                    "https://" + value.trim()
                )
                ?: return value
            if (!SourceDomain.sameSiteHost(
                    valueHost,
                    SourceDomain.hostOf(stated)
                        .orEmpty()
                )
            ) {
                return value
            }
            return if (value.contains("://")) {
                SourceDomain.rewriteUrl(
                    value, stated, effective
                )
            } else {
                SourceDomain.hostOf(effective)
                    ?: value
            }
        }

        override fun pref(name: String): String {
            val field = manifest.userConfig
                .firstOrNull { it.name == name }
            val prefs = context.getSharedPreferences(
                "source_$sourceId", Context.MODE_PRIVATE
            )
            val out = JsonObject()
            when {
                prefs.contains(name) -> {
                    val value = prefs.all[name]
                    when (value) {
                        is Boolean ->
                            out.addProperty("value", value)
                        is Number ->
                            out.addProperty(
                                "value", value.toDouble()
                            )
                        else -> out.addProperty(
                            "value",
                            domainValue(
                                name,
                                value?.toString()
                                    .orEmpty()
                            )
                        )
                    }
                }
                field != null -> {
                    when (field.type) {
                        "switch" -> out.addProperty(
                            "value",
                            field.defaultValue.equals(
                                "true", true
                            )
                        )
                        else -> out.addProperty(
                            "value",
                            domainValue(
                                name, field.defaultValue
                            )
                        )
                    }
                }
                else -> out.add("value", null)
            }
            return gson.toJson(out)
        }

        private fun storePrefs() =
            context.getSharedPreferences(
                "seanime_store_" +
                    seanimeProviderIdOfPkg(
                        seanimePkg(manifest.id)
                    ),
                Context.MODE_PRIVATE
            )

        override fun storeGet(key: String): String {
            val out = JsonObject()
            val value = storePrefs().getString(key, null)
            if (value == null) {
                out.add("value", null)
            } else {
                out.addProperty("value", value)
            }
            return gson.toJson(out)
        }

        override fun storeSet(
            key: String,
            value: String
        ): String {
            // Bounded store (Patch 4 reviewer): per-value
            // cap alone let unlimited keys fill the disk.
            val prefs = storePrefs()
            val existing = prefs.all
            val totalChars = existing.values.sumOf {
                (it as? String)?.length ?: 0
            }
            if (key.length <= 200 &&
                value.length <= 256 * 1024 &&
                (key in existing || existing.size < 64) &&
                totalChars + value.length <= 1024 * 1024
            ) {
                prefs.edit().putString(key, value).apply()
            }
            return "{\"ok\":true}"
        }

        override fun docQuery(
            html: String,
            selector: String
        ): String {
            val out = JsonArray()
            if (html.length > SEANIME_FETCH_MAX_BYTES) {
                return gson.toJson(out)
            }
            val elements = try {
                Jsoup.parse(html).select(selector)
            } catch (t: Throwable) {
                log(
                    "warn",
                    "LoadDoc selector refused: $selector"
                )
                return gson.toJson(out)
            }
            try {
                for (el in elements.take(
                    SEANIME_DOC_MAX_ELEMENTS
                )) {
                    val obj = JsonObject()
                    obj.addProperty("tag", el.tagName())
                    obj.addProperty("text", el.text())
                    obj.addProperty("html", el.html())
                    obj.addProperty("outer", el.outerHtml())
                    val attrs = JsonObject()
                    for (attr in el.attributes()) {
                        attrs.addProperty(
                            attr.key, attr.value
                        )
                    }
                    obj.add("attrs", attrs)
                    out.add(obj)
                }
            } catch (t: StackOverflowError) {
                // A pathologically nested page: the
                // provider gets no matches, plainly
                // logged, instead of an overflow
                // taking the call down.
                log(
                    "warn",
                    "LoadDoc page nested too deep: " +
                        selector
                )
                return gson.toJson(JsonArray())
            }
            return gson.toJson(out)
        }

        override fun fetch(requestJson: String): String {
            val req = runCatching {
                JsonParser.parseString(requestJson)
                    .asJsonObject
            }.getOrNull() ?: return errorJson(
                "fetch called with no address"
            )
            val url = req.str("url")
            val method = req.str("method")
                .ifBlank { "GET" }.uppercase()
            val bodyText = req.get("body")
                ?.takeIf { it.isJsonPrimitive }
                ?.asString
            if ((bodyText?.length ?: 0) > 1024 * 1024) {
                return errorJson(
                    "fetch refused an oversized body"
                )
            }
            val parsed = runCatching {
                okhttp3.HttpUrl.Builder()
                    .scheme(
                        url.substringBefore("://", "")
                            .lowercase()
                    )
                    .host(
                        url.substringAfter("://", "")
                            .substringBefore("/")
                            .substringBefore("?")
                            .substringAfterLast("@")
                            .substringBefore(":")
                            .removePrefix("[")
                            .removeSuffix("]")
                    )
                    .build()
            }.getOrNull()
            val host = parsed?.host
                ?: url.substringAfter("://", "")
                    .substringBefore("/")
                    .substringBefore("?")
                    .substringAfterLast("@")
                    .substringBefore(":")
            if (!url.startsWith("https://", true) &&
                !url.startsWith("http://", true)
            ) {
                return errorJson(
                    "fetch refused a non-web address"
                )
            }
            if (seanimeHostIsPrivate(host)) {
                return errorJson(
                    "fetch refused a private or local " +
                        "address ($host)"
                )
            }
            // Resolved-address check (DNS rebinding
            // net): every answer must be public.
            val resolvedPrivate = runCatching {
                NetworkHelper.get().dns.lookup(host)
                    .any { addr ->
                        addr.isLoopbackAddress ||
                            addr.isSiteLocalAddress ||
                            addr.isLinkLocalAddress ||
                            addr.isAnyLocalAddress ||
                            addr.isMulticastAddress
                    }
            }.getOrDefault(false)
            if (resolvedPrivate) {
                return errorJson(
                    "fetch refused a private or local " +
                        "address ($host)"
                )
            }
            // Row 333 reviewer-fixed: fetch rides the
            // SOURCE-SCOPED client — this source's
            // profile only (no global same-host
            // collision), signed URLs untouched,
            // Referer/Origin follow, Cookie/Auth/Host
            // stripped cross-domain, exact challenged
            // URL recorded and post-Unlock force-network
            // consumed, final hop audited. Manual
            // pre-rewrite here double-rewrote and the
            // shared sourceClient's global road could
            // send this provider to another source's
            // domain.
            val builder = Request.Builder().url(url)
            val headers = runCatching {
                req.getAsJsonObject("headers")
            }.getOrNull()
            var contentType: String? = null
            if (headers != null) {
                for ((key, value) in headers.entrySet()) {
                    val v = value.takeIf {
                        it.isJsonPrimitive
                    }?.asString ?: continue
                    // Host/cookie smuggling refused: the
                    // shared jar owns cookies (Unlock
                    // clearance replay), OkHttp owns Host.
                    if (key.equals("host", true) ||
                        key.equals("cookie", true) ||
                        key.equals("content-length", true)
                    ) {
                        continue
                    }
                    if (key.equals("content-type", true)) {
                        contentType = v
                    }
                    runCatching { builder.header(key, v) }
                }
            }
            val needsBody = method in setOf(
                "POST", "PUT", "PATCH", "DELETE"
            )
            builder.method(
                method,
                if (needsBody) {
                    (bodyText ?: "").toRequestBody(
                        contentType?.toMediaTypeOrNull()
                    )
                } else {
                    null
                }
            )
            // Fetch dies at the candidate deadline
            // (1.22.54), never a fixed 30s past it.
            val fetchTimeoutMs = eu.kanade.tachiyomi
                .network.RequestDeadline
                .remainingMs(sourceId)
                ?.coerceIn(1_000L, 30_000L)
                ?: 30_000L
            val client = NetworkHelper.get()
                .scopedSourceClient(sourceId)
                .newBuilder()
                .callTimeout(
                    fetchTimeoutMs, TimeUnit.MILLISECONDS
                )
                .addNetworkInterceptor { chain ->
                    val hopHost = chain.request().url.host
                    if (seanimeHostIsPrivate(hopHost)) {
                        throw java.io.IOException(
                            "fetch refused a private or " +
                                "local address ($hopHost)"
                        )
                    }
                    chain.proceed(chain.request())
                }
                .build()
            return try {
                client.newCall(builder.build()).execute()
                    .use { response ->
                        val bytes = response.body
                            ?.byteStream()?.use { stream ->
                                val buffer = ByteArray(8192)
                                val sink =
                                    java.io.ByteArrayOutputStream()
                                var total = 0
                                while (true) {
                                    val read =
                                        stream.read(buffer)
                                    if (read < 0) break
                                    total += read
                                    if (total >
                                        SEANIME_FETCH_MAX_BYTES
                                    ) {
                                        throw java.io.IOException(
                                            "response too large"
                                        )
                                    }
                                    sink.write(buffer, 0, read)
                                }
                                sink.toByteArray()
                            } ?: ByteArray(0)
                        val text = String(
                            bytes, Charsets.UTF_8
                        )
                        val cfMitigated = response.header(
                            "cf-mitigated"
                        )?.contains("challenge", true) ==
                            true
                        val challengeBody =
                            text.contains(
                                "challenge-platform",
                                ignoreCase = true
                            ) || text.contains(
                                "Just a moment",
                                ignoreCase = true
                            )
                        if ((response.code == 403 ||
                                response.code == 503) &&
                            (cfMitigated || challengeBody)
                        ) {
                            return errorJson(
                                "XANYME_CF:" + response.code
                            )
                        }
                        val out = JsonObject()
                        out.addProperty(
                            "status", response.code
                        )
                        out.addProperty(
                            "url",
                            response.request.url.toString()
                        )
                        val headerObj = JsonObject()
                        for (name in response.headers.names()) {
                            headerObj.addProperty(
                                name.lowercase(),
                                response.header(name).orEmpty()
                            )
                        }
                        out.add("headers", headerObj)
                        out.addProperty("body", text)
                        gson.toJson(out)
                    }
            } catch (t: Throwable) {
                if (t is InterruptedException) throw t
                errorJson(
                    "fetch failed for $host: " +
                        (t.message ?: t.javaClass.simpleName)
                            .take(160)
                )
            }
        }

        override fun crypto(requestJson: String): String {
            val req = runCatching {
                JsonParser.parseString(requestJson)
                    .asJsonObject
            }.getOrNull() ?: return errorJson("crypto")
            fun b64(key: String): ByteArray =
                req.str(key).takeIf { it.isNotBlank() }
                    ?.let {
                        Base64.decode(it, Base64.NO_WRAP)
                    } ?: ByteArray(0)
            fun out(bytes: ByteArray): String {
                val obj = JsonObject()
                obj.addProperty(
                    "b64",
                    Base64.encodeToString(
                        bytes, Base64.NO_WRAP
                    )
                )
                return gson.toJson(obj)
            }
            return try {
                when (req.str("op")) {
                    "digest" -> out(
                        MessageDigest.getInstance(
                            req.str("algo")
                        ).digest(b64("data"))
                    )
                    "hmac" -> {
                        val algo = req.str("algo")
                        val mac = Mac.getInstance(algo)
                        mac.init(
                            SecretKeySpec(b64("key"), algo)
                        )
                        out(mac.doFinal(b64("data")))
                    }
                    "evp" -> {
                        // OpenSSL EVP_BytesToKey (MD5).
                        val password = b64("password")
                        val salt = b64("salt")
                        // Bounded derivation (Patch 4
                        // reviewer): unbounded lengths
                        // looped MD5 into an OOM.
                        val keyLen = req.int("keyLen", 32)
                            .coerceIn(0, 64)
                        val ivLen = req.int("ivLen", 16)
                            .coerceIn(0, 64)
                        val derived =
                            java.io.ByteArrayOutputStream()
                        var prev = ByteArray(0)
                        while (derived.size() <
                            keyLen + ivLen
                        ) {
                            val md = MessageDigest
                                .getInstance("MD5")
                            md.update(prev)
                            md.update(password)
                            md.update(salt)
                            prev = md.digest()
                            derived.write(prev)
                        }
                        val all = derived.toByteArray()
                        val obj = JsonObject()
                        obj.addProperty(
                            "key",
                            Base64.encodeToString(
                                all.copyOfRange(0, keyLen),
                                Base64.NO_WRAP
                            )
                        )
                        obj.addProperty(
                            "iv",
                            Base64.encodeToString(
                                all.copyOfRange(
                                    keyLen, keyLen + ivLen
                                ),
                                Base64.NO_WRAP
                            )
                        )
                        gson.toJson(obj)
                    }
                    "aes" -> {
                        val mode = req.str("mode")
                            .ifBlank { "CBC" }.uppercase()
                        val pad = req.str("pad")
                            .ifBlank { "Pkcs7" }
                        val encrypt =
                            req.get("encrypt")
                                ?.asBoolean ?: true
                        val key = b64("key")
                        val iv = b64("iv")
                        var data = b64("data")
                        val transformation = when {
                            mode == "ECB" ->
                                "AES/ECB/NoPadding"
                            mode == "CBC" ->
                                "AES/CBC/NoPadding"
                            else -> return errorJson(
                                "CryptoJS mode $mode is " +
                                    "not supported yet"
                            )
                        }
                        if (encrypt) {
                            data = when (pad) {
                                "Pkcs7", "PKCS7" -> {
                                    val rem =
                                        16 - data.size % 16
                                    data + ByteArray(rem) {
                                        rem.toByte()
                                    }
                                }
                                "ZeroPadding" -> {
                                    val rem =
                                        (16 - data.size % 16) % 16
                                    data + ByteArray(rem)
                                }
                                "NoPadding" -> data
                                else -> return errorJson(
                                    "CryptoJS padding $pad " +
                                        "is not supported yet"
                                )
                            }
                        }
                        val cipher =
                            Cipher.getInstance(transformation)
                        val keySpec =
                            SecretKeySpec(key, "AES")
                        if (mode == "CBC") {
                            cipher.init(
                                if (encrypt) {
                                    Cipher.ENCRYPT_MODE
                                } else {
                                    Cipher.DECRYPT_MODE
                                },
                                keySpec,
                                IvParameterSpec(
                                    iv.copyOf(16)
                                )
                            )
                        } else {
                            cipher.init(
                                if (encrypt) {
                                    Cipher.ENCRYPT_MODE
                                } else {
                                    Cipher.DECRYPT_MODE
                                },
                                keySpec
                            )
                        }
                        var result = cipher.doFinal(data)
                        if (!encrypt) {
                            result = when (pad) {
                                "Pkcs7", "PKCS7" -> {
                                    val rem = result
                                        .lastOrNull()?.toInt()
                                        ?.and(0xFF) ?: 0
                                    if (rem in 1..16 &&
                                        rem <= result.size
                                    ) {
                                        result.copyOf(
                                            result.size - rem
                                        )
                                    } else {
                                        result
                                    }
                                }
                                "ZeroPadding" -> {
                                    var end = result.size
                                    while (end > 0 &&
                                        result[end - 1] ==
                                        0.toByte()
                                    ) {
                                        end--
                                    }
                                    result.copyOf(end)
                                }
                                else -> result
                            }
                        }
                        out(result)
                    }
                    else -> errorJson(
                        "crypto operation not supported"
                    )
                }
            } catch (t: Throwable) {
                errorJson(
                    "crypto failed: " +
                        (t.message ?: "error").take(120)
                )
            }
        }

        private fun errorJson(message: String): String {
            val obj = JsonObject()
            obj.addProperty("error", message)
            return gson.toJson(obj)
        }
    }
}

private fun JsonObject.str(key: String): String =
    runCatching {
        get(key)?.takeIf { it.isJsonPrimitive }
            ?.asString.orEmpty()
    }.getOrDefault("")

private fun JsonObject.int(key: String, fallback: Int): Int =
    runCatching {
        get(key)?.takeIf { it.isJsonPrimitive }
            ?.asInt ?: fallback
    }.getOrDefault(fallback)
