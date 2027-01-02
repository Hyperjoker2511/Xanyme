package com.xanyme.app.data

import android.content.Context
import java.security.MessageDigest

/**
 * Last-played identity (Patch A, 1.22.68 diagnosis §1):
 * what ACTUALLY played last for one show, recorded on the
 * first rendered frame of a successful play.
 *
 * This is deliberately SEPARATE from the per-show manual
 * playback intent (PlayerLogic.PlaybackIntent): the intent
 * is the viewer's own Quality pick and is only ever written
 * by his hand; this record is written by automatic playback
 * too (Auto winner, failover winner, starting server) and
 * must never overwrite, create or masquerade as that intent.
 * Where both exist the manual intent still leads ranking
 * and server choice; the last-played identity only says
 * WHERE to resume from (source + the source's own show /
 * episode URLs) and, when no manual intent exists, which
 * server/type/quality/audio/subtitle shape last worked.
 *
 * Resume used to remember the position but not what played:
 * backing out of the player rebuilt Details, re-fetched
 * AniList behind its rate gate and re-matched every source
 * in the background lane, so Resume after a long watch (the
 * 10-minute matcher cache long expired) was a full
 * re-derivation. With this identity, Resume / Continue
 * Watching / History go straight to the one source that
 * played, in the manual lane; matching every source is the
 * background fallback only, when the direct road fails.
 */
data class LastPlayedIdentity(
    /** AniList id; 0 for a source-only play with no AniList
     *  identity (then [sourceId] + [animeUrl] is the key). */
    val mediaId: Int = 0,
    val sourceId: Long = 0L,
    /** Extension package of the serving copy (twin guard:
     *  a different package now owning this source id must
     *  not inherit the identity). Blank when unknown. */
    val sourcePkg: String = "",
    val sourceName: String = "",
    /** The source's OWN show URL/title — the direct road
     *  needs no title search with these. */
    val animeUrl: String = "",
    val animeTitle: String = "",
    /** The episode's own source URL + number as played. */
    val episodeUrl: String = "",
    val episodeNumber: Int = 0,
    /** Server identity in intentServerName shape: the
     *  language is preserved ("Abyss Hindi"), so the Hindi
     *  variant leads again, never its Japanese twin. */
    val serverName: String = "",
    val serverLanguage: String = "",
    /** "hard" / "soft" / "dub" / "" (source didn't say). */
    val type: String = "",
    /** Raw quality label of the played link. */
    val quality: String = "",
    val resolution: Int? = null,
    val audioLang: String = "",
    /** "auto" | "off" | "track" | "hard". */
    val subtitleMode: String = "auto",
    val subtitleLang: String = "",
    val playedAtMs: Long = 0L
) {
    /** The direct road can run: a named source and its own
     *  show URL. Anything less is not an identity. */
    val usable: Boolean
        get() = sourceId != 0L && animeUrl.isNotBlank()
}

private fun lastPlayedClean(v: String): String =
    v.replace(Regex("""[\t\r\n]+"""), " ").trim()

/** Tab-joined v1 record (the PlaybackIntent store shape).
 *  URLs keep their bytes except tab/newline, which no real
 *  source URL carries. */
fun encodeLastPlayed(id: LastPlayedIdentity): String = listOf(
    "1",
    id.mediaId.toString(),
    id.sourceId.toString(),
    lastPlayedClean(id.sourcePkg),
    lastPlayedClean(id.sourceName),
    lastPlayedClean(id.animeUrl),
    lastPlayedClean(id.animeTitle),
    lastPlayedClean(id.episodeUrl),
    id.episodeNumber.toString(),
    lastPlayedClean(id.serverName),
    lastPlayedClean(id.serverLanguage),
    lastPlayedClean(id.type),
    lastPlayedClean(id.quality),
    id.resolution?.toString() ?: "",
    lastPlayedClean(id.audioLang),
    lastPlayedClean(id.subtitleMode),
    lastPlayedClean(id.subtitleLang),
    id.playedAtMs.toString()
).joinToString("\t")

fun parseLastPlayed(raw: String?): LastPlayedIdentity? {
    val parts = raw?.split("\t") ?: return null
    if (parts.size < 18 || parts[0] != "1") return null
    val type = parts[11].trim().lowercase()
    val mode = parts[15].trim().lowercase()
    val parsed = LastPlayedIdentity(
        mediaId = parts[1].trim().toIntOrNull() ?: 0,
        sourceId = parts[2].trim().toLongOrNull() ?: 0L,
        sourcePkg = parts[3].trim(),
        sourceName = parts[4].trim(),
        animeUrl = parts[5].trim(),
        animeTitle = parts[6].trim(),
        episodeUrl = parts[7].trim(),
        episodeNumber = parts[8].trim().toIntOrNull() ?: 0,
        serverName = parts[9].trim(),
        serverLanguage = parts[10].trim(),
        type = if (type in setOf("hard", "soft", "dub")) type else "",
        quality = parts[12].trim(),
        resolution = parts[13].trim().toIntOrNull()
            ?.takeIf { it in 100..4320 },
        audioLang = parts[14].trim(),
        subtitleMode = if (mode in setOf("auto", "off", "track", "hard")) {
            mode
        } else {
            "auto"
        },
        subtitleLang = parts[16].trim(),
        playedAtMs = parts[17].trim().toLongOrNull() ?: 0L
    )
    return parsed.takeIf { it.usable }
}

/**
 * Persisted last-played identities, one per show. AniList
 * plays key by media id; source-only plays key by
 * source + show URL (hashed, so a URL never becomes a giant
 * preference key). A play that carries BOTH identities is
 * written under both keys, so whichever road reopens the
 * show finds it.
 */
object LastPlayedStore {
    private const val STORE = "last_played"

    private fun mediaKey(mediaId: Int) = "media:$mediaId"

    private fun sourceKey(sourceId: Long, animeUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$sourceId|$animeUrl".toByteArray(Charsets.UTF_8))
        return "source:" + digest.joinToString("") { "%02x".format(it) }
            .take(40)
    }

    fun save(context: Context, identity: LastPlayedIdentity) {
        if (!identity.usable) return
        val prefs = context.applicationContext
            .getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val encoded = encodeLastPlayed(identity)
        val edit = prefs.edit()
            .putString(
                sourceKey(identity.sourceId, identity.animeUrl),
                encoded
            )
        if (identity.mediaId > 0) {
            edit.putString(mediaKey(identity.mediaId), encoded)
        }
        edit.apply()
    }

    fun load(context: Context, mediaId: Int): LastPlayedIdentity? {
        if (mediaId <= 0) return null
        val prefs = context.applicationContext
            .getSharedPreferences(STORE, Context.MODE_PRIVATE)
        return parseLastPlayed(prefs.getString(mediaKey(mediaId), null))
            ?.takeIf { it.mediaId == mediaId }
    }

    /** Easy clear (Aperture adapt): forget this show's
     *  remembered stream; next play resolves fresh. */
    fun clear(context: Context, mediaId: Int) {
        if (mediaId <= 0) return
        val prefs = context.applicationContext
            .getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val existing = parseLastPlayed(
            prefs.getString(mediaKey(mediaId), null)
        )
        val edit = prefs.edit().remove(mediaKey(mediaId))
        if (existing != null) {
            edit.remove(
                sourceKey(existing.sourceId, existing.animeUrl)
            )
        }
        edit.apply()
    }

    fun loadForSourceShow(
        context: Context,
        sourceId: Long,
        animeUrl: String
    ): LastPlayedIdentity? {
        if (sourceId == 0L || animeUrl.isBlank()) return null
        val prefs = context.applicationContext
            .getSharedPreferences(STORE, Context.MODE_PRIVATE)
        return parseLastPlayed(
            prefs.getString(sourceKey(sourceId, animeUrl), null)
        )?.takeIf {
            it.sourceId == sourceId && it.animeUrl == animeUrl
        }
    }
}

/**
 * May the direct one-source road run for this identity?
 * Pure, so the contract tests drive it directly.
 *
 * Rules: the identity must name this show and a source
 * that is still enabled; a recorded package must still be
 * the package owning that source id (twin guard — blank
 * on either side decides nothing); an excluded source
 * (failover already tried it) never re-runs; an exclusive
 * manual pick of ANOTHER source always wins — the direct
 * road serves only when the pick is this source, Auto, or
 * no pick at all. A non-exclusive preferred source naming
 * another source is the viewer's saved pick and likewise
 * outranks the identity.
 */
fun lastPlayedFastPathAllowed(
    identity: LastPlayedIdentity?,
    mediaId: Int,
    preferredSourceId: String?,
    exclusive: Boolean,
    exclude: Set<Long>,
    enabledSourceIds: Set<Long>,
    pkgBySourceId: Map<Long, String?>
): Boolean {
    val id = identity ?: return false
    if (!id.usable) return false
    if (id.mediaId > 0 && id.mediaId != mediaId) return false
    // Media-0 identity never serves a named show,
    // and a blank title is no identity (1.23.35).
    if (mediaId > 0 && id.mediaId == 0) return false
    if (id.animeTitle.isBlank()) return false
    if (id.sourceId in exclude) return false
    if (id.sourceId !in enabledSourceIds) return false
    val currentPkg = pkgBySourceId[id.sourceId]
    if (id.sourcePkg.isNotBlank() &&
        !currentPkg.isNullOrBlank() &&
        id.sourcePkg != currentPkg
    ) {
        return false
    }
    val preferred = preferredSourceId
        ?.takeUnless { it.isBlank() || it == "auto" }
        // Exclusive with no named source names nothing the
        // direct road may serve.
        ?: return !exclusive
    // A numeric pick names a source id exactly; a legacy
    // name pick names the source by name. Either way, a
    // pick of another source outranks the identity.
    val preferredId = preferred.toLongOrNull()
    return if (preferredId != null) {
        preferredId == id.sourceId
    } else {
        preferred.equals(id.sourceName, ignoreCase = true)
    }
}

/**
 * Source order for matching / fallback walks: the viewer's
 * manual pick first, then the last-played source, then the
 * rest in their given order. Pure.
 */
fun orderLastPlayedFirst(
    sourceIds: List<Long>,
    manualPickId: Long?,
    lastPlayedSourceId: Long?
): List<Long> {
    val head = listOfNotNull(manualPickId, lastPlayedSourceId)
        .filter { it in sourceIds }
        .distinct()
    return head + sourceIds.filter { it !in head }
}

/** What a parked Resume/Play tap should do now. */
enum class PendingPlayDecision {
    /** A source landed: play. */
    FIRE,

    /** Still checking and inside the wait budget: keep waiting. */
    WAIT,

    /** Every source answered with no match, or the wait
     *  budget ran out: un-park and show the picker. A tap
     *  must never sit on "Finding your source…" forever. */
    PICKER
}

/** How long a parked tap waits for matching before the
 *  picker takes over. Background matching caps at 20s per
 *  source; 30s covers a slow-but-answering lane without
 *  stranding the viewer. */
const val PENDING_PLAY_TIMEOUT_MS = 30_000L

fun pendingPlayDecision(
    hasSelected: Boolean,
    anyChecking: Boolean,
    waitedMs: Long,
    timeoutMs: Long = PENDING_PLAY_TIMEOUT_MS
): PendingPlayDecision = when {
    hasSelected -> PendingPlayDecision.FIRE
    !anyChecking -> PendingPlayDecision.PICKER
    waitedMs >= timeoutMs -> PendingPlayDecision.PICKER
    else -> PendingPlayDecision.WAIT
}

/**
 * Details seed retention window: backing out of the player
 * (or returning from Continue Watching / History) inside
 * this window repaints the retained media + matches at
 * once and refreshes behind them, instead of a spinner
 * plus a full re-match. Pure freshness check.
 */
// Long on purpose: the seed must survive a whole watch
// session (back out after an hour, Resume still paints
// at once). Staleness is guarded by the background
// refresh behind it, not by expiring the paint.
const val DETAILS_SEED_TTL_MS = 12 * 60 * 60_000L

/** Cap a Resume/Play episode to the highest episode
 *  actually known to exist (fresh review P1-1): the
 *  session road already capped to the selected source's
 *  max, but the last-played fast road asked for
 *  watched+1 uncapped — a finished show (watched == total)
 *  asked the player for a nonexistent total+1. [knownMaxEp]
 *  is the caller's best proven max (landed source lists,
 *  or a finished show's total); null/<=0 knows nothing and
 *  the episode stands (a releasing show's next episode may
 *  have just aired). Pure. */
fun capResumeEpisode(epNum: Int, knownMaxEp: Int?): Int =
    if (knownMaxEp != null && knownMaxEp > 0) {
        epNum.coerceIn(1, knownMaxEp)
    } else {
        epNum.coerceAtLeast(1)
    }

fun detailsSeedFresh(
    seedMediaId: Int,
    mediaId: Int,
    seedAtMs: Long,
    nowMs: Long,
    ttlMs: Long = DETAILS_SEED_TTL_MS
): Boolean =
    seedMediaId == mediaId && mediaId > 0 &&
        seedAtMs > 0L && nowMs - seedAtMs in 0..ttlMs
