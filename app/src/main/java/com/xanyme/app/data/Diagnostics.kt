package com.xanyme.app.data

import kotlinx.coroutines.CancellationException

/**
 * The diagnostics recorder (1.1.9): every source failure — the
 * install check, a title load, a playback attempt — is saved with
 * the source, the stage, a plain-words summary and the FULL error
 * text, and read back on the Diagnostics screen (Settings). This
 * is the owner's "I can't always refer to you" answer: the app
 * keeps the evidence itself.
 *
 * Recording never fails the caller: a diagnostics write that
 * itself errors is dropped quietly (a failure to record a failure
 * must not become a second failure on screen).
 */
object Diagnostics {

    /** Bounded retention (1.22.37; tightened to
     *  recent-only 1.22.55 Patch 2): newest
     *  [MAX_ENTRIES] entries, [MAX_AGE_DAYS] days,
     *  summary truncated to [SUMMARY_MAX] chars, detail
     *  to [DETAIL_MAX] — worst case about 0.45 MB.
     *  The LATEST report is always kept, however old,
     *  so the copyable evidence never auto-vanishes.
     *  Trim runs on every insert and daily at start. */
    const val MAX_ENTRIES = 100
    const val MAX_AGE_DAYS = 14L
    const val SUMMARY_MAX = 300
    const val DETAIL_MAX = 4000

    /** Filter categories (Aperture small borrowing):
     *  plain buckets by stage words. Pure. */
    fun categoryOf(stage: String): String {
        val s = stage.lowercase()
        return when {
            // Server/Quality/switch work is playback,
            // even when the stage words say "source":
            // a switch record filed under Sources hid
            // it from the Playback filter the viewer
            // opens for "it didn't play".
            "play" in s || "stream" in s || "video" in s ||
                "episode" in s || "resolve" in s ||
                "server" in s || "quality" in s ||
                "switch" in s -> "Playback"
            "source" in s || "search" in s || "catalog" in s ||
                "install" in s || "repo" in s -> "Sources"
            else -> "System"
        }
    }


    /** Shape class of a source-handed link (1.23.16,
     *  row 630): Diagnostics names the KIND of address
     *  (blob / protocol-relative / bare-host / relative…)
     *  so a scheme-less failure is diagnosable from the
     *  report alone — the address itself never rides. */
    fun linkShapeClass(raw: String?): String =
        eu.kanade.tachiyomi.network.urlShapeClass(raw)

    val FILTERS = listOf("All", "Playback", "Sources", "System")

    // Incremental walk records: the stream walk notes
    // each launch / outcome / abandon / hedge AS it
    // happens (StreamWalkPolicy.walkRecordLine), so
    // evidence exists during a black load, not only
    // in the record written after the resolve ends.
    // Bounded ring, newest kept; the resolver drains
    // its source's lines into the persisted record.
    private val walkRecords =
        java.util.Collections.synchronizedList(
            mutableListOf<String>()
        )

    fun noteWalkRecord(line: String) {
        synchronized(walkRecords) {
            walkRecords += line.take(400)
            while (walkRecords.size > 96) {
                walkRecords.removeAt(0)
            }
        }
    }

    // One play-attempt record (1.23.21 slow-loading
    // proof): tap -> server list -> extract -> resolve
    // -> post-process -> grace -> prepare -> first
    // frame, each leg's offset from the tap, so a slow
    // load names its slow leg from the report alone.
    // The bridge marks list/extract/resolve/post/grace;
    // the player marks tap/prepare/first-frame through
    // [noteAttemptStage]. Bounded words only: stage,
    // offset, server label, height, drain flag — never
    // a URL, path, query or header value.
    val ATTEMPT_STAGES = listOf(
        "tap", "list", "extract", "resolve", "post",
        "grace", "prepare", "first-frame"
    )

    /** Pure attempt record: stage -> offset ms from
     *  the tap (first mark of a stage wins; a stage
     *  never reached reads "-"). */
    class AttemptRecord(
        val attemptId: Long,
        val startedAtMs: Long
    ) {
        private val offsets = linkedMapOf<String, Long>()
        var serverLabel: String = ""
        var height: Int? = null
        var fromDrain: Boolean = false

        @Synchronized
        fun mark(stage: String, atMs: Long) {
            if (stage !in ATTEMPT_STAGES) return
            offsets.putIfAbsent(
                stage,
                (atMs - startedAtMs).coerceAtLeast(0L)
            )
        }

        @Synchronized
        fun offsetOf(stage: String): Long? = offsets[stage]

        @Synchronized
        fun line(): String {
            val legs = ATTEMPT_STAGES.joinToString(" ") {
                stage ->
                val at = offsets[stage]
                if (at == null) "$stage=-"
                else "$stage=${at}ms"
            }
            val server = serverLabel
                .replace(Regex("[|\\r\\n]+"), " ")
                .trim().take(60).ifBlank { "-" }
            return "attempt #$attemptId $legs " +
                "server=$server " +
                "height=${height?.toString() ?: "-"} " +
                "drain=$fromDrain"
        }
    }

    private val attemptSeq =
        java.util.concurrent.atomic.AtomicLong(0L)

    @Volatile
    private var currentAttempt: AttemptRecord? = null

    /** Begin (or restart) the live attempt record.
     *  The player's Play/switch tap calls this; the
     *  bridge also begins one when a manual resolve
     *  starts without a tap mark, so the session road
     *  keeps its timings too. */
    fun beginAttempt(
        atMs: Long = System.currentTimeMillis()
    ): AttemptRecord {
        val record = AttemptRecord(
            attemptSeq.incrementAndGet(), atMs
        )
        record.mark("tap", atMs)
        currentAttempt = record
        return record
    }

    /** Mark one leg of the live attempt; a mark with
     *  no live attempt begins one at that leg (the
     *  earlier legs honestly read "-"). The finished
     *  line rides the walk-record buffer at
     *  first-frame, so it persists with the record. */
    fun noteAttemptStage(
        stage: String,
        atMs: Long = System.currentTimeMillis(),
        serverLabel: String = "",
        height: Int? = null,
        fromDrain: Boolean = false
    ) {
        val record = currentAttempt ?: beginAttempt(atMs)
        if (serverLabel.isNotBlank()) {
            record.serverLabel = serverLabel
        }
        if (height != null) record.height = height
        if (fromDrain) record.fromDrain = true
        record.mark(stage, atMs)
        if (stage == "first-frame") {
            noteWalkRecord(record.line())
        }
    }

    fun currentAttemptLine(): String? =
        currentAttempt?.line()

    /** Live peek (Diagnostics screen / copy report
     *  during loading); does not consume. */
    fun peekWalkRecords(): List<String> =
        synchronized(walkRecords) { walkRecords.toList() }

    fun drainWalkRecords(): List<String> =
        synchronized(walkRecords) {
            val out = walkRecords.toList()
            walkRecords.clear()
            out
        }

    /** Summary counts line, e.g. "12 reports · 5
     *  playback · 4 sources · 3 system". Pure. */
    fun summaryCounts(stages: List<String>): String {
        if (stages.isEmpty()) return "No reports saved"
        val counts = stages.groupingBy { categoryOf(it) }
            .eachCount()
        val parts = listOf("Playback", "Sources", "System")
            .mapNotNull { name ->
                counts[name]?.let { "$it ${name.lowercase()}" }
            }
        return "${stages.size} reports" +
            if (parts.isEmpty()) "" else " · " + parts.joinToString(" · ")
    }

    /** Server accounting line shared by Quality, the
     *  Server sheet and Diagnostics: every server the
     *  source named is counted in exactly one bucket —
     *  working, pending (not tried yet) or failed — so
     *  none silently vanishes from the count. Pure. */
    fun serverStatusSummary(
        working: Int, pending: Int, failed: Int
    ): String = buildList {
        if (working > 0) add("$working working")
        if (pending > 0) add("$pending pending")
        if (failed > 0) add("$failed failed")
    }.joinToString(" · ")

    /** One failed server's plain line: its label once,
     *  then why it didn't answer in plain words. Pure. */
    fun droppedServerLine(
        label: String, plainReason: String
    ): String {
        val name = label.trim().ifBlank { "Server" }
        val why = plainReason.trim()
            .ifBlank { "Didn't answer" }
        return "$name — $why"
    }

    suspend fun record(
        db: AppDatabase,
        sourceName: String,
        sourceId: String,
        stage: String,
        summary: String,
        detail: String
    ) {
        try {
            db.diagnostics().insert(
                DiagnosticEntry(
                    sourceName = sourceName,
                    sourceId = sourceId,
                    stage = stage,
                    summary = summary.take(SUMMARY_MAX),
                    detail = detail.take(DETAIL_MAX)
                )
            )
            db.diagnostics().trim()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Dropped quietly, by design (see above).
        }
    }

    /** Precise rate-limit evidence in text: an HTTP
     *  429 status shape or the app's own rate-limit
     *  line — never any bare "429" substring (an
     *  episode number, a byte count). Pure. */
    fun isRateLimitedText(text: String): Boolean {
        val t = text.lowercase()
        return Regex(
            """\bhttp(?:\s+error)?\s*[:=]?\s*429(?!\d)"""
        ).containsMatchIn(t) ||
            "rate limited (429)" in t ||
            "rate-limiting the app (http 429)" in t ||
            "too many requests (429)" in t ||
            Regex("""\b429\s+too many requests\b""")
                .containsMatchIn(t)
    }

    /** Precise HTTP 401/403 evidence (status shape
     *  only — "403" inside a byte count or episode
     *  number is not an auth failure). Pure. */
    fun isHttpAuthFailureText(text: String): Boolean =
        Regex(
            """\b(?:http(?:\s+error)?|response\s+code)\s*[:=]?\s*(?:401|403)(?!\d)"""
        ).containsMatchIn(text.lowercase()) ||
            Regex(
                """\b(?:401|403)\s+(?:unauthorized|forbidden)\b"""
            ).containsMatchIn(text.lowercase())

    /** 401/403 recovery gate (1.23.33): the
     *  STRUCTURED stream HTTP code decides first —
     *  Media3's InvalidResponseCodeException often
     *  carries the code with no "HTTP 403" words in
     *  its message chain, so a regex-only gate
     *  silently skipped header recovery and the
     *  signed-link re-extract. Text stays as the
     *  fallback for roads with no structured code.
     *  A structured non-auth code (404/429/5xx)
     *  never opens the gate by itself. Pure. */
    fun isHttpAuthFailure(
        httpCode: Int?, text: String
    ): Boolean =
        httpCode == 401 || httpCode == 403 ||
            isHttpAuthFailureText(text)

    /** Row 334 plain one-line verdict per failure
     *  class. Host + stage named, never tokens/query. */
    fun plainVerdict(
        stage: String, summary: String, detail: String
    ): String {
        val text = (summary + " " + detail).lowercase()
        return when {
            // Honest failover (1.23.30): a report
            // that names what was tried / skipped
            // and why keeps that naming as its
            // verdict — never a generic shrug over
            // real per-server / per-source reasons.
            "tried " in text || "skipped " in text ->
                failoverVerdict(summary, detail)
            isRateLimitedText(summary + " " + detail) ->
                "Rate limited — wait, not Unlock"
            // A failed in-player switch kept the old
            // stream playing: say exactly that, never
            // blame the playing stream or dress the
            // old server's record as the new source's.
            "still playing the old source" in text ||
                "switch" in stage.lowercase() &&
                ("didn't play" in text ||
                    "no playable" in text) ->
                "Source switch didn't play — " +
                    "the old stream kept playing"
            "cf-mitigated" in text ||
                "cloudflare check" in text ||
                "browser check" in text ||
                "watch session" in text ||
                "session" in text && "unlock" in text ->
                "Needs Unlock on this site"
            "not supported" in text ||
                "cannot run" in text ||
                "chromedp" in text ->
                "Not supported in Xanyme yet"
            "domain" in text && "moved" in text ->
                "Domain may have moved — try Source " +
                    "settings domain Check"
            // The specific cause outranks the generic
            // stream words: a timeout recorded at a
            // stream stage is a timeout, not a vague
            // "stream failing".
            "timeout" in text || "timed out" in text ||
                "took too long" in text ->
                "Site too slow / timed out"
            isHttpAuthFailureText(summary + " " + detail) ->
                "Site refused the request — " +
                    "Unlock may be needed"
            "gave no videos" in text ||
                "no playable" in text ||
                "no servers" in text ->
                "No playable server answered"
            "unknown host" in text ||
                "unable to resolve host" in text ||
                "no address associated" in text ->
                "Site address didn't answer (DNS) — " +
                    "check the connection or the " +
                    "source domain"
            "connection refused" in text ||
                "failed to connect" in text ||
                "network is unreachable" in text ->
                "Couldn't connect to the site — " +
                    "check the connection"
            Regex("""\bhttp(?:\s+error)?\s*[:=]?\s*404(?!\d)""")
                .containsMatchIn(text) ||
                "not in this source's list" in text ||
                "couldn't find it on" in text ->
                "Not found on this source — the " +
                    "episode or page moved"
            "decoder" in text || "codec" in text ->
                "The stream's video format couldn't " +
                    "be decoded on this device"
            "stream failing" in text ||
                stage.contains("stream", true) ||
                stage.contains("playing", true) ->
                "Stream failing at the source"
            else -> specificVerdict(stage, summary, detail)
        }
    }

    /** One failover step as data (1.23.30): what
     *  was tried or skipped, and the real reason.
     *  [name] is a server or source name as shown
     *  to the viewer; never a URL. */
    data class FailoverAttempt(
        val name: String,
        val tried: Boolean,
        val reason: String
    )

    /** Plain failover lines naming every tried /
     *  skipped server or source and why (1.23.30).
     *  Pure; empty attempts give no lines, never a
     *  generic filler line. */
    fun failoverLines(
        attempts: List<FailoverAttempt>
    ): List<String> = attempts.mapNotNull { attempt ->
        val name = attempt.name.trim()
            .ifBlank { return@mapNotNull null }
        val why = attempt.reason.trim()
            .ifBlank {
                if (attempt.tried) {
                    "didn't answer"
                } else {
                    "not tried"
                }
            }
        (if (attempt.tried) "Tried " else "Skipped ") +
            "$name — $why"
    }

    /** One-line failover summary for the error
     *  view: the tried/skipped naming itself,
     *  bounded; with no attempts recorded it says
     *  exactly that instead of inventing a cause. */
    fun failoverHeadline(
        attempts: List<FailoverAttempt>
    ): String {
        val lines = failoverLines(attempts)
        if (lines.isEmpty()) {
            return "Nothing else was left to try " +
                "for this episode."
        }
        return lines.joinToString("  •  ").take(300)
    }

    /** Verdict for a failover report: its first
     *  named tried/skipped line, so the verdict
     *  names a real server/source and reason. */
    fun failoverVerdict(
        summary: String, detail: String
    ): String {
        val line = (summary + "\n" + detail)
            .split('\n', '•')
            .map { it.trim().trimStart('-', ' ') }
            .firstOrNull {
                it.startsWith("Tried ", true) ||
                    it.startsWith("Skipped ", true)
            }
        return line?.take(140)
            ?: specificVerdict("", summary, detail)
    }

    /** Last-resort verdict (1.23.30): the real
     *  first summary line when there is one, else
     *  the stage it failed at — never the old
     *  generic "Source problem" catch-all. */
    fun specificVerdict(
        stage: String, summary: String, detail: String
    ): String {
        val first = summary.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() }
            ?.take(140)
        if (!first.isNullOrBlank() &&
            !first.equals(
                "Source problem — details below", true
            )
        ) {
            return first
        }
        val where = stage.trim().ifBlank { "loading" }
        return "Failed while $where — details below"
    }

    /** Copyable report for GitHub issue / Telegram.
     *  URLs reduced to hosts (userinfo dropped with
     *  the rest); bare token=/Bearer/Cookie/
     *  cf_clearance/API-key shapes scrubbed wherever
     *  they appear, not only inside URLs. Pure. */
    fun scrubForCopy(
        text: String,
        maxChars: Int = 2000,
        // CallLedger's report is hosts-only BY DESIGN
        // (old host vs main host is the evidence), so it
        // keeps bare host names while every signed tail
        // (path/query/port) and secret still scrubs.
        // Diagnostics copy keeps the row-650 default:
        // bare hosts reduce to their shape class.
        keepBareHosts: Boolean = false
    ): String {
        var out = text
        // URL -> scheme://host/… (userinfo, path,
        // query, fragment all dropped).
        out = out.replace(
            Regex(
                """https?://(?:[^/@\s?#]+@)?([^/\s?#]+)[^\s]*"""
            ),
            "https://$1/…"
        )
        // Scheme-less signed shapes (1.23.16): blob:,
        // protocol-relative and bare-host links reduce
        // to their shape class, never the signed tail.
        out = out.replace(
            Regex("""(?i)\bblob:[^\s"'<>]+"""),
            "blob:<link shape blob>"
        )
        // Protocol-relative with or without a path.
        out = out.replace(
            Regex(
                """(?<![\w:/])//[^/\s?#"'<>]+""" +
                    """(?:/[^\s"'<>]*)?(?:\?[^\s"'<>]*)?"""
            ),
            "<link shape protocol-relative>"
        )
        // Bare host / bare IP, alone or with
        // port/path/query. File extensions and longer
        // dotted class names are not hosts.
        out = out.replace(
            Regex(
                """(?<![\w:/.-])((?:[a-z0-9-]+\.)+""" +
                    """(?!(?:kt|java|json|xml|txt|md|png|jpg|""" +
                    """mp4|mkv|m3u8|vtt|srt)\b)[a-z]{2,}|""" +
                    """(?:\d{1,3}\.){3}\d{1,3})""" +
                    """(?::\d+)?(?:/[^\s"'<>]*)?""" +
                    """(?:\?[^\s"'<>]*)?(?![\w.-])""",
                RegexOption.IGNORE_CASE
            ),
            if (keepBareHosts) "$1" else "<link shape bare-host>"
        )
        // JSON-shaped secrets (final review P2):
        // "token":"..." / 'session': '...' survived
        // every form below (quote before the colon).
        // Row 339 re-review P2: the value pattern is
        // escape-aware — "[^"]*" stopped at an
        // escaped quote inside the value and leaked
        // the tail after it; stringified JSON
        // (\"token\":\"...\") is covered too. Keys
        // accessToken/id_token/client_secret/
        // x-auth-token added here and below.
        out = out.replace(
            Regex(
                """(?i)(\\?["'](?:token|access_token|accessToken|refresh_token|id_token|client_secret|cf_clearance|api_key|apikey|secret|password|passwd|auth|sig|signature|session|sessionid|authorization|cookie|set-cookie|x-api-key|x-auth-token)\\?["']\s*:\s*)(?:\\?"(?:\\.|[^"\\])*\\?"|\\?'(?:\\.|[^'\\])*\\?'|[^\s,}\]]+)"""
            ),
            "$1\"…\""
        )
        // Header-shaped secrets.
        out = out.replace(
            Regex(
                """(?i)\b(authorization|cookie|set-cookie|x-api-key|x-auth-token|accessToken|id_token|client_secret|api[-_ ]?key)\s*[:=]\s*[^\s;,]+(?:\s+(?!https?://)[^\s;,]+)?"""
            ),
            "$1: …"
        )
        out = out.replace(
            Regex("""(?i)\bbearer\s+[A-Za-z0-9._~+/=-]+"""),
            "Bearer …"
        )
        // key=value secrets anywhere.
        out = out.replace(
            Regex(
                """(?i)\b(token|access_token|accessToken|refresh_token|id_token|client_secret|x-auth-token|cf_clearance|api_key|apikey|secret|password|passwd|auth|sig|signature|session|sessionid)\s*=\s*[^\s&;,]+"""
            ),
            "$1=…"
        )
        // Colon-form secrets anywhere (re-review P2:
        // "token: abc123" survived the copy scrub).
        out = out.replace(
            Regex(
                """(?i)\b(token|access_token|accessToken|refresh_token|id_token|client_secret|x-auth-token|cf_clearance|api_key|apikey|secret|password|passwd|auth|sig|signature|session|sessionid)\s*:\s*[^\s&;,]+"""
            ),
            "$1: …"
        )
        // cf_clearance named with a value beside it.
        out = out.replace(
            Regex(
                """(?i)\bcf_clearance\b\s*[: ]\s*[A-Za-z0-9._~+/=-]{8,}"""
            ),
            "cf_clearance …"
        )
        return out.take(maxChars)
    }

    fun copyableReport(
        appVersion: String,
        sourceName: String,
        stage: String,
        summary: String,
        detail: String
    ): String {
        return buildString {
            appendLine("Xanyme $appVersion report")
            appendLine("Source: $sourceName")
            appendLine("Stage: $stage")
            appendLine(
                "Verdict: " +
                    plainVerdict(stage, summary, detail)
            )
            appendLine("Summary: ${scrubForCopy(summary)}")
            appendLine("Details:")
            append(scrubForCopy(detail))
        }
    }

    suspend fun record(
        db: AppDatabase,
        sourceName: String,
        sourceId: String,
        stage: String,
        error: Throwable
    ) {
        if (error is CancellationException) throw error
        record(db, sourceName, sourceId, stage, plainReason(error), error.fullReason())
    }
}
