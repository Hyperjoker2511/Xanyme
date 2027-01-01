package com.xanyme.app.ui.screens

import com.xanyme.app.data.StreamEngine
import kotlin.math.roundToInt

// ============================================================
// Pure logic for the player settings sheet: list-first
// eight groups (Playback, Quality, Audio, Subtitles,
// Gestures & seek, Player layout, Speed, Advanced), the
// Quality group holding servers with their qualities
// inside each server, one 0-200% volume with a visible
// boost row, source-default subtitles first. The old
// door strings ("audio"/"subs"/"server"/"speed"/
// "player") stay the wire format PlayerScreen reads:
// Quality reports "server" so its checking/drain logic
// runs exactly as before, the list and every other
// group report "player" (Audio/Subs/Speed keep their
// own doors). No Compose here — every rule is
// unit-testable off-device.
// ============================================================

/** The eight settings groups, list order. */
internal val PLAYER_SETTINGS_GROUPS = listOf(
    "playback" to "Playback",
    "quality" to "Quality",
    "audio" to "Audio",
    "subtitles" to "Subtitles",
    "gestures" to "Gestures & seek",
    "layout" to "Player layout",
    "speed" to "Speed",
    "advanced" to "Advanced"
)

/**
 * Which group a quick door jumps straight into; the
 * gear (null / "player" / unknown) opens the list
 * itself, so it maps to no group.
 */
internal fun playerSettingsGroupForDoor(
    door: String?
): String? = when (door) {
    "audio" -> "audio"
    "subs" -> "subtitles"
    "server", "quality" -> "quality"
    "speed" -> "speed"
    else -> null
}

/**
 * The door string reported to PlayerScreen for the
 * group on screen (null = the list). Quality MUST
 * report "server": that string drives the screen's
 * server checking/drain while the group is open.
 */
internal fun playerSheetDoorForGroup(
    group: String?
): String = when (group) {
    "quality" -> "server"
    "audio" -> "audio"
    "subtitles" -> "subs"
    "speed" -> "speed"
    else -> "player"
}

/**
 * What Back does in the sheet: a group opened from
 * the list returns to the list; a quick-door group
 * (and the list itself) closes the sheet.
 */
internal fun playerSettingsBackReturnsToList(
    group: String?,
    openedViaList: Boolean
): Boolean = group != null && openedViaList

/**
 * Section blocks each group renders, each existing
 * block in exactly one group. The list (null group)
 * renders none of them — it renders the group rows.
 */
internal fun playerSettingsSectionsForGroup(
    group: String?
): List<String> = when (group) {
    "playback" -> listOf("episode", "skipnext", "sleep", "background")
    "quality" -> listOf("quality")
    "audio" -> listOf("audio")
    "subtitles" -> listOf("subs", "sublook")
    "gestures" -> listOf("touch", "skipamount", "timedisplay")
    "layout" -> listOf("fit", "playerbg", "bright", "screen")
    "speed" -> listOf("speed")
    "advanced" -> listOf("diagnostics", "decoder", "stats", "download", "external")
    else -> emptyList()
}

/**
 * Visible Volume boost row choices: label to the
 * one 0-200% volume percent a tap applies through
 * the same onVolumePercent truth as the slider.
 * 133/167% are +198/+402 mB, i.e. +2/+4 dB rounded.
 */
internal val VOLUME_BOOST_CHOICES = listOf(
    "Off" to 100,
    "+2 dB" to 133,
    "+4 dB" to 167,
    "+6 dB" to 200
)

/** Boost value shown on the row: "Off" or "+N dB"
 *  (rounded, so the 133% pill reads +2 dB). */
internal fun volumeBoostValueLabel(boostMb: Int): String =
    if (boostMb <= 0) {
        "Off"
    } else {
        "+${(boostMb / 100f).roundToInt()} dB"
    }

/** Which boost pill reads selected: Off whenever
 *  no boost is applied (any volume up to 100%),
 *  otherwise the pill whose percent is current. */
internal fun volumeBoostPillSelected(
    choicePercent: Int,
    percent: Int,
    boostMb: Int
): Boolean = if (choicePercent <= 100) {
    boostMb <= 0
} else {
    percent == choicePercent
}

/**
 * Quality section header, plain and clear: Dub,
 * Sub, Hard sub and Soft sub stay distinct words
 * (never collapsed into one "Sub"), an unstated
 * type says so. Uppercase ready for the header row.
 */
internal fun qualitySectionHeaderLabel(
    section: String
): String = section
    .replace(
        Regex(
            "\\btype not stated\\b",
            RegexOption.IGNORE_CASE
        ),
        "Not stated"
    )
    .replace(Regex("\\s+"), " ")
    .trim()
    .ifBlank { "Not stated" }
    .uppercase()

/** Lazy keys for pending/failed server rows: name
 *  AND index, so two same-named servers never share
 *  a key (a shared key recycles one row's state
 *  onto the other — the ghost-overlap shape). */
internal fun serverPendingRowKey(
    index: Int,
    name: String
): String = "server:pending:$index:$name"

internal fun serverDroppedRowKey(
    index: Int,
    name: String
): String = "server:dropped:$index:$name"

/**
 * Plain words for a failed server, shown at its row:
 * at most five words, and it says plainly whether the
 * server side or our side failed. Technical link-shape
 * wording is our side ("Our link handling failed"),
 * never dressed up as the server not answering; a
 * server we never asked says so ("We didn't try yet").
 * The row itself always offers Retry.
 */
internal fun plainServerFailureReason(reason: String?): String {
    val r = reason?.trim().orEmpty()
    if (r.isBlank()) return "Server didn't answer"
    // Verdict short reasons (headers-aware, computed in
    // StreamWalkPolicy) arrive already plain and final:
    // never re-classify them by substring, or "Refused —
    // headers may be missing" becomes "didn't answer".
    if ("—" in r || r.startsWith("Gone on server") ||
        r.startsWith("Server error (") ||
        r == "Not tried yet" || r == "No videos from server"
    ) return r
    val low = r.lowercase()
    return when {
        // Real server answers first: a 403/429 page that
        // failed parsing is still blocked/wait, never
        // relabelled as our link handling.
        "429" in low || "rate limit" in low ||
            "too many requests" in low ->
            "Server asked us to wait"
        "403" in low || "blocked" in low ||
            "forbidden" in low ->
            "Server blocked us"
        "timed out" in low || "timeout" in low ->
            "Server took too long"
        "404" in low || "410" in low ||
            "not found" in low || "no stream" in low ||
            "no video" in low || "no videos" in low ||
            "gave no playable" in low || "empty" in low ->
            "Server has no episode"
        "500" in low || "502" in low || "503" in low ||
            "504" in low || "server error" in low ->
            "Server error, try again"
        "not tried" in low || "pending" in low ||
            "skipped" in low || "lazy" in low ||
            "abandon" in low ||
            "never asked" in low || "still checking" in low ||
            "tap to load" in low ->
            "Tap to load"
        "recognised" in low || "recognized" in low ||
            "format" in low || "can't use" in low ||
            "cannot use" in low || "unsupported" in low ||
            "unusable link" in low || "expected url scheme" in low ->
            "Our link handling failed"
        "parse" in low || "extractor" in low ||
            "header" in low || "null" in low ||
            "exception" in low || "http" in low ->
            "Server didn't answer"
        else -> "Couldn't play this server"
    }
}

/** Type pill, distinct words: "Sub" is its own type,
 *  never folded into Soft sub; no pill when the type
 *  truly is not stated. */
internal fun subDubPill(group: String): String? =
    when (qualityTypeSectionOf(group)) {
        "sub" -> "Sub"
        "soft" -> "Soft sub"
        "dub" -> "Dub"
        "hard" -> "Hard sub"
        else -> null
    }

/**
 * Quality type sections in display order: Sub, Soft
 * sub, Dub, Hard sub, Not stated — every server shows
 * in its own type group, pending/failed/working alike.
 * "" is the Not stated section.
 */
internal val QUALITY_TYPE_SECTIONS =
    listOf("sub", "soft", "dub", "hard", "")

internal fun qualityTypeSectionLabel(section: String): String =
    when (section) {
        "sub" -> "Sub"
        "soft" -> "Soft sub"
        "dub" -> "Dub"
        "hard" -> "Hard sub"
        else -> "Not stated"
    }

/**
 * The type section a server belongs to, from its type
 * word or group label ("Japanese · Soft sub", "Sub",
 * "Dub", "hard", …). Hard/Soft/Dub are read before the
 * generic Sub word they contain; a bare "Sub" is the
 * distinct Sub section, never Soft and never Not
 * stated. [fallback] (a pending row's raw name) is
 * read only when [typeOrGroup] states nothing.
 */
internal fun qualityTypeSectionOf(
    typeOrGroup: String,
    fallback: String = ""
): String {
    fun sectionOf(words: String): String? {
        val g = words.lowercase()
        return when {
            Regex("""\b(h-?sub|hard\s?-?sub(bed)?|hardsubbed)\b""")
                .containsMatchIn(g) || g.trim() == "hard" -> "hard"
            Regex("""\b(soft|multi)\s?-?sub(bed|s)?\b""")
                .containsMatchIn(g) || g.trim() == "soft" -> "soft"
            Regex("""\bdub(bed|bing)?\b""")
                .containsMatchIn(g) -> "dub"
            Regex("""\bsub(bed|s)?\b""")
                .containsMatchIn(g) -> "sub"
            else -> null
        }
    }
    return sectionOf(typeOrGroup)
        ?: sectionOf(fallback)
        ?: ""
}

/** Stable identity of one pending row for union/busy:
 *  its slotId exactly; a blank slot (older rows) falls
 *  back to name + raw hoster + index so two same-named
 *  rows still never merge. */
internal fun pendingRowIdentity(
    row: com.xanyme.app.data.ExtensionBridge.PendingServerRow
): String = row.slotId.takeIf { it.isNotBlank() }
    ?: ("name:" + row.name + "|" + row.rawHosterName +
        "|" + row.hosterIndex)

/**
 * Pending rows union by slotId within one
 * source+episode ([sameKey]): a row already shown is
 * replaced IN PLACE with its fresh state, new rows
 * append in fresh order, and a shown row absent from
 * the fresh set is dropped — it answered, failed into
 * its failed row, or went stale, and the panel shows
 * the truth instead of a ghost. A different key
 * (source/episode moved) replaces the list whole:
 * stale rows from the old key never ride along.
 */
internal fun unionPendingServerRows(
    existing: List<com.xanyme.app.data.ExtensionBridge.PendingServerRow>,
    fresh: List<com.xanyme.app.data.ExtensionBridge.PendingServerRow>,
    sameKey: Boolean
): List<com.xanyme.app.data.ExtensionBridge.PendingServerRow> {
    val freshUnique = fresh.distinctBy { pendingRowIdentity(it) }
    if (!sameKey) return freshUnique
    val freshById = freshUnique.associateBy { pendingRowIdentity(it) }
    val kept = existing.mapNotNull { row ->
        freshById[pendingRowIdentity(row)]
    }
    val keptIds = kept.map { pendingRowIdentity(it) }.toSet()
    return kept + freshUnique.filter {
        pendingRowIdentity(it) !in keptIds
    }
}

/**
 * The exact row a dropped-only server's Retry tap
 * extracts. A known [droppedSlotId] is identity: the
 * pending row carrying that slot, or a failed row
 * carrying the slot itself when no pending row is
 * published for it — never a synthesised name
 * identity, which the bridge can only answer STALE,
 * and never a same-named twin. Slotless (the caller
 * never knew the hoster): resolve against the pending
 * rows by exact name key + language agreement + type
 * (a stated dropped type must match exactly), the
 * Nth duplicate dropped row taking the Nth matching
 * pending row so twins stay distinct. No match: a
 * failed row named exactly [droppedName], which the
 * bridge's name peek can still find in its failed
 * queue. Pure, for the contract tests.
 */
internal fun resolveDroppedRetryRow(
    droppedName: String,
    droppedSlotId: String,
    droppedNames: List<String>,
    droppedIndex: Int,
    pendingRows:
        List<com.xanyme.app.data.ExtensionBridge.PendingServerRow>,
    reason: String = ""
): com.xanyme.app.data.ExtensionBridge.PendingServerRow {
    val droppedType = qualityTypeSectionOf("", droppedName)
    // Display suffixes ("(2)", "#456") are not
    // identity: the synthetic row names the server
    // exactly as the bridge's name peek knows it.
    val plainName = com.xanyme.app.data.StreamWalkPolicy
        .stripServerDisplaySuffix(droppedName)
    fun synthetic(slotId: String) =
        com.xanyme.app.data.ExtensionBridge.PendingServerRow(
            name = plainName,
            failed = true,
            slotId = slotId,
            rawHosterName = plainName,
            hosterIndex = -1,
            verdict = com.xanyme.app.data.StreamWalkPolicy
                .classifyFailedServer(reason),
            type = droppedType,
            statusText = reason
        )
    if (droppedSlotId.isNotBlank()) {
        return pendingRows.firstOrNull {
            it.slotId == droppedSlotId
        } ?: synthetic(droppedSlotId)
    }
    val policy = com.xanyme.app.data.StreamWalkPolicy
    val key = policy.serverRowMatchKey(droppedName)
    if (key.isBlank()) return synthetic("")
    val candidates = pendingRows.filter { row ->
        policy.serverRowMatchKey(row.name) == key &&
            policy.serverLanguagesAgree(
                row.name, droppedName
            ) &&
            (droppedType.isBlank() ||
                qualityTypeSectionOf(row.type, row.name) ==
                droppedType)
    }
    val nth = droppedNames.take(droppedIndex).count {
        policy.serverRowMatchKey(it) == key &&
            policy.serverLanguagesAgree(it, droppedName) &&
            (droppedType.isBlank() ||
                qualityTypeSectionOf("", it) == droppedType)
    }
    return candidates.getOrNull(nth) ?: synthetic("")
}

/**
 * One volume, 0-200%: up to 100% is the player volume,
 * above 100% is loudness boost (+6 dB at 200%, i.e.
 * 600 mB). The panel wires this onto the existing
 * volumeLevel/onVolume + boostMb/onBoost state; a
 * legacy boost above +6 dB reads as 200% and the first
 * slider/stepper touch normalises it onto this ladder.
 */
internal fun volumePercent(
    volumeLevel: Float,
    boostMb: Int
): Int = if (boostMb > 0) {
    (100 + boostMb / 6).coerceIn(0, 200)
} else {
    (volumeLevel * 100f).roundToInt().coerceIn(0, 200)
}

internal fun volumeLevelForPercent(percent: Int): Float =
    percent.coerceIn(0, 100) / 100f

internal fun boostMbForPercent(percent: Int): Int =
    (percent.coerceIn(100, 200) - 100) * 6

/** Source-default subtitle row label, ticked first:
 *  "Auto · English (source default)". The language is
 *  named only when it is honestly known (Auto playing
 *  it); otherwise no language is promised. */
internal fun autoSubtitleLabel(language: String?): String {
    val lang = language?.trim().orEmpty()
    return if (lang.isBlank()) {
        "Auto (source default)"
    } else {
        "Auto \u00b7 $lang (source default)"
    }
}

/** One server choice in the merged Server tab: a
 *  section header above it, the server named once,
 *  its quality rows inside it. */
internal data class ServerTabBlock(
    val key: String,
    val sectionHeader: String,
    val group: String,
    val server: String,
    val language: String,
    val rows: List<IndexedValue<StreamEngine.QualityPanelRow>>
)

/**
 * Server blocks in the frozen entry order: section
 * headers from the entries, rows grouped by server
 * identity (group + server + language — the same
 * server in Japanese and English stays two choices),
 * first occurrence wins the position, later arrivals
 * of the same server join its block instead of
 * repeating the name. Rows no entry carries append
 * at the end, grouped the same way.
 */
internal fun buildServerTabBlocks(
    entries: List<StreamEngine.QualityEntry>,
    rows: List<StreamEngine.QualityPanelRow>
): List<ServerTabBlock> {
    val blocks = LinkedHashMap<String, ServerTabBlock>()
    fun add(section: String, pos: Int) {
        val row = rows.getOrNull(pos) ?: return
        val key = qualityServerKey(
            row.group, row.server, row.language
        )
        val existing = blocks[key]
        blocks[key] = if (existing == null) {
            ServerTabBlock(
                key = key,
                // Section from the row's own type words:
                // a generic Sub server is the distinct
                // Sub section, whatever header the
                // entry stream carried.
                sectionHeader = qualityTypeSectionLabel(
                    qualityTypeSectionOf(row.group)
                ),
                group = row.group,
                server = row.server,
                language = row.language,
                rows = listOf(IndexedValue(pos, row))
            )
        } else {
            existing.copy(
                rows = existing.rows + IndexedValue(pos, row)
            )
        }
    }
    var section = ""
    val carried = mutableSetOf<Int>()
    for (entry in entries) {
        when (entry.contentType) {
            "q-group" -> section = entry.headerText
            "q-row" -> {
                carried += entry.rowIndex
                add(section, entry.rowIndex)
            }
        }
    }
    rows.indices.filter { it !in carried }
        .forEach { add(section, it) }
    return blocks.values.toList()
}

/** A separate-Video quality of one server. */
internal data class ServerLinkQuality(
    val height: Int?,
    val linkIndex: Int,
    val isCurrent: Boolean,
    val detail: String? = null,
    // Expanded master's Auto row (1.23.22): plans
    // as the Auto row itself, never as a
    // height-less link row beside a synthetic Auto.
    val isMasterAuto: Boolean = false
)

/** A master-variant quality of the playing stream. */
internal data class ServerVariantQuality(
    val height: Int,
    val selected: Boolean,
    val playingNow: Boolean,
    val detail: String? = null
)

internal enum class ServerQualityAction {
    AUTO_VARIANT, VARIANT, AUTO_LINK, LINK
}

/** One quality row inside an expanded server. */
internal data class PlannedServerQuality(
    val key: String,
    val label: String,
    val height: Int?,
    val action: ServerQualityAction,
    val linkIndex: Int,
    val selected: Boolean,
    val playing: Boolean,
    val detail: String? = null
)

/**
 * Quality rows inside one server: Auto first, then
 * every height ONCE, full inside the expanded
 * server — duplicate heights from links/variants
 * merge into one row with details stated once. The
 * expanded master's own Auto link is represented by
 * the Auto row itself when no playing-master variants
 * own that choice; beside variants it stays as its
 * own link row. A single resulting row is the one
 * quality, shown inline like any other.
 */
internal fun planServerQualities(
    links: List<ServerLinkQuality>,
    variants: List<ServerVariantQuality>
): List<PlannedServerQuality> {
    val masterAuto = links.firstOrNull {
        it.isMasterAuto
    }?.takeIf { variants.isEmpty() }
    val heightRows = mutableListOf<PlannedServerQuality>()
    variants.forEachIndexed { vi, variant ->
        heightRows += PlannedServerQuality(
            key = "variant:" + variant.height + ":" + vi,
            label = if (variant.height > 0) {
                "${variant.height}p"
            } else {
                "Not stated"
            },
            height = variant.height,
            action = ServerQualityAction.VARIANT,
            linkIndex = -1,
            selected = variant.selected,
            playing = variant.playingNow,
            detail = variant.detail
        )
    }
    links.forEachIndexed { li, link ->
        if (masterAuto != null && link === masterAuto) {
            return@forEachIndexed
        }
        heightRows += PlannedServerQuality(
            key = "link:" + link.linkIndex + ":" + li,
            label = link.height?.let { "${it}p" } ?: "Not stated",
            height = link.height,
            action = ServerQualityAction.LINK,
            linkIndex = link.linkIndex,
            selected = link.isCurrent,
            playing = link.isCurrent,
            detail = link.detail
        )
    }
    // Deduped full qualities (1.23.27): Auto once,
    // each height once. A playing variant and its
    // same-height link are ONE row (variant wins on
    // the playing server, it pins in place); details
    // merge stated-once short. Height-less rows keep
    // one row per distinct detail (bitrate rows).
    val deduped = heightRows
        .groupBy { row ->
            row.height?.takeIf { it > 0 }?.let { "h:$it" }
                ?: ("d:" + (row.detail ?: "")
                    .lowercase().trim())
        }
        .values.map { group ->
            val winner = group.maxWithOrNull(
                compareBy<PlannedServerQuality> {
                    if (it.playing) 2 else 0
                }.thenBy {
                    if (it.selected) 1 else 0
                }.thenBy {
                    if (it.action ==
                        ServerQualityAction.VARIANT
                    ) 1 else 0
                }
            ) ?: group.first()
            winner.copy(
                selected = group.any { it.selected },
                playing = group.any { it.playing },
                detail = dedupeDetailParts(
                    *group.mapNotNull { it.detail }
                        .toTypedArray()
                )
            )
        }
    val sorted = deduped.sortedByDescending {
        it.height ?: 0
    }
    if (sorted.size <= 1 && masterAuto == null) {
        return onePlayingMarker(sorted)
    }
    val bestLink = links.maxWithOrNull(
        compareBy<ServerLinkQuality> { it.height ?: 0 }
            .thenBy { if (it.isCurrent) 1 else 0 }
    )
    val auto = if (masterAuto != null) {
        PlannedServerQuality(
            key = "auto",
            label = "Auto",
            height = null,
            action = ServerQualityAction.AUTO_LINK,
            linkIndex = masterAuto.linkIndex,
            selected = masterAuto.isCurrent,
            playing = masterAuto.isCurrent,
            detail = masterAuto.detail
        )
    } else if (variants.isNotEmpty()) {
        PlannedServerQuality(
            key = "auto",
            label = "Auto",
            height = null,
            action = ServerQualityAction.AUTO_VARIANT,
            linkIndex = -1,
            selected = variants.none { it.selected },
            playing = variants.none { it.selected } &&
                variants.any { it.playingNow }
        )
    } else {
        PlannedServerQuality(
            key = "auto",
            label = "Auto",
            height = bestLink?.height,
            action = ServerQualityAction.AUTO_LINK,
            linkIndex = bestLink?.linkIndex ?: -1,
            selected = false,
            playing = false
        )
    }
    return onePlayingMarker(listOf(auto) + sorted)
}


// ---- 1.23.25 AniZen road, own code ----
// Typed state replaces label guessing at the seams
// that failed owner proof: audio intent, server
// slots, master expansion and failure verdicts.

/** Newest explicit audio choice wins over memory. */
internal sealed interface AudioIntent {
    val revision: Long
    data class ExplicitDub(
        val languageHint: String? = null,
        override val revision: Long
    ) : AudioIntent
    data class ExplicitSub(
        override val revision: Long
    ) : AudioIntent
    data class ExplicitTrack(
        val trackId: String,
        val language: String? = null,
        override val revision: Long
    ) : AudioIntent
    data class EpisodeDefault(
        val preferDub: Boolean,
        val languageHint: String? = null,
        override val revision: Long
    ) : AudioIntent
}

internal fun audioIntentForServerPick(
    explicitPick: Boolean,
    effectiveType: String,
    revision: Long,
    languageHint: String? = null,
    preferDubDefault: Boolean = false
): AudioIntent = when {
    explicitPick && effectiveType == "dub" ->
        AudioIntent.ExplicitDub(languageHint, revision)
    explicitPick ->
        AudioIntent.ExplicitSub(revision)
    else -> AudioIntent.EpisodeDefault(
        preferDubDefault, languageHint, revision
    )
}

/** Explicit Dub must never be overridden by an old
 *  remembered "original audio" from a Sub pick. */
internal fun rememberedOriginalApplies(
    intent: AudioIntent,
    rememberedOriginal: Boolean,
    manualAudioLanguage: String?
): Boolean = rememberedOriginal &&
    manualAudioLanguage == null &&
    intent !is AudioIntent.ExplicitDub &&
    intent !is AudioIntent.ExplicitTrack

internal enum class ServerSlotState {
    PENDING, LOADING, READY, FAILED
}

internal data class ServerSlotKey(
    val sourceId: Long,
    val episodeKey: String,
    val hosterIndex: Int,
    val rawHosterName: String
) {
    val id: String get() =
        "$sourceId|${episodeKey.hashCode()}|" +
            "$hosterIndex|" +
            rawHosterName.trim().lowercase()
}

internal data class ServerSlot(
    val key: ServerSlotKey,
    val displayTitle: String,
    val state: ServerSlotState,
    val qualities: List<Int> = emptyList(),
    val verdict: String = ""
) {
    val id: String get() = key.id
}

/** Frozen order, in-place state: a READY update for
 *  an existing slot keeps its place; new slots append.
 *  This is the AniZen fixed-slot behaviour without
 *  parallel loading. */
internal fun mergeServerSlots(
    existing: List<ServerSlot>,
    incoming: List<ServerSlot>
): List<ServerSlot> {
    val slots = LinkedHashMap<String, ServerSlot>()
    existing.forEach { slots[it.id] = it }
    incoming.forEach { slots[it.id] = it }
    return slots.values.toList()
}

internal sealed interface MasterExpandResult {
    data class Expanded(
        val heights: List<Int>
    ) : MasterExpandResult
    data class VerifiedSingleVariant(
        val height: Int?
    ) : MasterExpandResult
    data class RetryableFailure(
        val reason: String,
        val httpCode: Int? = null
    ) : MasterExpandResult
}

internal fun masterExpandIsDone(
    result: MasterExpandResult
): Boolean = when (result) {
    is MasterExpandResult.Expanded ->
        result.heights.distinct().size >= 2
    is MasterExpandResult.VerifiedSingleVariant -> true
    is MasterExpandResult.RetryableFailure -> false
}

/** Heights Media3 already knows, zero network.
 *  Width inference only for standard 16:9 widths. */
internal fun manifestHeights(
    trackHeights: List<Int>,
    trackWidths: List<Int>,
    manifestHeights: List<Int>
): List<Int> {
    val inferred = trackWidths.mapNotNull { width ->
        when (width) {
            1920 -> 1080
            1280 -> 720
            854 -> 480
            640 -> 360
            else -> null
        }
    }
    return (trackHeights + inferred + manifestHeights)
        .filter { it > 0 }.distinct().sortedDescending()
}

/** Typed verdict words only; no substring re-derive
 *  in the panel. Unknown stays plain and honest. */
internal fun plainTypedServerFailure(
    verdictShortReason: String?,
    neverAsked: Boolean = false,
    httpStatus: Int? = null
): String = when {
    neverAsked -> "Tap to load"
    httpStatus == 429 -> "Server asked us to wait"
    !verdictShortReason.isNullOrBlank() &&
        verdictShortReason.trim().length <= 48 ->
        verdictShortReason.trim()
    else -> "Couldn't play this server"
}

/**
 * Failed-row detail: the verdict reason FIRST, the
 * source-stated status only as secondary detail. A
 * bare status ("Error") must never hide why the
 * server actually failed. Pure.
 */
internal fun failedServerRowDetail(
    verdictShortReason: String?,
    statusText: String,
    neverAsked: Boolean = false,
    httpStatus: Int? = null
): String {
    val verdict = plainTypedServerFailure(
        verdictShortReason, neverAsked, httpStatus
    )
    val status = statusText.trim()
    return if (status.isBlank() ||
        status.equals(verdict, ignoreCase = true)
    ) {
        verdict
    } else {
        verdict + " \u00b7 " + status
    }
}

// ---- 1.23.27 YouTube-style Quality flow ----
// First choice is the type (Dub/Sub/Soft/Hard, split
// by language only where a type really splits), then
// one-line servers in that choice only, tap expands
// deduped qualities. Pure logic, unit-tested.

/** Short stated-once detail: split on the middot,
 *  drop repeats (each height/bitrate/language
 *  stated once), cap the parts. */
internal fun dedupeDetailParts(
    vararg details: String
): String? {
    val seen = mutableSetOf<String>()
    val parts = mutableListOf<String>()
    for (detail in details) {
        for (raw in detail.split("\u00b7")) {
            val part = raw.trim()
            if (part.isBlank()) continue
            if (!seen.add(part.lowercase())) continue
            parts += part
            if (parts.size >= 4) break
        }
        if (parts.size >= 4) break
    }
    return parts.joinToString(" \u00b7 ")
        .takeIf { it.isNotBlank() }
}

/** Exactly one Playing marker: the selected row if
 *  any, else the first playing row; every other row
 *  loses the marker (Auto playing + its height row
 *  playing was two markers for one stream). */
internal fun onePlayingMarker(
    rows: List<PlannedServerQuality>
): List<PlannedServerQuality> {
    val winner = rows.indexOfFirst {
        it.selected && it.playing
    }.takeIf { it >= 0 }
        ?: rows.indexOfFirst { it.playing }
    if (winner < 0) return rows
    return rows.mapIndexed { i, row ->
        if (i == winner || !row.playing) row
        else row.copy(playing = false)
    }
}

private val QUALITY_LANGUAGES = listOf(
    "English", "Hindi", "Japanese", "Korean",
    "Chinese", "Spanish", "Portuguese", "French",
    "German", "Italian", "Russian", "Arabic",
    "Tamil", "Telugu", "Malayalam", "Bengali",
    "Urdu", "Thai", "Vietnamese", "Indonesian"
)

/** Stated language inside a pending/dropped name. */
internal fun qualityLanguageInName(name: String): String =
    QUALITY_LANGUAGES.firstOrNull {
        Regex("""\b""" + it + """\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(name)
    } ?: ""

/** One first-choice row: a type, split by language
 *  only where that type has more than one stated
 *  language. Counts are the frozen snapshot's. */
internal data class QualityTypeChoice(
    val key: String,
    val type: String,
    val language: String,
    val label: String,
    val readyCount: Int,
    val pendingCount: Int,
    val failedCount: Int,
    val isCurrent: Boolean
) {
    val totalCount: Int get() =
        readyCount + pendingCount + failedCount
}

internal fun qualityChoiceKey(
    type: String,
    language: String,
    split: Boolean
): String = if (split) {
    type + "|" + language.lowercase()
} else {
    type
}

internal fun buildQualityTypeChoices(
    blocks: List<ServerTabBlock>,
    pending:
        List<com.xanyme.app.data.ExtensionBridge.PendingServerRow>,
    droppedNames: List<String>,
    currentType: String,
    currentLanguage: String = ""
): List<QualityTypeChoice> {
    data class Entry(
        val type: String, val language: String,
        val kind: Int // 0 ready, 1 pending, 2 failed
    )
    val entries = mutableListOf<Entry>()
    blocks.forEach {
        entries += Entry(
            qualityTypeSectionOf(it.group),
            it.language.trim(), 0
        )
    }
    pending.forEach {
        entries += Entry(
            qualityTypeSectionOf(it.type, it.name),
            qualityLanguageInName(it.name),
            if (it.failed) 2 else 1
        )
    }
    droppedNames.forEach {
        entries += Entry(
            qualityTypeSectionOf("", it),
            qualityLanguageInName(it), 2
        )
    }
    // Display order Dub, Sub, Soft, Hard, Not stated;
    // the playing type leads so TV focus lands home.
    val order = listOf("dub", "sub", "soft", "hard", "")
    val choices = mutableListOf<QualityTypeChoice>()
    for (type in order) {
        val mine = entries.filter { it.type == type }
        if (mine.isEmpty()) continue
        val languages = mine.map { it.language }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
        val split = languages.size > 1
        val groups: List<Pair<String, List<Entry>>> =
            if (split) {
                (languages + "").map { lang ->
                    lang to mine.filter {
                        it.language.equals(lang, true)
                    }
                }.filter { it.second.isNotEmpty() }
            } else {
                listOf(
                    (languages.firstOrNull() ?: "") to mine
                )
            }
        for ((language, group) in groups) {
            val typeLabel = qualityTypeSectionLabel(type)
            choices += QualityTypeChoice(
                key = qualityChoiceKey(type, language, split),
                type = type,
                language = language,
                label = if (language.isBlank()) {
                    typeLabel
                } else {
                    typeLabel + " \u00b7 " + language
                },
                readyCount = group.count { it.kind == 0 },
                pendingCount = group.count { it.kind == 1 },
                failedCount = group.count { it.kind == 2 },
                isCurrent = type == currentType &&
                    (!split || language.equals(
                        currentLanguage, true
                    ) || currentLanguage.isBlank())
            )
        }
    }
    val current = choices.filter { it.isCurrent }
    return current + choices.filter { !it.isCurrent }
}

/** Does a ready block belong to this choice? A
 *  non-split choice (key == type) takes every
 *  language of the type; a split choice takes only
 *  its language (blank = unstated only). */
internal fun qualityChoiceMatches(
    choice: QualityTypeChoice,
    type: String,
    language: String
): Boolean {
    if (choice.type != type) return false
    val split = choice.key.contains("|")
    return !split ||
        choice.language.equals(language.trim(), true)
}

/** Now Playing line: server, type, language and
 *  quality, each stated once, blanks skipped. */
internal fun nowPlayingLabel(
    server: String,
    type: String,
    language: String,
    quality: String
): String = listOf(
    server.trim(),
    qualityTypeSectionLabel(type)
        .takeIf { type.isNotBlank() } ?: "",
    language.trim(),
    quality.trim()
).filter { it.isNotBlank() }
    .distinctBy { it.lowercase() }
    .joinToString(" \u00b7 ")

/** Toast on a pick: Playing server, type, quality. */
internal fun playingToastLabel(
    server: String,
    type: String,
    quality: String
): String {
    val rest = listOf(
        qualityTypeSectionLabel(type)
            .takeIf { type.isNotBlank() } ?: "",
        quality.trim()
    ).filter { it.isNotBlank() }
        .joinToString(" \u00b7 ")
    val name = server.trim().ifBlank { "server" }
    return if (rest.isBlank()) {
        "Playing $name"
    } else {
        "Playing $name \u00b7 $rest"
    }
}

/** Frozen accounting line, plain counts stated once. */
internal fun serverAccountingLabel(
    ready: Int,
    pending: Int,
    failed: Int
): String = listOfNotNull(
    if (ready > 0) "$ready ready" else null,
    if (pending > 0) "$pending tap to load" else null,
    if (failed > 0) "$failed failed" else null
).joinToString(" \u00b7 ")

/** Frozen Quality snapshot: background arrivals do
 *  not change the open panel (no ghost/repeat/count
 *  churn). An empty snapshot fills once; an explicit
 *  user refresh (Load all) replaces it. */
internal data class QualityPanelSnapshot(
    val rows: List<StreamEngine.QualityPanelRow>,
    val pending:
        List<com.xanyme.app.data.ExtensionBridge.PendingServerRow>,
    val droppedNames: List<String>,
    val droppedSlotIds: List<String>,
    val droppedReasons: Map<String, String>
) {
    val isEmpty: Boolean get() =
        rows.isEmpty() && pending.isEmpty() &&
            droppedNames.isEmpty()
}

internal fun frozenQualitySnapshot(
    current: QualityPanelSnapshot?,
    fresh: QualityPanelSnapshot,
    explicitRefresh: Boolean
): QualityPanelSnapshot = when {
    current == null -> fresh
    explicitRefresh -> fresh
    current.isEmpty && !fresh.isEmpty -> fresh
    else -> current
}

internal enum class QualityStage { CHOICES, SERVERS }

/** Back inside Quality: collapse an expanded
 *  server first, then back to the type choices,
 *  then leave Quality (settings list / close). */
internal fun qualityBackAction(
    stage: QualityStage,
    expanded: Boolean
): String = when {
    expanded -> "collapse"
    stage == QualityStage.SERVERS -> "choices"
    else -> "leave"
}

/** Next server for the explicit serial Load all:
 *  first untried, never a failed/429 row, never
 *  one already attempted this run. */
internal fun nextLoadAllPending(
    pending:
        List<com.xanyme.app.data.ExtensionBridge.PendingServerRow>,
    attempted: Set<String>
): com.xanyme.app.data.ExtensionBridge.PendingServerRow? =
    pending.firstOrNull {
        !it.failed && pendingRowIdentity(it) !in attempted
    }
