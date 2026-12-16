package com.xanyme.app.data

import fi.iki.elonen.NanoHTTPD
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * TV QR sign-in pairing (1.22.10, RESEARCH-TV-QR-LOGIN.md).
 *
 * Optional door, never mandatory: QR / sign in on the TV
 * (WebView) / code paste all stay. The TV runs a temporary
 * LAN server only while the pairing screen is open. The QR
 * carries the TV address, a one-time nonce, a 5-minute
 * expiry, 4 match digits and an ephemeral EC public key.
 * The phone app forwards ONE-TIME authorization codes
 * encrypted to that key (ECDH + AES-GCM); the TV exchanges
 * them itself and holds its OWN tokens. No password and no
 * token is ever copied between devices. MAL's verifier is
 * generated on the TV; only its plain challenge (= the
 * verifier string MAL itself puts in the authorize URL)
 * travels in the QR. The no-app web page fallback submits
 * pasted codes over the LAN guarded by nonce + match digits
 * + the TV's confirm-username step — stated plainly on
 * screen as the less private road.
 */
object QrPairingBus {
    private val _pairUri = MutableStateFlow<String?>(null)
    val pairUri: StateFlow<String?> = _pairUri

    /** True while the phone pairing panel is open: the MAL
     *  panel must not auto-exchange a redirect meant for
     *  the TV. */
    @Volatile
    var phoneActive: Boolean = false

    fun publish(uri: String) {
        if (uri.startsWith("xanyme://pair")) _pairUri.value = uri
    }

    fun consume() {
        _pairUri.value = null
    }
}

object QrCrypto {
    fun generateKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        return gen.generateKeyPair()
    }

    fun b64(bytes: ByteArray): String =
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun unb64(text: String): ByteArray =
        java.util.Base64.getUrlDecoder().decode(text)

    private fun sharedKey(privateKey: PrivateKey, publicB64: String, nonce: String): SecretKeySpec {
        val pub = KeyFactory.getInstance("EC").generatePublic(
            X509EncodedKeySpec(unb64(publicB64))
        )
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(privateKey)
        agreement.doPhase(pub, true)
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(agreement.generateSecret())
        digest.update(nonce.toByteArray(Charsets.UTF_8))
        return SecretKeySpec(digest.digest(), "AES")
    }

    /** Phone side: encrypt [plainJson] to the TV's QR key. */
    fun encrypt(tvPublicB64: String, nonce: String, plainJson: String): String {
        val ephemeral = generateKeyPair()
        val key = sharedKey(ephemeral.private, tvPublicB64, nonce)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val body = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        return JSONObject()
            .put("pub", b64(ephemeral.public.encoded))
            .put("iv", b64(cipher.iv))
            .put("data", b64(body))
            .toString()
    }

    /** TV side: decrypt a phone payload; null on any failure. */
    fun decrypt(tvPrivate: PrivateKey, nonce: String, payloadJson: String): String? =
        runCatching {
            val obj = JSONObject(payloadJson)
            val key = sharedKey(tvPrivate, obj.getString("pub"), nonce)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, key,
                GCMParameterSpec(128, unb64(obj.getString("iv")))
            )
            String(cipher.doFinal(unb64(obj.getString("data"))), Charsets.UTF_8)
        }.getOrNull()

    fun randomNonce(): String {
        val bytes = ByteArray(18)
        SecureRandom().nextBytes(bytes)
        return b64(bytes)
    }

    fun matchDigits(): String =
        "%04d".format(SecureRandom().nextInt(10000))
}

fun lanIpv4(): String? = runCatching {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { it.isSiteLocalAddress }
        ?.hostAddress
}.getOrNull()

/** One pairing session on the TV. */
class QrSession(
    val nonce: String,
    val match: String,
    val expiresAtMs: Long,
    val keyPair: KeyPair,
    val malPending: MalAuth.PendingAuth
) {
    val publicB64: String get() = QrCrypto.b64(keyPair.public.encoded)
    fun expired(): Boolean = System.currentTimeMillis() > expiresAtMs
}

/** Payload kinds the phone can send: "anilist", "mal", "backup". */
class QrPairingServer(
    private val session: QrSession,
    private val host: String,
    private val onPayload: (kind: String, code: String?, state: String?, backup: String?, encrypted: Boolean) -> Unit
) : NanoHTTPD(0) {

    override fun serve(http: IHTTPSession): Response {
        return try {
            when {
                http.method == Method.GET && http.uri.startsWith("/pair") ->
                    html(pageHtml())
                http.method == Method.POST && http.uri.startsWith("/encrypted") -> {
                    val body = readBody(http)
                    val plain = QrCrypto.decrypt(session.keyPair.private, session.nonce, body)
                        ?: return text("Couldn't read that — scan the QR again.", 400)
                    val obj = JSONObject(plain)
                    if (obj.optString("nonce") != session.nonce || session.expired()) {
                        return text("That QR has expired — make a new one on the TV.", 410)
                    }
                    onPayload(
                        obj.optString("kind"),
                        obj.optString("code").ifBlank { null },
                        obj.optString("state").ifBlank { null },
                        obj.optString("backup").ifBlank { null },
                        true
                    )
                    text("Sent to your TV. Check the TV screen.", 200)
                }
                http.method == Method.POST && http.uri.startsWith("/submit") -> {
                    // No-app fallback: pasted code from the
                    // phone browser, nonce-guarded.
                    val files = mutableMapOf<String, String>()
                    http.parseBody(files)
                    val params = http.parameters
                    val nonce = params["nonce"]?.firstOrNull()
                    if (nonce != session.nonce || session.expired()) {
                        return html("<p>That QR has expired — make a new one on the TV.</p>")
                    }
                    val kind = params["kind"]?.firstOrNull().orEmpty()
                    val code = params["code"]?.firstOrNull()?.trim().orEmpty()
                    if (code.isBlank()) return html("<p>Paste the code first.</p>")
                    onPayload(kind, code, params["state"]?.firstOrNull(), null, false)
                    html("<p>Sent to your TV. Check the TV screen and confirm your name there.</p>")
                }
                else -> text("Not found", 404)
            }
        } catch (t: Throwable) {
            text("Something went wrong — try again.", 500)
        }
    }

    private fun readBody(http: IHTTPSession): String {
        val length = http.headers["content-length"]?.toIntOrNull() ?: 0
        if (length <= 0 || length > 8 * 1024 * 1024) return ""
        val buffer = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = http.inputStream.read(buffer, read, length - read)
            if (n < 0) break
            read += n
        }
        return String(buffer, 0, read, Charsets.UTF_8)
    }

    private fun deepLink(): String {
        val q = "host=$host&port=$listeningPort&nonce=${session.nonce}" +
            "&match=${session.match}&exp=${session.expiresAtMs}" +
            "&pub=${session.publicB64}" +
            "&mc=${java.net.URLEncoder.encode(session.malPending.verifier, "UTF-8")}" +
            "&ms=${java.net.URLEncoder.encode(session.malPending.state, "UTF-8")}"
        return "xanyme://pair?$q"
    }

    fun qrText(): String {
        val q = "nonce=${session.nonce}&match=${session.match}" +
            "&exp=${session.expiresAtMs}&pub=${session.publicB64}" +
            "&mc=${java.net.URLEncoder.encode(session.malPending.verifier, "UTF-8")}" +
            "&ms=${java.net.URLEncoder.encode(session.malPending.state, "UTF-8")}"
        return "http://$host:$listeningPort/pair?$q"
    }

    private fun pageHtml(): String {
        val malUrl = MalAuth.authorizeUrl(session.malPending)
        return """
            <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Sign in to Xanyme on TV</title></head>
            <body style="font-family:sans-serif;margin:24px;line-height:1.5">
            <h2>Sign in to Xanyme on your TV</h2>
            <p>Check these numbers match your TV: <b style="font-size:28px">${session.match}</b></p>
            <p><a href="${deepLink()}" style="font-size:20px">Open Xanyme on this phone (easiest)</a></p>
            <p>No app on this phone? Approve in the browser, copy the code, paste it here.
            This road sends the one-time code over your home Wi-Fi; the TV still asks you
            to confirm your name before signing in.</p>
            <h3>AniList</h3>
            <p><a href="${AniListAuth.AUTHORIZE_URL}">Approve AniList</a>, copy the code it shows.</p>
            <form method="post" action="/submit">
              <input type="hidden" name="nonce" value="${session.nonce}">
              <input type="hidden" name="kind" value="anilist">
              <input name="code" placeholder="Paste AniList code" style="width:100%;padding:12px">
              <button style="padding:12px 20px;margin-top:8px">Send to TV</button>
            </form>
            <h3>MyAnimeList</h3>
            <p><a href="$malUrl">Approve MyAnimeList</a>. If it opens Xanyme, use the app road above.
            Otherwise copy the code from the address it lands on.</p>
            <form method="post" action="/submit">
              <input type="hidden" name="nonce" value="${session.nonce}">
              <input type="hidden" name="kind" value="mal">
              <input type="hidden" name="state" value="${session.malPending.state}">
              <input name="code" placeholder="Paste MyAnimeList code" style="width:100%;padding:12px">
              <button style="padding:12px 20px;margin-top:8px">Send to TV</button>
            </form>
            </body></html>
        """.trimIndent()
    }

    private fun html(body: String): Response =
        newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", body)

    private fun text(body: String, status: Int): Response =
        newFixedLengthResponse(
            Response.Status.lookup(status) ?: Response.Status.OK,
            "text/plain; charset=utf-8", body
        )
}
