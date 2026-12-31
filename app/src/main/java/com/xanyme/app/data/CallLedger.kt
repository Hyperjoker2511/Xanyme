package com.xanyme.app.data

import java.util.concurrent.ConcurrentHashMap

/**
 * Per-call wire ledger (1.22.55 Patch 3, Phase A):
 * the evidence a copyable report needs when a
 * source comes back empty or failed — which hosts
 * were actually called, status, content-type,
 * size, whether the User-Agent matched the app's
 * (Unlock WebView) UA, how many cookies the jar
 * held for that host, and whether the call still
 * went to the OLD domain un-rewritten. Hosts only:
 * no path, query, header value or cookie value is
 * ever recorded, so a report is safe to paste;
 * the report still runs through
 * [Diagnostics.scrubForCopy] as a second belt.
 *
 * Zero/low overhead happy path: recording happens
 * only while a browse / domain Test / self-test
 * has ARMED the ledger for that source (plus the
 * global road, for sources on the shared client),
 * or when a scoped source call FAILS (HTTP 4xx/5xx
 * or a network error). An unarmed successful call
 * pays one map lookup and a status comparison —
 * playback resolve is never armed and never
 * recorded on success. Rings are bounded per
 * source identity (twins never share a report).
 */
object CallLedger {

    /** Entries kept per source (newest win). */
    const val MAX_ENTRIES = 40

    /** Source rings kept; oldest ring drops whole. */
    const val MAX_SOURCES = 8

    data class Entry(
        val atMs: Long,
        val stage: String,
        val method: String,
        /** Host actually called (final hop). */
        val host: String,
        /** Host the source asked for, before any
         *  domain rewrite; null when same/unknown. */
        val originalHost: String? = null,
        val status: Int? = null,
        val contentType: String? = null,
        /** Content-Length only; body never read. */
        val sizeBytes: Long? = null,
        /** Request UA == app/Unlock UA. */
        val uaAligned: Boolean? = null,
        /** Deadline attribution (1.23.18): exact /
         *  single-live / unattributed / other-source.
         *  Mismatch shows in the line, never silent. */
        val attribution: String? = null,
        /** Jar cookies for the host (count only). */
        val cookiesSent: Int? = null,
        /** Plain annotation: old host not rewritten,
         *  removed host, rewritten old -> new, … */
        val annotation: String? = null,
        /** Short failure class, never a URL/token. */
        val error: String? = null
    )

    private class Ring {
        val entries = ArrayDeque<Entry>()
        var armCount = 0
        var stage: String = ""
        var lastTouchedMs = 0L
    }

    private val rings = ConcurrentHashMap<String, Ring>()

    private fun keyFor(sourceId: Long): String =
        SourceDomain.identityKeyForId(sourceId)

    private fun ringFor(key: String): Ring {
        rings[key]?.let { return it }
        if (rings.size >= MAX_SOURCES) {
            // Drop the oldest unarmed ring whole.
            val victim = rings.entries
                .filter { synchronized(it.value) {
                    it.value.armCount == 0
                } }
                .minByOrNull {
                    synchronized(it.value) {
                        it.value.lastTouchedMs
                    }
                }?.key
            if (victim != null) rings.remove(victim)
        }
        return rings.getOrPut(key) { Ring() }
    }

    /** Arm recording for one browse/Test/self-test
     *  session. First arm clears the ring (fresh
     *  evidence); nested arms only refcount, so a
     *  self-test running beside a browse never
     *  wipes the browse's calls. The global road
     *  (shared client, no source identity) is armed
     *  alongside — its entries are labelled as such
     *  in the report. */
    fun arm(sourceId: Long, stage: String) {
        armKey(keyFor(sourceId), stage)
        if (sourceId != 0L) armKey("id:0", stage)
    }

    private fun armKey(key: String, stage: String) {
        val ring = ringFor(key)
        synchronized(ring) {
            if (ring.armCount == 0) ring.entries.clear()
            ring.armCount++
            ring.stage = stage
            ring.lastTouchedMs = System.currentTimeMillis()
        }
    }

    fun disarm(sourceId: Long) {
        disarmKey(keyFor(sourceId))
        if (sourceId != 0L) disarmKey("id:0")
    }

    private fun disarmKey(key: String) {
        val ring = rings[key] ?: return
        synchronized(ring) {
            if (ring.armCount > 0) ring.armCount--
            ring.lastTouchedMs = System.currentTimeMillis()
        }
    }

    /** Cheap armed check for the network roads. */
    fun isArmed(sourceId: Long): Boolean {
        val ring = rings[keyFor(sourceId)] ?: return false
        return synchronized(ring) { ring.armCount > 0 }
    }

    fun stageFor(sourceId: Long): String {
        val ring = rings[keyFor(sourceId)] ?: return ""
        return synchronized(ring) { ring.stage }
    }

    /** Record one call. Callers gate this: armed
     *  sessions record every call; unarmed scoped
     *  calls record failures only (see
     *  [shouldRecordUnarmed]). */
    fun record(sourceId: Long, entry: Entry) {
        val ring = ringFor(keyFor(sourceId))
        synchronized(ring) {
            ring.entries.addLast(entry)
            while (ring.entries.size > MAX_ENTRIES) {
                ring.entries.removeFirst()
            }
            ring.lastTouchedMs = entry.atMs
        }
    }

    /** Unarmed failure gate (pure): HTTP 4xx/5xx or
     *  a network error records; success never does,
     *  so the playback happy path stays untouched. */
    fun shouldRecordUnarmed(
        status: Int?, failed: Boolean
    ): Boolean = failed || (status != null && status >= 400)

    /** Entries for this source plus the global road,
     *  oldest first. Global entries are the shared-
     *  client calls made while armed; known app-
     *  service hosts are filtered at record time.
     *  Reviewer fix: when [stage] is named, global
     *  entries must carry THAT session's stage — a
     *  browse and a self-test armed at once share
     *  the global ring, and one session's report
     *  must never present the other's calls as its
     *  own evidence. */
    fun entriesFor(
        sourceId: Long,
        stage: String? = null
    ): List<Entry> {
        fun snapshot(key: String): List<Entry> {
            val ring = rings[key] ?: return emptyList()
            return synchronized(ring) {
                ring.entries.toList()
            }
        }
        val own = snapshot(keyFor(sourceId))
        if (sourceId == 0L) return own
        val global = snapshot("id:0").filter {
            stage == null ||
                it.stage == stage + " (global road)"
        }
        if (global.isEmpty()) return own
        return (own + global).sortedBy { it.atMs }
    }

    fun hasEntries(
        sourceId: Long,
        stage: String? = null
    ): Boolean =
        entriesFor(sourceId, stage).isNotEmpty()

    /** Plain annotation for one call (pure): names
     *  the old-host / not-rewritten case in words a
     *  bug report reader can act on. [sentHost] is
     *  the host the request left for (pre-redirect),
     *  [finalHost] where it landed. */
    fun annotate(
        originalHost: String?,
        sentHost: String?,
        finalHost: String?,
        oldHost: String?,
        newHost: String?,
        removedHosts: Set<String>
    ): String? {
        fun bare(h: String?) = h?.lowercase()
            ?.trimEnd('.')?.removePrefix("www.")
        val original = bare(originalHost)
        val sent = bare(sentHost)
        val fin = bare(finalHost) ?: sent
        val old = bare(oldHost)
        val new = bare(newHost)
        val removed = removedHosts.mapNotNull {
            bare(it)
        }.toSet()
        val finIsOld = fin != null && old != null &&
            fin != new &&
            (fin == old || fin.endsWith(".$old"))
        val finRemoved = fin != null && fin in removed
        return when {
            finRemoved ->
                "removed old host"
            finIsOld && sent == original ->
                "OLD host — not rewritten"
            finIsOld ->
                "OLD host — landed back on old domain"
            original != null && sent != null &&
                original != sent ->
                "rewritten $original -> $sent"
            else -> null
        }
    }

    private fun sizeWords(bytes: Long?): String =
        when {
            bytes == null || bytes < 0 -> "size ?"
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 ->
                "${bytes / 1024} KB"
            else -> "${bytes / (1024 * 1024)} MB"
        }

    /** One ledger line (pure). Hosts and counts
     *  only — nothing here can carry a secret. */
    fun lineOf(entry: Entry): String = buildString {
        append(entry.method).append(' ').append(entry.host)
        append(" -> ")
        append(
            entry.status?.toString()
                ?: entry.error ?: "no answer"
        )
        entry.contentType?.takeIf { it.isNotBlank() }
            ?.let { append(' ').append(it) }
        append(' ').append(sizeWords(entry.sizeBytes))
        append(" UA ")
        append(
            when (entry.uaAligned) {
                true -> "same"
                false -> "DIFFERENT"
                null -> "?"
            }
        )
        entry.attribution?.takeIf {
            it != "exact" && it != "single-live"
        }?.let {
            append(" [attribution: ").append(it)
                .append(']')
        }
        append(" cookies ")
        append(entry.cookiesSent?.toString() ?: "?")
        entry.originalHost?.let {
            append(" (asked ").append(it).append(')')
        }
        entry.annotation?.let {
            append(" [").append(it).append(']')
        }
        if (entry.stage.isNotBlank()) {
            append(" {").append(entry.stage).append('}')
        }
    }

    /** Copyable plain report (pure given entries):
     *  header naming source/stage/profile hosts,
     *  one line per call, honest empty case, and
     *  the whole text scrubbed. [profileLine] is
     *  caller-built from hosts only (Now/old/new/
     *  mode), never a full URL with path/query. */
    fun report(
        sourceName: String,
        stage: String,
        entries: List<Entry>,
        profileLine: String? = null,
        maxEntries: Int = MAX_ENTRIES
    ): String {
        val shown = entries.takeLast(maxEntries)
        val text = buildString {
            appendLine("Xanyme call report")
            appendLine("Source: $sourceName")
            appendLine("Stage: $stage")
            profileLine?.takeIf { it.isNotBlank() }
                ?.let { appendLine(it) }
            if (shown.isEmpty()) {
                appendLine(
                    "No calls recorded on the app " +
                        "network road — this source " +
                        "may use its own HTTP client, " +
                        "or it answered from cache " +
                        "without calling the site."
                )
            } else {
                appendLine(
                    "Calls (${shown.size}" +
                        if (entries.size > shown.size) {
                            " of ${entries.size}, newest"
                        } else {
                            ""
                        } + "):"
                )
                for (entry in shown) {
                    appendLine(lineOf(entry))
                }
                appendLine(
                    "Hosts only, no page addresses. " +
                        "UA same = same browser name " +
                        "as Unlock. Cookies = count " +
                        "held for that host, values " +
                        "never shown."
                )
            }
        }
        // Hosts are this report's evidence (old vs main
        // host); signed tails and secrets still scrub.
        return Diagnostics.scrubForCopy(
            text, 8000, keepBareHosts = true
        )
    }

    /** Report for the retained ring of [sourceId]. */
    fun reportFor(
        sourceId: Long,
        sourceName: String,
        stage: String,
        profileLine: String? = null
    ): String = report(
        sourceName, stage, entriesFor(sourceId, stage),
        profileLine
    )

    /** Test-only reset (JVM contract tests). */
    internal fun clearAllForTest() {
        rings.clear()
    }
}
