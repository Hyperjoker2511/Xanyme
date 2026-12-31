package com.xanyme.app.data

import kotlinx.coroutines.CancellationException

/**
 * Plain words for failures (1.1.9). The rule the owner set after
 * the 1.1.7 photo showed a raw "NetworkOnMainThreadException" on
 * his TV: a viewer-facing line NEVER carries a raw exception class
 * name. Known failures translate to what actually happened; the
 * full technical text is kept in Diagnostics (see [Diagnostics]),
 * never on the error view.
 *
 * Translation is name/message based over the whole cause chain —
 * the first recognisable cause wins, because the outermost wrapper
 * (an ExoPlaybackException, a bridge wrapper) is rarely the cause
 * that explains anything.
 */
fun plainReason(t: Throwable): String {
    if (t is CancellationException) throw t
    var cur: Throwable? = t
    val seen = mutableSetOf<Throwable>()
    var fallbackMsg: String? = null
    while (cur != null && seen.add(cur)) {
        val name = cur::class.simpleName ?: ""
        // The second-domain unlock marker is machinery
        // for the app's door, never viewer words: strip
        // it before any sentence is built from this
        // message (the door label names the host).
        val msg = UnlockHostMarker.stripMarker(
            cur.message?.trim().orEmpty()
        )
        // 1.22.4: our own named-cause exceptions already carry
        // the exact plain sentence (real 429 + server wait,
        // Cloudflare check, our background pause). Pass them
        // through verbatim — the HTTP regex below would strip
        // the wait and flatten CF into a bare refusal.
        if ((name == "SourceRateLimitedException" ||
                name == "SourceCloudflareChallengeException") && msg.isNotBlank()
        ) return msg
        when {
            name.contains("UnrecognizedInputFormat") ->
                return "This link didn't serve a playable video"
            name.contains("UnknownHost") ->
                return "Couldn't reach the site — its address didn't answer"
            name.contains("SocketTimeout") || name.contains("TimeoutException") ||
                // OkHttp's callTimeout surfaces as a bare
                // InterruptedIOException("timeout") — a
                // stall, not a broken connection. It read
                // as "connection broke" on browse while
                // the socket had simply said nothing.
                (name.contains("InterruptedIOException") &&
                    (msg.equals("timeout", ignoreCase = true) ||
                        msg.contains("timed out", ignoreCase = true))) ->
                return "The site took too long to answer"
            name.contains("NetworkOnMainThread") ->
                return "The app tried to load this the wrong way — an app problem, not the source's"
            name.contains("SSL") || name.contains("Certificate") ->
                return "The secure connection to the site failed"
            name.contains("ConnectException") ->
                return "Couldn't connect to the site"
            // Row 184 plain errors: an AniSource whose
            // fetchVideoList was never implemented, a dropped
            // socket, a truncated answer — none of these may
            // reach the viewer as a raw class name or a bare
            // "Something went wrong".
            name.contains("UnsupportedOperation") ||
                name.contains("NotImplemented") ->
                return "This source doesn't support playing this episode"
            name.contains("SocketException") ||
                name.contains("EOFException") ||
                name.contains("InterruptedIOException") ->
                return "The connection to the site broke"
            name.contains("UnknownService") ->
                return "The site sent an answer the app couldn't use"
            // Linkage family (1.23.11, AniHub browse): the
            // source was built against a host API shape this
            // app version doesn't provide (or the reverse).
            // Its message is a raw class/method signature, so
            // it fell through every branch and the viewer got
            // the bare generic line with no hint the fix is
            // updating the source or the app. Name-based like
            // the rest — never the raw class name.
            name.contains("NoSuchMethod") ||
                name.contains("AbstractMethod") ||
                name.contains("NoClassDefFound") ||
                name.contains("IncompatibleClassChange") ||
                name.contains("LinkageError") ->
                return "This source doesn't fit this app version — " +
                    "update the source, or the app"
            // A JSON parse failure (kotlinx): the site answered in a
            // shape the source's parser couldn't read — most often
            // an HTML page (a Cloudflare "Just a moment" challenge:
            // parsing one throws exactly "Unexpected JSON token at
            // offset 11: Expected EOF after parsing, but had h
            // instead", the h of <html — DesiDubAnime's install
            // check, 2026-12-02) where JSON was expected. Until this
            // branch existed, that raw message passed the looksPlain
            // fallback below (it has spaces and no package path) and
            // printed verbatim on the Sources page.
            name.contains("JsonDecodingException") || name.contains("SerializationException") ||
                msg.contains("Unexpected JSON token") || msg.contains("Expected EOF after parsing") ->
                return "The site answered in a shape this source couldn't read"
            name == "IllegalArgumentException" && msg.contains("scheme", ignoreCase = true) ->
                return "The source sent a link the player can't use"
            name == "IllegalStateException" && msg.contains("scheme", ignoreCase = true) ->
                return "The source sent a link the player can't use"
        }
        // HTTP status carried in a message ("HTTP 403", "HTTP
        // error 500" — the host HttpException's message shape,
        // which the plain regex missed until the 1.2.0 photo —
        // "Invalid response code: 403" from the media data
        // source). A bare "code=403" is NOT read as a status:
        // it is the evidence-bracket shape sources ride
        // beside an Unlock marker, and reading it flattened
        // the viewer's Unlock words into a bare refusal —
        // or, at code=429, mislabelled a clearance failure
        // as a rate limit (reviewer P1). stripMarker has
        // already removed the bracket itself.
        // A Cloudflare check names itself ONLY on the
        // cf-mitigated: challenge signal — Server: cloudflare
        // or the word Cloudflare alone is a plain refusal.
        // The ACTUAL code is shown; none is invented.
        val http = Regex(
            """\b(?:HTTP(?:\s+error)?|response\s+code)\s*[:=]?\s*(\d{3})(?!\d)""",
            RegexOption.IGNORE_CASE
        ).find(msg)?.groupValues?.get(1)
            ?.takeIf { (it.toIntOrNull() ?: 0) in 100..599 }
        if (Regex("""cf-mitigated\s*:\s*challenge""", RegexOption.IGNORE_CASE)
                .containsMatchIn(msg)
        ) {
            return if (http != null) {
                "The site put up a Cloudflare check (HTTP $http) — " +
                    "tap Unlock site on this source to pass it once"
            } else {
                "The site put up a Cloudflare check — " +
                    "tap Unlock site on this source to pass it once"
            }
        }
        if (http != null) {
            return when (http) {
                "403" -> "The site refused the request (HTTP 403)"
                "404" -> "The site said this is gone (HTTP 404)"
                "429" -> "The site is rate-limiting the app (HTTP 429)"
                "500", "502", "503" -> "The site itself had a problem (HTTP $http)"
                else -> "The site answered with an error (HTTP $http)"
            }
        }
        if (fallbackMsg == null && msg.isNotBlank() && looksPlain(msg)) {
            fallbackMsg = msg.lineSequence().first().trim().take(140)
        }
        cur = cur.cause
    }
    return fallbackMsg ?: "Something went wrong while loading this"
}

/** True when [msg] reads like a human sentence rather than a bare
 *  class name or a code fragment: it has a space, doesn't end in
 *  Exception/Error, and carries no package path. */
private fun looksPlain(msg: String): Boolean {
    if (!msg.contains(' ')) return false
    if (msg.endsWith("Exception") || msg.endsWith("Error")) return false
    if (msg.contains(".kt") || msg.contains("eu.kanade") || msg.contains("com.")) return false
    // Parser artefacts are never plain words, however sentence-like
    // they look: a kotlinx message carries its input echo and its
    // tree path, and either marks the whole message as machinery.
    if (msg.contains("JSON input:") || msg.contains("at path: \$")) return false
    return true
}

/** [Throwable.userReason] with the plain-words rule applied: the
 *  short reason the app may show. Never a raw class name. */
fun Throwable.plainUserReason(): String = plainReason(this)

/**
 * The headline for a playback (stream) failure, from the recorded
 * error text (the error-code name + full cause chain the player
 * captured). One plain sentence; the chain itself lives in
 * Diagnostics.
 */
fun plainStreamHeadline(errorText: String): String {
    val text = errorText
    return when {
        text.contains("UnrecognizedInputFormat") ||
            text.contains("ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED") ->
            "This link didn't serve a playable video"
        text.contains("ERROR_CODE_DECODER") || text.contains("Decoder") ->
            "This box couldn't decode that video"
        text.contains("ERROR_CODE_IO") || text.contains("HttpDataSource") ||
            text.contains("UnknownHost") || text.contains("SocketTimeout") ->
            "The connection to the video broke"
        text.contains("ERROR_CODE_DRM") ->
            "This video is locked (DRM) and can't play here"
        else -> "The stream stopped with an error"
    }
}
