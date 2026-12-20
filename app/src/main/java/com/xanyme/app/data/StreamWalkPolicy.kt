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
    //   + one later candidate 11s = 31.5s < 32s walk
    //   (1.22.46: later raised 8s -> 11s so a source
    //   extraction bounded at 9.5s fits a later /
    //   manual-pick leg, not only the first)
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
    const val LATER_CANDIDATE_MS = 11_000L
    const val CLEARANCE_FAST_BAIL_MS = 9_000L
    const val RESOLVE_SHARE_MS = 5_000L
    const val WALK_EXTENDED_MS = 32_000L
    const val WALK_BACKGROUND_MS = 24_000L
    const val BRIDGE_MANUAL_MS = 35_000L
    const val BRIDGE_BACKGROUND_MS = 27_000L
    const val PLAYER_VIDEO_ATTEMPT_MS = 36_000L
    const val REMAINING_HOSTER_MS = 12_500L
    // 1.22.45 nested budgets, 1.22.46 reserve shape:
    // post-processing (track recovery / strip / auto
    // expansion) lives INSIDE the candidate budget,
    // but the reserve is left ONLY when post-
    // processing will actually run (Quality-drain
    // auto expansion, or carried videos already
    // showing a missing/separate track leg). A lazy
    // walk extraction (AnimePahe shape: one HLS, no
    // separate legs stated) gets the whole candidate
    // leg; post-processing then uses whatever
    // remains under its shared deadline and skips
    // when spent — playback never waits for it.
    // Extraction legs vs a 9.5s source bound:
    //   first 12.5 (lazy) / 11.0 (reserve) >= 9.5
    //   later 11.0 (lazy) /  9.5 (reserve) >= 9.5
    //   drain 12.5-1.5 = 11.0 >= 9.5 (cold manual
    //   Dub pick fits; warm cache ~3s fits easily;
    //   a drain-total-truncated budget fails plain
    //   and bounded inside the source deadline)
    const val POST_PROCESS_RESERVE_MS = 1_500L

    /** Extraction leg inside a candidate budget:
     *  the reserve is subtracted only when post-
     *  processing will run (see above). */
    fun extractionLegMs(
        candidateBudgetMs: Long,
        postProcessWillRun: Boolean
    ): Long = (candidateBudgetMs -
        if (postProcessWillRun) {
            POST_PROCESS_RESERVE_MS
        } else {
            0L
        }).coerceAtLeast(1_000L)

    /** Nested remaining (1.22.46): a sequential leg
     *  gets the cap or what the TOTAL deadline still
     *  holds AT ITS START — never the remaining
     *  computed before an earlier leg ran. */
    fun nestedLegMs(
        capMs: Long, totalMs: Long, elapsedMs: Long
    ): Long = minOf(capMs, totalMs - elapsedMs)
        .coerceAtLeast(0L)
    // Quality drain total bound (was 12.5s x pending,
    // unbounded, running on after the panel closed).
    const val DRAIN_TOTAL_MS = 30_000L
    const val DRAIN_MAX_HOSTERS = 6
    // Whole-resolve deadline across sources (title
    // match + videos per source used to stack with no
    // total cap): manual / background.
    const val RESOLVE_TOTAL_MANUAL_MS = 90_000L
    const val RESOLVE_TOTAL_BACKGROUND_MS = 60_000L
    const val TITLE_MATCH_MS = 20_000L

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

    /** Stated type of one hoster (1.22.46): the
     *  hoster NAME's stated type wins; carried video
     *  titles only speak when the name states none,
     *  and titles stating BOTH sides read unstated
     *  (mixed) instead of whichever word a joined
     *  string happened to match first — the old
     *  hoster+all-titles join read a mixed Dub/Soft
     *  hoster as Dub (dub checked before soft) and
     *  the walk then skipped its Soft sibling. */
    fun statedTypeOf(
        hosterName: String,
        videoTitles: List<String> = emptyList()
    ): String {
        val fromName = statedType(hosterName)
        if (fromName.isNotBlank()) return fromName
        val types = videoTitles.map { statedType(it) }
            .filter { it.isNotBlank() }
        if (types.isEmpty()) return ""
        val sides = types.map { sideOf(it) }.toSet()
        return if (sides.size > 1) "" else types.first()
    }

    private val FAMILY_DROP = setOf(
        "hard", "soft", "sub", "subs", "subbed", "dub",
        "dubbed", "hsub", "server", "source", "stream",
        "video", "player", "watch", "episode", "auto",
        "default", "quality", "english", "hindi", "telugu",
        "tamil", "malayalam", "kannada", "bengali",
        "marathi", "punjabi", "urdu", "gujarati",
        "japanese", "korean", "chinese", "spanish",
        "portuguese", "french", "german", "arabic",
        // 1.22.45: quality / mirror / generic words are
        // not a server family — FHD/HD/SD, Server 1/2 and
        // mirror names split one road into many groups.
        "fhd", "hd", "sd", "uhd", "4k", "2k", "mirror",
        "mirrors", "backup", "alt", "alternate", "main",
        "primary", "secondary", "cdn", "embed", "multi",
        "all", "best", "fast", "vip", "premium", "free",
        "link", "links", "host", "hoster", "online",
        "eng", "hin", "jpn", "kor", "chi", "spa", "por",
        "fra", "deu", "ara", "tel", "tam", "mal", "kan",
        "ben", "mar", "pan", "urd", "guj"
    )

    /** Server-family tokens of a hoster name: what is
     *  left after type, language and quality words go. */
    fun serverFamily(hosterName: String): String =
        hosterName.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
            // "server1" / "yameii2" / "mirror3": the
            // trailing number is a copy index, not a
            // different road.
            .map { it.trimEnd { c -> c.isDigit() } }
            .filter { it.isNotBlank() }
            .filter { it !in FAMILY_DROP }
            .filter { !Regex("""\d{3,4}p?""").matches(it) }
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
        val root = hostRoot(host)
        return when {
            root.isNotBlank() && family.isNotBlank() ->
                "$root|$family"
            // Generic name (family empty: "Server 1",
            // "1080p", "FHD"): the site host alone used
            // to group EVERY generic server, so one
            // domain failure skipped a working sibling.
            // Generic servers key by their own stated
            // name — distinct names may try (one extra
            // bounded attempt), identical names group.
            root.isNotBlank() ->
                "$root|generic:" + genericKey(hosterName)
            family.isNotBlank() -> "src$sourceId|$family"
            else -> "src$sourceId|${hosterName.lowercase().trim()}"
        }
    }

    /** Generic-name key (1.22.46): quality words are
     *  not a different server ("Server 1 FHD" ==
     *  "Server 1 HD"), and mirror/backup copy indexes
     *  are one road ("Mirror 1" == "Mirror 2" ==
     *  "Mirror1"). Server 1 vs Server 2 stay distinct
     *  — numbered servers may be different roads. */
    fun genericKey(hosterName: String): String {
        val quality = setOf(
            "fhd", "hd", "sd", "uhd", "4k", "2k"
        )
        var tokens = hosterName.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
            .filter { it !in quality }
            .filter { !Regex("""\d{3,4}p?""").matches(it) }
        // "mirror1" one-token copy index.
        tokens = tokens.map { token ->
            val base = token.trimEnd { it.isDigit() }
            if (base in setOf("mirror", "backup", "alt") &&
                base != token
            ) base else token
        }
        // "mirror 1" / "backup 2": drop the copy index
        // after a mirror-class word only.
        val out = mutableListOf<String>()
        for ((i, token) in tokens.withIndex()) {
            val prev = tokens.getOrNull(i - 1)
            if (token.all { it.isDigit() } &&
                prev in setOf("mirror", "backup", "alt")
            ) {
                continue
            }
            out += token
        }
        return out.joinToString("-")
            .ifBlank { hosterName.lowercase().trim() }
    }

    /** Registrable-ish host root: cdn./embed./www.
     *  subdomains of one site are one road, not many
     *  groups. Last two labels (three for co.uk-style
     *  second levels). Honest limit: two different
     *  services under one root with one family name
     *  still group — the sibling stays pending/manual. */
    fun hostRoot(host: String): String {
        if (host.isBlank()) return ""
        val labels = host.split('.').filter { it.isNotBlank() }
        if (labels.size <= 2) return host
        val secondLevel = setOf(
            "co", "com", "org", "net", "ac", "gov", "edu"
        )
        return if (labels[labels.size - 2] in secondLevel &&
            labels.last().length == 2
        ) {
            labels.takeLast(3).joinToString(".")
        } else {
            labels.takeLast(2).joinToString(".")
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
        // Domain evidence FIRST (1.22.45): a challenge /
        // 429 / timeout page whose body also says
        // "not found" is a domain failure — item words
        // inside it must not stack sibling tries.
        if (httpCode == 429 || httpCode == 403 ||
            httpCode == 419 ||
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
            msg.contains("too many requests") ||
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
        // Item evidence: a plain 404 on one quality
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
        // Unknown: DOMAIN (fail-fast, documented above).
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
     * side after ordering); hosters stating the OTHER
     * SIDE are never auto-tried — the walk does not cross
     * Sub/Dub silently. Hard<->Soft is the SAME side
     * (1.22.46: exact-type compare blocked a Soft
     * sibling behind a failed Hard primary, against
     * the [sideOf] contract). They stay pending,
     * selectable in Quality. Unstated hosters always
     * may try (the source stated no type to cross).
     */
    class WalkGate(primaryType: String) {
        val primaryType: String = primaryType
        private val failedDomains = mutableSetOf<String>()

        fun decide(domainKey: String, statedType: String): Decision =
            when {
                domainKey in failedDomains -> Decision.SKIP_DOMAIN
                sideOf(primaryType).isNotBlank() &&
                    sideOf(statedType).isNotBlank() &&
                    sideOf(statedType) !=
                    sideOf(primaryType) ->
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
            "Rate-limited — the app is waiting about $waitSeconds seconds…"
        } else {
            "Rate-limited — the app is waiting before trying again…"
        }

    /** Sub side (hard/soft/generic sub) vs Dub side.
     *  Crossing means sub<->dub, never hard<->soft. */
    fun sideOf(type: String): String = when (type) {
        "dub" -> "dub"
        "hard", "soft" -> "sub"
        else -> ""
    }

    /** Auto failover type gate (1.22.45): a source whose
     *  videos ALL state the other side is skipped in
     *  auto failover; unstated or same-side videos may
     *  serve. A manual pick never consults this. */
    fun failoverTypeAllowed(
        preferredType: String?,
        statedTypes: List<String>
    ): Boolean {
        val want = sideOf(preferredType.orEmpty())
        if (want.isBlank()) return true
        if (statedTypes.isEmpty()) return true
        return statedTypes.any {
            val side = sideOf(it)
            side.isBlank() || side == want
        }
    }

    enum class DrainDecision {
        TRY, RETAIN_FAILED_DOMAIN, STOP_BUDGET, STOP_COUNT
    }

    /** Quality-drain gate: total time + count bound,
     *  failed-domain siblings are RETAINED pending
     *  (never popped permanently), same-side servers
     *  drain before other-side ones (order applied by
     *  the caller while the panel is open — Quality is
     *  the viewer's manual pick surface, so other-side
     *  rows still arrive there for a hand pick; no
     *  auto road plays them). */
    fun drainDecision(
        domainKey: String,
        failedDomains: Set<String>,
        elapsedMs: Long,
        extracted: Int
    ): DrainDecision = when {
        elapsedMs >= DRAIN_TOTAL_MS ->
            DrainDecision.STOP_BUDGET
        extracted >= DRAIN_MAX_HOSTERS ->
            DrainDecision.STOP_COUNT
        domainKey in failedDomains ->
            DrainDecision.RETAIN_FAILED_DOMAIN
        else -> DrainDecision.TRY
    }

    /** Late-result guard for abandoned blocking calls:
     *  a result is accepted only while its generation
     *  is still the live one. Timeout / panel close /
     *  a newer attempt invalidates it, so a late answer
     *  can never resurrect or double-play. */
    class GenerationGuard {
        private val live = java.util.concurrent.atomic
            .AtomicLong(0L)
        fun begin(): Long = live.incrementAndGet()
        fun invalidate() { live.incrementAndGet() }
        fun accept(generation: Long): Boolean =
            generation != 0L && generation == live.get()
    }

    /** Breaker persistence shape (pure): one line per
     *  source+road, "id|road|untilMs|strikes|lastMs".
     *  The 4-field 1.22.45 shape still decodes
     *  (lastMs = until). Expired lines with no
     *  strikes decode to nothing; strikes decay
     *  (below) instead of living forever. */
    fun encodeBreaker(
        sourceId: Long, road: String,
        untilMs: Long, strikes: Int,
        lastStrikeAtMs: Long = 0L
    ): String =
        "$sourceId|$road|$untilMs|$strikes|$lastStrikeAtMs"

    fun decodeBreaker(
        line: String, nowMs: Long
    ): List<Any>? {
        val parts = line.split('|')
        if (parts.size !in 4..5) return null
        val id = parts[0].toLongOrNull() ?: return null
        val until = parts[2].toLongOrNull() ?: return null
        val strikes = parts[3].toIntOrNull() ?: return null
        val lastMs = if (parts.size == 5) {
            parts[4].toLongOrNull() ?: return null
        } else {
            until
        }
        if (until <= nowMs && strikes <= 0) return null
        return listOf(id, parts[1], until, strikes, lastMs)
    }

    /** Strike decay (1.22.46): a strike older than
     *  24h no longer escalates the next cooldown —
     *  yesterday's 429s are not today's hammering.
     *  Success still clears at once. */
    const val BREAKER_STRIKE_DECAY_MS = 24 * 60 * 60_000L

    fun decayedStrikes(
        strikes: Int, lastStrikeAtMs: Long, nowMs: Long
    ): Int = if (
        lastStrikeAtMs > 0L &&
        nowMs - lastStrikeAtMs > BREAKER_STRIKE_DECAY_MS
    ) {
        0
    } else {
        strikes
    }

    /** Single-strike dedupe (1.22.46): the SAME
     *  throwable object on the same road inside the
     *  window is one real 429 seen twice (walk note
     *  + gate classify), never two strikes and never
     *  a cooldown extension. Identity is object
     *  identity, not a hash code two different
     *  failures could share. */
    const val BREAKER_DEDUPE_WINDOW_MS = 120_000L

    fun isDuplicateStrike(
        sameThrowable: Boolean, sameRoad: Boolean,
        elapsedMs: Long
    ): Boolean = sameThrowable && sameRoad &&
        elapsedMs in 0 until BREAKER_DEDUPE_WINDOW_MS

    /** Keyed resolve epochs (1.22.46): every resolve
     *  for a source+episode begins a new epoch;
     *  abandonment invalidates it. Side-effects
     *  (pending store, stream health, breaker
     *  strike/clear, parked answers) apply ONLY
     *  while their epoch is still live, so an
     *  abandoned blocking child finishing late can
     *  never overwrite a newer resolve or clear /
     *  strike the breaker after the fact. */
    class KeyedEpochs {
        private val epochs =
            java.util.concurrent.ConcurrentHashMap<
                String,
                java.util.concurrent.atomic.AtomicLong>()
        private fun slot(key: String) =
            epochs.computeIfAbsent(key) {
                java.util.concurrent.atomic.AtomicLong(0L)
            }
        fun begin(key: String): Long =
            slot(key).incrementAndGet()
        fun invalidate(key: String) {
            slot(key).incrementAndGet()
        }
        fun current(key: String): Long =
            epochs[key]?.get() ?: 0L
        fun accept(key: String, epoch: Long): Boolean =
            epoch != 0L && epoch == current(key)
    }

    /** Abandoned-call cap (1.22.46): admission is
     *  one atomic decision counting in-flight AND
     *  abandoned-lingering calls together — the old
     *  check-then-abandon count let concurrent starts
     *  all pass and all linger past the cap. At most
     *  [maxAbandoned] lingering abandoned calls are
     *  tolerated before new work is plainly refused,
     *  and in-flight + abandoned never exceeds
     *  [maxTotal]. */
    class AbandonCap(
        private val maxAbandoned: Int = 2,
        private val maxTotal: Int = 4
    ) {
        private var inFlight = 0
        private var abandoned = 0
        @Synchronized
        fun tryReserve(): Boolean {
            if (abandoned >= maxAbandoned) return false
            if (inFlight + abandoned >= maxTotal) {
                return false
            }
            inFlight++
            return true
        }
        @Synchronized
        fun onAbandon() {
            if (inFlight > 0) inFlight--
            abandoned++
        }
        @Synchronized
        fun onComplete(wasAbandoned: Boolean) {
            if (wasAbandoned) {
                if (abandoned > 0) abandoned--
            } else if (inFlight > 0) {
                inFlight--
            }
        }
        @Synchronized
        fun counts(): Pair<Int, Int> = inFlight to abandoned
    }

    /** Pending-server queue (1.22.46): a server taken
     *  for extraction that never got extracted
     *  (drain cancelled / breaker threw before the
     *  outcome) is RESTORED, never lost; a server
     *  with an outcome (extracted or dropped for
     *  cause) is consumed and never restored. */
    class PendingQueue<T>(items: List<T>) {
        private val queue = items.toMutableList()
        @Synchronized
        fun pop(): T? =
            if (queue.isEmpty()) null else queue.removeAt(0)
        @Synchronized
        fun remove(item: T): Boolean = queue.remove(item)
        @Synchronized
        fun restoreFront(item: T) {
            if (item !in queue) queue.add(0, item)
        }
        @Synchronized
        fun snapshot(): List<T> = queue.toList()
        @Synchronized
        fun isEmpty(): Boolean = queue.isEmpty()
    }

    /** Honest rate-limit words: our wait is named as
     *  ours; only a site-stated wait is the site's. */
    fun rateLimitedWords(
        waitSeconds: Long?,
        statedBySite: Boolean
    ): String = when {
        waitSeconds != null && waitSeconds > 0 &&
            statedBySite ->
            "The site is rate-limiting the app " +
                "(HTTP 429) — it asked to wait about " +
                "$waitSeconds seconds"
        waitSeconds != null && waitSeconds > 0 ->
            "The site rate-limited the app (HTTP 429) " +
                "— the app is waiting about " +
                "$waitSeconds seconds before trying again"
        else ->
            "The site is rate-limiting the app " +
                "(HTTP 429) — try again in a little while"
    }
}
