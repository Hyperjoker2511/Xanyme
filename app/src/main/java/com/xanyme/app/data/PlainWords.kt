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
        val msg = cur.message?.trim().orEmpty()
        when {
            name.contains("UnrecognizedInputFormat") ->
                return "This link didn't serve a playable video"
            name.contains("UnknownHost") ->
                return "Couldn't reach the site — its address didn't answer"
            name.contains("SocketTimeout") || name.contains("TimeoutException") ->
                return "The site took too long to answer"
            name.contains("NetworkOnMainThread") ->
                return "The app tried to load this the wrong way — an app problem, not the source's"
            name.contains("SSL") || name.contains("Certificate") ->
                return "The secure connection to the site failed"
            name.contains("ConnectException") ->
                return "Couldn't connect to the site"
            name == "IllegalArgumentException" && msg.contains("scheme", ignoreCase = true) ->
                return "The source sent a link the player can't use"
            name == "IllegalStateException" && msg.contains("scheme", ignoreCase = true) ->
                return "The source sent a link the player can't use"
        }
        // HTTP status carried in a message ("HTTP 403", "HTTP
        // error 500" — the host HttpException's message shape,
        // which the plain regex missed until the 1.2.0 photo —
        // "code=403", "Invalid response code: 403" from the media
        // data source).
        val http = Regex("""(?:HTTP(?: error)?|code[:=]?|response code:?)\s*(\d{3})""", RegexOption.IGNORE_CASE)
            .find(msg)?.groupValues?.get(1)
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
