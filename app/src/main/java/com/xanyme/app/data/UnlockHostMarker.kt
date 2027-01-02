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
 *
 * Host-synthesised door (patch 3, universal): AnimePahe
 * was the sole marker emitter, and its door opened the
 * video host's HOMEPAGE, where no check appears and no
 * clearance is earned — a false-pass road. So when a
 * stream failure carries CHALLENGE evidence (never a
 * 429, a timeout, or a plain HTTP refusal) the door is
 * synthesised from the failed hoster's own embed/file
 * URL: the panel opens that exact failing page, where
 * the check actually stands. The target may carry a
 * token: it lives in memory only, is never shown (the
 * viewer sees the host alone), never logged, and never
 * written to Diagnostics. The marker contract above is
 * still honoured first when a source emits it.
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
        // Challenge gate only (1.23.35): timeout/500
        // never earns Unlock; 401/403/challenge does.
        val ev = evidence.orEmpty()
        val challenge = Regex(
            """\b(401|403)\b|challenge|captcha|cloudflare""",
            RegexOption.IGNORE_CASE).containsMatchIn(ev)
        val transient = Regex(
            """timeout|timed out|\b500\b|\b502\b|\b503\b""",
            RegexOption.IGNORE_CASE).containsMatchIn(ev)
        if (transient && !challenge) return null
        return parseHost(evidence)
    }

    /**
     * Which evidence earns the door, if any (reviewer
     * P1): the failure's own evidence first, else the
     * first dropped server's detail carrying a marker.
     * A rate-limited failure earns NOTHING through
     * either road — the dropped-server fallback must
     * not record the door the 429 just refused, and a
     * drain outcome with a 429 among its errors is
     * judged whole before any door is recorded.
     */
    fun doorEvidence(
        failureEvidence: String?,
        droppedDetails: List<String>,
        rateLimited: Boolean
    ): String? {
        if (rateLimited) return null
        if (failureEvidence != null &&
            doorHost(failureEvidence) != null
        ) {
            return failureEvidence
        }
        return droppedDetails.firstOrNull {
            doorHost(it) != null
        }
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
     *  is named by the door label, not by raw text. The
     *  evidence bracket a source may ride beside it
     *  ("[stage=embed code=403]") is machinery too: left
     *  in, it reached the viewer verbatim and its bare
     *  code=429 shape mislabelled a clearance failure
     *  as a rate limit (reviewer P1). */
    fun stripMarker(text: String): String =
        text.replace(
            Regex(
                """\s*\[[^\]]*(?:stage|code)\s*=[^\]]*]""",
                RegexOption.IGNORE_CASE
            ),
            ""
        ).replace(Regex("""\s*XANYME_UNLOCK_HOST=\S+"""), "")
            .replace(Regex("""XANYME_UNLOCK_HOST=\S+\s*"""), "")
            .trim()

    /**
     * Door identity at adoption (reviewer P1): a door
     * belongs to THIS player only when the episode
     * number matches AND the show identity matches —
     * the AniList media id when both sides carry one,
     * else the source episode URL against a URL this
     * player knows is its own (the session episode, or
     * the serving episode a Quality drain ran on). A
     * door with a media id never lands in a player
     * that cannot name the same show, and a source-only
     * door never lands on episode number alone: that
     * is how another show's / another road's failure
     * used to surface here.
     */
    fun doorBelongs(
        doorMediaId: Int?,
        doorEpisodeUrl: String,
        doorEpisodeNumber: Int,
        mediaId: Int?,
        episodeNumber: Int,
        knownEpisodeUrls: Set<String>
    ): Boolean {
        if (doorEpisodeNumber != episodeNumber) return false
        if (doorMediaId != null && mediaId != null) {
            return doorMediaId == mediaId
        }
        if (doorEpisodeUrl.isBlank()) return false
        return doorEpisodeUrl in knownEpisodeUrls
    }

    /**
     * Never clear an unfailed clearance twice for the
     * same door (reviewer P1): the first tap on a door
     * clears the stale clearance the failure proved
     * dead; cancelling after the check passed and
     * reopening the SAME door (same nonce) must not
     * wipe the clearance just earned — it never failed
     * a retry. A fresh failure records a fresh door
     * nonce, and that door clears again. The catalog
     * Unlock site road (nonce 0) keeps its row-304
     * clear-every-session shape.
     */
    fun shouldClearStaleClearance(
        doorNonce: Long,
        clearedDoorNonces: Set<Long>
    ): Boolean =
        doorNonce == 0L || doorNonce !in clearedDoorNonces

    /** Loopback / LAN / link-local host spellings a
     *  video-server redirect must never aim the unlock
     *  WebView at. Names and literal IPs only — no DNS
     *  is resolved here. */
    fun isPrivateOrLoopbackHost(host: String?): Boolean {
        val h = host?.trim()?.lowercase()
            ?.removeSurrounding("[", "]")
            .orEmpty()
        if (h.isEmpty()) return true
        if (h == "localhost" || h.endsWith(".localhost") ||
            h.endsWith(".local") || h.endsWith(".lan") ||
            h.endsWith(".internal") || h.endsWith(".home.arpa")
        ) {
            return true
        }
        if (h.contains(':')) {
            // IPv4-mapped IPv6 (::ffff:127.0.0.1) is the
            // IPv4 address it carries.
            val mapped = h.removePrefix("::ffff:")
            if (mapped != h && mapped.contains('.')) {
                return isPrivateOrLoopbackHost(mapped)
            }
            // IPv6 literal: loopback, unspecified,
            // link-local fe80::/10, unique-local fc00::/7.
            return h == "::1" || h == "::" ||
                h.startsWith("fe8") || h.startsWith("fe9") ||
                h.startsWith("fea") || h.startsWith("feb") ||
                h.startsWith("fc") || h.startsWith("fd")
        }
        val parts = h.split('.')
        if (parts.size == 4 &&
            parts.all { it.toIntOrNull() in 0..255 }
        ) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            return a == 0 || a == 10 || a == 127 ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 169 && b == 254) ||
                (a == 100 && b in 64..127)
        }
        return false
    }

    /** The marker host and its www twin — the only
     *  hosts whose cookies a video-server unlock
     *  captures, and the only hosts an http hop may
     *  stay on. */
    fun isMarkerHostOrTwin(
        markerHost: String,
        host: String?
    ): Boolean {
        val h = host?.trim()?.lowercase().orEmpty()
        return h == markerHost || h == "www.$markerHost"
    }

    /**
     * Video-server road navigation guard: a redirect
     * to a private/loopback host is refused, and an
     * http downgrade is refused off the marker host
     * (a check may bounce https across its own
     * gateway hosts; it may not drop to plain http
     * on some other host and have those cookies
     * captured as earned clearance).
     */
    fun videoServerNavigationAllowed(
        markerHost: String,
        scheme: String?,
        host: String?
    ): Boolean {
        val s = scheme?.lowercase().orEmpty()
        if (s != "http" && s != "https") return false
        if (isPrivateOrLoopbackHost(host)) return false
        if (s == "http" &&
            !isMarkerHostOrTwin(markerHost, host)
        ) {
            return false
        }
        return true
    }


    // ── Host-synthesised exact-target door ────────────

    /** A synthesised door: the video-server [host] the
     *  viewer sees, and the exact failing embed/file
     *  [targetUrl] the panel opens. [targetUrl] may
     *  carry a token — memory only, never displayed,
     *  logged or persisted; [toString] redacts it. */
    data class SynthesisedDoor(
        val host: String,
        val targetUrl: String
    ) {
        override fun toString(): String =
            "SynthesisedDoor(host=$host, targetUrl=<hidden>)"
    }

    /** Challenge evidence only: the cf-mitigated signal
     *  or explicit challenge/check wording (the same
     *  shapes StreamWalkPolicy judges). The word
     *  "cloudflare" alone, a plain HTTP code, a timeout
     *  or an extraction error prove no check stands on
     *  the embed page, so they earn no synthesised
     *  door — opening the page would be a guess. */
    fun isChallengeEvidence(evidence: String?): Boolean {
        if (evidence.isNullOrEmpty()) return false
        val msg = evidence.lowercase()
        return msg.contains("cf-mitigated") ||
            msg.contains("sourcecloudflarechallenge") ||
            msg.contains("cloudflare check") ||
            msg.contains("security check") ||
            msg.contains("verify you are human") ||
            msg.contains("challenge")
    }

    /** Watch-session gate evidence (1.22.53 Patch 2):
     *  the extension itself says its servers need a
     *  session earned in a WebView on the site (AniChan
     *  SessionException shape: "Open AniChan in WebView
     *  and play an episode there to pass its check").
     *  That failure used to earn NO door at all — the
     *  viewer had to hunt Source Settings and open the
     *  site by hand. Now it earns the exact Unlock door
     *  on the effective domain, retrying the same
     *  episode after. A 429 never earns it, and plain
     *  words like "session" alone in an unrelated error
     *  do not either: the WebView/play-once shape must
     *  be stated. Pure. */
    fun isSessionGateEvidence(evidence: String?): Boolean {
        if (evidence.isNullOrEmpty()) return false
        if (isRateLimitEvidence(evidence)) return false
        val msg = evidence.lowercase()
        val sessionWords = msg.contains("watch session") ||
            msg.contains("sessionexception") ||
            (msg.contains("session") &&
                (msg.contains("webview") ||
                    msg.contains("play an episode") ||
                    msg.contains("play once")))
        val playOnceWords = msg.contains("webview") &&
            (msg.contains("play an episode") ||
                msg.contains("play once") ||
                msg.contains("pass its check"))
        return sessionWords || playOnceWords
    }

    /** Timeout / transport evidence: the page never
     *  answered, so no check was seen standing on it. */
    fun isTimeoutEvidence(evidence: String?): Boolean {
        if (evidence.isNullOrEmpty()) return false
        val msg = evidence.lowercase()
        return msg.contains("timeout") ||
            msg.contains("timed out") ||
            msg.contains("took too long") ||
            msg.contains("unknownhost") ||
            msg.contains("connectexception") ||
            msg.contains("sockettimeout") ||
            msg.contains("sslhandshake") ||
            msg.contains("certificateexception")
    }

    private data class ParsedTarget(
        val scheme: String,
        val host: String,
        val path: String,
        val query: String?
    )

    /** Strict target parse: http(s) only, no userinfo,
     *  no non-default port, a public canonical host
     *  (www stripped; IP / private / loopback /
     *  reserved refused by [validHost]). The fragment
     *  is dropped — it is never sent to a server. The
     *  raw path/query are kept byte-exact: an embed
     *  token must ride unchanged or not at all. */
    private fun parseTarget(raw: String?): ParsedTarget? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        if (text.any { it.isWhitespace() }) return null
        val uri = runCatching { java.net.URI(text) }
            .getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (uri.userInfo != null) return null
        val rawHost = uri.host?.lowercase() ?: return null
        val host = validHost(rawHost.removePrefix("www."))
            ?: return null
        val port = uri.port
        val defaultPort = if (scheme == "https") 443 else 80
        if (port != -1 && port != defaultPort) return null
        val path = uri.rawPath?.takeIf { it.isNotEmpty() }
            ?: "/"
        return ParsedTarget(scheme, host, path, uri.rawQuery)
    }

    private fun buildTarget(
        scheme: String,
        host: String,
        path: String,
        query: String?
    ): String = buildString {
        append(scheme).append("://").append(host).append(path)
        if (!query.isNullOrEmpty()) append('?').append(query)
    }

    /**
     * Synthesise the Unlock-video-server door from the
     * failed hoster's embed/file URL, on challenge
     * evidence ONLY. A 429 (typed or in the text), a
     * timeout, or a plain HTTP refusal earns nothing.
     *
     * [effectiveHost] is the clean hook for the domain /
     * mirror settings (patch 4): when it supplies the
     * source's effective domain, the target host
     * follows it — same exact path/query on the mirror
     * the viewer actually uses. An invalid effective
     * host is ignored, never trusted into the WebView.
     * Plain http is kept only on the target's own host
     * (that is what the hoster stated); an http target
     * whose host would move to a different effective
     * host is refused rather than downgraded across
     * hosts.
     */
    fun synthesisedDoor(
        hosterUrl: String?,
        evidence: String?,
        rateLimited: Boolean = false,
        effectiveHost: String? = null
    ): SynthesisedDoor? {
        if (rateLimited || isRateLimitEvidence(evidence)) {
            return null
        }
        if (!isChallengeEvidence(evidence)) return null
        if (isTimeoutEvidence(evidence)) return null
        val parsed = parseTarget(hosterUrl) ?: return null
        val effective = effectiveHost?.trim()?.lowercase()
            ?.removePrefix("www.")
            ?.let { validHost(it) }
        val host = effective ?: parsed.host
        if (parsed.scheme == "http" && host != parsed.host) {
            return null
        }
        return SynthesisedDoor(
            host = host,
            targetUrl = buildTarget(
                parsed.scheme, host, parsed.path, parsed.query
            )
        )
    }

    /**
     * Validate an exact target for a door whose host is
     * already decided (marker road): the target must
     * sit on that host or its www twin, pass the same
     * strict parse, and keep http on-host only.
     * Returns the sanitised target, or null — the
     * caller then opens the host root as before.
     */
    fun unlockTargetForDoor(
        doorHost: String,
        targetUrl: String?
    ): String? {
        val parsed = parseTarget(targetUrl) ?: return null
        if (!isMarkerHostOrTwin(doorHost, parsed.host)) {
            return null
        }
        return buildTarget(
            parsed.scheme, doorHost, parsed.path, parsed.query
        )
    }

    /** True when [url] is an exact page, not a bare
     *  homepage: a non-root path, or a query riding the
     *  root. Only an exact page can prove a pass by
     *  loading clean — a homepage with no check and no
     *  clearance proves nothing (the false pass). */
    fun isExactTargetUrl(url: String?): Boolean {
        val parsed = parseTarget(url) ?: return false
        return parsed.path != "/" ||
            !parsed.query.isNullOrEmpty()
    }

    /**
     * The catalog Unlock target: the exact failing
     * catalog URL where safe, else the source's home.
     * Safe = strict parse, and the failing host is the
     * home host, its twin, or a sub/parent domain of
     * it (an api. leg of the same site) — never an
     * unrelated host a redirect or a token named.
     * Plain http only on the home host itself.
     */
    fun catalogTarget(
        failingUrl: String?,
        homeUrl: String?
    ): String? {
        val home = parseTarget(homeUrl) ?: return null
        val failing = parseTarget(failingUrl)
            ?: return buildTarget(
                home.scheme, home.host, home.path, home.query
            )
        val sameFamily = failing.host == home.host ||
            failing.host.endsWith("." + home.host) ||
            home.host.endsWith("." + failing.host)
        if (!sameFamily && failing.scheme != "https") {
            return buildTarget(
                home.scheme, home.host, home.path, home.query
            )
        }
        // Cross-family https exact page (Unlock fix):
        // the failing URL was recorded from a real
        // challenged response on the road this source
        // itself called (its API/GraphQL host), so
        // that exact host is where the check stands
        // and where clearance + UA lockstep must be
        // earned — the homepage proves nothing and
        // earns clearance for the wrong host.
        if (failing.scheme == "http" &&
            failing.host != home.host
        ) {
            return buildTarget(
                home.scheme, home.host, home.path, home.query
            )
        }
        return buildTarget(
            failing.scheme, failing.host,
            failing.path, failing.query
        )
    }

    /**
     * Probe verdict for the exact failing URL loaded in
     * the unlock WebView: the check is gone when the
     * exact page itself loaded (same host/twin, same
     * path — a bounce to the homepage is NOT the exact
     * page), it is not a check page, and its main-frame
     * HTTP status (null = no error status reported)
     * is not a refusal. A 429 probe never passes:
     * stop means stop. A plain 401/403/5xx error page
     * is not a pass either, however clean its title.
     */
    fun exactTargetProbePassed(
        targetUrl: String?,
        currentUrl: String?,
        challengePage: Boolean,
        mainFrameHttpStatus: Int?
    ): Boolean {
        if (challengePage) return false
        if (mainFrameHttpStatus != null &&
            (mainFrameHttpStatus == 429 ||
                mainFrameHttpStatus == 401 ||
                mainFrameHttpStatus == 403 ||
                mainFrameHttpStatus >= 500)
        ) {
            return false
        }
        val target = parseTarget(targetUrl) ?: return false
        if (!isExactTargetUrl(targetUrl)) return false
        val current = parseTarget(currentUrl) ?: return false
        if (!isMarkerHostOrTwin(target.host, current.host)) {
            return false
        }
        if (current.path != target.path) return false
        // The query is part of the exact page (embed
        // id/token): landing on the same path with a
        // different or missing query is a different
        // page, not the failing one probing clean.
        return target.query.isNullOrEmpty() ||
            current.query == target.query
    }

    /**
     * The one true-pass rule, both roads: fresh
     * clearance held stable on a non-check page (the
     * UnlockGate road), OR the exact failing URL itself
     * probing clean. A homepage that merely shows no
     * check, with no fresh clearance, is never a pass.
     */
    fun truePass(
        freshClearanceStable: Boolean,
        exactTargetProbePassed: Boolean
    ): Boolean =
        freshClearanceStable || exactTargetProbePassed

    /** Episode page for a watch-session door, on the
     *  EFFECTIVE domain (main/mirror/clone): an absolute
     *  episode URL on the declared site moves host,
     *  path/query kept; a relative episode path joins
     *  the effective base; anything else (off-site
     *  absolute, blank, private) falls back to the
     *  effective base root — never an off-site page.
     *  Returns (host, targetUrl) or null when the
     *  effective base itself is not a public host.
     *  Pure. */
    fun sessionDoorTarget(
        effectiveBase: String?,
        episodeUrl: String?
    ): Pair<String, String>? {
        val base = parseTarget(effectiveBase) ?: return null
        val host = validHost(base.host) ?: return null
        val root = "https://$host/"
        val ep = episodeUrl?.trim().orEmpty()
        if (ep.isEmpty()) return host to root
        if (ep.startsWith("/")) {
            // Relative path on the effective domain.
            val target = parseTarget(root.removeSuffix("/") + ep)
            return host to (target?.let {
                buildTarget("https", host, it.path, it.query)
            } ?: root)
        }
        val parsed = parseTarget(ep) ?: return host to root
        // Absolute episode URL: only its path/query ride
        // onto the effective host (the declared host may
        // be the dead old domain; an off-site host is
        // never opened as-is).
        return host to buildTarget("https", host, parsed.path, parsed.query)
    }

    /** The one plain door label, host from the marker. */
    fun doorLabel(host: String): String =
        "Unlock video server ($host)"

    /** Session-door label: the site itself, not a
     *  video server, needs its watch session earned. */
    fun sessionDoorLabel(sourceName: String): String =
        "Unlock $sourceName site"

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
