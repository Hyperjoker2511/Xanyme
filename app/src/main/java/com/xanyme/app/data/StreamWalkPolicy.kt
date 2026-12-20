package com.xanyme.app.data

/**
 * App-host stream walk policy (1.22.44 architecture update).
 *
 * Pure logic, no Android: domain grouping, failure class,
 * Sub/Dub non-crossing and the budget arithmetic live here
 * so fixture tests can drive them without a device.
 *
 * Domain identity — honest limits. The extension API's
 * Hoster model carries NO domain key (hosterUrl, hosterName,
 * videoList, internalData, lazy only), and installed
 * extensions do not send one, so the host groups by the
 * evidence it actually has:
 *   1. the host of hosterUrl (or of a carried video URL),
 *      www. stripped;
 *   2. plus the server-family tokens left in hosterName
 *      after type / language / quality words are removed
 *      ("Soft sub · 1080p · Yameii" and "Dub · English ·
 *      720p · Yameii" both read family "yameii").
 * AnimePahe's qualities therefore share one group
 * (animepahe.pw|yameii — every quality extracts through
 * the same road), while a source whose servers are named
 * differently (Vid / Bird) keeps separate groups even on
 * one site domain. Limit: two truly different embed
 * domains hidden behind one identical server name would
 * group together and a domain failure would skip a
 * sibling that might have worked; that sibling stays
 * pending for Quality/manual pick, it is never deleted.
 * The reverse (one domain, many names) can under-group;
 * the walk then pays at most one extra bounded attempt.
 */
object StreamWalkPolicy {

    // ---- Budgets that fit inside each other (1.22.44) ----
    // No inversion: every inner deadline is shorter than
    // the budget that contains it, and the sum of the
    // parts the viewer can wait through fits the walk.
    //   hoster list 8s + first candidate 12.5s
    //   + one later candidate 8s = 28.5s < 32s walk
    //   < 35s bridge bound < 36s player attempt.
    // A source-side clearance (WebView security check)
    // the host cannot see inside gets a fast bail: the
    // host cancels the extraction attempt at the first-
    // candidate budget, and past [CLEARANCE_FAST_BAIL_MS]
    // the stage line says the site may be verifying
    // security instead of sitting on silent Loading.
    // 12.5s is the host's extraction deadline for the
    // first candidate — shorter than every outer bound,
    // so a 30s source clearance can no longer invert
    // against a 15s host budget and look like a hang.
    const val HOSTER_LIST_MS = 8_000L
    const val FIRST_CANDIDATE_MS = 12_500L
    const val LATER_CANDIDATE_MS = 8_000L
    const val CLEARANCE_FAST_BAIL_MS = 9_000L
    const val RESOLVE_SHARE_MS = 5_000L
    const val WALK_EXTENDED_MS = 32_000L
    const val WALK_BACKGROUND_MS = 24_000L
    const val BRIDGE_MANUAL_MS = 35_000L
    const val BRIDGE_BACKGROUND_MS = 27_000L
    const val PLAYER_VIDEO_ATTEMPT_MS = 36_000L
    const val REMAINING_HOSTER_MS = 12_500L

    /** Stated stream type of a server/video name, or ""
     *  when the name states none. Ordering + non-crossing
     *  only; the player's parse stays display truth. */
    fun statedType(text: String): String {
        val lower = text.lowercase()
        return when {
            Regex("""\b(h-?sub|hard\s?-?sub)""")
                .containsMatchIn(lower) -> "hard"
            Regex("""\bdub(bed)?\b""")
                .containsMatchIn(lower) -> "dub"
            Regex("""\b(soft\s?-?sub|sub(bed|s)?)\b""")
                .containsMatchIn(lower) -> "soft"
            else -> ""
        }
    }

    private val FAMILY_DROP = setOf(
        "hard", "soft", "sub", "subs", "subbed", "dub",
        "dubbed", "hsub", "server", "source", "stream",
        "video", "player", "watch", "episode", "auto",
        "default", "quality", "english", "hindi", "telugu",
        "tamil", "malayalam", "kannada", "bengali",
        "marathi", "punjabi", "urdu", "gujarati",
        "japanese", "korean", "chinese", "spanish",
        "portuguese", "french", "german", "arabic"
    )

    /** Server-family tokens of a hoster name: what is
     *  left after type, language and quality words go. */
    fun serverFamily(hosterName: String): String =
        hosterName.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
            .filter { it !in FAMILY_DROP }
            .filter { !Regex("""\d{3,4}p?""").matches(it) }
            .filter { it !in setOf("360", "480", "720", "1080", "2160") }
            .joinToString("-")

    /** Host of a URL as grouping evidence, or "" when the
     *  URL carries none (blank, relative, placeholder). */
    fun urlHost(url: String): String {
        val v = url.trim()
        if (!v.contains("://")) return ""
        val host = v.substringAfter("://")
            .substringBefore('/').substringBefore('?')
            .substringAfter('@').substringBefore(':')
            .lowercase().removePrefix("www.")
        return if (host.contains('.')) host else ""
    }

    /**
     * The domain group one hoster belongs to. Same group
     * = same extraction road as far as host-side evidence
     * can tell; a domain failure in the group skips the
     * rest of the group at once.
     */
    fun domainKey(
        sourceId: Long,
        hosterName: String,
        hosterUrl: String,
        carriedVideoUrls: List<String> = emptyList()
    ): String {
        val host = urlHost(hosterUrl)
            .ifBlank {
                carriedVideoUrls.firstNotNullOfOrNull {
                    urlHost(it).takeIf { h -> h.isNotBlank() }
                }.orEmpty()
            }
        val family = serverFamily(hosterName)
        return when {
            host.isNotBlank() && family.isNotBlank() ->
                "$host|$family"
            host.isNotBlank() -> host
            family.isNotBlank() -> "src$sourceId|$family"
            else -> "src$sourceId|${hosterName.lowercase().trim()}"
        }
    }

    enum class FailureKind { DOMAIN, ITEM }

    /**
     * Domain failure (the road itself is down: timeout,
     * challenge, rate-limit, connect/DNS/TLS, 5xx, stale
     * session 419) vs item failure (this one item is
     * gone/empty: 404/410, no videos, resolve gave
     * nothing). Only an item failure may try a sibling
     * quality. Anything unrecognised reads DOMAIN: the
     * spec's fail-fast shape — an unknown extraction
     * error on the same road is not evidence the next
     * quality on that road will answer, and stacking
     * bounded timeouts is the defect being removed.
     */
    fun classifyFailure(
        errorName: String,
        message: String,
        httpCode: Int?
    ): FailureKind {
        val name = errorName.lowercase()
        val msg = message.lowercase()
        // Item evidence first: a plain 404 on one quality
        // must not poison its siblings.
        if (httpCode == 404 || httpCode == 410) {
            return FailureKind.ITEM
        }
        if (msg.contains("no videos") ||
            msg.contains("no playable") ||
            msg.contains("gave no servers") ||
            msg.contains("resolvevideo returned nothing") ||
            msg.contains("resolved to a blank") ||
            msg.contains("could not resolve") ||
            msg.contains("not found") ||
            msg.contains("no stream")
        ) {
            return FailureKind.ITEM
        }
        // Domain evidence.
        if (httpCode == 429 || httpCode == 403 ||
            httpCode == 419 || httpCode == 503 ||
            (httpCode != null && httpCode in 500..599)
        ) {
            return FailureKind.DOMAIN
        }
        if (name.contains("timeout") ||
            name.contains("unknownhost") ||
            name.contains("connect") ||
            name.contains("socket") ||
            name.contains("ssl") ||
            name.contains("certificate") ||
            name.contains("ratelimit") ||
            name.contains("toomanyrequests") ||
            name.contains("cloudflare") ||
            msg.contains("timed out") ||
            msg.contains("took too long") ||
            msg.contains("rate-limit") ||
            msg.contains("rate limit") ||
            msg.contains("cloudflare") ||
            msg.contains("cf-mitigated") ||
            msg.contains("challenge") ||
            msg.contains("http 429") ||
            msg.contains("http 403") ||
            msg.contains("http 419") ||
            msg.contains("http 503")
        ) {
            return FailureKind.DOMAIN
        }
        return FailureKind.DOMAIN
    }

    /** Classify a whole error list: one domain failure
     *  anywhere in the outcome poisons the group; only
     *  an all-item outcome lets a sibling quality try. */
    fun classifyOutcome(
        errors: List<Triple<String, String, Int?>>
    ): FailureKind {
        if (errors.isEmpty()) return FailureKind.ITEM
        return if (errors.any {
                classifyFailure(it.first, it.second, it.third) ==
                    FailureKind.DOMAIN
            }
        ) {
            FailureKind.DOMAIN
        } else {
            FailureKind.ITEM
        }
    }

    enum class Decision { TRY, SKIP_DOMAIN, SKIP_OTHER_TYPE }

    /**
     * One walk's gate. [primaryType] is the stated type
     * of the first ordered hoster (the viewer's preferred
     * side after ordering); hosters stating a DIFFERENT
     * type are never auto-tried — the walk does not cross
     * Sub/Dub silently. They stay pending, selectable in
     * Quality. Unstated hosters always may try (the
     * source stated no type to cross).
     */
    class WalkGate(primaryType: String) {
        val primaryType: String = primaryType
        private val failedDomains = mutableSetOf<String>()

        fun decide(domainKey: String, statedType: String): Decision =
            when {
                domainKey in failedDomains -> Decision.SKIP_DOMAIN
                primaryType.isNotBlank() &&
                    statedType.isNotBlank() &&
                    statedType != primaryType ->
                    Decision.SKIP_OTHER_TYPE
                else -> Decision.TRY
            }

        fun recordFailure(domainKey: String, kind: FailureKind) {
            if (kind == FailureKind.DOMAIN) {
                failedDomains += domainKey
            }
        }

        fun domainFailed(domainKey: String): Boolean =
            domainKey in failedDomains
    }

    /** Stage words while loading — what it is waiting
     *  on, never silent Loading. */
    fun stageFetchingServers(sourceName: String): String =
        "Fetching servers from $sourceName…"

    fun stageResolving(hosterName: String): String =
        "Resolving ${hosterName.ifBlank { "server" }}…"

    fun stageVerifying(hosterName: String): String =
        "Still resolving ${hosterName.ifBlank { "server" }} — " +
            "the site may be verifying security…"

    /**
     * 429 circuit breaker cooldown: the server's stated
     * wait wins (clamped 1..600s); with no stated wait,
     * consecutive rate-limits escalate 60 / 180 / 600s.
     * During cooldown the host makes NO call to that
     * source — walk, failover, Quality drain and
     * background checks all fail fast with a plain wait
     * message instead of hammering (WebView included:
     * no extraction starts, so no clearance is earned).
     */
    fun breakerCooldownSeconds(
        statedWaitSeconds: Long?,
        strikes: Int
    ): Long = when {
        statedWaitSeconds != null ->
            statedWaitSeconds.coerceIn(1L, 600L)
        strikes <= 1 -> 60L
        strikes == 2 -> 180L
        else -> 600L
    }

    fun stageRateLimited(waitSeconds: Long?): String =
        if (waitSeconds != null && waitSeconds > 0) {
            "Rate-limited — waiting about $waitSeconds seconds…"
        } else {
            "Rate-limited — waiting before trying again…"
        }
}
