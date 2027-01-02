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
 *      after type / language / quality words are removed,
 *   3. plus the stated language token(s) and the stated
 *      Sub/Dub side: root|family|language|side. Abyss
 *      Hindi and Abyss Japanese are different groups, and
 *      Sub and Dub of one provider are different groups —
 *      one side/language failing never skips the other.
 * Such a source's same-side same-language qualities share
 * one group (every quality extracts through the same
 * road), while a source whose servers are named
 * differently (Vid / Bird) keeps separate groups even on
 * one site domain. Unnamed/generic servers never collapse
 * into one group: they key by their own name + URL (or
 * instance identity), so unrelated generic servers each
 * get their own try. Limit: two truly different embed
 * domains hidden behind one identical named server would
 * group together and a proven domain failure would skip a
 * sibling that might have worked; that sibling stays
 * pending for Quality/manual pick, it is never deleted.
 * The reverse (one domain, many names) can under-group;
 * the walk then pays at most one extra bounded attempt.
 */
object StreamWalkPolicy {

    // ---- Budgets that fit inside each other ----
    // 1.23.29 shortened auto walk (owner proof:
    // AniSnatch ~43s spinner, AnimeX ~12s): list 8s +
    // first 12s + later 10s inside a ~35s total; a slow
    // server cuts to pending sooner instead of holding
    // the spinner, and stays tappable with the FULL
    // manual budget below. Nested, no inversion:
    //   manual walk total 35 < bridge 38 < player 39
    //     < resolve total 60 (title 20 + attempt 39).
    // Background / self-test probe budgets stay short:
    // list 8s, first 10s, later 8s, walk 24s, nested
    // walk 24 < bridge 27 < player 28 < resolve 60.
    // Past [CLEARANCE_FAST_BAIL_MS] of loading the player
    // shows one plain "Still loading…" line (Patch A
    // clean loading — no names, no verifying jargon).
    const val HOSTER_LIST_MS = 8_000L
    const val HOSTER_LIST_BACKGROUND_MS = 8_000L
    const val FIRST_CANDIDATE_MS = StreamEngine.FIRST_HOSTER_CAP_MS
    const val FIRST_CANDIDATE_BACKGROUND_MS = 10_000L
    const val LATER_CANDIDATE_MS = StreamEngine.LATER_HOSTER_CAP_MS
    const val LATER_CANDIDATE_BACKGROUND_MS = 8_000L
    const val CLEARANCE_FAST_BAIL_MS = StreamEngine.STILL_LOADING_MS
    const val RESOLVE_SHARE_MS = 8_000L
    const val RESOLVE_SHARE_BACKGROUND_MS = 5_000L
    /** Manual extraction walk (after the list): 12+10+5
     *  inside the ~35s total (1.23.29 shortened walk). */
    const val WALK_MANUAL_MS = 20_000L
    /** Manual total deadline incl. the 8s list. */
    const val WALK_EXTENDED_MS = StreamEngine.MANUAL_DEADLINE_MS
    const val WALK_BACKGROUND_MS = 24_000L
    const val BRIDGE_MANUAL_MS = 20_000L
    const val BRIDGE_BACKGROUND_MS = 27_000L
    const val PLAYER_VIDEO_ATTEMPT_MS = 20_000L
    const val PLAYER_VIDEO_ATTEMPT_BACKGROUND_MS = 28_000L
    /** Per-server budget on the manual Quality surface
     *  (drain + hand pick of a pending server). */
    const val REMAINING_HOSTER_MS = 15_000L
    const val MANUAL_PENDING_MS = 15_000L
    // One hand pick, ONE total budget (1.23.20 owner
    // proof: tap OkCDN -> Loading -> back to Try, no
    // play). The pick road used to stack three clocks
    // that did not fit inside each other: join an
    // already-running extraction for 18s, cancel it,
    // restart the SAME server for a fresh 18s, wait up
    // to 5s for the drain to stop first — while the
    // player killed the whole pick at 25s. A slow but
    // working server was therefore cut off by our own
    // outer clock and reported as "didn't answer".
    // Now: joining shares the running extraction's own
    // budget (never a second extraction behind it),
    // and the player's outer wait is this total, which
    // strictly contains drain-stop + one extraction +
    // proxy/prepare overhead. Every leg reads these
    // constants; no leg invents its own number.
    const val PENDING_DRAIN_JOIN_MS = 5_000L
    // One 20s tap clock (1.23.35): join + extraction
    // + prepare-to-first-frame all inside it.
    const val MANUAL_PENDING_TOTAL_MS = 20_000L
    const val ATTEMPT_CLOCK_MS = 20_000L
    /** Typed road origin: only Play/Tap strikes
     *  health; details/load-all/self-test never do,
     *  timeout never does. Pure. */
    enum class RoadOrigin { PLAY, TAP, DETAILS, LOAD_ALL, SELF_TEST, DOWNLOAD }
    /** The viewer's own road (play walk / explicit
     *  tap): only this origin may strike health or
     *  the source breaker as a manual origin. A
     *  raced outcome keeps its CREATOR's origin —
     *  a details/load-all answer a tap merely
     *  joined never strikes as a tap, and a tap
     *  answer load-all joined never loses its
     *  strike to the joiner. Pure. */
    fun originManual(origin: RoadOrigin): Boolean =
        origin == RoadOrigin.PLAY ||
            origin == RoadOrigin.TAP
    fun strikeAllowed(origin: RoadOrigin, timedOut: Boolean, rateLimited: Boolean): Boolean =
        !timedOut && !rateLimited &&
            originManual(origin)
    /** May this origin park a DROPPED row beside
     *  its answer? Play/tap/self-test answers park
     *  their failure honestly; a details/load-all
     *  listing miss parks nothing dropped — the
     *  server stays a tappable pending row, even
     *  when a tap joins that raced outcome and
     *  reads the failure itself. Pure. */
    fun parkDroppedAllowed(origin: RoadOrigin): Boolean =
        // Actual origin only (1.23.38): a dropped
        // row is a failed mark; only the viewer's
        // Play/Tap may park it. Details, load-all,
        // self-test and download failures leave the
        // server tappable pending, never failed.
        originManual(origin)
    /** Remaining on the one attempt clock; a leg gets
     *  min(cap, remaining), never a floor past it. */
    fun attemptRemainingMs(startedAtMs: Long, nowMs: Long): Long =
        (ATTEMPT_CLOCK_MS - (nowMs - startedAtMs)).coerceAtLeast(0L)
    fun attemptLegMs(capMs: Long, startedAtMs: Long, nowMs: Long): Long =
        minOf(capMs, attemptRemainingMs(startedAtMs, nowMs))
    /** Same-source pending charged to the spent
     *  attempt: skipped when the clock is spent. */
    fun sameSourcePendingDue(elapsedMs: Long): Boolean =
        elapsedMs < ATTEMPT_CLOCK_MS - 3_000L

    /** Budget left for a pick's OWN extraction after
     *  time already spent joining a shared extraction
     *  that was cancelled by its owner / stopping the
     *  drain. Never a fresh full budget stacked behind
     *  the join: the total above bounds the whole tap.
     *  Below 3s there is no honest try left — the
     *  caller answers plainly and the row stays
     *  tappable for a fresh explicit tap. Pure. */
    fun manualPendingOwnBudgetMs(
        elapsedMs: Long,
        // One total Load-all join (<=5s) is NOT charged
        // against the tapped server's extraction budget
        // or its floor (1.23.29): stopping Load-all is
        // our housekeeping, not this server answering.
        loadAllJoinMs: Long = 0L
    ): Long {
        val chargedMs = (elapsedMs -
            loadAllJoinMs.coerceIn(0L, PENDING_DRAIN_JOIN_MS))
            .coerceAtLeast(0L)
        val left = MANUAL_PENDING_TOTAL_MS - chargedMs -
            2_000L
        return if (left < 3_000L) {
            0L
        } else {
            minOf(MANUAL_PENDING_MS, left)
        }
    }

    /** Which pending set belongs to THIS player
     *  (1.23.20): the serving identity once a load
     *  landed; else the latest MANUAL resolve's set
     *  (published by the bridge while the walk runs —
     *  serving identity only arrives on success, so
     *  during loading and after failure it is still
     *  unknown and every pending row/tap keyed on it
     *  was dead); else the set for this episode URL;
     *  else a single live set. A stale set from
     *  another episode is never guessed at when
     *  several are live. Pure. */
    fun pendingIdentityKey(
        pendingKeys: Set<String>,
        servingKey: String,
        identityEpisodeUrl: String,
        latestManualKey: String?,
        // Loading / switching / failed: the resolve in
        // flight (or just failed) owns the Server tab,
        // even when an older serving set still exists.
        // Playing: the serving source's set owns it.
        preferLatestManual: Boolean = false
    ): String? {
        val serving = servingKey.takeUnless {
            it.startsWith("0|")
        }.orEmpty()
        if (preferLatestManual &&
            !latestManualKey.isNullOrBlank() &&
            latestManualKey in pendingKeys
        ) {
            return latestManualKey
        }
        if (serving.isNotBlank() &&
            serving in pendingKeys
        ) {
            return serving
        }
        if (!latestManualKey.isNullOrBlank() &&
            latestManualKey in pendingKeys
        ) {
            return latestManualKey
        }
        if (identityEpisodeUrl.isNotBlank()) {
            pendingKeys.firstOrNull {
                it.substringAfter('|', "") ==
                    identityEpisodeUrl
            }?.let { return it }
        }
        // Serving identity known but its set already
        // drained empty: still the player's identity
        // (rows simply read empty), never a stranger's.
        if (serving.isNotBlank() &&
            !serving.endsWith("|")
        ) {
            return serving
        }
        // 1.23.36 identity stamp, no wildcard: a lone
        // live set is NOT adopted. It may be stale from
        // another anime/episode (Naruto/Ep1 class).
        // Only serving/manual/episode identity above
        // may name this player's pending set.
        return null
    }
    // Post-processing (track recovery / strip / auto
    // expansion) lives INSIDE the candidate budget, but
    // the reserve is left ONLY when post-processing will
    // actually run (Quality-drain auto expansion, or
    // carried videos already showing a missing/separate
    // track leg). A lazy walk extraction gets the whole
    // candidate leg; post-processing then uses whatever
    // remains under its shared deadline and skips when
    // spent — playback never waits for it.
    const val POST_PROCESS_RESERVE_MS = 1_500L
    /** Patch B (final-week proof): ONE shared deadline
     *  for ALL post-processing of one hoster outcome —
     *  auto-rendition expansion, track recovery and the
     *  verified in-stream audio strip together get 3.5s
     *  total, never 3.5s each serially. The candidate
     *  budget still bounds it from outside. */
    const val POST_PROCESS_TOTAL_MS = 3_500L

    /** The shared post-processing deadline: 3.5s from
     *  when post-processing starts, or the candidate
     *  deadline when that comes first. */
    fun postProcessDeadlineMs(
        postProcessStartedAtMs: Long,
        candidateDeadlineMs: Long
    ): Long = minOf(
        postProcessStartedAtMs + POST_PROCESS_TOTAL_MS,
        candidateDeadlineMs
    )

    fun hosterListMs(manual: Boolean): Long =
        if (manual) HOSTER_LIST_MS
        else HOSTER_LIST_BACKGROUND_MS

    fun firstCandidateMs(manual: Boolean): Long =
        if (manual) FIRST_CANDIDATE_MS
        else FIRST_CANDIDATE_BACKGROUND_MS

    fun laterCandidateMs(manual: Boolean): Long =
        if (manual) LATER_CANDIDATE_MS
        else LATER_CANDIDATE_BACKGROUND_MS

    fun resolveShareMs(manual: Boolean): Long =
        if (manual) RESOLVE_SHARE_MS
        else RESOLVE_SHARE_BACKGROUND_MS

    /** Resolve room reserved BEFORE extraction
     *  (1.23.27): a slow extractor may not eat the
     *  whole candidate and leave resolve ~1.5s to
     *  hard-fail in. Extraction is bounded to the
     *  candidate minus this reserve; the reserve is
     *  part of the candidate, never borrowed from a
     *  sibling. */
    const val RESOLVE_RESERVE_MS = 2_500L
    const val RESOLVE_RESERVE_BACKGROUND_MS = 3_000L

    fun resolveReserveMs(manual: Boolean): Long =
        if (manual) RESOLVE_RESERVE_MS
        else RESOLVE_RESERVE_BACKGROUND_MS

    /** Bounded draw BEYOND a spent candidate
     *  (1.23.27): when extraction still overran
     *  (repaired-link retry, carried list landing
     *  late), the first resolve may draw at most
     *  this much past the candidate bound, serially,
     *  once per hoster in total — never an open-ended
     *  extension and never parallel. */
    const val RESOLVE_OVERDRAW_MAX_MS = 0L
    const val RESOLVE_OVERDRAW_MAX_BACKGROUND_MS =
        0L

    fun resolveOverdrawMaxMs(manual: Boolean): Long =
        if (manual) RESOLVE_OVERDRAW_MAX_MS
        else RESOLVE_OVERDRAW_MAX_BACKGROUND_MS

    /**
     * Resolve share for one video (1.23.27): the
     * usual cap (8s manual / 5s background), drawn
     * from candidate-remaining PLUS the bounded
     * overdraw still unused for this hoster. A
     * candidate with 1.5s left therefore still gets
     * a real resolve try (5.5s manual), while the
     * total past-the-bound draw across every variant
     * of the hoster never exceeds the overdraw cap.
     * Pure.
     */
    fun candidateResolveShareMs(
        manual: Boolean,
        candidateRemainingMs: Long,
        overdrawUsedMs: Long = 0L
    ): Long {
        val overdrawLeft = (resolveOverdrawMaxMs(manual) -
            overdrawUsedMs.coerceAtLeast(0L))
            .coerceAtLeast(0L)
        return minOf(
            resolveShareMs(manual),
            candidateRemainingMs.coerceAtLeast(0L) +
                overdrawLeft
        )
    }

    /** Overdraw one resolve actually consumed: the
     *  part of its elapsed time that ran past what
     *  the candidate still held when it started. */
    fun resolveOverdrawConsumedMs(
        candidateRemainingAtStartMs: Long,
        resolveElapsedMs: Long
    ): Long = (resolveElapsedMs.coerceAtLeast(0L) -
        candidateRemainingAtStartMs.coerceAtLeast(0L))
        .coerceAtLeast(0L)

    /**
     * Resolve-loop sweep decision: stop resolving
     * further variants when candidate-remaining
     * plus the bounded overdraw is spent, or — on
     * the play road only — once something playable
     * already landed. The caller then lets stated
     * links ride and defers the rest
     * (deadlineDeferred, never failed). Pure.
     */
    fun resolveSweepDue(
        playRoad: Boolean,
        playable: Boolean,
        candidateRemainingMs: Long,
        manual: Boolean = true,
        overdrawUsedMs: Long = 0L
    ): Boolean = candidateResolveShareMs(
        manual, candidateRemainingMs, overdrawUsedMs
    ) <= 0L || (playRoad && playable)

    /** Extraction leg inside a candidate budget
     *  (1.23.27): the resolve reserve is ALWAYS
     *  held back before extraction starts (a lazy
     *  hoster's videos may still need resolveVideo),
     *  and the post-processing reserve rides inside
     *  it when post-processing will run. A tiny
     *  candidate still gets a 1s extraction floor;
     *  the bounded overdraw then covers resolve. */
    fun extractionLegMs(
        candidateBudgetMs: Long,
        postProcessWillRun: Boolean,
        manual: Boolean = true,
        // Resolve reserve is held back ONLY when a
        // resolveVideo leg can actually follow — an
        // AnimeHttpSource. A plain source's videos are
        // final as stated; reserving resolve room for
        // it only starved its extraction.
        resolveWillRun: Boolean = true
    ): Long = (candidateBudgetMs - maxOf(
        if (resolveWillRun) resolveReserveMs(manual) else 0L,
        if (postProcessWillRun) {
            POST_PROCESS_RESERVE_MS
        } else {
            0L
        }
    )).coerceAtLeast(1_000L)

    /** What one resolveVideo answer means for the
     *  original link (1.23.27): a usable original is
     *  NEVER hard-failed away — not when resolve
     *  throws, answers nothing, answers an unusable
     *  address, or answers ERROR. Only a usable
     *  resolved link replaces it. Pure. */
    enum class ResolveChoice {
        RESOLVED, ORIGINAL, FAILED
    }

    fun resolveChoice(
        resolvedError: Boolean,
        resolvedUsable: Boolean,
        originalUsable: Boolean
    ): ResolveChoice = when {
        !resolvedError && resolvedUsable ->
            ResolveChoice.RESOLVED
        originalUsable -> ResolveChoice.ORIGINAL
        else -> ResolveChoice.FAILED
    }

    /** Nested remaining (1.22.46): a sequential leg
     *  gets the cap or what the TOTAL deadline still
     *  holds AT ITS START — never the remaining
     *  computed before an earlier leg ran. */
    fun nestedLegMs(
        capMs: Long, totalMs: Long, elapsedMs: Long
    ): Long = minOf(capMs, totalMs - elapsedMs)
        .coerceAtLeast(0L)
    // Quality drain bounds (manual panel): 60s total,
    // at most 8 hosters, 18s each — the panel is the
    // viewer's hand-pick surface and gets manual room;
    // closing the panel stops the drain.
    const val DRAIN_TOTAL_MS = 60_000L
    const val DRAIN_MAX_HOSTERS = 8
    // Whole-resolve deadline across sources (1.22.54
    // Patch 1): manual 90s — picked source keeps its
    // full manual room (title 20 + attempt 64 = 84
    // nested inside 90), alternatives share only the
    // short probe below, max count capped, total well
    // under the old 120s serial burn.
    const val RESOLVE_TOTAL_MANUAL_MS = 60_000L
    const val RESOLVE_TOTAL_BACKGROUND_MS = 60_000L
    const val TITLE_MATCH_MS = 6_000L
    // Last-played direct road short budget (fresh review
    // P2): the direct road used to stack its own legs
    // (episodes 20s + videos attempt 64s) BEFORE the
    // fallback matching road even started, and outside
    // the resolve deadline. It now gets one short total
    // budget; on expiry the fallback (last-played source
    // first, full manual room) takes over, and the time
    // spent counts inside the resolve deadline.
    const val DIRECT_ROAD_MANUAL_MS = 12_000L
    const val DIRECT_ROAD_BACKGROUND_MS = 10_000L

    fun directRoadBudgetMs(manual: Boolean): Long =
        if (manual) DIRECT_ROAD_MANUAL_MS
        else DIRECT_ROAD_BACKGROUND_MS
    // Bounded health-ordered failover: at most this
    // many ALTERNATIVE sources after the picked/first,
    // each on a short probe share (match cap + probe
    // walk), never a near-full manual budget each.
    const val FAILOVER_MAX_ALTERNATIVES = 3
    const val FAILOVER_ALT_MATCH_MS = 6_000L
    const val FAILOVER_ALT_PROBE_MS = 10_000L
    const val FAILOVER_ALT_MATCH_BACKGROUND_MS = 5_000L
    const val FAILOVER_ALT_PROBE_BACKGROUND_MS = 8_000L
    // Matcher fan-out (Source-door notes) never runs
    // during loading: deferred, capped concurrency,
    // short per-source cap.
    const val MATCHER_FANOUT_CONCURRENCY = 3
    const val MATCHER_FANOUT_TIMEOUT_MS = 20_000L
    // Pending drain rounds behind playback (1.23.18):
    // each round keeps the 60s/8 pacing bounds and rounds
    // CONTINUE until pending is empty or the episode/
    // source changes — no round cap hides the rest.
    // The auto drain must not compete with the opening
    // buffer (1.23.21 proof: drain at extraction+8s while
    // the first 1080p segments were still filling). It
    // starts early only on a real first-frame signal with
    // buffered-ahead media ([drainAutoStartDue], fed by
    // ExtensionBridge.noteFirstFrame); with no signal the
    // fallback delay is this longer one. Opening Quality
    // (the viewer's hand) still expedites at once.
    const val DRAIN_AUTO_DELAY_MS = 15_000L
    /** Buffered-ahead media that proves playback is
     *  stable enough for the behind-playback drain. */
    const val DRAIN_MIN_BUFFERED_AHEAD_MS = 5_000L
    /** Even with a first frame, the auto drain waits
     *  this long after the resolve so prepare/first
     *  segments never share the road with it. */
    const val DRAIN_AUTO_MIN_DELAY_MS = 3_000L

    /** May the behind-playback auto drain start?
     *  Manual Quality-open always may. Otherwise a
     *  first frame WITH buffered-ahead media releases
     *  it early; no signal at all falls back to the
     *  longer [DRAIN_AUTO_DELAY_MS]. Pure. */
    fun drainAutoStartDue(
        elapsedSinceResolveMs: Long,
        firstFrameSeen: Boolean,
        bufferedAheadMs: Long,
        manualOpen: Boolean
    ): Boolean = false
    // Tap-to-load only: there is NO auto drain — not
    // behind playback, not on Quality open, not on a
    // first-frame signal. Unselected servers are asked
    // only by their own tap or an explicit serial
    // Load-all. Kept as a named door so no caller
    // re-arms a background road from a timer.

    /** First-frame watchdog (switch black ~20s in the
     *  1.23.21 proof): nothing advancing for this long
     *  after prepare is a stuck switch, not buffering
     *  patience. The player owns the timer; the number
     *  and the due rule live here so every face agrees. */
    const val FIRST_FRAME_WATCHDOG_MS = 10_000L

    fun firstFrameWatchdogDue(
        elapsedMs: Long,
        advancing: Boolean
    ): Boolean = !advancing &&
        elapsedMs >= FIRST_FRAME_WATCHDOG_MS

    /** Failover order rank (lower leads): picked first,
     *  then last-working (most recent stream success),
     *  then health, then registration order — never
     *  package alphabet. Pure: caller supplies facts.
     *  healthRank: 0 ready/working, 1 unknown/testing,
     *  2 failed/failing, 3 breaker-open. */
    fun failoverOrder(
        picked: List<Boolean>,
        lastSuccessAtMs: List<Long>,
        healthRank: List<Int>,
        // Aperture adapt: latency EMA + short cooldown
        // shape ORDER only — a cooling source is tried
        // later, never disabled or hidden, and a manual
        // pick still leads. Unknown latency sorts last
        // among equals, never first.
        latencyEmaMs: List<Long> = emptyList(),
        coolingDown: List<Boolean> = emptyList()
    ): List<Int> = picked.indices.sortedWith(
        compareBy<Int> { if (picked[it]) 0 else 1 }
            .thenBy { if (coolingDown.getOrElse(it) { false }) 1 else 0 }
            .thenByDescending { lastSuccessAtMs[it] }
            .thenBy { healthRank[it] }
            .thenBy {
                latencyEmaMs.getOrElse(it) { Long.MAX_VALUE }
            }
            .thenBy { it }
    )

    /** Latency EMA step (pure): first sample seeds, then
     *  3:1 smoothing so one slow resolve never brands a
     *  source. */
    fun latencyEma(previousMs: Long?, sampleMs: Long): Long {
        val sample = sampleMs.coerceIn(0L, 120_000L)
        return if (previousMs == null) {
            sample
        } else {
            (previousMs * 3L + sample) / 4L
        }
    }

    /** Mirror fallback may replay a failing read only
     *  while it cannot double a slow failure past the
     *  candidate deadline: enough deadline remains and
     *  the first try did not already burn more than
     *  what is left. No deadline known: only a fast
     *  failure may replay. */
    fun mirrorFallbackAllowed(
        elapsedMs: Long, remainingMs: Long?
    ): Boolean = if (remainingMs == null) {
        elapsedMs < 10_000L
    } else {
        remainingMs >= 3_000L && elapsedMs <= remainingMs
    }

    // ---- Universal link typing (no format dead ends) ----
    /** What a handed link declares itself to be.
     *  UNKNOWN keeps the player's sniff / same-server
     *  typed retry; it is never a dead end by itself. */
    enum class LinkKind { HLS, DASH, SS, PROGRESSIVE, UNKNOWN }

    /**
     * Link kind from the address's own evidence —
     * path AND query, whole tokens: .m3u8/.mpd/.ism
     * anywhere declared, type/format/mime hints,
     * /hls/ /dash/ segments, and the disguised
     * playlist shapes sources really hand over: a
     * .txt/.text playlist, an extension-less
     * master/variant/playlist/manifest/index path.
     * A stated progressive file (.mp4/.mkv/…) always
     * wins over playlist hints in its query. Scheme-
     * less / blob / escaped / relative shapes are
     * sanitized before this reads them; the tokens
     * are read the same either way. Pure.
     */
    fun linkKind(url: String): LinkKind {
        val u = url.trim().lowercase()
            .replace("\\/", "/")
            .replace("&amp;", "&")
        if (u.startsWith("rtsp://") ||
            u.startsWith("rtsps://")
        ) {
            return LinkKind.UNKNOWN
        }
        val path = u.substringBefore('?')
            .substringBefore('#')
        val progressive = listOf(
            ".mp4", ".mkv", ".webm", ".avi", ".mov",
            ".m4v", ".flv", ".wmv", ".3gp", ".ts",
            ".mp3", ".m4a", ".aac", ".opus", ".ogg",
            ".flac", ".wav"
        )
        if (progressive.any { path.endsWith(it) }) {
            return LinkKind.PROGRESSIVE
        }
        val query = u.substringAfter('?', "")
        fun hint(vararg words: String): Boolean =
            words.any { word ->
                Regex(
                    "(?:^|[?&/._-])" + Regex.escape(word) +
                        "(?:$|[=&/._-])"
                ).containsMatchIn(query) ||
                    path.split('/').any { it == word }
            }
        return when {
            path.endsWith(".m3u8") ||
                u.contains(".m3u8") ||
                hint("hls", "m3u8", "mpegurl") ->
                LinkKind.HLS
            path.endsWith(".mpd") ||
                u.contains(".mpd") ||
                hint("dash", "mpd") -> LinkKind.DASH
            path.endsWith(".ism") ||
                path.endsWith(".isml") ||
                path.contains(".ism/manifest") ||
                path.contains(".isml/manifest") ||
                hint("smoothstreaming") -> LinkKind.SS
            // Disguised playlist: .txt/.text video link
            // is playlist text, never a container.
            path.endsWith(".txt") ||
                path.endsWith(".text") ||
                path.endsWith(".playlist") ->
                LinkKind.HLS
            // Extension-less master/variant shape.
            path.substringAfterLast('/')
                .let { last ->
                    !last.contains('.') && last in setOf(
                        "master", "variant", "playlist",
                        "manifest", "index", "stream",
                        "live", "hls", "dash"
                    )
                } -> LinkKind.HLS
            else -> LinkKind.UNKNOWN
        }
    }

    /** Playlist-like address (master/variant/.txt/
     *  extension-less declared HLS/DASH): expansion
     *  and track recovery may read it; the fetch
     *  itself verifies playlist text before acting. */
    fun isPlaylistLike(url: String): Boolean =
        linkKind(url) in setOf(
            LinkKind.HLS, LinkKind.DASH, LinkKind.SS
        )

    /** Signed-looking URL (1.23.36): token/signature/
     *  expiry query keys. Probing/expanding it in
     *  details/background can burn a single-use link
     *  before tap; stated rows show, tap prepares
     *  directly. Plain CDN URLs unaffected. Pure. */
    fun looksSignedUrl(url: String): Boolean {
        val noFrag = url.substringBefore('#')
        val q = noFrag.substringAfter('?', "")
        val path = noFrag.substringBefore('?')
            .lowercase()
        // Path-carried tokens.
        if (Regex(
                "/(token|sig|signature|auth|hdnea|" +
                    "hdnts)/"
            ).containsMatchIn(path) ||
            path.contains("hdnea=") ||
            Regex("/eyJ[A-Za-z0-9_-]{10,}")
                .containsMatchIn(path)
        ) {
            return true
        }
        if (q.isBlank()) return false
        val keys = q.split('&', ';').map {
            val raw = it.substringBefore('=')
                .trim().lowercase()
            runCatching {
                java.net.URLDecoder.decode(
                    raw, "UTF-8"
                )
            }.getOrDefault(raw)
                .replace('-', '_')
        }
        val signed = setOf(
            "token", "signature", "sig", "expires",
            "expiry", "exp", "nonce", "auth",
            "access_token", "auth_key", "policy",
            "md5", "hash", "ttl", "validto",
            "api_key", "key_pair_id", "verify",
            "secure", "sign", "hmac", "jwt",
            "session", "secret", "hdnts", "hdnea",
            "txsecret", "txtime", "wssecret",
            "wstime", "cdn_token", "__token__"
        )
        return keys.any {
            it in signed ||
                it.endsWith("_token") ||
                it.endsWith("signature") ||
                it.startsWith("x_amz_") ||
                it.startsWith("x_goog_") ||
                it.startsWith("x_oss_") ||
                it.startsWith("x_cos_")
        }
    }

    /**
     * Union of separate audio/subtitle tracks across
     * extraction and resolve (owner gate: no
     * classification drops a track): resolved tracks
     * first, then every original track the resolve
     * did not restate — a resolveVideo answer that
     * returns a bare link must not erase the dub
     * audio / subtitle files extraction carried.
     * Identity is language + address; same-language
     * alternates at different addresses both stay.
     * Pure, on (lang, url) pairs.
     */
    fun mergeTrackPairs(
        resolved: List<Pair<String, String>>,
        original: List<Pair<String, String>>
    ): List<Pair<String, String>> {
        val seen = mutableSetOf<String>()
        return (resolved + original).filter { (lang, url) ->
            url.isNotBlank() &&
                seen.add(lang.trim().lowercase() + "|" + url)
        }
    }

    /**
     * One incremental walk record line for
     * Diagnostics, written AS the event happens
     * (launch / outcome / abandon / hedge / stop),
     * so a black-load kill still leaves evidence:
     * source, server label, host, root, family,
     * serial lane (hashed — raw lanes can carry
     * addresses), event, budget, elapsed, caps,
     * breaker wait, health rank, plain outcome.
     * Bounded words, no path/query/secret. Pure.
     */
    fun walkRecordLine(
        sourceName: String,
        serverLabel: String,
        host: String,
        root: String,
        family: String,
        serialKey: String,
        event: String,
        budgetMs: Long,
        elapsedMs: Long,
        parallelCap: Int,
        perRootCap: Int,
        breakerWaitSeconds: Long,
        healthRank: Int,
        outcome: String
    ): String {
        val serialMark = (serialKey.hashCode().toLong()
            and 0x7fffffffL).toString(16)
        fun clean(v: String, max: Int): String =
            v.replace(Regex("[|\r\n]+"), " ")
                .trim().take(max).ifBlank { "-" }
        return "${clean(sourceName, 60)} | walk | " +
            "server=${clean(serverLabel, 60)} " +
            "host=${clean(host, 60)} " +
            "root=${clean(root, 60)} " +
            "family=${clean(family, 40)} " +
            "serial=#$serialMark " +
            "event=${clean(event, 32)} " +
            "budget=${budgetMs.coerceAtLeast(0L)}ms " +
            "elapsed=${elapsedMs.coerceAtLeast(0L)}ms " +
            "caps=$parallelCap/$perRootCap " +
            "breaker=${breakerWaitSeconds.coerceAtLeast(0L)}s " +
            "health=$healthRank " +
            "outcome=${clean(outcome, 100)}"
    }

    /** Per-attempt Diagnostics line (source/stage/ms/
     *  outcome), bounded words, no URLs/secrets. */
    fun attemptTimingLine(
        sourceName: String, stage: String,
        elapsedMs: Long, outcome: String
    ): String =
        "${sourceName.take(60)} | ${stage.take(40)} | " +
            "${elapsedMs.coerceAtLeast(0L)}ms | " +
            outcome.take(80)

    /** Stated stream type of a server/video name, or ""
     *  when the name states none. A generic "Sub" is
     *  its OWN type ("sub", 1.23.25), never silently
     *  read as soft-sub: same-named Sub / Soft / Dub
     *  twins are different servers and must stay
     *  tellable apart. Ordering + non-crossing only;
     *  the player's parse stays display truth. */
    fun statedType(text: String): String {
        // Whole words only: "Dubai", "Hardcore",
        // "Softly", "Subaru" state nothing. Bare
        // "Soft" / "Hard" state their type ("Yuki
        // Soft" is a soft-sub server); "hard sub" /
        // "h-sub" read hard, never generic sub.
        val tokens = text.lowercase()
            .split(Regex("[^a-z]+"))
            .filter { it.isNotEmpty() }
        val tokenSet = tokens.toSet()
        val hard = "hard" in tokenSet || "hsub" in tokenSet ||
            tokens.zipWithNext().any {
                it.first == "h" && it.second == "sub"
            }
        val soft = "soft" in tokenSet
        val dub = "dub" in tokenSet || "dubbed" in tokenSet
        val sub = "sub" in tokenSet || "subs" in tokenSet ||
            "subbed" in tokenSet
        // Both sides stated ("Sub/Dub · Server", a
        // dual hoster) is MULTI — neutral, carrying
        // both sides — never whichever word matched
        // first and never unstated: reading it as Dub
        // made the walk skip it for a Sub viewer (and
        // vice versa) though it carries their side.
        if (dub && (hard || soft || sub)) return "multi"
        return when {
            hard -> "hard"
            soft -> "soft"
            sub -> "sub"
            dub -> "dub"
            "multi" in tokenSet -> "multi"
            else -> ""
        }
    }

    /**
     * Type evidence from a hoster URL, STRICT: whole
     * path segments / segment tokens and whole query
     * key-or-value tokens only — "/watch/sub/1",
     * "/embed/soft-sub", "?type=dub", "?dub=1" state a
     * type; "/dubai/", "/hardcore", "?next=/dub/" and
     * an opaque pipe id ("slug|1|sub|vid" — extension
     * data, not an address) state nothing. The host
     * itself is never evidence. Pure.
     */
    fun statedTypeFromHosterUrl(hosterUrl: String): String {
        val raw = hosterUrl.trim().lowercase()
        if (raw.isBlank() || raw == "no_hoster_list" ||
            '|' in raw
        ) {
            return ""
        }
        val isAddress = "://" in raw || raw.startsWith("/") ||
            raw.startsWith("./") || raw.startsWith("../") ||
            '/' in raw
        if (!isAddress) return ""
        val noFragment = raw.substringBefore('#')
        val path = noFragment.substringBefore('?')
        val query = noFragment.substringAfter('?', "")
        val pathOnly = if ("://" in path) {
            path.substringAfter("://")
                .substringAfter('/', "")
        } else {
            path.trimStart('/')
        }
        val words = mutableListOf<String>()
        // STRICT whole segments only: a segment that
        // IS a type word ("sub", "dub", "soft"), or
        // exactly a type compound ("soft-sub",
        // "hard-sub", "sub-dub"). A slug merely
        // containing a type token ("subbed-anime",
        // "dub-episode-1") states nothing.
        val segmentWords = setOf(
            "hard", "soft", "sub", "subs", "subbed",
            "dub", "dubbed", "hsub", "multi"
        )
        for (segment in pathOnly.split('/')) {
            val tokens = segment.split(Regex("[^a-z]+"))
                .filter { it.isNotEmpty() }
            when {
                tokens.size == 1 &&
                    tokens[0] in segmentWords ->
                    words += tokens[0]
                tokens == listOf("soft", "sub") ||
                    tokens == listOf("hard", "sub") ||
                    tokens == listOf("h", "sub") ||
                    tokens == listOf("sub", "dub") ||
                    tokens == listOf("dub", "sub") ->
                    words += tokens
            }
        }
        // Query: a type key naming a type value, or a
        // bare type key switched on (?dub=1). A value
        // under an unrelated key is not evidence.
        val typeKeys = setOf(
            "type", "audio", "subtype", "sub_type",
            "track", "mode"
        )
        val typeWords = setOf(
            "hard", "soft", "sub", "subs", "subbed",
            "dub", "dubbed", "hsub", "multi"
        )
        for (pair in query.split('&', ';')) {
            if (pair.isBlank()) continue
            val key = pair.substringBefore('=').trim()
            val value = pair.substringAfter('=', "").trim()
            when {
                key in typeKeys && value in typeWords ->
                    words += value
                key in typeWords &&
                    value in setOf("", "1", "true", "yes") ->
                    words += key
            }
        }
        return statedType(words.joinToString(" "))
    }

    /**
     * Opaque extension data is NEVER parsed for a
     * type (1.23.27): internalData / memo are the
     * extension's own private state (AnimeX-style
     * ids, tokens, JSON whose keys mean whatever
     * that extension meant) — mining "type=dub" out
     * of them invented Sub/Dub facts the source
     * never stated to the host and mis-sorted /
     * mis-gated servers. Identity may carry the
     * opaque value whole (hashed, unparsed); type
     * comes only from the hoster name and carried
     * video titles. Kept as a named door so no
     * caller re-invents the mining. Pure.
     */
    fun statedTypeFromKeyedText(text: String): String = ""

    /**
     * Status words a source stated for one server,
     * verbatim-ish, or "" when it stated none: a
     * bracketed/dashed status segment in the hoster
     * NAME ("Vid [Working]"), else a non-idle
     * hoster status name. internalData / memo are
     * opaque extension state and are never parsed
     * for status either (1.23.27). Nothing is
     * invented from silence. Pure.
     */
    fun hosterStatusText(
        hosterName: String,
        internalData: String = "",
        memoText: String = "",
        statusName: String = ""
    ): String {
        val statusWords = Regex(
            """\b(working|broken|dead|online|offline|""" +
                """ready|error|loading|slow|fast|down|up)\b""",
            RegexOption.IGNORE_CASE
        )
        val segment = Regex(
            """[\[(]([^\])]{1,40})[\])]|""" +
                """[-\u2013\u2014:]\s*([^-\u2013\u2014:]{1,40})$"""
        ).findAll(hosterName)
            .map {
                it.groupValues[1].ifBlank {
                    it.groupValues[2]
                }.trim()
            }
            .firstOrNull {
                statusWords.containsMatchIn(it)
            }
        if (!segment.isNullOrBlank()) return segment
        val status = statusName.trim()
        return if (status.isBlank() ||
            status.equals("IDLE", ignoreCase = true)
        ) {
            ""
        } else {
            status.lowercase()
                .replaceFirstChar { it.uppercase() }
        }
    }

    /** Stated type of one hoster: evidence ONLY from
     *  whole words in the hoster NAME, its stated
     *  status text, carried video titles, carried
     *  subtitle/audio track labels (separate subtitle
     *  tracks are soft-sub evidence; an audio label
     *  stating dub is dub evidence), and strict
     *  whole-segment hoster-URL tokens/query (see
     *  [statedTypeFromHosterUrl]). internalData / memo
     *  are opaque extension state and are NEVER
     *  parsed — the parameters stay so callers pass
     *  facts in one shape, and are deliberately
     *  unread. The name wins when it states a type;
     *  otherwise every other evidence source votes,
     *  both sides voting reads "multi" (neutral), and
     *  a specific soft/hard outranks generic sub on
     *  the same side. */
    fun statedTypeOf(
        hosterName: String,
        videoTitles: List<String> = emptyList(),
        internalData: String = "",
        memoText: String = "",
        statusText: String = "",
        hosterUrl: String = "",
        subtitleTrackLabels: List<String> = emptyList(),
        audioTrackLabels: List<String> = emptyList(),
        hasSubtitleTracks: Boolean = false
    ): String {
        val fromName = statedType(hosterName)
        if (fromName.isNotBlank()) return fromName
        val types = mutableListOf<String>()
        types += statedType(statusText)
        types += videoTitles.map { statedType(it) }
        types += subtitleTrackLabels.map { statedType(it) }
        types += audioTrackLabels.map { statedType(it) }
        // Separate subtitle files ride a soft-sub
        // server; their mere presence is that
        // evidence even when labels state only a
        // language.
        if (hasSubtitleTracks ||
            subtitleTrackLabels.isNotEmpty()
        ) {
            types += "soft"
        }
        types += statedTypeFromHosterUrl(hosterUrl)
        val stated = types.filter { it.isNotBlank() }
        if (stated.isEmpty()) return ""
        if ("multi" in stated) return "multi"
        val sides = stated.map { sideOf(it) }.toSet()
        if (sides.size > 1) return "multi"
        return stated.firstOrNull { it != "sub" }
            ?: stated.first()
    }

    /** Canonical language for a name token or a viewer
     *  preference value ("Hindi", "hin", "hi" all read
     *  "hindi"), or "" when the token names no known
     *  language. Two-letter codes are accepted only as a
     *  whole preference value, never inside a server name
     *  (a name token "hi" is not evidence). */
    private val LANGUAGE_TOKENS = mapOf(
        "hindi" to "hindi", "hin" to "hindi",
        "english" to "english", "eng" to "english",
        "telugu" to "telugu", "tel" to "telugu",
        "tamil" to "tamil", "tam" to "tamil",
        "malayalam" to "malayalam", "mal" to "malayalam",
        "kannada" to "kannada", "kan" to "kannada",
        "bengali" to "bengali", "ben" to "bengali",
        "marathi" to "marathi", "mar" to "marathi",
        "punjabi" to "punjabi", "pan" to "punjabi",
        "urdu" to "urdu", "urd" to "urdu",
        "gujarati" to "gujarati", "guj" to "gujarati",
        "japanese" to "japanese", "jpn" to "japanese",
        "korean" to "korean", "kor" to "korean",
        "chinese" to "chinese", "chi" to "chinese",
        "zho" to "chinese",
        "spanish" to "spanish", "spa" to "spanish",
        "portuguese" to "portuguese", "por" to "portuguese",
        "french" to "french", "fra" to "french",
        "german" to "german", "deu" to "german",
        "arabic" to "arabic", "ara" to "arabic",
        "italian" to "italian", "ita" to "italian",
        "russian" to "russian", "rus" to "russian",
        "indonesian" to "indonesian", "ind" to "indonesian",
        "thai" to "thai", "tha" to "thai",
        "vietnamese" to "vietnamese", "vie" to "vietnamese",
        "filipino" to "filipino", "fil" to "filipino",
        "tagalog" to "filipino",
        "turkish" to "turkish", "tur" to "turkish",
        "odia" to "odia", "ori" to "odia",
        "assamese" to "assamese", "asm" to "assamese"
    )

    /** Two-letter codes that ARE a plain language when a
     *  server states one as its own token (AniDB's ja/en
     *  hosters): Japanese/English/Korean/Chinese audio is
     *  first-class, never an unread code the walk, the
     *  pending rows and Quality grouping cannot see. The
     *  wider code table stays preference-only — tokens
     *  like "de"/"es"/"ta" are ordinary words inside
     *  other languages' server names and must not invent
     *  a language there. "hi" is handled in
     *  [statedLanguages]: Hindi only when no other
     *  language is named, else hearing-impaired. */
    private val NAME_CODE_TOKENS = mapOf(
        "ja" to "japanese", "en" to "english",
        "ko" to "korean", "zh" to "chinese"
    )

    private val LANGUAGE_CODES = mapOf(
        "hi" to "hindi", "en" to "english",
        "te" to "telugu", "ta" to "tamil",
        "ml" to "malayalam", "kn" to "kannada",
        "bn" to "bengali", "mr" to "marathi",
        "pa" to "punjabi", "ur" to "urdu",
        "gu" to "gujarati", "ja" to "japanese",
        "ko" to "korean", "zh" to "chinese",
        "es" to "spanish", "pt" to "portuguese",
        "fr" to "french", "de" to "german",
        "ar" to "arabic", "it" to "italian",
        "ru" to "russian", "id" to "indonesian",
        "th" to "thai", "vi" to "vietnamese",
        "tl" to "filipino", "tr" to "turkish",
        "or" to "odia", "as" to "assamese"
    )

    /** Every language a text states, canonical, sorted
     *  (a multi-audio row states several). Bare ja/en/
     *  ko/zh server tokens state their language plainly;
     *  "hi" states Hindi only beside no other language
     *  ("English HI" is hearing-impaired, not Hindi). */
    fun statedLanguages(text: String): List<String> {
        val tokens = text.lowercase()
            .split(Regex("[^a-z]+"))
            .filter { it.isNotBlank() }
        val named = tokens.mapNotNull {
            LANGUAGE_TOKENS[it] ?: NAME_CODE_TOKENS[it]
        }.distinct()
        val all = if (named.isEmpty() && "hi" in tokens) {
            named + "hindi"
        } else {
            named
        }
        return all.sorted()
    }

    /** First language a text states, by position
     *  ("English Hindi Dub" states English first),
     *  canonical, or "" when it states none. */
    fun firstStatedLanguage(text: String): String {
        val tokens = text.lowercase()
            .split(Regex("[^a-z]+"))
            .filter { it.isNotBlank() }
        val first = tokens.firstNotNullOfOrNull {
            LANGUAGE_TOKENS[it] ?: NAME_CODE_TOKENS[it]
        }
        if (first != null) return first
        return if ("hi" in tokens) "hindi" else ""
    }

    /** Plain display name of a canonical language
     *  ("japanese" -> "Japanese"); "" stays "". */
    fun plainLanguageName(canonical: String): String =
        canonical.trim().lowercase()
            .replaceFirstChar { it.uppercase() }

    /**
     * The plain row label for one server (pending /
     * failed / Quality): the source's own name, with its
     * stated language in plain words — "Japanese" for a
     * bare ja/jpn hoster, "AniDB · Japanese" when the
     * name states no language but its carried titles or
     * explicit internal data do, "Server" only when
     * nothing at all is stated. A language is never
     * invented and a code is never left for the viewer
     * to decode.
     */
    fun hosterDisplayLabel(
        hosterName: String,
        videoTitles: List<String> = emptyList(),
        internalData: String = ""
    ): String {
        val raw = hosterName.trim()
        val nameLangs = statedLanguages(raw)
        val langs = nameLangs.ifEmpty {
            videoTitles.flatMap { statedLanguages(it) }
                .distinct().sorted()
        }
        // internalData is opaque: never parsed for a
        // language either.
        val plain = langs.joinToString(" + ") {
            plainLanguageName(it)
        }
        if (raw.isBlank() || raw == "no_hoster_list") {
            return plain.ifBlank { "Server" }
        }
        // Name is only language/code/type/quality words
        // ("ja", "Japanese Dub", "eng 1080p"): the plain
        // language IS the label, said once.
        val dropWords = setOf(
            "hard", "soft", "sub", "subs", "subbed",
            "hsub", "dub", "dubbed", "multi", "auto",
            "audio", "subtitle", "subtitles", "server",
            "hi"
        )
        val rest = raw.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
            .filter {
                it !in dropWords &&
                    LANGUAGE_TOKENS[it] == null &&
                    NAME_CODE_TOKENS[it] == null &&
                    !Regex("""\d{3,4}p?""").matches(it)
            }
        if (rest.isEmpty()) {
            return plain.ifBlank { raw }
        }
        val hasBareCode = raw.lowercase()
            .split(Regex("[^a-z]+"))
            .any { it in NAME_CODE_TOKENS }
        return when {
            plain.isBlank() -> raw
            nameLangs.isEmpty() -> "$raw · $plain"
            hasBareCode &&
                !raw.contains(plain, ignoreCase = true) -> {
                val cleaned = raw.replace(
                    Regex(
                        """\b(ja|en|ko|zh)\b""",
                        RegexOption.IGNORE_CASE
                    ), " "
                ).replace(Regex("""[\s·|_-]+"""), " ")
                    .trim()
                if (cleaned.isBlank()) plain
                else "$cleaned · $plain"
            }
            else -> raw
        }
    }

    /** Typed hoster identity from the source's own facts
     *  (1.23.18): name as stated (blank/no-hoster-list
     *  reads unstated), plain display label, first stated
     *  language (name, then carried titles, then explicit
     *  internal data — plain words, never a code), stated
     *  type. Nothing is invented from silence. Pure. */
    fun hosterIdentity(
        hosterName: String,
        videoTitles: List<String> = emptyList(),
        internalData: String = "",
        memoText: String = ""
    ): HosterIdentity {
        val raw = hosterName.trim()
        val language = firstStatedLanguage(raw)
            .ifBlank {
                videoTitles.firstNotNullOfOrNull {
                    firstStatedLanguage(it)
                        .takeIf { lang -> lang.isNotBlank() }
                }.orEmpty()
            }
            // (internalData never parsed: opaque.)
        return HosterIdentity(
            name = if (raw == "no_hoster_list") "" else raw,
            displayLabel = hosterDisplayLabel(
                hosterName, videoTitles, internalData
            ),
            statedLanguage = plainLanguageName(language),
            statedType = statedTypeOf(
                hosterName, videoTitles, internalData,
                memoText
            )
        )
    }

    /**
     * One visible, selectable label per server identity:
     * same-named servers (two "AniDB" rows, Japanese and
     * English; two unnamed rows) never collapse into one
     * row and never share a label a hand pick cannot tell
     * apart. A duplicate label gains its host when hosts
     * differ, else a stable short mark from its own
     * identity — stable across refreshes, so a shown row
     * never renames under the viewer. Aligned with the
     * input; a repeated identity keeps its first label.
     */
    fun uniqueHosterLabels(
        identities: List<String>,
        labels: List<String>,
        hosts: List<String> = emptyList()
    ): List<String> {
        val base = identities.indices.map {
            labels.getOrNull(it)?.trim()
                ?.ifBlank { "Server" } ?: "Server"
        }
        val counts = base.groupingBy { it.lowercase() }
            .eachCount()
        val used = mutableSetOf<String>()
        val byIdentity = mutableMapOf<String, String>()
        return identities.indices.map { i ->
            byIdentity.getOrPut(identities[i]) {
                var label = base[i]
                if ((counts[label.lowercase()] ?: 0) > 1) {
                    val host = hosts.getOrNull(i)
                        ?.trim().orEmpty()
                    val hostCount = identities.indices.count {
                        base[it].equals(label, true) &&
                            hosts.getOrNull(it)?.trim()
                                .equals(host, true)
                    }
                    label = if (host.isNotBlank() &&
                        hostCount == 1
                    ) {
                        "$label · $host"
                    } else {
                        val mark = (identities[i].hashCode()
                            .toLong() and 0x7fffffffL) % 900 + 100
                        "$label #$mark"
                    }
                }
                var candidate = label
                var n = 2
                while (!used.add(candidate.lowercase())) {
                    candidate = "$label (${n++})"
                }
                candidate
            }
        }
    }


    // ---- Server health memory (1.23.16, row 634) ----
    /** What this device remembers about one server of one
     *  source: last playable answer, last failure, and the
     *  current failure streak. Ordering only — a dead
     *  server goes last but stays visible and tappable,
     *  and a hand pick never consults this rank. */
    data class ServerHealthMemory(
        val lastSuccessMs: Long = 0L,
        val lastFailMs: Long = 0L,
        val failStreak: Int = 0
    ) {
        fun onSuccess(nowMs: Long): ServerHealthMemory =
            copy(lastSuccessMs = nowMs, failStreak = 0)
        fun onFailure(nowMs: Long): ServerHealthMemory =
            copy(
                lastFailMs = nowMs,
                failStreak = failStreak + 1
            )
    }

    /** 0 remembered-working, 1 unknown/stale, 2 known-dead.
     *  Working proof holds a week; dead proof decays in
     *  6 hours (a fixed server earns its place back), and
     *  one fresh failure after a success is not yet dead. */
    fun serverHealthRank(
        memory: ServerHealthMemory?,
        nowMs: Long
    ): Int {
        if (memory == null) return 1
        val successFresh = memory.lastSuccessMs > 0L &&
            nowMs - memory.lastSuccessMs in
            0L..(7L * 24L * 60L * 60L * 1000L)
        val failFresh = memory.lastFailMs > 0L &&
            nowMs - memory.lastFailMs in
            0L..(6L * 60L * 60L * 1000L)
        return when {
            memory.lastFailMs > memory.lastSuccessMs &&
                failFresh &&
                (memory.failStreak >= 2 ||
                    !successFresh) -> 2
            successFresh &&
                memory.lastSuccessMs >= memory.lastFailMs -> 0
            else -> 1
        }
    }

    /** Timeout-shaped failure: slow, not dead. Health
     *  memory never strikes for these (fresh-review P2). */
    fun isTimeoutFailure(error: Throwable): Boolean {
        var cur: Throwable? = error
        while (cur != null) {
            val name = cur.javaClass.simpleName
            if (name.contains("Timeout", ignoreCase = true) ||
                name == "SocketTimeoutException" ||
                name == "InterruptedIOException"
            ) {
                return true
            }
            val msg = (cur.message ?: "").lowercase()
            if ("timed out" in msg || "timeout" in msg ||
                "took too long" in msg
            ) {
                return true
            }
            cur = cur.cause?.takeIf { it !== cur }
        }
        return false
    }

    // ---- Parallel hoster extraction (AniZen behaviour
    // target, own implementation): bounded concurrency,
    // fixed index slots, stable extension order, same
    // host serial, 429 stops launching. ----
    /** Manual play road concurrency: enough to load all
     *  servers fast, small enough for a weak box and a
     *  source's rate gate. Background/probe stays serial. */
    const val PARALLEL_HOSTERS_MANUAL = 3
    const val PARALLEL_HOSTERS_DRAIN = 2
    /** Brief wait for an in-flight preferred/remembered
     *  server before selecting a faster non-preferred
     *  success (early select ONCE, never re-sort live).
     *  Only a CHOSEN/remembered server earns this full
     *  grace; an extension-preferred flag or a plain
     *  in-flight sibling gets [FAST_GRACE_MS] — first
     *  success plays, the rest arrive through the drain
     *  (1.23.21 slow-loading proof). */
    const val PREFERRED_GRACE_MS = 1_200L
    const val FAST_GRACE_MS = 300L
    /** Brief collect of already-in-flight successes after
     *  the selecting success, so Quality is complete
     *  without holding first playback hostage. Same
     *  chosen/remembered rule as the grace. */
    const val INFLIGHT_COLLECT_MS = 800L

    /** Grace before selecting a faster success while
     *  another server is still in flight. Pure. */
    fun graceMs(chosenOrRememberedInFlight: Boolean): Long = 0L
    // Serial walk, first playable exits at once: no
    // grace wait for a sibling that was never opened
    // in parallel.

    /** Collect window for in-flight successes after the
     *  selecting success. Pure. */
    fun collectMs(chosenOrRememberedInFlight: Boolean): Long = 0L

    /**
     * May playlist post-processing (track recovery /
     * in-stream-audio strip) leave the play road for
     * the Quality drain? Only where first playback
     * loses nothing it needs: the representative
     * already carries subtitles, or its stated side
     * (hard/dub) needs none, AND no separate-audio
     * playlist rides it (the strip check protects the
     * merge there — that stays). A soft/unstated
     * representative with no subtitles keeps recovery
     * on the road: subtitles are the point of that
     * server. The drain road itself never defers.
     * Pure.
     */
    fun postProcessDeferrable(
        statedType: String,
        representativeHasSubtitles: Boolean,
        hasSeparateAudioPlaylist: Boolean,
        drainRoad: Boolean
    ): Boolean {
        if (drainRoad || hasSeparateAudioPlaylist) {
            return false
        }
        val side = sideOf(statedType.lowercase())
        return representativeHasSubtitles ||
            side == "dub" ||
            statedType.lowercase().contains("hard")
    }

    /** Play road serial only: one server at a time
     *  while finding what plays. The separate
     *  details fill (1.23.30) runs after playback
     *  starts under [detailsConcurrency] +
     *  [DetailsScheduler] (per-host 1, 429 stops
     *  all); it never rides this cap. */
    fun parallelHosterCap(manual: Boolean, drain: Boolean): Int = 1

    /** Adaptive tier cap: weak safe default, powerful
     *  unlocks heavier parallel; background stays 1. */
    fun parallelHosterCap(
        manual: Boolean,
        drain: Boolean,
        weak: Boolean,
        powerful: Boolean
    ): Int = 1

    /**
     * Drain concurrency: the behind-playback auto
     * drain stays gentle (weak 1 / strong 2 /
     * powerful 3) so first playback is never starved;
     * a Quality-open drain is the viewer's own hand
     * and gets the manual caps (weak 2 / strong 3 /
     * powerful 4), still bounded per root by
     * [perRootCap]. Either way rounds continue until
     * pending is empty — complete drain, no server
     * hidden behind a round cap. Pure.
     */
    fun drainHosterCap(
        manualOpen: Boolean,
        weak: Boolean,
        powerful: Boolean
    ): Int = 1

    /**
     * Is this hoster on the SOURCE's own root?
     * AniSnatch-shape sources name every server on
     * their own site (hosterUrl on the source domain,
     * or a relative path that resolves there): those
     * servers are distinct embeds behind one site,
     * not one extraction road, and serialising them
     * by generic/same-family lane collapsed the walk
     * past 35-50s. Evidence, in order: the hoster
     * host root equals the source base root; a
     * root-relative / relative-path hosterUrl (it
     * resolves against the source base); a carried
     * video on the source root when the hosterUrl
     * states no host. An opaque id (AnimeX's
     * slug|ep|type|provider — no slash, or a pipe
     * shape) is NOT source-root evidence: its road
     * stays exactly as it was. Pure.
     */
    fun isSourceRootHoster(
        sourceBaseUrl: String?,
        hosterUrl: String,
        carriedVideoUrls: List<String> = emptyList()
    ): Boolean {
        val sourceRoot = hostRoot(
            urlHost(sourceBaseUrl.orEmpty())
        )
        if (sourceRoot.isBlank()) return false
        val hosterRoot = hostRoot(urlHost(hosterUrl))
        if (hosterRoot.isNotBlank()) {
            return hosterRoot == sourceRoot
        }
        val raw = hosterUrl.trim()
        // Relative address: resolves on the source
        // site itself. Pipe-shaped / bare-token ids
        // are opaque extension data, never a path.
        if (raw.startsWith("/") ||
            raw.startsWith("./") ||
            raw.startsWith("../") ||
            (raw.contains('/') && '|' !in raw &&
                "://" !in raw)
        ) {
            return true
        }
        if (raw.isBlank() || raw == "no_hoster_list") {
            return carriedVideoUrls.any {
                hostRoot(urlHost(it)) == sourceRoot
            }
        }
        return false
    }

    /** Source-root segment for a serial key: the
     *  source base root, or the hoster/carried root
     *  when the base states none. Pure. */
    fun sourceRootOf(
        sourceBaseUrl: String?,
        hosterUrl: String,
        carriedVideoUrls: List<String> = emptyList()
    ): String = hostRoot(urlHost(sourceBaseUrl.orEmpty()))
        .ifBlank {
            hostRoot(urlHost(hosterUrl)).ifBlank {
                carriedVideoUrls.firstNotNullOfOrNull {
                    hostRoot(urlHost(it))
                        .takeIf { r -> r.isNotBlank() }
                }.orEmpty()
            }
        }

    /**
     * True when [hosterUrl] is an opaque extension id
     * (AnimeX slug|ep|type|provider, or a bare token):
     * non-blank, no host, not a relative path, not the
     * carried-videos placeholder. Opaque ids are data
     * for the extension's own fetch, never an address
     * the host may resolve, serialise by host, or
     * print raw. Pure.
     */
    fun isOpaqueHosterId(hosterUrl: String): Boolean {
        val raw = hosterUrl.trim()
        if (raw.isBlank() || raw == "no_hoster_list") {
            return false
        }
        if (urlHost(raw).isNotBlank()) return false
        if (raw.startsWith("/") || raw.startsWith("./") ||
            raw.startsWith("../")
        ) {
            return false
        }
        // Pipe shape, or a bare token with no path:
        // a relative path (watch/1) is an address.
        return '|' in raw || '/' !in raw
    }

    /** Parallel-launch serial key. Three roads:
     *  1. SOURCE-ROOT hosters (generic or same-family
     *     on the source's own domain): distinct
     *     identity per server, parallel under the
     *     per-root cap (weak 2 / strong 2 /
     *     powerful 3) — never one serial lane.
     *  2. EXTERNAL hosters: same family + language +
     *     Sub/Dub side serialises (one embed road, no
     *     hammering; AniDB Japanese and English are
     *     different lanes and may run together under
     *     the per-root cap); generic/language-only
     *     external names share one serial lane per
     *     host — no family evidence to tell apart.
     *  3. Opaque hoster ids (AnimeX slug|ep|type|
     *     provider, no host stated) keep a STABLE
     *     serial shape — root|family|language|side,
     *     the domain-key shape — whether or not
     *     carried videos state a host and whether or
     *     not the name is generic. The raw opaque id
     *     (pipes and all) never rides the key, and
     *     the lane never flips shape between the
     *     lazy and carried states of one hoster.
     *     Pure. */
    fun hostSerialKey(
        domainKey: String,
        hosterUrl: String,
        carriedVideoUrls: List<String> = emptyList(),
        hosterName: String = "",
        videoTitles: List<String> = emptyList(),
        internalData: String = "",
        sourceBaseUrl: String? = null,
        distinctId: String = ""
    ): String {
        if (isOpaqueHosterId(hosterUrl)) {
            // Already-stable domain key stands exactly
            // (named and generic opaque hosters alike);
            // only an unstable shape is rebuilt below.
            if (domainKey.count { it == '|' } == 3) {
                return domainKey
            }
            val root = domainKey.substringBefore('|')
                .takeIf { it.isNotBlank() } ?: "opaque"
            val family = serverFamily(hosterName)
            val familySegment = if (family.isNotBlank()) {
                family
            } else {
                val identity = distinctId.ifBlank {
                    hosterUrl.trim()
                }
                val mark = (identity.hashCode().toLong()
                    and 0x7fffffffL).toString(16)
                "generic:" + genericKey(hosterName) +
                    ":id:$mark"
            }
            val language = languageSegment(
                hosterName, videoTitles
            )
            val side = sideOf(
                statedTypeOf(
                    hosterName, videoTitles, internalData
                )
            ).ifBlank { "-" }
            return "$root|$familySegment|$language|$side"
        }
        if (isSourceRootHoster(
                sourceBaseUrl, hosterUrl, carriedVideoUrls
            )
        ) {
            val root = sourceRootOf(
                sourceBaseUrl, hosterUrl, carriedVideoUrls
            )
            if (root.isNotBlank()) {
                // Distinct identity, hashed: the raw
                // identity carries addresses/internal
                // data that must never ride a
                // Diagnostics line.
                val identity = distinctId.ifBlank {
                    domainKey + "|" + hosterUrl.trim() +
                        "|" + internalData
                }
                val mark = (identity.hashCode().toLong()
                    and 0x7fffffffL).toString(16)
                return "host:$root|src|id:$mark"
            }
        }
        val host = urlHost(hosterUrl).ifBlank {
            carriedVideoUrls.firstNotNullOfOrNull {
                urlHost(it).takeIf { h -> h.isNotBlank() }
            }.orEmpty()
        }
        val root = hostRoot(host)
        if (root.isBlank()) return domainKey
        val family = serverFamily(hosterName)
        if (family.isBlank()) {
            // External generic / language-only: one
            // serial lane per host, never parallel
            // guesses against an embed host.
            return "host:$root|generic"
        }
        val language = languageSegment(
            hosterName, videoTitles
        )
        val side = sideOf(
            statedTypeOf(
                hosterName, videoTitles, internalData
            )
        ).ifBlank { "-" }
        return "host:$root|$family|$language|$side"
    }

    /** Root segment of a serial key (per-root cap and
     *  same-host 429 cancellation read this). Opaque
     *  domain keys root at their first segment. */
    fun serialRootOf(serialKey: String): String =
        serialKey.substringBefore('|')

    /** Per-host-root parallel cap (1.23.18): weak 2,
     *  strong 2, powerful 3 — different family/language/
     *  side on one root may run together, never a flood. */
    fun perRootCap(weak: Boolean, powerful: Boolean): Int = 1

    /** Guarded hedge (1.23.18): strong/powerful MANUAL
     *  only, one extra same-domain candidate after ~7s
     *  with no success yet, never on weak, never after a
     *  429. Pure decision; the walk wires it. */
    const val HEDGE_DELAY_MS = 0L

    /** Never: hedging opens an unselected server
     *  beside the selected one. Serial tap-to-load
     *  only. Kept as a named door. */
    fun hedgeAllowed(
        manual: Boolean,
        weak: Boolean,
        elapsedMs: Long,
        hasSuccess: Boolean,
        rateLimited: Boolean,
        alreadyHedged: Boolean
    ): Boolean = false

    /**
     * Which launchable candidate may hedge (gate P1-6):
     * the hedge is ONE extra candidate on a root that is
     * already extracting, but it must still obey every
     * serial rule the normal batch obeys — a DISTINCT
     * serial lane (never the same family+language+side
     * lane already in flight), the per-root cap (a root
     * already at its cap launches nothing, hedge or
     * not), and the ~7 s wait is the AGE OF THE
     * CANDIDATE being hedged (oldest in-flight start on
     * that root), never the walk's age: a candidate
     * launched a breath ago after a slow server list is
     * not "stuck for 7 s". Strong/powerful manual only
     * ([hedgeAllowed]: never weak, never background,
     * never after a 429, once).
     *
     * SOURCE-ROOT exception (AniSnatch collapse): a
     * candidate in [sourceRootIndices] is a distinct
     * embed behind the source's own site, so after
     * ~7s it may hedge even into the same family/
     * generic lane and one past the per-root cap —
     * exactly one extra, still bounded, still never
     * weak/429/background. External embed lanes keep
     * every serial rule above. Pure.
     */
    fun hedgeCandidateIndex(
        candidateIndices: List<Int>,
        serialKeyOf: (Int) -> String,
        inFlightSerialKeys: Map<Int, String>,
        inFlightStartedAtMs: Map<Int, Long>,
        perRootCap: Int,
        nowMs: Long,
        manual: Boolean,
        weak: Boolean,
        hasSuccess: Boolean,
        rateLimited: Boolean,
        alreadyHedged: Boolean,
        sourceRootIndices: Set<Int> = emptySet()
    ): Int? = null
    // No hedge candidate exists: the next server is
    // asked only after this one answers, or by tap.

    /**
     * Same-host in-flight indices a 429 may cancel
     * (gate P1-1): only work still RUNNING on the
     * limited root. A sibling that already completed —
     * a success landed in the same done list, later in
     * iteration order than the 429 — is never cancelled
     * or discarded; it collects and is kept. Pure.
     */
    fun rateLimitCancelIndices(
        inFlightRoots: Map<Int, String>,
        completedIndices: Set<Int>,
        limitedRoot: String
    ): List<Int> = inFlightRoots.entries
        .filter {
            it.value == limitedRoot &&
                it.key !in completedIndices
        }
        .map { it.key }

    /**
     * Stable slot identity of one listed server
     * (1.23.27): the ORIGINAL list index plus an
     * unparsed fingerprint of name + address +
     * opaque internalData/memo carried whole.
     * Twins identical in every stated fact still
     * differ by index, so each listed slot shows
     * exactly once and a tap extracts exactly that
     * twin. Nothing here is parsed: no type, no
     * language and no status is read out of the
     * opaque values, and carried titles (which
     * change after extraction) never move the slot.
     * The bridge additionally pins the slot to the
     * hoster OBJECT at list time, so later mutation
     * of the object cannot rename its slot. Pure.
     */
    fun hosterPendingKey(
        hosterName: String,
        hosterUrl: String,
        internalData: String,
        carriedTitles: List<String>,
        hosterIndex: Int = -1,
        memoText: String = ""
    ): String {
        val fingerprint = listOf(
            hosterName.trim().lowercase(),
            hosterUrl.trim(),
            internalData,
            memoText
        ).joinToString("\u0001")
        val mark = (fingerprint.hashCode().toLong()
            and 0x7fffffffL).toString(16)
        return "slot:idx:$hosterIndex|fp:$mark"
    }

    /** One listed server slot's state, held BESIDE
     *  the extension object (1.23.27) — never
     *  written onto it. Writing status=ERROR onto
     *  the extension's hoster poisoned every later
     *  reuse of that object (the walk then skipped
     *  a server only WE had failed). */
    enum class SlotState {
        NOT_TRIED, LOADING, FAILED, READY, PLAYING
    }

    /** Slot accounting for one episode's server
     *  list: every listed slot is in exactly one
     *  bucket, so listed always equals
     *  ready + notTried + failed + playing. */
    data class SlotAccounting(
        val listed: Int = 0,
        val ready: Int = 0,
        val notTried: Int = 0,
        val failed: Int = 0,
        val playing: Int = 0,
        // Loading slots are a sub-count OF notTried
        // (asked, no answer yet — neither ready nor
        // failed), so the headline accounting stays
        // listed = ready + notTried + failed + playing
        // with loading <= notTried.
        val loading: Int = 0
    ) {
        val balanced: Boolean
            get() = listed ==
                ready + notTried + failed + playing &&
                loading in 0..notTried && playing <= 1

        fun line(): String =
            "slots listed=$listed ready=$ready " +
                "notTried=$notTried loading=$loading " +
                "failed=$failed playing=$playing"
    }

    /**
     * Ledger of listed slots and their states
     * (1.23.27). Registering the same slot twice
     * never double-counts it; a state move replaces
     * the slot's one bucket, so accounting stays
     * balanced by construction and twins (distinct
     * slot ids) each count once. Pure, thread-safe.
     */
    class SlotLedger {
        private val states =
            java.util.concurrent.ConcurrentHashMap<
                String, SlotState>()
        private val lock = Any()

        /** List a slot if new; an already-listed
         *  slot keeps its current state. Registering
         *  as PLAYING demotes any other playing slot. */
        fun register(
            slotId: String,
            state: SlotState = SlotState.NOT_TRIED
        ) {
            if (slotId.isBlank()) return
            synchronized(lock) {
                if (states.putIfAbsent(slotId, state) ==
                    null && state == SlotState.PLAYING
                ) {
                    demoteOthersLocked(slotId)
                }
            }
        }

        /** Move a listed slot to [state] (listing
         *  it first when unknown). PLAYING always
         *  routes through [markPlaying] so two slots
         *  can never both count as playing. */
        fun mark(slotId: String, state: SlotState) {
            if (slotId.isBlank()) return
            if (state == SlotState.PLAYING) {
                markPlaying(slotId)
                return
            }
            synchronized(lock) { states[slotId] = state }
        }

        /** This slot is THE playing one: every other
         *  PLAYING slot demotes to READY (it answered
         *  and stays pickable), so playing <= 1 by
         *  construction, however many roads mark. */
        fun markPlaying(slotId: String) {
            if (slotId.isBlank()) return
            synchronized(lock) {
                demoteOthersLocked(slotId)
                states[slotId] = SlotState.PLAYING
            }
        }

        private fun demoteOthersLocked(keepSlotId: String) {
            for ((id, state) in states) {
                if (id != keepSlotId &&
                    state == SlotState.PLAYING
                ) {
                    states[id] = SlotState.READY
                }
            }
        }

        /** Back to not-tried after a cancel / 429 /
         *  deadline restore — unless the slot is
         *  already ready/playing and only its
         *  deferred variants are pending, in which
         *  case it keeps counting once as ready. */
        fun restore(slotId: String, deferredOnly: Boolean) {
            if (slotId.isBlank()) return
            synchronized(lock) {
                val current = states[slotId]
                if (deferredOnly &&
                    (current == SlotState.READY ||
                        current == SlotState.PLAYING)
                ) {
                    return
                }
                states[slotId] = SlotState.NOT_TRIED
            }
        }

        fun stateOf(slotId: String): SlotState? =
            states[slotId]

        fun slotIds(): Set<String> = states.keys.toSet()

        fun accounting(): SlotAccounting =
            synchronized(lock) {
                var ready = 0
                var notTried = 0
                var failed = 0
                var playing = 0
                var loading = 0
                for (state in states.values) {
                    when (state) {
                        SlotState.READY -> ready++
                        SlotState.NOT_TRIED -> notTried++
                        SlotState.LOADING -> {
                            notTried++
                            loading++
                        }
                        SlotState.FAILED -> failed++
                        SlotState.PLAYING -> playing++
                    }
                }
                SlotAccounting(
                    listed = states.size,
                    ready = ready,
                    notTried = notTried,
                    failed = failed,
                    playing = playing,
                    loading = loading
                )
            }
    }

    /** Details-fill concurrency (1.23.30, owner
     *  rule superseding tap-only): every listed
     *  server's DETAILS (quality/type/audio/
     *  subtitle facts) fill in the background like
     *  other apps, bounded small — weak 1, normal
     *  2, powerful 3 max — and only the watched
     *  server ever plays fully. Pure. */
    fun detailsConcurrency(
        weak: Boolean, powerful: Boolean
    ): Int = when {
        // 1.23.35: details never compete with the
        // watched stream — weak/normal 1, powerful 2.
        powerful && !weak -> 2
        else -> 1
    }
    /** Default buffered-ahead threshold for the
     *  details fill: the Standard/Generous shape.
     *  A caller on the Light buffer preset (15s min
     *  / 30s max) passes its preset threshold —
     *  requiring 30s ahead there meant the fill
     *  effectively never launched early. */
    const val DETAILS_FILL_BUFFERED_MS = 30_000L

    /** Details fill launches only with a real buffer,
     *  never on first frame: [bufferedThresholdMs]
     *  ahead (the viewer's buffer-preset threshold;
     *  default keeps the old 30s for existing
     *  callers), or halfway through the episode
     *  WITH a minimum buffer still ahead
     *  ([DRAIN_MIN_BUFFERED_AHEAD_MS], capped by the
     *  threshold itself). Halfway alone is not
     *  enough: at halfway with an empty buffer the
     *  fill would compete with a rebuffering stream
     *  — exactly what the gate exists to prevent. */
    fun detailsFillDue(
        bufferedAheadMs: Long,
        positionMs: Long,
        durationMs: Long,
        bufferedThresholdMs: Long = DETAILS_FILL_BUFFERED_MS
    ): Boolean {
        val threshold = bufferedThresholdMs.coerceAtLeast(1L)
        if (bufferedAheadMs >= threshold) return true
        val halfwayFloor = minOf(
            DRAIN_MIN_BUFFERED_AHEAD_MS, threshold
        )
        return durationMs > 0L &&
            positionMs >= durationMs / 2 &&
            bufferedAheadMs >= halfwayFloor
    }

    /** Same-source failover bound (1.23.30):
     *  before other sources, at most this many
     *  untried same-source servers are tried,
     *  serially; a 429 stops the walk at once. */
    const val SAME_SOURCE_FAILOVER_MAX = 3

    /**
     * Details-fill scheduler (1.23.30): hands out
     * listed slots under a small concurrency cap
     * with at most ONE in flight per host lane
     * (the stated hoster host, else the source
     * host — an opaque id is never guessed into
     * its own lane). Pausing (playback buffering)
     * launches nothing new; in-flight slots finish
     * and release. A 429 stops ALL further
     * launches at once; cancel does the same.
     * Each slot is handed out exactly once, in
     * listed order subject to the host lane. Pure.
     */
    class DetailsScheduler(
        slots: List<Pair<String, String>>,
        cap: Int
    ) {
        private val cap = cap.coerceIn(1, 3)
        private val queue = ArrayDeque(
            slots.filter { it.first.isNotBlank() }
                .distinctBy { it.first }
        )
        private val running =
            mutableMapOf<String, String>()
        val total: Int = queue.size
        var attempted: Int = 0
            private set
        var stopped: Boolean = false
            private set
        var rateLimited: Boolean = false
            private set
        @Volatile var paused: Boolean = false

        /** Next slot allowed to launch now, or
         *  null when capped, host-blocked, paused
         *  or stopped. A host-blocked head never
         *  blocks a later slot on a free lane. */
        @Synchronized
        fun tryAcquire(): String? {
            if (stopped || paused ||
                running.size >= cap
            ) {
                return null
            }
            val lanes = running.values.toSet()
            val next = queue.firstOrNull {
                it.second !in lanes
            } ?: return null
            queue.remove(next)
            running[next.first] = next.second
            attempted++
            return next.first
        }

        /** One slot finished. A 429 stops every
         *  further launch; slots already in flight
         *  still release normally. */
        @Synchronized
        fun release(slotId: String, rateLimited: Boolean) {
            running.remove(slotId)
            if (rateLimited) {
                this.rateLimited = true
                stopped = true
                queue.clear()
            }
        }

        @Synchronized
        fun cancel() {
            stopped = true
            queue.clear()
        }

        @Synchronized
        fun isDone(): Boolean =
            queue.isEmpty() && running.isEmpty()

        @Synchronized
        fun remaining(): Int = queue.size

        @Synchronized
        fun runningCount(): Int = running.size
    }

    /** Manual-tap breaker wait (1.23.27): ONLY a
     *  429 that this exact slot or its host
     *  actually met may refuse the viewer's tap,
     *  with a plain wait. A source-wide breaker
     *  from another server/host never refuses an
     *  untouched server — the tap gets a fresh
     *  manual budget and asks exactly that server.
     *  Pure. */
    fun manualTapWaitSeconds(
        slotRateLimitWaitSeconds: Long,
        hostRateLimitWaitSeconds: Long
    ): Long = maxOf(
        slotRateLimitWaitSeconds.coerceAtLeast(0L),
        hostRateLimitWaitSeconds.coerceAtLeast(0L)
    )

    /** Identity-aware video key (gate P1-3): the
     *  bridge dedupe key plus the hoster identity, so
     *  Japanese and English choices sharing URL, title
     *  and tracks never collapse or overwrite each
     *  other in a registry, a parked set or a merge.
     *  Pure. */
    fun videoIdentityKey(
        dedupeKey: String,
        identityKey: String,
        // Master+pin segment (1.23.37 review): Auto
        // and a pinned height of one master can
        // share URL/title/tracks; the pin is part
        // of identity. Blank appends nothing, so
        // pin-less keys read exactly as before.
        pinKey: String = ""
    ): String = dedupeKey + "|hoster:" + identityKey +
        if (pinKey.isBlank()) "" else "|pin:" + pinKey

    /** Display label with its uniqueness suffixes
     *  removed (gate P1-7): a trailing " (2)" copy
     *  mark, " #456" stable mark or " · host" mark is
     *  presentation, never identity — matching a
     *  dropped row to its pending retry must not fail
     *  because the two lists numbered the same server
     *  differently. A language suffix ("· Japanese")
     *  is identity and stays. Pure. */
    fun stripServerDisplaySuffix(label: String): String {
        var out = label.trim()
        while (true) {
            val stripped = out
                .replace(Regex("""\s+\(\d+\)$"""), "")
                .replace(Regex("""\s+#\d+$"""), "")
                .replace(
                    Regex(
                        """\s+·\s+[a-zA-Z0-9-]+""" +
                            """(\.[a-zA-Z0-9-]+)+$"""
                    ),
                    ""
                )
                .trim()
            if (stripped == out) return out
            out = stripped
        }
    }

    /** Match key of one server row label (gate P1-7):
     *  whole-name key (language included) of the label
     *  with display suffixes stripped, so "AniDB (2)",
     *  "AniDB #456" and "AniDB · cdn.example.com" are
     *  the same server while Japanese and English rows
     *  stay different. Pure. */
    fun serverRowMatchKey(label: String): String =
        serverNameKey(stripServerDisplaySuffix(label))

    /** Language agreement for server-row identity:
     *  stated languages must agree before one row may
     *  hide or stand in for another. Both unstated
     *  agrees; one side unstated never agrees with a
     *  stated language. Pure. */
    fun serverLanguagesAgree(
        a: String,
        b: String
    ): Boolean {
        val langsA = statedLanguages(
            stripServerDisplaySuffix(a)
        )
        val langsB = statedLanguages(
            stripServerDisplaySuffix(b)
        )
        return if (langsA.isEmpty() || langsB.isEmpty()) {
            langsA.isEmpty() && langsB.isEmpty()
        } else {
            langsA.containsAll(langsB) ||
                langsB.containsAll(langsA)
        }
    }

    /**
     * The pending label a dropped row's retry extracts
     * (gate P1-7): matched by identity (match key +
     * language agreement), never by display suffix,
     * and the Nth duplicate dropped row resolves the
     * Nth matching pending row — two same-named failed
     * servers each keep their own tappable retry
     * instead of both pointing at the first, or at
     * nothing because "(2)" never equals "#456".
     * Null when no pending row is this server. Pure.
     */
    fun droppedRetryPick(
        droppedLabels: List<String>,
        droppedIndex: Int,
        pendingLabels: List<String>
    ): String? {
        val dropped = droppedLabels
            .getOrNull(droppedIndex) ?: return null
        val key = serverRowMatchKey(dropped)
        if (key.isBlank()) return null
        val candidates = pendingLabels.filter {
            serverRowMatchKey(it) == key &&
                serverLanguagesAgree(it, dropped)
        }
        val nth = droppedLabels
            .take(droppedIndex)
            .count {
                serverRowMatchKey(it) == key &&
                    serverLanguagesAgree(it, dropped)
            }
        return candidates.getOrNull(nth)
    }

    /** Manual 429 retry (gate P1-9): never on the
     *  stream road — retrying that block re-runs the
     *  WHOLE walk (server list + every extraction)
     *  behind a rate limit. The stream road stops and
     *  says plainly to wait. A manual catalog tap may
     *  still retry once after the stated wait. Pure. */
    fun manualRateLimitRetryAllowed(
        streamRoad: Boolean
    ): Boolean = !streamRoad

    /** Next batch indices: earliest stable-order indices
     *  not yet launched, at most [cap] in flight, never
     *  two of the same serial key in one batch. Callers
     *  pass [hostSerialKey] as the domain. Pure. */
    fun parallelBatch(
        candidateIndices: List<Int>,
        domainOf: (Int) -> String,
        inFlightDomains: Set<String>,
        cap: Int
    ): List<Int> = parallelBatchTiered(
        candidateIndices, domainOf, inFlightDomains,
        cap, perRootCap = Int.MAX_VALUE
    )

    /** Tiered batch (1.23.18): [parallelBatch] plus the
     *  per-host-root cap — in-flight roots count too, so
     *  a root already at its cap launches nothing more
     *  however many serial lanes it has free. Pure. */
    fun parallelBatchTiered(
        candidateIndices: List<Int>,
        domainOf: (Int) -> String,
        inFlightDomains: Set<String>,
        cap: Int,
        perRootCap: Int
    ): List<Int> {
        // Serial: at most ONE candidate launches, and
        // never beside one already in flight. The
        // batch machinery is neutered to a sequential
        // next-candidate pick.
        if (cap <= 0 || inFlightDomains.isNotEmpty()) {
            return emptyList()
        }
        val next = candidateIndices.firstOrNull()
            ?: return emptyList()
        return listOf(next)
    }

    /** Soft-subtitle donor rank for the Quality drain
     *  (1.23.16, row 633): a server that can lend soft
     *  subtitle files to the playing link drains before a
     *  no-subtitle server, inside the same bounded drain
     *  (no extra rounds, no extra hosters). Hard-sub and
     *  Dub servers never count as donors. */
    fun softDonorRank(
        hosterName: String,
        videoTitles: List<String>,
        carriesSubtitleTracks: Boolean
    ): Int {
        val type = statedTypeOf(hosterName, videoTitles)
        // Donor ordering only: a bare "Soft" / "Hard"
        // server word ("Yuki Soft") is donor evidence
        // here even though statedType (the walk's
        // Sub/Dub gate) rightly needs "soft sub".
        val bare = (hosterName + " " +
            videoTitles.joinToString(" ")).lowercase()
        return when {
            type == "hard" || type == "dub" -> 2
            type == "soft" -> 0
            type == "sub" &&
                carriesSubtitleTracks -> 0
            Regex("""\bsoft\b""").containsMatchIn(bare) -> 0
            carriesSubtitleTracks -> 0
            Regex("""\bhard\b""").containsMatchIn(bare) -> 2
            else -> 1
        }
    }

    // ---- Resolve-preferred-only (1.23.16, row 635) ----
    data class ResolveCandidate(
        val preferred: Boolean,
        val groupKey: String,
        val score: Int = 0,
        /** The source already finished this video
         *  (link/headers/tracks final, no resolve
         *  round trip). A tie-break only, after
         *  [score]: an initialized variant at the
         *  same score is the representative, because
         *  it plays without burning a resolve share
         *  or risking the link on a resolve the
         *  source never asked for — but a higher-
         *  scored uninitialized variant still wins,
         *  so quality preference is never overridden
         *  by readiness alone. Default false keeps
         *  existing constructions compiling. */
        val initialized: Boolean = false
    )

    /** Which videos resolve NOW on the play road: the
     *  preferred video and one representative per
     *  type/language group (highest score in the
     *  group, initialized breaking a score tie).
     *  The other resolution variants defer to the Quality
     *  drain instead of burning serial resolve shares
     *  before first playback. Without deferral (drain /
     *  hand pick) every video resolves. */
    fun resolveNowIndices(
        candidates: List<ResolveCandidate>,
        deferVariants: Boolean
    ): Set<Int> {
        if (!deferVariants || candidates.size <= 1) {
            return candidates.indices.toSet()
        }
        val out = mutableSetOf<Int>()
        candidates.forEachIndexed { index, candidate ->
            if (candidate.preferred) out += index
        }
        val byGroup = candidates.withIndex()
            .groupBy { it.value.groupKey }
        for ((_, group) in byGroup) {
            val representative = group.maxWithOrNull(
                compareBy<IndexedValue<ResolveCandidate>> {
                    if (it.value.preferred) 1 else 0
                }.thenBy { it.value.score }
                    // Initialized breaks a score tie
                    // only (see ResolveCandidate):
                    // ready-to-play beats needs-resolve
                    // at equal quality, never above it.
                    .thenBy {
                        if (it.value.initialized) 1 else 0
                    }
                    .thenBy { -it.index }
            )
            representative?.let { out += it.index }
        }
        if (out.isEmpty()) out += 0
        return out
    }

    /**
     * Plain reason a failed server didn't answer, from
     * its failure text (Diagnostics keeps the full text;
     * the Quality/Server row says this). Never a raw
     * class name, never a bare "Error".
     */
    fun failedPlainReason(detail: String): String {
        val text = detail.lowercase()
        val http = Regex(
            """\b(?:http(?:\s+error)?|response\s+code)\s*[:=]?\s*(\d{3})(?!\d)"""
        ).find(text)?.groupValues?.get(1)
        return when {
            "abandoncaprefusal" in text ||
                "earlier calls inside this source" in text ->
                "Wasn't tried — earlier calls are still running"
            http == "429" || "too many requests" in text ||
                "rate limit" in text || "rate-limit" in text ->
                "Rate-limited — wait before trying this server again"
            "unusable link shape" in text ||
                "link player can't use" in text ||
                "expected url scheme" in text ||
                "no scheme was found" in text ->
                "Gave a link the player can't use"
            "cf-mitigated" in text ||
                "cloudflare check" in text ||
                "security check" in text ||
                "verify you are human" in text ->
                "Needs Unlock — this server put up a browser check"
            "timeout" in text || "timed out" in text ||
                "took too long" in text ->
                "Took too long to answer"
            http == "401" || http == "403" ->
                "Refused the request (HTTP $http)"
            http == "404" || http == "410" ->
                "Said this is gone (HTTP $http)"
            http != null && http.toInt() in 500..599 ->
                "The server itself had a problem (HTTP $http)"
            "unknownhost" in text ||
                "couldn't reach" in text ||
                "could not reach" in text ->
                "Couldn't reach this server"
            "ssl" in text || "certificate" in text ->
                "The secure connection to this server failed"
            "connectexception" in text ||
                "socketexception" in text ||
                "eofexception" in text ||
                "connection" in text && "broke" in text ->
                "The connection to this server broke"
            "gave no videos" in text ||
                "no playable" in text ||
                "no videos" in text ||
                "returned nothing" in text ||
                "blank address" in text ||
                "could not resolve" in text ->
                "Gave no playable link"
            "unsupportedoperation" in text ||
                "notimplemented" in text ||
                "not supported" in text ->
                "This server isn't supported yet"
            else -> "Didn't answer"
        }
    }

    // ---- Master-playlist qualities (all heights) ----
    /** Plain bitrate words for a rendition whose
     *  height the master never stated: "2.5 Mbps" /
     *  "800 kbps", rounded, never an invented height.
     *  No bandwidth either reads honestly unstated. */
    fun masterBitrateLabel(bandwidth: Long): String =
        when {
            bandwidth >= 1_000_000L -> {
                val mbps = bandwidth / 100_000L
                val whole = mbps / 10L
                val tenth = mbps % 10L
                if (tenth == 0L) {
                    "$whole Mbps"
                } else {
                    "$whole.$tenth Mbps"
                }
            }
            bandwidth > 0L ->
                "${(bandwidth + 500L) / 1_000L} kbps"
            else -> "Quality not stated"
        }

    /** One rendition a master playlist declares. [uri]
     *  is evidence for Diagnostics/verification only —
     *  playback NEVER uses it bare; a quality row plays
     *  the master with its choice pinned, so separate
     *  audio/subtitle renditions (EXT-X-MEDIA) and ABR
     *  fallback survive every pick. [height] > 0 is a
     *  stated height. [height] < 0 is the bandwidth-only
     *  shape (no RESOLUTION stated): its magnitude is
     *  the stated bitrate in kbps, kept distinct per
     *  bitrate so downstream rows keyed by height never
     *  collapse two bitrate choices into one — it is
     *  NEVER a height and never labelled as one; the
     *  row reads by [label] and pins by bandwidth. */
    data class MasterRendition(
        val height: Int,
        val bandwidth: Long,
        val uri: String,
        val codecs: String = "",
        val audioGroup: String = "",
        val subtitlesGroup: String = "",
        val closedCaptionsGroup: String = "",
        val frameRate: String = "",
        val videoRange: String = "",
        val stableVariantId: String = ""
    ) {
        /** Full stated identity: codec/audio-group
         *  twins at one height are distinct. */
        val identity: String
            get() = listOf(
                height, bandwidth, uri, codecs,
                audioGroup, subtitlesGroup,
                closedCaptionsGroup, frameRate,
                videoRange, stableVariantId
            ).joinToString("|")
        val label: String
            get() = when {
                height > 0 -> "${height}p"
                bandwidth > 0 -> masterBitrateLabel(bandwidth)
                else -> "Quality"
            }
    }

    /** One quality choice of one server: a pinned
     *  [height], a bandwidth-only row ([height] < 0,
     *  magnitude = kbps, pinned by [bandwidth] and
     *  labelled by bitrate), or Auto ([height] null,
     *  adaptive). The UI renders these under their
     *  server; the player pins the choice on the
     *  master stream, never a bare variant URL. */
    data class MasterQualityRow(
        val height: Int?,
        val bandwidth: Long,
        val isAuto: Boolean,
        val identity: String = "",
        val codecs: String = "",
        val audioGroup: String = "",
        val subtitlesGroup: String = ""
    ) {
        val label: String
            get() = when {
                isAuto -> "Auto"
                height != null && height > 0 ->
                    "${height}p"
                // Factless (height 0, no bandwidth)
                // is never "0p" and never an invented
                // height/bitrate.
                height == 0 && bandwidth <= 0L ->
                    "Quality not stated"
                else -> masterBitrateLabel(bandwidth)
            }
    }

    /** EXT-X-STREAM-INF attributes as a map: spaces
     *  around keys/values and quoted values are
     *  accepted, and commas inside a quoted value
     *  (CODECS="avc1…,mp4a…") never split an
     *  attribute. Keys read upper-case. Pure. */
    private fun masterAttributes(
        line: String
    ): Map<String, String> {
        val body = line.substringAfter(':', "")
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var quoted = false
        for (ch in body) {
            when {
                ch == '"' || ch == '\'' ->
                    quoted = !quoted
                ch == ',' && !quoted -> {
                    parts += current.toString()
                    current.clear()
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotBlank()) {
            parts += current.toString()
        }
        return parts.mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) {
                null
            } else {
                part.substring(0, eq).trim()
                    .uppercase() to
                    part.substring(eq + 1).trim()
                        .trim('"', '\'').trim()
            }
        }.toMap()
    }

    /**
     * Renditions declared by an HLS master playlist
     * text: one per stated height (highest bandwidth
     * wins), best first, then bandwidth-only
     * renditions (no RESOLUTION) best bitrate first
     * as bitrate-labelled rows — never dropped and
     * never given an invented height. Empty when the
     * text is not a master (no EXT-X-STREAM-INF) or
     * declares neither heights nor bandwidths — a
     * variant playlist, a disguised non-playlist and
     * a media playlist all read empty, never invented
     * rows. EXT-X-MEDIA renditions do NOT refuse the
     * parse: rows play master+pin, so those tracks
     * stay in-stream. Pure.
     */
    fun parseMasterRenditions(
        text: String
    ): List<MasterRendition> {
        if ("#EXT-X-STREAM-INF" !in text) return emptyList()
        val lines = text.lineSequence()
            .map { it.trim() }.toList()
        val found = mutableListOf<MasterRendition>()
        for (i in lines.indices) {
            val line = lines[i]
            if (!line.startsWith("#EXT-X-STREAM-INF")) {
                continue
            }
            val attrs = masterAttributes(line)
            val statedHeight = attrs["RESOLUTION"]
                ?.let { resolution ->
                    Regex("""(\d+)\s*[xX\u00d7]\s*(\d+)""")
                        .find(resolution)
                        ?.groupValues?.get(2)
                        ?.toIntOrNull()
                }?.takeIf { it > 0 }
            val bandwidth = (
                attrs["BANDWIDTH"]
                    ?: attrs["AVERAGE-BANDWIDTH"]
                )?.filter { it.isDigit() }
                ?.toLongOrNull() ?: 0L
            // 1.23.33 show-ALL: fact-less variant is
            // still a real URI (may be the 720p) —
            // keep as height-0 row, never invent. (uri
            // read below; guard moved after uri.)
            val uri = lines.drop(i + 1)
                .firstOrNull {
                    it.isNotBlank() && !it.startsWith("#")
                } ?: continue
            // Bandwidth-only identity: negative kbps
            // (see MasterRendition) — distinct per
            // bitrate, never read as a height.
            val height = statedHeight
                ?: if (bandwidth <= 0L) 0 else -((bandwidth / 1_000L)
                    .coerceAtLeast(1L)
                    .coerceAtMost(Int.MAX_VALUE.toLong())
                    .toInt())
            found += MasterRendition(
                height, bandwidth, uri,
                codecs = attrs["CODECS"].orEmpty(),
                audioGroup = attrs["AUDIO"].orEmpty(),
                subtitlesGroup =
                    attrs["SUBTITLES"].orEmpty(),
                closedCaptionsGroup =
                    attrs["CLOSED-CAPTIONS"].orEmpty(),
                frameRate =
                    attrs["FRAME-RATE"].orEmpty(),
                videoRange =
                    attrs["VIDEO-RANGE"].orEmpty(),
                stableVariantId =
                    attrs["STABLE-VARIANT-ID"].orEmpty()
            )
        }
        // 1.23.33: exact-duplicate collapse only.
        // Same-height codec/bitrate/audio-group
        // variants are distinct choices, kept.
        val deduped = found.distinctBy { it.identity }
        val byHeight = deduped.filter { it.height > 0 }
            .sortedWith(compareByDescending<MasterRendition> { it.height }
                .thenByDescending { it.bandwidth })
        val byBitrate = deduped.filter { it.height < 0 }
            .sortedByDescending { it.bandwidth }
        val factless = deduped.filter { it.height == 0 }
        return byHeight + byBitrate + factless
    }

    /**
     * Quality rows for one master: every declared
     * height best-first, then every bandwidth-only
     * row by bitrate, Auto last as its own honest
     * row. Factless renditions make no pinned row
     * (Auto represents them; never "0p"). Fewer
     * than two renditions is no new
     * choice (a single-rendition master gains nothing
     * from a pin + Auto pair) and reads empty — the
     * stated row stands exactly as the source gave
     * it, whatever its label said. Pure.
     */
    fun masterQualityRows(
        renditions: List<MasterRendition>
    ): List<MasterQualityRow> {
        if (renditions.size < 2) return emptyList()
        // Factless renditions (no height, no
        // bandwidth) cannot be pinned — there is
        // no fact to pin by — so they make no row
        // of their own and never read "0p". The
        // Auto row (the master itself, adaptive)
        // is their honest representation; nothing
        // is invented for them. One real height
        // plus a factless sibling therefore still
        // expands to that height + Auto, while an
        // all-factless master makes no rows and
        // the stated row stands untouched.
        val pinned = renditions.filter {
            it.height != 0 || it.bandwidth > 0L
        }
        if (pinned.isEmpty()) return emptyList()
        // A lone pinned rendition with no factless
        // sibling is the single-rendition master:
        // no new choice, no invented Auto pair.
        if (pinned.size == 1 &&
            pinned.size == renditions.size
        ) {
            return emptyList()
        }
        return pinned.map {
            MasterQualityRow(
                it.height, it.bandwidth, false,
                identity = it.identity,
                codecs = it.codecs,
                audioGroup = it.audioGroup,
                subtitlesGroup = it.subtitlesGroup
            )
        } + MasterQualityRow(null, 0L, true)
    }

    // ---- Failed server: whose fault, plainly ----
    /** Whose side a failed/untried server sits on. */
    enum class ServerFault { SERVER, OURS }

    /**
     * One failed (or never-asked) server's verdict as
     * data for the Server tab + Diagnostics: whose
     * fault, a plain short reason (five words or
     * fewer, for the collapsed failed rows), whether
     * a hand retry can honestly help, whether it was
     * never asked at all, and whether Unlock may be
     * offered. A 429 is the server's, says wait, and
     * NEVER earns Unlock or an automatic retry.
     */
    data class FailedServerVerdict(
        val fault: ServerFault,
        val shortReason: String,
        val retryable: Boolean,
        val neverAsked: Boolean = false,
        val unlockAllowed: Boolean = false,
        val httpStatus: Int? = null
    )

    /**
     * Classify one server failure from its evidence.
     * [asked] false = the walk never extracted it
     * (cap/lane/lazy pending/domain-skip/breaker):
     * ours, not tried, tappable. [headersStated]
     * separates a 403 we caused (the request went out
     * without the server's stated headers) from a 403
     * with correct headers (the server refused; a
     * browser check may earn Unlock). Unknown headers
     * on a 403 read ours-ish — we cannot prove we
     * asked correctly. Pure.
     */
    fun classifyFailedServer(
        detail: String,
        httpStatus: Int? = null,
        headersStated: Boolean? = null,
        asked: Boolean = true
    ): FailedServerVerdict {
        val text = detail.lowercase()
        val http = httpStatus ?: Regex(
            """\b(?:http(?:\s+error)?|response\s+code)\s*[:=]?\s*(\d{3})(?!\d)"""
        ).find(text)?.groupValues?.get(1)?.toIntOrNull()
        fun verdict(
            fault: ServerFault,
            reason: String,
            retryable: Boolean,
            neverAsked: Boolean = false,
            unlock: Boolean = false
        ) = FailedServerVerdict(
            fault, reason, retryable, neverAsked, unlock,
            http
        )
        return when {
            // 429 outranks everything, even a challenge
            // word beside it: stop, wait, never Unlock,
            // never an automatic retry.
            http == 429 || "too many requests" in text ||
                "rate limited (429)" in text ||
                "rate-limiting the app" in text ->
                verdict(
                    ServerFault.SERVER,
                    "Rate-limited — wait", false
                )
            // Never asked: our caps/lanes/queues held
            // it back. Not a dead server — a tappable
            // not-tried row.
            !asked ||
                "abandoncaprefusal" in text ||
                "earlier calls inside this source" in text ||
                "skipped — its server domain" in text ||
                "domain-skip" in text ||
                "not auto-tried" in text ||
                "not tried in time" in text ||
                "still checking" in text ||
                "breaker" in text &&
                ("paused" in text || "cooldown" in text) ->
                verdict(
                    ServerFault.OURS, "Not tried yet",
                    true, neverAsked = true
                )
            // We dropped its link on shape: our limit,
            // retrying the same shape cannot help.
            "unusable link shape" in text ||
                "link player can't use" in text ||
                "expected url scheme" in text ||
                "no scheme was found" in text ->
                verdict(
                    ServerFault.OURS,
                    "Link shape we can't use", false
                )
            // Resolve timed out and the original link
            // was kept/discarded by our share: ours.
            "resolvevideo" in text &&
                ("timeout" in text || "timed out" in text) ->
                verdict(
                    ServerFault.OURS,
                    "Our resolve timed out", true
                )
            http == 404 || http == 410 ->
                verdict(
                    ServerFault.SERVER,
                    "Gone on server ($http)", false
                )
            http != null && http in 500..599 ->
                verdict(
                    ServerFault.SERVER,
                    "Server error ($http)", true
                )
            http == 401 || http == 403 -> when {
                "cf-mitigated" in text ||
                    "cloudflare check" in text ||
                    "security check" in text ||
                    "verify you are human" in text ->
                    verdict(
                        ServerFault.SERVER,
                        "Browser check — Unlock", true,
                        unlock = true
                    )
                headersStated == true ->
                    verdict(
                        ServerFault.SERVER,
                        "Refused the request ($http)",
                        true, unlock = true
                    )
                else ->
                    verdict(
                        ServerFault.OURS,
                        "Refused — headers may be missing",
                        true
                    )
            }
            "gave no videos" in text ||
                "no playable" in text ||
                "no videos" in text ||
                "returned nothing" in text ||
                "gave no servers" in text ->
                verdict(
                    ServerFault.SERVER,
                    "No videos from server", true
                )
            "manifest" in text || "playlist" in text &&
                ("error" in text || "failed" in text ||
                    "invalid" in text) ||
                "segment" in text && "error" in text ->
                verdict(
                    ServerFault.SERVER,
                    "Playlist error on server", true
                )
            "timeout" in text || "timed out" in text ||
                "took too long" in text ->
                verdict(
                    ServerFault.SERVER,
                    "Timed out — server slow", true
                )
            "unknownhost" in text ||
                "couldn't reach" in text ||
                "could not reach" in text ->
                verdict(
                    ServerFault.SERVER,
                    "Couldn't reach server", true
                )
            else -> verdict(
                ServerFault.SERVER, "Didn't answer", true
            )
        }
    }

    /**
     * Language signature for video dedupe: every language
     * the video itself states — title, subtitle/audio
     * track languages, explicit internal data — canonical
     * and sorted. Two links differing only by stated
     * language (Japanese vs English audio on one URL) are
     * different choices and must both survive dedupe.
     */
    fun videoLanguageSignature(
        title: String,
        subtitleLanguages: List<String>,
        audioLanguages: List<String>,
        internalData: String = ""
    ): String {
        val langs = mutableSetOf<String>()
        langs += statedLanguages(title)
        (subtitleLanguages + audioLanguages).forEach {
            val canonical = canonicalLanguage(it)
            if (canonical.isNotBlank()) {
                langs += canonical
            } else {
                langs += statedLanguages(it)
            }
        }
        // internalData is opaque: never parsed.
        return langs.sorted().joinToString("+")
    }

    /** Canonical form of a viewer language preference,
     *  or "" for none/unknown. */
    fun canonicalLanguage(preference: String?): String {
        val v = preference?.trim()?.lowercase().orEmpty()
        if (v.isBlank()) return ""
        return LANGUAGE_TOKENS[v] ?: LANGUAGE_CODES[v]
            ?: statedLanguages(v).firstOrNull().orEmpty()
    }

    /** Language segment of a domain key: the hoster
     *  name's stated languages win; carried video titles
     *  speak only when the name states none. "-" when
     *  unstated, so the key shape never shifts. */
    fun languageSegment(
        hosterName: String,
        videoTitles: List<String> = emptyList()
    ): String {
        val fromName = statedLanguages(hosterName)
        val langs = fromName.ifEmpty {
            videoTitles.flatMap { statedLanguages(it) }
                .distinct().sorted()
        }
        return langs.joinToString("+").ifBlank { "-" }
    }

    /** Ordering rank of one hoster for the viewer's
     *  preferred type/language (lower leads). Type rank
     *  follows the settled shape (preferred side first,
     *  unstated last); language rank 0 only when the
     *  hoster states the preferred language. The caller
     *  applies each rank only when it actually separates
     *  the list, so source order survives otherwise. */
    fun typeRank(statedType: String, preferredType: String?): Int =
        when (preferredType?.lowercase()) {
            // "multi" carries BOTH sides: it ranks
            // with the viewer's side, never behind the
            // other side and never as unknown. Generic
            // "sub" is first-class on the sub side.
            "dub" -> when (statedType) {
                "dub" -> 0; "multi" -> 1
                "soft", "sub" -> 2; "hard" -> 3
                else -> 4
            }
            "soft" -> when (statedType) {
                "soft" -> 0; "sub", "multi" -> 1
                "hard" -> 2; "dub" -> 3; else -> 4
            }
            "sub" -> when (statedType) {
                "sub" -> 0; "soft", "multi" -> 1
                "hard" -> 2; "dub" -> 3; else -> 4
            }
            "hard" -> when (statedType) {
                "hard" -> 0; "soft", "sub", "multi" -> 1
                "dub" -> 2; else -> 3
            }
            else -> 0
        }

    fun languageRank(
        hosterName: String,
        videoTitles: List<String>,
        preferredLanguage: String?
    ): Int {
        val want = canonicalLanguage(preferredLanguage)
        if (want.isBlank()) return 0
        val stated = statedLanguages(hosterName).ifEmpty {
            videoTitles.flatMap { statedLanguages(it) }
        }
        return if (want in stated) 0 else 1
    }

    /** The walk's primary type: the viewer's preference
     *  when stated, never the first hoster's accident of
     *  ordering. The first hoster's type is only the
     *  fallback when no preference exists at all. */
    fun primaryTypeOf(
        preferredType: String?,
        firstStatedType: String
    ): String {
        val pref = preferredType?.lowercase()
        return if (pref in setOf("hard", "soft", "sub", "dub")) {
            pref!!
        } else {
            firstStatedType
        }
    }

    /** Identity of one playlist fetch for the shared
     *  playlist cache (fresh-review P1): the FULL url —
     *  query included, a signed/tokenised query is part
     *  of which playlist answers — plus the exact
     *  request-header identity (names case-folded,
     *  order-free, values byte-exact). Same host+path
     *  with a different query or different Referer /
     *  Origin / User-Agent is a DIFFERENT playlist and
     *  must never hit. Hashed, so signed queries and
     *  header values are not kept as plain map keys. */
    fun playlistCacheKey(
        fullUrl: String,
        headers: Iterable<Pair<String, String>>? = null
    ): String {
        val canonical = buildString {
            append(fullUrl.trim())
            (headers?.toList()).orEmpty()
                .map { (name, value) ->
                    name.trim().lowercase() to value
                }
                .filter { it.first.isNotBlank() }
                .sortedWith(
                    compareBy<Pair<String, String>> { it.first }
                        .thenBy { it.second }
                )
                .forEach { (name, value) ->
                    append('\n').append(name)
                        .append(':').append(value)
                }
        }
        val digest = java.security.MessageDigest
            .getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Whole-name key of a server name for the viewer's
     *  chosen-server match (Patch B + fresh-review
     *  P2-1): type and quality words go ("Yuki" for the
     *  "Yuki Sub 1080p" hoster), every other token stays,
     *  copy indexes included ("Server 1" is not
     *  "Server 2") — and LANGUAGE stays, canonicalised
     *  ("hin" reads "hindi"): "Abyss Hindi" and "Abyss
     *  Japanese" are different servers, and stripping
     *  the language made a Hindi pick lead the Japanese
     *  hoster. The stored intent name preserves its
     *  title language to match (intentServerName).
     *  Matching is exact on this key — never substring/
     *  fuzzy, so "Yuki" cannot claim "Yukihime". */
    fun serverNameKey(name: String): String {
        val drop = setOf(
            "hard", "soft", "sub", "subs", "subbed",
            "hsub", "dub", "dubbed", "multi", "auto"
        )
        val stated = statedLanguages(name)
        return name.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
            .filter { it !in drop }
            // Bare ja/en codes key as their plain
            // language; "hi" keys as Hindi only when it
            // states Hindi, else it is the SDH marker
            // and drops ("English HI" is not Hindi).
            .mapNotNull {
                when {
                    it == "hi" ->
                        if ("hindi" in stated) "hindi"
                        else null
                    else -> LANGUAGE_TOKENS[it]
                        ?: NAME_CODE_TOKENS[it] ?: it
                }
            }
            .filter { !Regex("""\d{3,4}p?""").matches(it) }
            .joinToString(" ")
    }

    /** Server-name key with the language tokens taken
     *  back out — the base two language variants of one
     *  server share ("abyss" for both Abyss rows). */
    private fun serverBaseKey(name: String): String =
        serverNameKey(name).split(" ")
            .filter { it.isNotBlank() }
            .filter { it !in LANGUAGE_TOKENS.values }
            .joinToString(" ")

    /** Chosen-server rank (Patch B, lower leads): 0
     *  only for an exact whole-name match with the
     *  viewer's chosen server AND only when the
     *  Sub/Dub type gate allows it — a chosen server
     *  stating the OTHER side than the viewer's
     *  preferred type is never promoted across the
     *  gate (it stays pending for a manual Quality
     *  pick, which never consults this rank). An
     *  unstated-type chosen server may lead; no
     *  chosen server, no promotion.
     *
     *  Language is part of the match (P2-1): the base
     *  name must match AND the stated languages must
     *  agree — a chosen "Abyss Hindi" leads only a
     *  hoster stating Hindi (a multi-language hoster
     *  stating Hindi among others counts), never the
     *  Japanese or language-unstated Abyss. A legacy
     *  chosen name with NO language ("Abyss", stored
     *  before the language was preserved) leads only
     *  a language-unstated hoster: promoting it over
     *  either language variant would be guessing the
     *  viewer's language, so type/language ordering
     *  decides instead until the next manual pick
     *  stores the language. */
    fun chosenServerRank(
        hosterName: String,
        statedType: String,
        chosenServer: String?,
        preferredType: String?
    ): Int {
        val chosen = chosenServer
            ?.takeIf { serverNameKey(it).isNotBlank() }
            ?: return 1
        if (serverBaseKey(hosterName) !=
            serverBaseKey(chosen)
        ) {
            return 1
        }
        val chosenLangs = statedLanguages(chosen)
        val hosterLangs = statedLanguages(hosterName)
        val languageAgrees = if (chosenLangs.isEmpty()) {
            hosterLangs.isEmpty()
        } else {
            hosterLangs.containsAll(chosenLangs)
        }
        if (!languageAgrees) return 1
        val wantSide = sideOf(
            preferredType?.lowercase().orEmpty()
        )
        val hosterSide = sideOf(statedType)
        if (wantSide.isNotBlank() &&
            hosterSide.isNotBlank() &&
            hosterSide != wantSide
        ) {
            return 1
        }
        return 0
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
        "italian", "russian", "indonesian", "thai",
        "vietnamese", "filipino", "tagalog", "turkish",
        "odia", "assamese", "ja", "en", "ko", "zh", "hi",
        // 1.22.45: quality / mirror / generic words are
        // not a server family — FHD/HD/SD, Server 1/2 and
        // mirror names split one road into many groups.
        "fhd", "hd", "sd", "uhd", "4k", "2k", "mirror",
        "mirrors", "backup", "alt", "alternate", "main",
        "primary", "secondary", "cdn", "embed", "multi",
        "all", "best", "fast", "vip", "premium", "free",
        "link", "links", "host", "hoster", "online",
        "eng", "hin", "jpn", "kor", "chi", "zho", "spa",
        "por", "fra", "deu", "ara", "tel", "tam", "mal",
        "kan", "ben", "mar", "pan", "urd", "guj", "ita",
        "rus", "ind", "tha", "vie", "fil", "tur", "ori",
        "asm"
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
     * The domain group one hoster belongs to:
     * root|family|language|side. Same group = same
     * extraction road as far as host-side evidence can
     * tell; a proven domain failure in the group skips
     * the rest of the group at once. Language and side
     * are part of the identity: Abyss Hindi never skips
     * Abyss Japanese, and a Sub failure never skips the
     * Dub sibling of the same provider. Unnamed/generic
     * hosters never collapse into one group — they key
     * by their own stated name plus [uniqueId] (the
     * caller passes the hoster URL, or instance identity
     * when the URL is blank/placeholder), so unrelated
     * generic servers behind one site root each try.
     */
    fun domainKey(
        sourceId: Long,
        hosterName: String,
        hosterUrl: String,
        carriedVideoUrls: List<String> = emptyList(),
        videoTitles: List<String> = emptyList(),
        uniqueId: String = "",
        internalData: String = "",
        memoText: String = ""
    ): String {
        val host = urlHost(hosterUrl)
            .ifBlank {
                carriedVideoUrls.firstNotNullOfOrNull {
                    urlHost(it).takeIf { h -> h.isNotBlank() }
                }.orEmpty()
            }
        val family = serverFamily(hosterName)
        val root = hostRoot(host).ifBlank { "src$sourceId" }
        val language = languageSegment(hosterName, videoTitles)
        val side = sideOf(
            statedTypeOf(
                hosterName, videoTitles, internalData,
                memoText
            )
        ).ifBlank { "-" }
        val familySegment = if (family.isNotBlank()) {
            family
        } else {
            // Generic/unnamed: never one shared group.
            // Identical name + identical URL is the same
            // road; anything else is its own group. A
            // pipe-shaped unique (opaque id) is hashed:
            // raw pipes would break the key's segment
            // shape and print the id into Diagnostics.
            val unique = uniqueId.ifBlank { hosterUrl.trim() }
            val uniqueSegment = when {
                unique.isBlank() -> ""
                '|' in unique -> ":id:" +
                    (unique.hashCode().toLong()
                        and 0x7fffffffL).toString(16)
                else -> ":$unique"
            }
            "generic:" + genericKey(hosterName) + uniqueSegment
        }
        return "$root|$familySegment|$language|$side"
    }

    /** Generic-name key: quality words are not a
     *  different server ("Server 1 FHD" == "Server 1
     *  HD" at the same URL). The domain key still adds
     *  the hoster's own URL/identity, so generic rows
     *  at different addresses never collapse — Mirror 1
     *  and Mirror 2 behind different embeds each try. */
    fun genericKey(hosterName: String): String {
        val quality = setOf(
            "fhd", "hd", "sd", "uhd", "4k", "2k"
        )
        // Quality words go; every other token — mirror /
        // server copy indexes included — stays, so
        // Mirror 1 and Mirror 2 are different generic
        // servers, never one collapsed group.
        val tokens = hosterName.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
        return tokens
            .filter { it !in quality }
            .filter { !Regex("""\d{3,4}p?""").matches(it) }
            .joinToString("-")
            // Quality-only names ("1080p" vs "720p" at
            // one URL) are still different generic rows:
            // keep the raw name instead of collapsing
            // every quality-only row into "unnamed".
            .ifBlank { tokens.joinToString("-") }
            .ifBlank { "unnamed" }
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

    /** Our own AbandonCap refusal (earlier abandoned
     *  blocking calls still lingering): it is NOT site
     *  evidence at all. It never classifies DOMAIN and
     *  never poisons a group — the refusal started no
     *  call, so siblings may still be asked (each is
     *  refused just as cheaply while the cap is full,
     *  and a hand pick succeeds once a lingering call
     *  dies). */
    fun isAbandonRefusal(errorName: String, message: String): Boolean =
        errorName.lowercase().contains("abandoncaprefusal") ||
            message.lowercase().contains(
                "earlier calls inside this source are still running"
            )

    /** Challenge evidence only: the cf-mitigated signal
     *  or an explicit challenge/check wording. The word
     *  "cloudflare" alone is just the CDN answering and
     *  proves nothing. */
    fun isChallengeEvidence(message: String): Boolean {
        val msg = message.lowercase()
        return msg.contains("cf-mitigated") ||
            msg.contains("challenge") ||
            msg.contains("cloudflare check") ||
            msg.contains("security check") ||
            msg.contains("verify you are human")
    }

    /** Rate-limit evidence: a real 429 code or a typed
     *  rate-limit exception. "rate limit" text alone in
     *  a page body is not proof. */
    fun isRateLimitEvidence(
        errorName: String, message: String, httpCode: Int?
    ): Boolean {
        if (httpCode == 429) return true
        val name = errorName.lowercase()
        if (name.contains("ratelimit") ||
            name.contains("toomanyrequests")
        ) {
            return true
        }
        return Regex("""\bhttp\s*(?:error\s*)?429\b""")
            .containsMatchIn(message.lowercase())
    }

    /**
     * Domain failure vs item failure, sifted: ONLY a
     * 429 or a bot-challenge is DOMAIN (stop asking
     * that road's siblings — hammering a rate limit /
     * challenge helps nobody and can get the app
     * banned). EVERYTHING else is ITEM: 403/419/5xx,
     * TLS, DNS, connect, socket and timeout failures
     * poison NO sibling — the next server (a different
     * embed, a different quality, a mirror) keeps its
     * try, serially, inside the one deadline. The old
     * proven-domain list (403/5xx/connect as DOMAIN)
     * skipped working siblings behind one embed's
     * refusal.
     */
    fun classifyFailure(
        errorName: String,
        message: String,
        httpCode: Int?
    ): FailureKind {
        if (isAbandonRefusal(errorName, message)) {
            return FailureKind.ITEM
        }
        return if (
            isRateLimitEvidence(errorName, message, httpCode) ||
            isChallengeEvidence(message)
        ) {
            FailureKind.DOMAIN
        } else {
            FailureKind.ITEM
        }
    }

    /**
     * Classify a whole error list: DOMAIN only when
     * any real error is a 429 / bot-challenge (stop
     * that road at once). Every other mix — 403 beside
     * a timeout, 5xx beside a plain extraction error —
     * is ITEM and siblings keep their try. AbandonCap
     * refusals are excluded entirely.
     */
    fun classifyOutcome(
        errors: List<Triple<String, String, Int?>>
    ): FailureKind {
        val real = errors.filterNot {
            isAbandonRefusal(it.first, it.second)
        }
        if (real.isEmpty()) return FailureKind.ITEM
        return if (real.any {
                classifyFailure(it.first, it.second, it.third) ==
                    FailureKind.DOMAIN
            }
        ) {
            FailureKind.DOMAIN
        } else {
            FailureKind.ITEM
        }
    }

    /** Timeout-shaped error triple (slow, not dead):
     *  a timeout name/message with no HTTP domain
     *  code and no challenge/429 evidence beside it. */
    fun isTimeoutTriple(
        errorName: String, message: String, httpCode: Int?
    ): Boolean {
        if (httpCode != null) return false
        if (isChallengeEvidence(message) ||
            isRateLimitEvidence(errorName, message, httpCode)
        ) {
            return false
        }
        val name = errorName.lowercase()
        val msg = message.lowercase()
        return name.contains("timeout") ||
            msg.contains("timed out") ||
            msg.contains("took too long")
    }

    /** Every real error is a timeout: slow road, not
     *  a dead one. Abandon refusals are not evidence
     *  and do not dilute the judgement. Pure. */
    fun isTimeoutOnlyOutcome(
        errors: List<Triple<String, String, Int?>>
    ): Boolean {
        val real = errors.filterNot {
            isAbandonRefusal(it.first, it.second)
        }
        return real.isNotEmpty() && real.all {
            isTimeoutTriple(it.first, it.second, it.third)
        }
    }

    /** Our own abandon-cap refusal as a whole outcome:
     *  the server was never tried, so it stays
     *  pending/tappable — never a failed row, never
     *  a health strike, never sibling poison. Pure. */
    fun isAbandonRefusalOutcome(
        errors: List<Triple<String, String, Int?>>
    ): Boolean = errors.isNotEmpty() && errors.all {
        isAbandonRefusal(it.first, it.second)
    }

    /**
     * Failure kind FOR THE WALK GATE: only 429 /
     * bot-challenge stops siblings (DOMAIN); 403/419/
     * 5xx/TLS/DNS/connect/timeout are ITEM and the
     * next server keeps its serial try. Pure.
     */
    fun walkFailureKind(
        errors: List<Triple<String, String, Int?>>
    ): FailureKind = classifyOutcome(errors)

    /** Quality-drain retention: only challenge/429
     *  siblings stay retained untried behind the panel
     *  (hammering a challenged/rate-limited road helps
     *  nobody); every other failure's siblings drain
     *  and get their manual-panel try. A success beside
     *  a 429 video is the caller's guard — it never
     *  reaches retention or the breaker. */
    fun drainRetains(
        errors: List<Triple<String, String, Int?>>
    ): Boolean = errors.any {
        !isAbandonRefusal(it.first, it.second) &&
            (isRateLimitEvidence(it.first, it.second, it.third) ||
                isChallengeEvidence(it.second))
    }

    /** Blank/placeholder video address: nothing playable
     *  rides it, so it is never kept as a "playable"
     *  link when resolve fails. A local-proxy
     *  placeholder URL (http://localhost:1…) is NOT
     *  blank — the proxy rewrite makes it playable. */
    fun isBlankPlaceholderUrl(url: String): Boolean {
        val v = url.trim().lowercase()
        return v.isBlank() || v == "about:blank" ||
            v == "null" || v == "undefined" || v == "-"
    }

    enum class Decision { TRY, SKIP_DOMAIN, SKIP_OTHER_TYPE }

    /**
     * One walk's gate. [primaryType] is the viewer's
     * preferred type (see [primaryTypeOf] — preference
     * first, first hoster only when no preference
     * exists); hosters stating the OTHER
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

    /** Stage words while loading (Patch A, owner: clean
     *  loading): NO server/source/resolving names in
     *  player UI — the names live in Diagnostics and
     *  Copy report only. The name parameters stay so
     *  callers keep passing what they know (and a future
     *  Diagnostics line can use them), but the words
     *  shown are plain. The player shows spinner +
     *  title/episode, then "Still loading…" after
     *  ~9s; the rate-limited wait below stays plain
     *  and named-free too. */
    fun stageFetchingServers(sourceName: String): String = "" // 1.23.27 spinner only, no stage text

    fun stageResolving(hosterName: String): String = ""

    fun stageVerifying(hosterName: String): String = ""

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
        "hard", "soft", "sub" -> "sub"
        // "multi" (dual Sub&Dub) is neutral: both
        // sides, so no gate skips it for either.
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
     *  challenge/429-retained siblings stay pending
     *  (never popped permanently; see [drainRetains]),
     *  same-side servers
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
        // Explicit Load-all asks every listed slot
        // exactly once, serially: no elapsed/count
        // cap hides the rest. Only a 429/challenge
        // domain retains its siblings untried.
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
     *  source+road,
     *  "id|road|untilMs|strikes|lastMs|manualStrike|tryUsed".
     *  The strike ORIGIN persists honestly: a background
     *  strike stays background across a restart (it does
     *  not block the first manual Play, and the consumed
     *  first-try does not refresh on restart), and a
     *  manual strike stays blocking. Legacy 4/5-field
     *  lines decode with unknown origin read as
     *  background + first try unused — one manual try is
     *  granted, background stays blocked, and a fresh
     *  429 on that try strikes as manual. Expired lines
     *  with no strikes decode to nothing; strikes decay
     *  (below) instead of living forever. */
    fun encodeBreaker(
        sourceId: Long, road: String,
        untilMs: Long, strikes: Int,
        lastStrikeAtMs: Long = 0L,
        manualStrike: Boolean = false,
        manualTryUsed: Boolean = false
    ): String =
        "$sourceId|$road|$untilMs|$strikes|$lastStrikeAtMs" +
            "|${if (manualStrike) 1 else 0}" +
            "|${if (manualTryUsed) 1 else 0}"

    fun decodeBreaker(
        line: String, nowMs: Long
    ): List<Any>? {
        val parts = line.split('|')
        if (parts.size !in listOf(4, 5, 7)) return null
        val id = parts[0].toLongOrNull() ?: return null
        val until = parts[2].toLongOrNull() ?: return null
        val strikes = parts[3].toIntOrNull() ?: return null
        val lastMs = if (parts.size >= 5) {
            parts[4].toLongOrNull() ?: return null
        } else {
            until
        }
        val manualStrike = parts.size == 7 && parts[5] == "1"
        val manualTryUsed = parts.size == 7 && parts[6] == "1"
        if (until <= nowMs && strikes <= 0) return null
        return listOf(
            id, parts[1], until, strikes, lastMs,
            manualStrike, manualTryUsed
        )
    }

    /** Does this breaker block a MANUAL attempt now?
     *  A manual strike blocks. A background-only strike
     *  does not block the FIRST manual Play (the
     *  viewer's hand gets one try; background work
     *  stays blocked for the whole cooldown either
     *  way). Once that first try is used, the
     *  background strike blocks manual too until it
     *  expires or a success clears it. */
    fun breakerBlocksManual(
        untilMs: Long, nowMs: Long,
        manualStrike: Boolean, manualTryUsed: Boolean
    ): Boolean =
        untilMs > nowMs && (manualStrike || manualTryUsed)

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

    /** Abandoned-call cap, lane-isolated: admission is
     *  one atomic decision counting in-flight AND
     *  abandoned-lingering calls together. Background
     *  work (self-test, Quality drain, prefetch)
     *  tolerates 2 lingering / 4 total IN ITS OWN LANE
     *  and can never consume the manual foreground's
     *  headroom: the viewer's manual road tolerates a
     *  finite tier cap of lingering calls (weak 3 /
     *  strong 4 / powerful 6) inside a manual total of
     *  parallel cap + 2, so background timed-out
     *  extractors never starve or refuse the hand pick /
     *  Play that follows, and lingering manual calls
     *  cannot pile up without bound either. A refusal is our
     *  own admission decision, never site evidence
     *  (see [isAbandonRefusal]). */
    class AbandonCap(
        private val maxAbandoned: Int = 2,
        private val maxTotal: Int = 4,
        // Finite manual abandoned cap by tier (1.23.18):
        // weak 3 / strong 4 / powerful 6 lingering manual
        // calls; manual total (in-flight + abandoned)
        // stays at parallel cap + 2 (weak 4 / strong 5 /
        // powerful 6). Nested legs of one candidate do
        // not double-count (bridge countInCap), so the
        // total bounds candidates, not call nesting.
        weak: Boolean = false,
        powerful: Boolean = false
    ) {
        private val manualMaxAbandoned: Int = when {
            weak -> 3
            powerful -> 6
            else -> 4
        }
        private val manualMaxTotal: Int =
            parallelHosterCap(
                manual = true, drain = false,
                weak = weak, powerful = powerful
            ) + 2
        private var inFlight = 0
        private var abandoned = 0
        private var manualAbandoned = 0
        private var backgroundAbandoned = 0
        private var backgroundInFlight = 0
        private var manualInFlight = 0
        @Synchronized
        fun tryReserve(manual: Boolean = false): Boolean {
            if (manual) {
                // Manual exempt, always: the viewer's
                // own Play / rapid hand tap is NEVER
                // refused by lingering abandoned calls.
                // Roads are serial, so a rapid tap means
                // the viewer changed their mind — our
                // own admission cap must not answer
                // "not tried" to their hand. Counts
                // still track for Diagnostics; only the
                // background lane is capped.
                inFlight++
                manualInFlight++
                return true
            } else {
                if (backgroundAbandoned >= maxAbandoned) {
                    return false
                }
                if (backgroundInFlight +
                    backgroundAbandoned >= maxTotal
                ) {
                    return false
                }
            }
            inFlight++
            if (manual) manualInFlight++
            else backgroundInFlight++
            return true
        }
        // Lane of each admitted call is remembered by
        // the caller through onAbandon/onComplete flags.
        @Synchronized
        fun onAbandon(manual: Boolean = false) {
            if (inFlight > 0) inFlight--
            abandoned++
            if (manual) {
                manualAbandoned++
                if (manualInFlight > 0) manualInFlight--
            } else {
                backgroundAbandoned++
                if (backgroundInFlight > 0) {
                    backgroundInFlight--
                }
            }
        }
        @Synchronized
        fun onComplete(
            wasAbandoned: Boolean,
            manual: Boolean = false
        ) {
            if (wasAbandoned) {
                if (abandoned > 0) abandoned--
                if (manual) {
                    if (manualAbandoned > 0) manualAbandoned--
                } else if (backgroundAbandoned > 0) {
                    backgroundAbandoned--
                }
            } else {
                if (inFlight > 0) inFlight--
                if (manual) {
                    if (manualInFlight > 0) manualInFlight--
                } else if (backgroundInFlight > 0) {
                    backgroundInFlight--
                }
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
        /** Union append: new items join the back in
         *  order; items already queued are not doubled.
         *  Nothing is ever removed by a merge. */
        @Synchronized
        fun addAll(items: List<T>) {
            for (item in items) {
                if (item !in queue) queue.add(item)
            }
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
