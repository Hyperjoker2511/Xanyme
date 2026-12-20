package com.xanyme.app.data

/**
 * Universal second-domain unlock contract (pure logic,
 * no Android): when stream extraction fails because a
 * SECOND domain — the video/stream host, different from
 * the catalog site the source's own Unlock site door
 * opens — put up its own browser verification, the
 * source's thrown error message carries the exact marker
 * `XANYME_UNLOCK_HOST=<host>` plus plain text. `<host>`
 * is the root host only: www stripped, lowercase, never
 * a scheme, path, query, port, userinfo or embed token.
 *
 * The marker is UNTRUSTED source input: it aims a
 * WebView at a host, so validation is strict and
 * canonical-form only. A non-canonical value (uppercase,
 * www-prefixed, a URL, an IP, localhost or a private /
 * reserved name) is refused outright, never "fixed" —
 * a source that wants the door emits the canonical host.
 * The app stays generic: no host or source name is
 * hardcoded anywhere in this road; the host the viewer
 * sees comes from the marker alone.
 *
 * A rate limit never gets a door: 429 means stop and
 * wait, and offering an Unlock tap into it would invite
 * hammering. Marker evidence that also carries a real
 * 429 (typed, or an explicit HTTP 429 shape) yields no
 * door and the plain stop wording stands.
 */
object UnlockHostMarker {

    const val MARKER = "XANYME_UNLOCK_HOST="

    /** Reserved / private suffixes that must never be
     *  aimed at the unlock WebView: loopback, LAN and
     *  special-use names are not a video server's public
     *  verification page. */
    private val RESERVED_SUFFIXES = setOf(
        "localhost", "local", "internal", "intranet",
        "lan", "home", "corp", "onion", "invalid",
        "test", "example"
    )

    private val LABEL = Regex("[a-z0-9-]+")

    /**
     * The host itself, only when [raw] already IS the
     * canonical root host the contract requires:
     * lowercase labels separated by dots, at least two
     * labels, no www prefix, no IP, no reserved/private
     * name, nothing else attached. Null otherwise.
     */
    fun validHost(raw: String?): String? {
        val host = raw ?: return null
        if (host.isEmpty() || host.length > 253) return null
        // Canonical form only: uppercase, whitespace, a
        // scheme/path/port/userinfo/query character, an
        // underscore or a trailing dot all refuse here
        // (the label regex below would catch most; the
        // explicit shape keeps the refusal obvious).
        if (host.any { it.isUpperCase() || it.isWhitespace() }) {
            return null
        }
        if (host.startsWith("www.")) return null
        if (host.startsWith(".") || host.endsWith(".")) {
            return null
        }
        val labels = host.split('.')
        if (labels.size < 2) return null
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) {
                return null
            }
            if (!LABEL.matches(label)) return null
            if (label.startsWith("-") || label.endsWith("-")) {
                return null
            }
        }
        val last = labels.last()
        // A real public suffix: at least two characters
        // and carrying a letter. This also refuses every
        // IPv4 address (all-numeric labels) without a
        // separate IP parser.
        if (last.length < 2 || last.none { it.isLetter() }) {
            return null
        }
        if (labels.all { label -> label.all { it.isDigit() } }) {
            return null
        }
        if (host == "localhost" ||
            last in RESERVED_SUFFIXES ||
            host.endsWith(".localhost") ||
            host.endsWith(".home.arpa")
        ) {
            return null
        }
        return host
    }

    /**
     * The first valid marker host in [evidence] (an error
     * message, a cause chain, a dropped-server record),
     * or null when no marker carries a canonical host.
     * The token after the marker is judged whole: a URL,
     * port, path or token glued to the host invalidates
     * that marker instead of being trimmed into shape.
     */
    fun parseHost(evidence: String?): String? {
        if (evidence.isNullOrEmpty()) return null
        var from = 0
        while (true) {
            val at = evidence.indexOf(MARKER, from)
            if (at < 0) return null
            val start = at + MARKER.length
            val token = evidence.substring(start).takeWhile {
                !it.isWhitespace() && it !in ";,)]}\"'<>|"
            }
            validHost(token)?.let { return it }
            from = start
        }
    }

    /** True when [evidence] carries a real rate limit:
     *  a typed rate-limit exception name, or an explicit
     *  bounded HTTP 429 shape. The words "rate limit"
     *  alone never relabel another failure (the host's
     *  standing 429-evidence rule). */
    fun isRateLimitEvidence(evidence: String?): Boolean {
        if (evidence.isNullOrEmpty()) return false
        if (evidence.contains("SourceRateLimitedException") ||
            evidence.contains("TooManyRequests")
        ) {
            return true
        }
        return Regex(
            """\b(?:HTTP(?:\s+error)?|response\s+code)\s*[:=]?\s*429(?!\d)""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(evidence)
    }

    /**
     * The door decision: the host to offer Unlock for, or
     * null for no door. A marker earns a door only when
     * the failure is not a rate limit — [rateLimited] is
     * the caller's typed evidence (the host rate gate),
     * and the text itself is scanned too, so a 429 riding
     * in the same chain suppresses the door either way.
     */
    fun doorHost(
        evidence: String?,
        rateLimited: Boolean = false
    ): String? {
        if (rateLimited || isRateLimitEvidence(evidence)) {
            return null
        }
        return parseHost(evidence)
    }

    /**
     * Evidence text for one failure: class name + message
     * for the whole cause chain AND every suppressed
     * cause (the all-servers-failed shape carries its
     * sibling errors as suppressed, and the marker may
     * ride any of them). Bounded and cycle-safe; names
     * and messages only, never a stack trace.
     */
    fun evidenceOf(t: Throwable): String {
        val parts = mutableListOf<String>()
        val seen = java.util.Collections.newSetFromMap(
            java.util.IdentityHashMap<Throwable, Boolean>()
        )
        fun walk(cur: Throwable?, depth: Int) {
            if (cur == null || depth > 8 || parts.size >= 16) {
                return
            }
            if (!seen.add(cur)) return
            val name = cur::class.simpleName ?: "Error"
            val msg = cur.message?.trim().orEmpty()
            parts += if (msg.isBlank()) name else "$name: $msg"
            cur.suppressed.forEach { walk(it, depth + 1) }
            walk(cur.cause, depth + 1)
        }
        walk(t, 0)
        return parts.joinToString("\n")
    }

    /** The marker is machinery, never viewer words: strip
     *  it (and the gap it leaves) from any plain sentence
     *  built out of a source's message. The host itself
     *  is named by the door label, not by raw text. */
    fun stripMarker(text: String): String {
        if (!text.contains(MARKER)) return text
        return text.replace(Regex("""\s*XANYME_UNLOCK_HOST=\S+"""), "")
            .replace(Regex("""XANYME_UNLOCK_HOST=\S+\s*"""), "")
            .trim()
    }

    /** The one plain door label, host from the marker. */
    fun doorLabel(host: String): String =
        "Unlock video server ($host)"

    /**
     * Retry-same-source decision after an unlock finishes:
     * retry automatically ONCE, only when the finished
     * unlock is exactly the door that was offered (same
     * source, same video-server host) and this completion
     * has not already been handled. A catalog Unlock site
     * completion (no video-server host), another source's
     * unlock, or a replayed nonce never retries playback;
     * a fresh marker failure after the retry records a
     * fresh door for the viewer to tap — the panel is
     * never reopened by itself.
     */
    fun shouldRetrySameSource(
        doorSourceId: Long,
        doorHost: String,
        doneSourceId: Long,
        doneVideoServerHost: String?,
        doneNonce: Long,
        handledNonce: Long
    ): Boolean =
        doneNonce != handledNonce &&
            doneSourceId == doorSourceId &&
            doneVideoServerHost != null &&
            doneVideoServerHost == doorHost
}
