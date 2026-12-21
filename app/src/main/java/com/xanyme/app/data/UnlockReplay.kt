package com.xanyme.app.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * True-pass replay (1.22.55 Patch 4, Phase B): the
 * Unlock panel used to auto-pass on page-finished +
 * fresh clearance / exact-page-clean / session-key
 * signals alone. Those can all be true while the app's
 * own HTTP road still gets the check (clearance bound
 * to the WebView fingerprint, a session that lives only
 * in page storage, a gateway that lets the browser
 * through and not OkHttp) — the retry then failed
 * exactly as before, a false pass.
 *
 * The proof now: replay the EXACT failing request
 * (the exact challenged catalog page, the exact embed
 * page, the exact episode page — never a homepage
 * substitute when an exact page is known) through
 * OkHttp with the cookies captured from the WebView
 * and the exact User-Agent the WebView earned them
 * under. Only a non-challenge response passes.
 * Page-finished and challenge-text-gone are NOT a
 * pass; challenge text PRESENT in the replay body is
 * a fail. The session-key probe stays as an additional
 * signal beside the replay, never the sole pass.
 *
 * Honest limits, named: a signed/single-use exact URL
 * is never replayed (replaying could burn the link) —
 * that road falls back to the older signals and the
 * panel says the check is confirming, not replay-
 * proved. A 429 replay is rate limiting: replaying
 * stops at once, it never passes, and it is never an
 * Unlock success. When no exact page is known (the
 * homepage road), the opened page is replayed but a
 * clean homepage alone proves nothing — fresh
 * clearance or an earned session must stand beside it
 * (UnlockGate judges that matrix).
 *
 * Pure logic only: URL/cookie/header shapes and the
 * response verdict. The network call itself lives in
 * SourceWebUnlock.replayExactRequest. Cookie values
 * pass through mergeCookieHeaders into the request
 * header only — never stored, logged or shown.
 */
object UnlockReplay {

    enum class Verdict {
        /** Exact request answered clean: true pass. */
        PASSED,

        /** The check is still standing on the app road. */
        CHALLENGE,

        /** 429: stop replaying, never a pass. */
        RATE_LIMITED,

        /** Anything else (error page, login bounce,
         *  homepage bounce, network failure): no pass,
         *  bounded retry may try again later. */
        FAILED
    }

    /**
     * What to replay for one Unlock session.
     * [url] is the exact failing page when one is
     * known, else the page the panel opened.
     * [exact] is true only for a known failing page
     * (a homepage replay alone proves nothing).
     * [required] is false only when replaying could
     * burn a signed/single-use link — the gate then
     * falls back to the older signals, honestly.
     */
    data class Plan(
        val url: String,
        val exact: Boolean,
        val required: Boolean
    ) {
        override fun toString(): String =
            "Plan(exact=$exact, required=$required, " +
                "url=<hidden>)"
    }

    fun plan(
        exactTargetUrl: String?,
        openedUrl: String,
        sessionDoor: Boolean,
        looksSigned: (String) -> Boolean
    ): Plan {
        val exact = exactTargetUrl
            ?.takeIf { it.isNotBlank() }
        if (exact != null) {
            return Plan(
                url = exact,
                exact = true,
                required = !looksSigned(exact)
            )
        }
        // Session door opened on the episode page
        // itself (requestVideoServer session road):
        // that page IS the exact stuck page, even
        // though exactTargetUrl is nulled there (the
        // page loading clean proves nothing without
        // the session — the gate requires both).
        // A session door opened on the site root
        // (Open/Unlock new site) is the homepage
        // road: replayed, never sufficient alone.
        val openedExact = sessionDoor &&
            UnlockHostMarker.isExactTargetUrl(openedUrl)
        return Plan(
            url = openedUrl,
            exact = openedExact,
            required = !looksSigned(openedUrl)
        )
    }

    /**
     * Judge one replay response. Pass needs ALL of:
     * a 2xx status, no cf-mitigated challenge header,
     * the final hop still on the target host (or its
     * www/bare twin), no bounce to the homepage when
     * the target was an exact page, and no challenge
     * markers in the bounded body snippet. 429 is its
     * own verdict so the caller stops replaying.
     * A 401/403/5xx error page never passes however
     * clean it looks; a 404 exact page is gone, not
     * unlocked.
     */
    fun judge(
        targetUrl: String,
        finalUrl: String?,
        statusCode: Int?,
        cfMitigated: String?,
        bodySnippet: String?
    ): Verdict {
        if (statusCode == 429) return Verdict.RATE_LIMITED
        if (cfMitigated?.contains(
                "challenge", ignoreCase = true
            ) == true
        ) {
            return Verdict.CHALLENGE
        }
        if (statusCode == null ||
            statusCode !in 200..299
        ) {
            return if (statusCode == 401 ||
                statusCode == 403
            ) {
                Verdict.CHALLENGE
            } else {
                Verdict.FAILED
            }
        }
        val target = targetUrl.toHttpUrlOrNull()
            ?: return Verdict.FAILED
        val final = finalUrl?.toHttpUrlOrNull()
            ?: return Verdict.FAILED
        if (target.host.removePrefix("www.") !=
            final.host.removePrefix("www.")
        ) {
            // Bounced to another host (login gateway,
            // parked domain): the exact page did not
            // answer, whatever the status says.
            return Verdict.FAILED
        }
        val targetIsExact =
            UnlockHostMarker.isExactTargetUrl(targetUrl)
        if (targetIsExact &&
            final.encodedPath in setOf("", "/") &&
            target.encodedPath !in setOf("", "/")
        ) {
            // Exact page bounced to the homepage: the
            // classic soft refusal. Not a pass.
            return Verdict.FAILED
        }
        if (hasChallengeMarkers(bodySnippet)) {
            return Verdict.CHALLENGE
        }
        return Verdict.PASSED
    }

    /** Challenge markers in a bounded body snippet.
     *  Presence fails the replay; absence alone never
     *  passes it (status/host/path above decide). */
    fun hasChallengeMarkers(bodySnippet: String?): Boolean {
        val body = bodySnippet?.lowercase() ?: return false
        return body.contains("/cdn-cgi/challenge") ||
            body.contains("__cf_chl") ||
            body.contains("just a moment") ||
            body.contains("checking your browser") ||
            body.contains("verify you are human") ||
            body.contains("attention required") ||
            body.contains("/.well-known/ddos-guard") ||
            body.contains("ddos-guard")
    }

    /**
     * Merge cookie headers for the replay request:
     * later headers win per cookie name (the WebView's
     * freshly captured cookies are passed last, over
     * whatever the jar held). Values ride into the
     * request header only.
     */
    fun mergeCookieHeaders(
        headers: List<String?>
    ): String? {
        val byName = LinkedHashMap<String, String>()
        for (header in headers) {
            if (header.isNullOrBlank()) continue
            for (part in header.split(';')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val name = part.substring(0, eq).trim()
                val value = part.substring(eq + 1).trim()
                if (name.isEmpty() ||
                    name.any { it.isWhitespace() }
                ) {
                    continue
                }
                byName[name.lowercase()] = "$name=$value"
            }
        }
        return byName.values.joinToString("; ")
            .ifBlank { null }
    }

    /**
     * UA-lockstep key: the captured WebView UA is
     * replayed in OkHttp for that host, www/bare
     * twins sharing one entry. Null for a host that
     * can never hold a lockstep entry.
     */
    fun userAgentHostKey(host: String?): String? {
        val h = host?.trim()?.lowercase()
            ?.removePrefix("www.")
            ?.takeIf { it.isNotBlank() && it.contains('.') }
            ?: return null
        if (UnlockHostMarker.isPrivateOrLoopbackHost(h)) {
            return null
        }
        return h
    }

    /** Bounded replay budget: a handful of attempts
     *  with a cooldown, never a hammer. A 429 ends
     *  replaying for the session outright. */
    const val MAX_ATTEMPTS = 5
    const val COOLDOWN_MS = 10_000L

    fun mayReplay(
        attempts: Int,
        lastAttemptMs: Long,
        nowMs: Long,
        rateLimited: Boolean
    ): Boolean =
        !rateLimited &&
            attempts < MAX_ATTEMPTS &&
            (attempts == 0 ||
                nowMs - lastAttemptMs >= COOLDOWN_MS)
}
