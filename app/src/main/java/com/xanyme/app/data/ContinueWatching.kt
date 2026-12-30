package com.xanyme.app.data

import android.content.Context

/**
 * Tracker-first Continue Watching derivation.
 *
 * The library row is the cross-device truth: sync keeps
 * [LibraryEntry.watchedEpisode] aligned with the tracker, so a
 * WATCHING / REPEATING show belongs in Continue Watching at
 * `watchedEpisode + 1` even when this device has never played
 * it (watched on the phone -> appears on the TV, and back).
 * The local progress table only refines that: an unfinished
 * saved position on the next episode is an exact resume, and
 * it is labelled as this device's — positions and history
 * never travel through the tracker, so the card must not
 * pretend they did.
 *
 * Finished shows leave the row: COMPLETED (and every other
 * non-watching status) is out — a leftover local position
 * never resurrects a COMPLETED / PLANNING / ON_HOLD /
 * DROPPED library row — and so is a watching show whose
 * watched count reached its known total. A WATCHING /
 * REPEATING show with zero watched episodes has nothing to
 * continue yet: it earns a card only from an exact local
 * position on episode 1, never an invented "Up next E1"
 * (an imported watching list would otherwise flood the row).
 * Exact resume is the NEXT episode only: a stale position
 * from a previous watch cycle (the old final episode of a
 * REPEATING show) must not hijack the rewatch resume.
 */
enum class CwKind {
    /** Unfinished saved position on this device. */
    EXACT_LOCAL,

    /** Next episode derived from the synced watched count. */
    UP_NEXT
}

data class CwEntry(
    val mediaId: Int,
    /** The episode the card points at. */
    val episode: Int,
    val kind: CwKind,
    /** The exact local position, only for [CwKind.EXACT_LOCAL]. */
    val progress: WatchProgress?,
    /** Newest-first ordering stamp. */
    val sortMs: Long,
    /** Library title/cover fallback so a card never needs the
     *  network to exist. Null for progress-only shows. */
    val libraryEntry: LibraryEntry?,
    /** Dismissal identity: advancing progress changes it, so a
     *  removed card returns only when there is something new
     *  to continue. */
    val dismissKey: String
)

/** A saved position at/after this fraction counts as finished
 *  (the player's own mark-watched threshold). */
const val CW_FINISHED_FRACTION = 0.92 // legacy default; Patch F3 pick overrides

/** A Watching show touched inside this window counts as
 *  recent for Continue Watching even at watched 0 (started
 *  on the other device, progress not yet synced past 0). */
const val CW_RECENT_WINDOW_MS = 45L * 24L * 60L * 60L * 1000L

/**
 * The status Continue Watching / tick logic must use
 * (1.22.21): COMPLETED with a known total the watched
 * count has not reached is NOT complete — it is a
 * partial watch (premature auto-complete at the latest
 * aired episode). Ticks are ep <= watched only, never
 * COMPLETED alone; this row belongs in CW as Watching.
 * Unknown total keeps COMPLETED (manual completion).
 */
fun effectiveWatchStatus(
    status: String,
    watchedEpisode: Int,
    totalEpisodes: Int?
): String =
    if (status == "COMPLETED" && totalEpisodes != null &&
        totalEpisodes > 0 && watchedEpisode < totalEpisodes
    ) {
        "WATCHING"
    } else {
        status
    }

/**
 * Whether a COMPLETED row is really a partial watch
 * that must heal to WATCHING locally AND be re-pushed
 * to the tracker that still says completed (1.22.21
 * reviewer P1). Healing only the local row and marking
 * it clean/agreeing left the tracker inflated forever:
 * the next pull saw the same completed, judged it
 * already-synced, and skipped. Every sync path that
 * meets this must dirty/re-push, including the
 * already-synced rule and tombstone restore.
 */
fun partialCompletedHeal(
    status: String,
    watchedEpisode: Int,
    totalEpisodes: Int?
): Boolean =
    effectiveWatchStatus(status, watchedEpisode, totalEpisodes) !=
        status

fun deriveContinueWatching(
    library: List<LibraryEntry>,
    progressRows: List<WatchProgress>,
    dismissed: Set<String> = emptySet(),
    limit: Int = 10,
    nowMs: Long = System.currentTimeMillis(),
    // Mark-watched pick (Patch F3); default keeps the
    // old fixed bar for pure callers/tests.
    finishedFraction: Double = CW_FINISHED_FRACTION
): List<CwEntry> {
    val progressByMedia = progressRows.groupBy { it.mediaId }
    // updatedAt flood guard: a bulk import/sync touching
    // many rows in the same minute must not flood CW
    // with watched-0 E1 cards or push real recent shows
    // out. Genuine few synced rows still cross.
    val bulkUpdatedMinutes = library
        .filter { it.lastWatched <= 0L && it.updatedAt > 0L }
        .groupBy { it.updatedAt / 60_000L }
        .filterValues { it.size > limit.coerceAtLeast(1) }
        .keys
    fun trustedUpdatedAt(entry: LibraryEntry): Long =
        if (entry.lastWatched <= 0L &&
            entry.updatedAt / 60_000L in bulkUpdatedMinutes
        ) {
            0L
        } else {
            entry.updatedAt
        }
    val out = ArrayList<CwEntry>()
    // Every library row is covered, whatever its status: the
    // progress-only road below is only for shows with NO
    // library row. A COMPLETED / PLANNING row with a leftover
    // local position must not resurrect through that road.
    val covered = library.mapTo(HashSet()) { it.mediaId }

    for (entry in library) {
        val effectiveStatus = effectiveWatchStatus(
            entry.status, entry.watchedEpisode, entry.totalEpisodes
        )
        // PLANNING with real progress is a partial watch
        // whose status never caught up (started on the
        // other device / tracker-side edit): it belongs
        // here when recent (checked below), never as an
        // old imported planning row. ON_HOLD / DROPPED /
        // COMPLETED stay out — those are decisions.
        val planningPartial = effectiveStatus == "PLANNING" &&
            entry.watchedEpisode > 0
        if (effectiveStatus != "WATCHING" &&
            effectiveStatus != "REPEATING" &&
            !planningPartial
        ) continue
        val rowsByEpisode = progressByMedia[entry.mediaId]
            .orEmpty().associateBy { it.episode }
        var watched = entry.watchedEpisode.coerceAtLeast(0)
        var exact: WatchProgress? = null
        // Walk the next-episode chain only: a finished local
        // position on watched+1 (library write not landed yet)
        // advances the count, and an unfinished one is the
        // exact resume. Positions on any other episode — a
        // previous cycle's final episode on a REPEATING show,
        // an episode skipped ahead of the tracker — never
        // become the card.
        while (true) {
            val next = rowsByEpisode[watched + 1] ?: break
            if (next.positionMs <= 0) break
            val fraction = if (next.durationMs > 0) {
                next.positionMs.toDouble() / next.durationMs.toDouble()
            } else {
                0.0
            }
            if (fraction >= finishedFraction) {
                watched++
            } else {
                exact = next
                break
            }
        }
        val total = entry.totalEpisodes
        if (exact == null && effectiveStatus == "WATCHING") {
            // Partial position on ANY episode past the
            // watched count (1.22.21): started ep 5 here
            // while the tracker still says 0/2 — that exact
            // resume is the card, not silence. REPEATING is
            // excluded: its far-ahead position is the old
            // cycle's, never the rewatch resume.
            exact = rowsByEpisode.values
                .filter { row ->
                    row.episode > watched && row.positionMs > 0 &&
                        (total == null || total <= 0 ||
                            row.episode <= total) &&
                        (row.durationMs <= 0 ||
                            row.positionMs.toDouble() /
                            row.durationMs.toDouble() <
                            finishedFraction)
                }
                .maxByOrNull { it.updatedAt }
        }
        if (exact == null && total != null && total > 0 && watched >= total) {
            continue // finished: leaves Continue Watching
        }
        // Nothing watched yet and no exact position: only a
        // RECENT Watching row earns an Up-next-E1 card
        // (touched on the other device inside the window);
        // an old imported watching-at-0 list must not
        // flood the row.
        // Recency stamp (1.23.16, row 642): a row synced
        // from the other device may carry lastWatched=0
        // (the tracker stamp landed in updatedAt only) —
        // fall back to updatedAt so its Up-next card
        // still crosses. A truly old row stays out.
        val recencyMs = entry.lastWatched.takeIf { it > 0L }
            ?: trustedUpdatedAt(entry)
        val recentWatching = (effectiveStatus == "WATCHING" ||
            effectiveStatus == "REPEATING") &&
            recencyMs > 0L &&
            nowMs - recencyMs in 0..CW_RECENT_WINDOW_MS
        if (exact == null && watched == 0 && !recentWatching) continue
        // Row 642: a synced row with no local watch stamp
        // (lastWatched = 0) crosses only on a recent
        // updatedAt — a truly old synced row stays out
        // however far its watched count got. A row watched
        // here (real lastWatched) and an exact local resume
        // keep the previous behaviour.
        if (exact == null && entry.lastWatched <= 0L &&
            !recentWatching
        ) continue
        // Planning-partial needs recency too: an old
        // planning row carrying stale progress is not
        // something the viewer is in the middle of.
        val recentPartial = recencyMs > 0L &&
            nowMs - recencyMs in 0..CW_RECENT_WINDOW_MS
        if (planningPartial && exact == null && !recentPartial) continue
        val episode = exact?.episode ?: (watched + 1)
        if (total != null && total > 0 && episode > total) continue
        // An exact card's dismissal is keyed by the exact
        // position too: dismissing a resume at 10 minutes
        // must not keep hiding it after the viewer watches
        // on to 20. The legacy key (no position) is still
        // honoured so dismissals made before this key shape
        // do not all resurrect on upgrade.
        val key = if (exact != null) {
            "${entry.mediaId}:$watched:${exact.episode}:${exact.positionMs}"
        } else {
            "${entry.mediaId}:$watched:0"
        }
        val legacyKey = "${entry.mediaId}:$watched:${exact?.episode ?: 0}"
        if (key in dismissed || legacyKey in dismissed) continue
        out += CwEntry(
            mediaId = entry.mediaId,
            episode = episode,
            kind = if (exact != null) CwKind.EXACT_LOCAL else CwKind.UP_NEXT,
            progress = exact,
            sortMs = minOf(
                nowMs,
                exact?.updatedAt
                    ?: entry.lastWatched.takeIf { it > 0L }
                    ?: trustedUpdatedAt(entry)
            ),
            libraryEntry = entry,
            dismissKey = key
        )
    }

    // Progress-only shows (played here, no library row — e.g.
    // removed from the library, or a synthetic source-road id):
    // exact local resume only, never an invented next episode.
    for ((mediaId, rows) in progressByMedia) {
        if (mediaId in covered) continue
        val newest = rows.maxByOrNull { it.updatedAt } ?: continue
        if (newest.positionMs <= 0) continue
        val fraction = if (newest.durationMs > 0) {
            newest.positionMs.toDouble() / newest.durationMs.toDouble()
        } else {
            0.0
        }
        if (fraction >= finishedFraction) continue
        // Exact dismissal includes the position (see above);
        // the legacy position-less key is still honoured.
        val key = "$mediaId:0:${newest.episode}:${newest.positionMs}"
        val legacyKey = "$mediaId:0:${newest.episode}"
        if (key in dismissed || legacyKey in dismissed) continue
        out += CwEntry(
            mediaId = mediaId,
            episode = newest.episode,
            kind = CwKind.EXACT_LOCAL,
            progress = newest,
            sortMs = minOf(nowMs, newest.updatedAt),
            libraryEntry = null,
            dismissKey = key
        )
    }

    return out.sortedByDescending { it.sortMs }.take(limit)
}

/**
 * Local "Remove from Continue Watching" record. A tracker-
 * derived card has no local progress to delete, and removing
 * it must not change the synced status — so the dismissal is
 * this device's alone, keyed by the watched count it was made
 * at (and, for an exact resume, the exact position). When
 * progress advances, the key changes and the show earns its
 * card back.
 */
object CwDismissals {
    private const val STORE = "cw_dismissals"
    private const val KEY = "dismissed_keys"

    fun load(context: Context): Set<String> =
        context.applicationContext
            .getSharedPreferences(STORE, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet())
            ?.toSet()
            ?: emptySet()

    fun dismiss(context: Context, key: String) {
        val prefs = context.applicationContext
            .getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val next = (prefs.getStringSet(KEY, emptySet()) ?: emptySet()) + key
        // Bounded: dismissals for long-finished shows are dead
        // weight; keep the newest 200 by insertion is not
        // tracked, so cap by dropping arbitrary elders only
        // past a generous bound.
        val capped = if (next.size > 200) next.drop(next.size - 200).toSet() else next
        prefs.edit().putStringSet(KEY, capped).apply()
    }

    /** Undo a dismissal (Aperture adopt: CW remove with
     *  Undo). Only the named key returns; the caller
     *  restores the progress rows it captured. */
    fun undismiss(context: Context, key: String) {
        val prefs = context.applicationContext
            .getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val next = (prefs.getStringSet(KEY, emptySet()) ?: emptySet()) - key
        prefs.edit().putStringSet(KEY, next).apply()
    }
}

/** The tracker whose list Continue Watching is derived from,
 *  for honest card labels: the primary tracker when it is
 *  signed in, else whichever tracker is signed in, else null
 *  (the library is then this device's own record). */
fun cwTrackerName(context: Context): String? {
    val primaryIsMal = MalAuth.primaryTracker(context) == MalAuth.TRACKER_MAL
    val aniListIn = AniListAuth.isSignedIn(context) && !AniListAuth.isExpired(context)
    val malIn = MalAuth.isSignedIn(context) && !MalAuth.isExpired(context)
    return when {
        primaryIsMal && malIn -> "MyAnimeList"
        !primaryIsMal && aniListIn -> "AniList"
        aniListIn -> "AniList"
        malIn -> "MyAnimeList"
        else -> null
    }
}

/**
 * The primary-tracker / account warning line for Settings.
 * Continue Watching only matches across devices when both
 * use the same tracker account, and a primary tracker that
 * is signed out silently hands status decisions to the
 * other one — both are worth saying out loud, with the
 * usernames, where the choice is made. Pure; null user =
 * signed out or expired.
 */
fun primaryTrackerWarning(
    primaryIsMal: Boolean,
    aniListUser: String?,
    malUser: String?
): String {
    val primaryName = if (primaryIsMal) "MyAnimeList" else "AniList"
    val primaryUser = if (primaryIsMal) malUser else aniListUser
    val otherName = if (primaryIsMal) "AniList" else "MyAnimeList"
    val otherUser = if (primaryIsMal) aniListUser else malUser
    return when {
        primaryUser == null && otherUser != null ->
            "$primaryName is primary but not signed in — " +
                "$otherName ($otherUser) decides status until you sign in"
        primaryUser == null ->
            "Sign in to $primaryName — use the same account on " +
                "phone and TV so Continue Watching matches"
        otherUser != null ->
            "AniList: $aniListUser · MyAnimeList: $malUser — " +
                "progress goes to both, $primaryName decides status. " +
                "Use the same accounts on phone and TV"
        else ->
            "Signed in as $primaryUser — use the same account on " +
                "phone and TV so Continue Watching matches"
    }
}
