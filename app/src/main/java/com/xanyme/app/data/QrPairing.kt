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
 *
 * Scoped per tracker (1.22.16, owner proof): the session
 * nonce carries an "anilist-"/"mal-" prefix (minted by the
 * TV panel) and this page shows ONLY that tracker — the
 * combined AniList+MyAnimeList page confused the match
 * digits with a code. The page auto-opens the xanyme://
 * deep link (one big button as the manual road); the
 * copy-code form hides in a <details> fallback. A code
 * equal to the match digits, or shorter than 16 chars, is
 * refused here with plain words and never reaches the
 * token exchange.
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
        // Deep-link validation (fresh review): a crafted
        // xanyme://pair link must never point the phone at
        // an arbitrary host with attacker-chosen keys.
        if (isValidPairUri(uri)) _pairUri.value = uri
    }

    fun consume() {
        _pairUri.value = null
    }
}

/**
 * Validate a scanned xanyme://pair deep link before the
 * phone trusts ANY of it: private-LAN IPv4 host only,
 * sane port, nonce/match/expiry shapes, a decodable EC
 * public key, and MAL challenge/state in the RFC 7636
 * unreserved alphabet. Expiry must be near (the QR lives
 * 5 minutes; small clock skew allowed).
 */
fun isValidPairUri(uriText: String, nowMs: Long = System.currentTimeMillis()): Boolean {
    if (!uriText.startsWith("xanyme://pair?")) return false
    val params = mutableMapOf<String, String>()
    for (part in uriText.substringAfter('?').split('&')) {
        val eq = part.indexOf('=')
        if (eq <= 0) return false
        val key = part.substring(0, eq)
        if (params.containsKey(key)) return false
        params[key] = runCatching {
            java.net.URLDecoder.decode(part.substring(eq + 1), "UTF-8")
        }.getOrNull() ?: return false
    }
    val host = params["host"] ?: return false
    val octets = host.split('.').map { it.toIntOrNull() ?: return false }
    if (octets.size != 4) return false
    if (octets.any { it !in 0..255 }) return false
    val privateLan = octets[0] == 10 ||
        (octets[0] == 172 && octets[1] in 16..31) ||
        (octets[0] == 192 && octets[1] == 168) ||
        (octets[0] == 169 && octets[1] == 254)
    if (!privateLan) return false
    val port = params["port"]?.toIntOrNull() ?: return false
    if (port !in 1024..65535) return false
    val nonce = params["nonce"] ?: return false
    if (nonce.length !in 16..64 ||
        !nonce.all { it.isLetterOrDigit() || it == '-' || it == '_' }
    ) return false
    val match = params["match"] ?: return false
    if (match.length != 4 || !match.all { it.isDigit() }) return false
    val exp = params["exp"]?.toLongOrNull() ?: return false
    if (exp < nowMs - 60_000L || exp > nowMs + 6 * 60_000L) return false
    val pub = params["pub"] ?: return false
    val pubOk = runCatching {
        KeyFactory.getInstance("EC").generatePublic(
            X509EncodedKeySpec(QrCrypto.unb64(pub))
        )
    }.isSuccess
    if (!pubOk) return false
    val mc = params["mc"] ?: return false
    val ms = params["ms"] ?: return false
    fun unreserved(s: String) =
        s.all { it.isLetterOrDigit() || it in "-._~" }
    if (mc.length !in 43..128 || !unreserved(mc)) return false
    if (ms.length !in 16..128 || !unreserved(ms)) return false
    return true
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

    // One payload, once (fresh review): identical repeats
    // (double-tap, browser retry, replay) are refused, and
    // total attempts per session are capped.
    private val seenPayloads = mutableSetOf<String>()
    private var payloadAttempts = 0

    /** Tracker this QR is scoped to, from the nonce prefix
     *  the TV panel minted; null for a pre-scoping QR. */
    private val scopedKind: String?
        get() = when {
            session.nonce.startsWith("anilist-") -> "anilist"
            session.nonce.startsWith("mal-") -> "mal"
            else -> null
        }

    private fun trackerName(kind: String): String =
        if (kind == "mal") "MyAnimeList" else "AniList"

    /**
     * Plain-words refusal for a code that must NEVER reach
     * the token exchange, or null when the code may proceed.
     * Checked BEFORE claimPayload so a refused attempt does
     * not burn the one-shot claim — the viewer can paste
     * the right code straight after.
     */
    private fun codeProblem(kind: String, code: String?): String? {
        if (kind != "anilist" && kind != "mal") return null
        val scoped = scopedKind
        if (scoped != null && kind != scoped) {
            return "This QR is only for ${trackerName(scoped)} sign-in. " +
                "For ${trackerName(kind)}, open its sign-in on the TV " +
                "and scan its own QR. Nothing was sent."
        }
        val trimmed = code?.trim().orEmpty()
        if (trimmed == session.match) {
            return "Those are the match numbers, not the " +
                "${trackerName(kind)} code. Approve " +
                "${trackerName(kind)}, copy the long code it shows, " +
                "and paste that instead. Nothing was sent."
        }
        if (trimmed.length < 16) {
            return "That code is too short to be the " +
                "${trackerName(kind)} code. Approve " +
                "${trackerName(kind)}, copy the whole long code it " +
                "shows, and paste that instead. Nothing was sent."
        }
        return null
    }

    @Synchronized
    private fun claimPayload(kind: String, code: String?, backup: String?): Boolean {
        if (kind !in setOf("anilist", "mal", "backup")) return false
        if (++payloadAttempts > 20) return false
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$kind\u0000${code.orEmpty()}\u0000${backup.orEmpty()}"
                .toByteArray(Charsets.UTF_8))
        return seenPayloads.add(QrCrypto.b64(digest))
    }

    override fun serve(http: IHTTPSession): Response {
        return try {
            when {
                http.method == Method.GET && http.uri == "/pair" -> {
                    // The nonce IS the credential (fresh
                    // review HIGH): without it this page
                    // embedded the nonce, the MAL verifier
                    // and the deep link for anyone on the
                    // LAN who guessed the port. No nonce /
                    // wrong nonce / expired = plain refusal,
                    // no secrets in the body.
                    val nonce = http.parameters["nonce"]?.firstOrNull()
                    if (nonce != session.nonce || session.expired()) {
                        text("Scan the QR code on your TV to sign in.", 410)
                    } else {
                        html(pageHtml())
                    }
                }
                http.method == Method.POST && http.uri == "/encrypted" -> {
                    val body = readBody(http)
                    val plain = QrCrypto.decrypt(session.keyPair.private, session.nonce, body)
                        ?: return text("Couldn't read that — scan the QR again.", 400)
                    val obj = JSONObject(plain)
                    if (obj.optString("nonce") != session.nonce || session.expired()) {
                        return text("That QR has expired — make a new one on the TV.", 410)
                    }
                    val kind = obj.optString("kind")
                    val code = obj.optString("code").trim().ifBlank { null }
                    val backup = obj.optString("backup").ifBlank { null }
                    if (kind !in setOf("anilist", "mal", "backup")) {
                        return text("That didn't look like a sign-in code — try again.", 400)
                    }
                    codeProblem(kind, code)?.let { problem ->
                        return text(problem, 400)
                    }
                    if (!claimPayload(kind, code, backup)) {
                        return text("Already sent — check your TV screen.", 409)
                    }
                    onPayload(
                        kind,
                        code,
                        obj.optString("state").ifBlank { null },
                        backup,
                        true
                    )
                    text("Sent to your TV. Check the TV screen.", 200)
                }
                http.method == Method.POST && http.uri == "/submit" -> {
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
                    if (kind !in setOf("anilist", "mal")) {
                        return html(messageHtml(
                            "That didn't look like a sign-in code — try again."
                        ))
                    }
                    codeProblem(kind, code)?.let { problem ->
                        return html(messageHtml(problem))
                    }
                    if (!claimPayload(kind, code, null)) {
                        return html("<p>Already sent — check your TV screen.</p>")
                    }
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

    /** Plain message page for the browser fallback, with a
     *  road back to the pairing page (the #copy hash reopens
     *  the copy-code fallback and skips the app auto-open). */
    private fun messageHtml(message: String): String {
        val back = "/pair?nonce=" +
            java.net.URLEncoder.encode(session.nonce, "UTF-8") + "#copy"
        return """
            <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Sign in to Xanyme on TV</title></head>
            <body style="font-family:sans-serif;margin:24px;line-height:1.5">
            <p style="font-size:18px">$message</p>
            <p><a href="$back" style="font-size:18px">Back — paste the code again</a></p>
            </body></html>
        """.trimIndent()
    }

    /** The hidden copy-code form for ONE tracker. */
    private fun copyCodeForm(kind: String): String {
        val name = trackerName(kind)
        // Auth URLs are inserted exactly as built elsewhere;
        // the onclick only remembers that the viewer left via
        // Approve, so returning reopens this fallback instead
        // of auto-opening the app over the paste step.
        // Per-session keys: a later scan of a NEW QR in the
        // same browser tab must auto-open again, while
        // returning to THIS page must not.
        val rememberReturn =
            "try{sessionStorage.setItem(" +
                "'xanyme-copy-return-${session.nonce}','1')}catch(e){}"
        val approveBlock = if (kind == "mal") {
            val malUrl = MalAuth.authorizeUrl(session.malPending)
            """
            <p><a href="$malUrl" onclick="$rememberReturn">Approve MyAnimeList</a>.
            If it opens Xanyme, use the app road above instead.
            Otherwise copy the code from the address it lands on,
            come back here and paste it below.</p>
            <input type="hidden" name="state" value="${session.malPending.state}">
            """.trimIndent()
        } else {
            """
            <p><a href="${AniListAuth.AUTHORIZE_URL}" onclick="$rememberReturn">Approve AniList</a>,
            copy the long code it shows, come back here and paste it below.</p>
            """.trimIndent()
        }
        return """
            <form method="post" action="/submit">
              $approveBlock
              <input type="hidden" name="nonce" value="${session.nonce}">
              <input type="hidden" name="kind" value="$kind">
              <input name="code" required minlength="16" autocomplete="off"
                autocapitalize="none" autocorrect="off" spellcheck="false"
                placeholder="Paste the long $name code (not the match numbers)"
                style="width:100%;padding:12px;box-sizing:border-box">
              <button style="padding:12px 20px;margin-top:8px">Send to TV</button>
            </form>
        """.trimIndent()
    }

    private fun pageHtml(): String {
        val scoped = scopedKind
        val heading = if (scoped != null) {
            "Sign in to ${trackerName(scoped)} on your TV"
        } else {
            "Sign in to Xanyme on your TV"
        }
        val approveLine = if (scoped != null) {
            "Then tap Approve ${trackerName(scoped)} there."
        } else {
            "Then approve there."
        }
        // Scoped QR: ONLY that tracker's form. A pre-scoping
        // QR (no prefix) keeps both, as it used to.
        val forms = if (scoped != null) {
            copyCodeForm(scoped)
        } else {
            "<h3>AniList</h3>" + copyCodeForm("anilist") +
                "<h3>MyAnimeList</h3>" + copyCodeForm("mal")
        }
        val link = deepLink()
        val jsLink = link.replace("\\", "\\\\").replace("'", "\\'")
        return """
            <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>$heading</title></head>
            <body style="font-family:sans-serif;margin:24px;line-height:1.5">
            <h2>$heading</h2>
            <p>Check these numbers match your TV: <b style="font-size:28px">${session.match}</b><br>
            These numbers are only for checking — never type them as a code.</p>
            <p><a href="$link" style="display:block;padding:18px;background:#6d28d9;color:#fff;border-radius:12px;text-align:center;font-size:22px;font-weight:bold;text-decoration:none">Open Xanyme on this phone</a></p>
            <p style="text-align:center">$approveLine</p>
            <details id="copy-fallback" style="margin-top:28px">
            <summary style="font-size:17px;padding:12px 0">No Xanyme app on this phone? Copy the code instead</summary>
            <p>Approve in the browser, copy the code, paste it here.
            This road sends the one-time code over your home Wi-Fi; the TV still asks you
            to confirm your name before signing in.</p>
            $forms
            </details>
            <script>
            (function(){
              var d=document.getElementById('copy-fallback');
              var copyKey='xanyme-copy-return-${session.nonce}';
              var openedKey='xanyme-app-opened-${session.nonce}';
              var returning=false;
              var storageOk=true;
              try{
                returning=sessionStorage.getItem(copyKey)==='1';
              }catch(e){storageOk=false;}
              if(location.hash==='#copy'||returning){
                if(d)d.open=true;
                // On the copy road now: mark the app road as
                // already passed, so a later load of this
                // page without the #copy hash never
                // auto-opens the app over the paste step.
                // The copy-return flag is deliberately left
                // in place, not consumed — consuming it used
                // to make the next load auto-open again.
                try{sessionStorage.setItem(openedKey,'1');}catch(e){}
                return;
              }
              // No working sessionStorage = no memory of
              // having auto-opened, so auto-opening would
              // fire on every return and trap the viewer.
              // Manual button only then.
              if(!storageOk)return;
              var opened=false;
              try{
                opened=sessionStorage.getItem(openedKey)==='1';
                if(!opened)sessionStorage.setItem(openedKey,'1');
              }catch(e){return;}
              if(!opened)setTimeout(function(){window.location.href='$jsLink';},350);
            })();
            </script>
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
